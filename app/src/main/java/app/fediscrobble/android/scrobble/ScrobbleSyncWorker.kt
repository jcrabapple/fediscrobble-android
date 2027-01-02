package app.fediscrobble.android.scrobble

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import app.fediscrobble.android.FediScrobbleApplication
import app.fediscrobble.android.data.local.CachedSpinEntity
import app.fediscrobble.android.data.local.PendingLoveDao
import app.fediscrobble.android.data.local.PendingScrobbleDao
import app.fediscrobble.android.data.local.PendingScrobbleEntity
import app.fediscrobble.android.data.remote.ApiException
import app.fediscrobble.android.data.remote.FediScrobbleApi
import app.fediscrobble.android.data.remote.ScrobbleSubmission
import kotlinx.coroutines.CancellationException

class ScrobbleSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    internal var containerOverride: app.fediscrobble.android.AppContainer? = null

    override suspend fun doWork(): Result {
        val container = containerOverride
            ?: (applicationContext as FediScrobbleApplication).container
        val settings = container.settingsRepository.current()
        val token = container.tokenStore.getToken()

        if (!settings.isConnected || token.isNullOrBlank()) {
            return Result.success()
        }

        val scrobbleResult = syncPendingQueue(
            dao = container.database.pendingScrobbleDao(),
            api = container.api,
            origin = settings.serverOrigin,
            token = token,
            onAuthExpired = { container.settingsRepository.setAuthExpired(true) },
            onRefreshHome = {
                refreshCachedHome(container, settings.serverOrigin, token, settings.username)
            },
            onCommittedScrobbleId = { item, scrobbleId ->
                container.tracker.markCommittedScrobbleId(
                    listenedAtEpochSec = item.listenedAtEpochSec,
                    sourcePackage = item.sourcePackage,
                    scrobbleId = scrobbleId,
                )
            },
            enrichPendingItem = { item ->
                enrichPendingScrobbleAlbum(
                    item = item,
                    autoFetchMissingAlbum = settings.autoFetchMissingAlbum,
                    lookupSource = settings.albumLookupSource,
                    albumLookupService = container.albumLookupService,
                )
            },
        )
        if (scrobbleResult != Result.success()) {
            return scrobbleResult
        }

        return syncPendingLoves(
            dao = container.database.pendingLoveDao(),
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
            val pendingLovesByKey = container.database.pendingLoveDao()
                .listAll()
                .associateBy { TrackLoveKey(it.normalizedArtist, it.normalizedTrack) }
            val entities = home.recentSpins.mapIndexed { idx, spin ->
                val pendingLove = pendingLovesByKey[TrackLoveKey.of(spin.artist, spin.track)]
                CachedSpinEntity(
                    id = spin.id,
                    track = spin.track,
                    artist = spin.artist,
                    album = spin.album,
                    coverUrl = spin.coverUrl,
                    durationMs = spin.durationMs,
                    visibility = spin.visibility,
                    listenedAtIso = spin.listenedAt,
                    loved = pendingLove?.loved ?: spin.loved,
                    source = spin.source,
                    orderIndex = idx,
                    albumArtist = spin.albumArtist,
                    mediaPlayer = spin.mediaPlayer,
                )
            }
            container.database.cachedSpinDao().replaceAll(entities)
            runCatching { container.albumLookupService.seedFromSpins(entities) }
        } catch (_: Exception) {
            // Best-effort cache refresh
        }
    }

    companion object {
        const val WORK_NAME = "fediscrobble_sync"
        const val MAX_ATTEMPTS = 5
        const val IMPORT_BATCH_SIZE = FediScrobbleApi.MAX_IMPORT_BATCH_SIZE

        internal suspend fun enrichPendingScrobbleAlbum(
            item: PendingScrobbleEntity,
            autoFetchMissingAlbum: Boolean,
            lookupSource: String,
            albumLookupService: AlbumLookupService,
        ): PendingScrobbleEntity {
            if (item.album.isNotBlank()) return item
            if (!autoFetchMissingAlbum && !item.fetchAlbum) return item
            return try {
                when (
                    val result = albumLookupService.resolveMissingAlbum(
                        artist = item.artist,
                        track = item.track,
                        sourceMode = lookupSource,
                    )
                ) {
                    is AlbumLookupResult.Found -> item.copy(
                        album = result.album,
                        albumArtist = item.albumArtist?.takeIf { it.isNotBlank() } ?: result.albumArtist,
                        releaseMbid = item.releaseMbid ?: result.releaseMbid,
                    )
                    is AlbumLookupResult.NotFound -> item
                }
            } catch (err: CancellationException) {
                throw err
            } catch (_: Exception) {
                item
            }
        }

        internal suspend fun syncPendingQueue(
            dao: PendingScrobbleDao,
            api: FediScrobbleApi,
            origin: String,
            token: String,
            onAuthExpired: suspend () -> Unit,
            onRefreshHome: suspend () -> Unit,
            onCommittedScrobbleId: (PendingScrobbleEntity, String) -> Unit = { _, _ -> },
            enrichPendingItem: suspend (PendingScrobbleEntity) -> PendingScrobbleEntity = { it },
        ): Result {
            var syncedCount = 0
            var cursorListenedAt: Long? = null
            var cursorId: Long? = null

            suspend fun finishRetry(errorMessage: String): Result {
                if (syncedCount > 0) {
                    onRefreshHome()
                }
                ListenerStateBus.update {
                    it.copy(
                        lastSyncSummary = if (syncedCount > 0) {
                            "Synced $syncedCount spin${if (syncedCount == 1) "" else "s"}"
                        } else {
                            it.lastSyncSummary
                        },
                        lastSyncError = errorMessage,
                    )
                }
                return Result.retry()
            }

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
                val enrichedBatch = batch.map { item ->
                    try {
                        enrichPendingItem(item)
                    } catch (err: CancellationException) {
                        throw err
                    } catch (_: Exception) {
                        item
                    }
                }
                var hadNonTransientFailure = false

                if (enrichedBatch.size == 1) {
                    val item = enrichedBatch.first()
                    when (
                        val outcome = submitSingleItem(
                            dao = dao,
                            api = api,
                            origin = origin,
                            token = token,
                            item = item,
                            onAuthExpired = onAuthExpired,
                            onCommittedScrobbleId = onCommittedScrobbleId,
                        )
                    ) {
                        is SingleItemOutcome.Synced -> {
                            dao.deleteById(item.id)
                            syncedCount += 1
                        }
                        is SingleItemOutcome.NonTransientFailure -> {
                            hadNonTransientFailure = true
                        }
                        is SingleItemOutcome.AbortAuth -> {
                            return Result.failure()
                        }
                        is SingleItemOutcome.AbortRetry -> {
                            return finishRetry(outcome.errorMessage)
                        }
                    }
                } else {
                    try {
                        api.submitImportBatch(
                            origin = origin,
                            token = token,
                            items = enrichedBatch.map { it.toSubmission() },
                        )
                        dao.deleteByIds(enrichedBatch.map { it.id })
                        syncedCount += enrichedBatch.size
                    } catch (err: ApiException) {
                        if (err.isAuthError) {
                            handleAuthExpired(onAuthExpired)
                            return Result.failure()
                        }
                        if (err.statusCode == 400) {
                            when (
                                val isolated = isolateImportBatch(
                                    dao = dao,
                                    api = api,
                                    origin = origin,
                                    token = token,
                                    batch = enrichedBatch,
                                    onAuthExpired = onAuthExpired,
                                    onCommittedScrobbleId = onCommittedScrobbleId,
                                )
                            ) {
                                is IsolationOutcome.Completed -> {
                                    syncedCount += isolated.syncedCount
                                    if (isolated.hadNonTransientFailure) {
                                        hadNonTransientFailure = true
                                    }
                                }
                                is IsolationOutcome.AbortAuth -> {
                                    return Result.failure()
                                }
                                is IsolationOutcome.AbortRetry -> {
                                    syncedCount += isolated.syncedCount
                                    return finishRetry(isolated.errorMessage)
                                }
                            }
                        } else if (err.isTransient()) {
                            dao.recordTransientErrorByIds(batch.map { it.id }, err.message)
                            return finishRetry(err.message)
                        } else {
                            dao.recordFailureByIds(batch.map { it.id }, err.message)
                            hadNonTransientFailure = true
                        }
                    } catch (err: Exception) {
                        val msg = err.message ?: "Sync failed"
                        dao.recordTransientErrorByIds(batch.map { it.id }, msg)
                        return finishRetry(msg)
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

        internal suspend fun syncPendingLoves(
            dao: PendingLoveDao,
            api: FediScrobbleApi,
            origin: String,
            token: String,
            onAuthExpired: suspend () -> Unit,
            onRefreshHome: suspend () -> Unit,
        ): Result {
            var syncedCount = 0
            val processedIds = mutableSetOf<Long>()

            suspend fun finishRetry(errorMessage: String): Result {
                if (syncedCount > 0) {
                    onRefreshHome()
                }
                ListenerStateBus.update {
                    it.copy(
                        lastSyncSummary = if (syncedCount > 0) {
                            "Synced $syncedCount love${if (syncedCount == 1) "" else "s"}"
                        } else {
                            it.lastSyncSummary
                        },
                        lastSyncError = errorMessage,
                    )
                }
                return Result.retry()
            }

            while (true) {
                val eligible = dao.listEligibleOldest(
                    maxAttempts = MAX_ATTEMPTS,
                    limit = 50,
                ).filter { it.id !in processedIds }

                if (eligible.isEmpty()) {
                    break
                }

                for (item in eligible) {
                    processedIds.add(item.id)
                    try {
                        api.setFeedback(
                            origin = origin,
                            token = token,
                            recordingMsid = item.recordingMsid,
                            loved = item.loved,
                            artist = item.artist,
                            track = item.track,
                            album = item.album,
                            visibilityOverride = item.visibilityOverride,
                        )
                        dao.deleteById(item.id)
                        syncedCount += 1
                    } catch (err: CancellationException) {
                        throw err
                    } catch (err: ApiException) {
                        if (err.isAuthError) {
                            handleAuthExpired(onAuthExpired)
                            return Result.failure()
                        }
                        if (err.isTransient()) {
                            dao.recordTransientError(item.id, err.message)
                            return finishRetry(err.message)
                        }
                        dao.recordFailure(item.id, err.message)
                    } catch (err: Exception) {
                        val msg = err.message ?: "Sync failed"
                        dao.recordTransientError(item.id, msg)
                        return finishRetry(msg)
                    }
                }
            }

            if (syncedCount > 0) {
                ListenerStateBus.update {
                    it.copy(
                        lastSyncSummary = "Synced $syncedCount love${if (syncedCount == 1) "" else "s"}",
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
            onCommittedScrobbleId: (PendingScrobbleEntity, String) -> Unit,
        ): IsolationOutcome {
            val succeededIds = mutableListOf<Long>()
            var hadNonTransientFailure = false

            for (item in batch) {
                when (
                    val outcome = submitSingleItem(
                        dao = dao,
                        api = api,
                        origin = origin,
                        token = token,
                        item = item,
                        onAuthExpired = onAuthExpired,
                        onCommittedScrobbleId = onCommittedScrobbleId,
                    )
                ) {
                    is SingleItemOutcome.Synced -> {
                        succeededIds.add(item.id)
                    }
                    is SingleItemOutcome.NonTransientFailure -> {
                        hadNonTransientFailure = true
                    }
                    is SingleItemOutcome.AbortAuth -> {
                        if (succeededIds.isNotEmpty()) {
                            dao.deleteByIds(succeededIds)
                        }
                        return IsolationOutcome.AbortAuth
                    }
                    is SingleItemOutcome.AbortRetry -> {
                        if (succeededIds.isNotEmpty()) {
                            dao.deleteByIds(succeededIds)
                        }
                        return IsolationOutcome.AbortRetry(
                            syncedCount = succeededIds.size,
                            errorMessage = outcome.errorMessage,
                        )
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
            onCommittedScrobbleId: (PendingScrobbleEntity, String) -> Unit,
        ): SingleItemOutcome {
            return try {
                val response = api.submitSingleScrobble(
                    origin = origin,
                    token = token,
                    artist = item.artist,
                    track = item.track,
                    album = item.album,
                    durationMs = item.durationMs,
                    listenedAtEpochSec = item.listenedAtEpochSec,
                    visibilityOverride = item.visibilityOverride,
                    albumArtist = item.albumArtist,
                    mediaPlayer = item.mediaPlayer,
                    recordingMbid = item.recordingMbid,
                    releaseMbid = item.releaseMbid,
                    trackMbid = item.trackMbid,
                    artistMbids = MetadataExtrasExtractor.decodeArtistMbidsJson(item.artistMbidsJson),
                    isrc = item.isrc,
                    originUrl = item.originUrl,
                )
                response.recordingMsid?.takeIf { it.isNotBlank() }?.let { scrobbleId ->
                    onCommittedScrobbleId(item, scrobbleId)
                }
                SingleItemOutcome.Synced
            } catch (err: ApiException) {
                if (err.isAuthError) {
                    handleAuthExpired(onAuthExpired)
                    return SingleItemOutcome.AbortAuth
                }
                if (err.isTransient()) {
                    dao.recordTransientError(item.id, err.message)
                    return SingleItemOutcome.AbortRetry(err.message)
                }
                dao.recordFailure(item.id, err.message)
                SingleItemOutcome.NonTransientFailure
            } catch (err: Exception) {
                val msg = err.message ?: "Sync failed"
                dao.recordTransientError(item.id, msg)
                SingleItemOutcome.AbortRetry(msg)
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
                albumArtist = albumArtist,
                mediaPlayer = mediaPlayer,
                recordingMbid = recordingMbid,
                releaseMbid = releaseMbid,
                trackMbid = trackMbid,
                artistMbids = MetadataExtrasExtractor.decodeArtistMbidsJson(artistMbidsJson),
                isrc = isrc,
                originUrl = originUrl,
            )

        private sealed interface SingleItemOutcome {
            data object Synced : SingleItemOutcome
            data object NonTransientFailure : SingleItemOutcome
            data object AbortAuth : SingleItemOutcome
            data class AbortRetry(val errorMessage: String) : SingleItemOutcome
        }

        private sealed interface IsolationOutcome {
            data class Completed(
                val syncedCount: Int,
                val hadNonTransientFailure: Boolean,
            ) : IsolationOutcome
            data object AbortAuth : IsolationOutcome
            data class AbortRetry(
                val syncedCount: Int,
                val errorMessage: String,
            ) : IsolationOutcome
        }
    }
}
