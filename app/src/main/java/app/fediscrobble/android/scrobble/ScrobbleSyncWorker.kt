package app.fediscrobble.android.scrobble

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import app.fediscrobble.android.FediScrobbleApplication
import app.fediscrobble.android.data.local.CachedSpinEntity
import app.fediscrobble.android.data.remote.ApiException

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

        val dao = container.database.pendingScrobbleDao()
        val pending = dao.listOldest(50)
        if (pending.isEmpty()) {
            return Result.success()
        }

        var syncedCount = 0
        for (item in pending) {
            if (item.attempts >= MAX_ATTEMPTS) continue
            try {
                container.api.submitSingleScrobble(
                    origin = settings.serverOrigin,
                    token = token,
                    artist = item.artist,
                    track = item.track,
                    album = item.album,
                    durationMs = item.durationMs,
                    listenedAtEpochSec = item.listenedAtEpochSec,
                    visibilityOverride = item.visibilityOverride,
                )
                dao.deleteById(item.id)
                syncedCount += 1
            } catch (err: ApiException) {
                if (err.isAuthError) {
                    container.settingsRepository.setAuthExpired(true)
                    ListenerStateBus.update {
                        it.copy(lastSyncError = "Session expired — please sign in again")
                    }
                    return Result.failure()
                }
                dao.recordFailure(item.id, err.message)
                val transient = err.statusCode == null || err.statusCode >= 500 || err.statusCode == 429
                if (transient) {
                    ListenerStateBus.update { it.copy(lastSyncError = err.message) }
                    return Result.retry()
                }
            } catch (err: Exception) {
                val msg = err.message ?: "Sync failed"
                dao.recordFailure(item.id, msg)
                ListenerStateBus.update { it.copy(lastSyncError = msg) }
                return Result.retry()
            }
        }

        if (syncedCount > 0) {
            ListenerStateBus.update {
                it.copy(lastSyncSummary = "Synced $syncedCount spin${if (syncedCount == 1) "" else "s"}", lastSyncError = null)
            }
            refreshCachedHome(container, settings.serverOrigin, token, settings.username)
        }

        return Result.success()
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
    }
}
