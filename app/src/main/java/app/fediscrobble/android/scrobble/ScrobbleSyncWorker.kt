package app.fediscrobble.android.scrobble

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import app.fediscrobble.android.FediScrobbleApplication
import app.fediscrobble.android.data.local.CachedSpinEntity
import app.fediscrobble.android.data.local.PendingScrobbleDao
import app.fediscrobble.android.data.local.PendingScrobbleEntity
import app.fediscrobble.android.data.remote.ApiException
import app.fediscrobble.android.data.remote.FediScrobbleApi
import app.fediscrobble.android.data.remote.ScrobbleSubmission

class ScrobbleSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as FediScrobbleApplication).container
        val settings = container.settingsRepository.current()
        val token = container.tokenStore.getToken()

        if (!settings.isConnected || token.isNullOrBlank()) {
            return Result.success()
        }

        return syncPendingQueue(
            dao = container.database.pendingScrobbleDao(),
            api = container.api,
            origin = settings.serverOrigin,
            token = token,
            onAuthExpired = { container.settingsRepository.setAuthExpired(true) },
            onRefreshHome = {
                refreshCachedHome(container, settings.serverOrigin, token, settings.username)
            },
        )
    }

    private suspend fun refreshCachedHome(
        container: app.fediscrobble.android.AppContainer,
        origin: String,
        token: String,
        username: String,
    ) {
        try {
            val home = container.api.fetchHome(origin, token, username)
            container.settingsRepository.saveConnectedAccount(
                origin = origin,
                username = home.account.username,
                handle = home.account.handle,
                displayName = home.account.displayName,
                avatarUrl = home.account.avatarUrl,
                profileUrl = home.account.profileUrl,
                instanceDomain = home.account.instanceDomain,
                defaultVisibility = home.account.defaultVisibility,
                requireFollowApproval = home.account.requireFollowApproval,
                totalScrobbles = home.account.totalScrobbles,
            )
            val entities = home.recentSpins.mapIndexed { idx, spin ->
                CachedSpinEntity(
                    id = spin.id,
                    track = spin.track,
                    artist = spin.artist,
                    album = spin.album,
                    coverUrl = spin.coverUrl,
                    durationMs = spin.durationMs,
                    visibility = spin.visibility,
                    listenedAtIso = spin.listenedAt,
                    loved = spin.loved,
                    source = spin.source,
                    orderIndex = idx,
                )
            }
            container.database.cachedSpinDao().replaceAll(entities)
        } catch (_: Exception) {
            // Best-effort cache refresh
        }
    }

    companion object {
        const val WORK_NAME = "fediscrobble_sync"
        const val MAX_ATTEMPTS = 5
        const val IMPORT_BATCH_SIZE = FediScrobbleApi.MAX_IMPORT_BATCH_SIZE

        internal suspend fun syncPendingQueue(
            dao: PendingScrobbleDao,
            api: FediScrobbleApi,
            origin: String,
            token: String,
            onAuthExpired: suspend () -> Unit,
            onRefreshHome: suspend () -> Unit,
        ): Result {
            var syncedCount = 0
            var cursorListenedAt: Long? = null
            var cursorId: Long? = null

            while (true) {
                val batch = if (cursorListenedAt != null && cursorId != null) {
                    dao.listEligibleOldestAfter(
                        maxAttempts = MAX_ATTEMPTS,
                        afterListenedAtEpochSec = cursorListenedAt,
                        afterId = cursorId,
                        limit = IMPORT_BATCH_SIZE,
                    )
                } else {
                    dao.listEligibleOldest(
                        maxAttempts = MAX_ATTEMPTS,
                        limit = IMPORT_BATCH_SIZE,
                    )
                }

                if (batch.isEmpty()) {
                    break
                }

                val lastItem = batch.last()
                var hadNonTransientFailure = false

                if (batch.size == 1) {
                    val item = batch.first()
                    when (val outcome = submitSingleItem(dao, api, origin, token, item, onAuthExpired)) {
                        is SingleItemOutcome.Synced -> {
                            dao.deleteById(item.id)
                            syncedCount += 1
                        }
                        is SingleItemOutcome.NonTransientFailure -> {
                            hadNonTransientFailure = true
                        }
                        is SingleItemOutcome.Abort -> {
                            return outcome.result
                        }
                    }
                } else {
                    try {
                        api.submitImportBatch(
                            origin = origin,
                            token = token,
                            items = batch.map { it.toSubmission() },
                        )
                        dao.deleteByIds(batch.map { it.id })
                        syncedCount += batch.size
                    } catch (err: ApiException) {
                        if (err.isAuthError) {
                            handleAuthExpired(onAuthExpired)
                            return Result.failure()
                        }
                        if (err.statusCode == 400) {
                            when (val isolated = isolateImportBatch(dao, api, origin, token, batch, onAuthExpired)) {
                                is IsolationOutcome.Completed -> {
                                    syncedCount += isolated.syncedCount
                                    if (isolated.hadNonTransientFailure) {
                                        hadNonTransientFailure = true
                                    }
                                }
                                is IsolationOutcome.Abort -> {
                                    return isolated.result
                                }
                            }
                        } else {
                            dao.recordFailureByIds(batch.map { it.id }, err.message)
                            if (err.isTransient()) {
                                ListenerStateBus.update { it.copy(lastSyncError = err.message) }
                                return Result.retry()
                            }
                            hadNonTransientFailure = true
                        }
                    } catch (err: Exception) {
                        val msg = err.message ?: "Sync failed"
                        dao.recordFailureByIds(batch.map { it.id }, msg)
                        ListenerStateBus.update { it.copy(lastSyncError = msg) }
                        return Result.retry()
                    }
                }

                if (hadNonTransientFailure || cursorListenedAt != null) {
                    cursorListenedAt = lastItem.listenedAtEpochSec
                    cursorId = lastItem.id
                }
            }

            if (syncedCount > 0) {
                ListenerStateBus.update {
                    it.copy(
                        lastSyncSummary = "Synced $syncedCount spin${if (syncedCount == 1) "" else "s"}",
                        lastSyncError = null,
                    )
                }
                onRefreshHome()
            }

            return Result.success()
        }

        private suspend fun isolateImportBatch(
            dao: PendingScrobbleDao,
            api: FediScrobbleApi,
            origin: String,
            token: String,
            batch: List<PendingScrobbleEntity>,
            onAuthExpired: suspend () -> Unit,
        ): IsolationOutcome {
            val succeededIds = mutableListOf<Long>()
            var hadNonTransientFailure = false

            for (item in batch) {
                when (val outcome = submitSingleItem(dao, api, origin, token, item, onAuthExpired)) {
                    is SingleItemOutcome.Synced -> {
                        succeededIds.add(item.id)
                    }
                    is SingleItemOutcome.NonTransientFailure -> {
                        hadNonTransientFailure = true
                    }
                    is SingleItemOutcome.Abort -> {
                        if (succeededIds.isNotEmpty()) {
                            dao.deleteByIds(succeededIds)
                        }
                        return IsolationOutcome.Abort(outcome.result)
                    }
                }
            }

            if (succeededIds.isNotEmpty()) {
                dao.deleteByIds(succeededIds)
            }

            return IsolationOutcome.Completed(
                syncedCount = succeededIds.size,
                hadNonTransientFailure = hadNonTransientFailure,
            )
        }

        private suspend fun submitSingleItem(
            dao: PendingScrobbleDao,
            api: FediScrobbleApi,
            origin: String,
            token: String,
            item: PendingScrobbleEntity,
            onAuthExpired: suspend () -> Unit,
        ): SingleItemOutcome {
            return try {
                api.submitSingleScrobble(
                    origin = origin,
                    token = token,
                    artist = item.artist,
                    track = item.track,
                    album = item.album,
                    durationMs = item.durationMs,
                    listenedAtEpochSec = item.listenedAtEpochSec,
                    visibilityOverride = item.visibilityOverride,
                )
                SingleItemOutcome.Synced
            } catch (err: ApiException) {
                if (err.isAuthError) {
                    handleAuthExpired(onAuthExpired)
                    return SingleItemOutcome.Abort(Result.failure())
                }
                dao.recordFailure(item.id, err.message)
                if (err.isTransient()) {
                    ListenerStateBus.update { it.copy(lastSyncError = err.message) }
                    return SingleItemOutcome.Abort(Result.retry())
                }
                SingleItemOutcome.NonTransientFailure
            } catch (err: Exception) {
                val msg = err.message ?: "Sync failed"
                dao.recordFailure(item.id, msg)
                ListenerStateBus.update { it.copy(lastSyncError = msg) }
                SingleItemOutcome.Abort(Result.retry())
            }
        }

        private suspend fun handleAuthExpired(onAuthExpired: suspend () -> Unit) {
            onAuthExpired()
            ListenerStateBus.update {
                it.copy(lastSyncError = "Session expired — please sign in again")
            }
        }

        private fun ApiException.isTransient(): Boolean =
            statusCode == null || statusCode >= 500 || statusCode == 429

        private fun PendingScrobbleEntity.toSubmission(): ScrobbleSubmission =
            ScrobbleSubmission(
                artist = artist,
                track = track,
                album = album,
                durationMs = durationMs,
                listenedAtEpochSec = listenedAtEpochSec,
                visibilityOverride = visibilityOverride,
            )

        private sealed interface SingleItemOutcome {
            data object Synced : SingleItemOutcome
            data object NonTransientFailure : SingleItemOutcome
            data class Abort(val result: Result) : SingleItemOutcome
        }

        private sealed interface IsolationOutcome {
            data class Completed(
                val syncedCount: Int,
                val hadNonTransientFailure: Boolean,
            ) : IsolationOutcome
            data class Abort(val result: Result) : IsolationOutcome
        }
    }
}
