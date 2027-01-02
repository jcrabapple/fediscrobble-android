package app.fediscrobble.android.scrobble

import app.fediscrobble.android.data.SecureTokenStore
import app.fediscrobble.android.data.SettingsRepository
import app.fediscrobble.android.data.local.PendingLoveDao
import app.fediscrobble.android.data.local.PendingLoveEntity
import app.fediscrobble.android.data.remote.ApiException
import app.fediscrobble.android.data.remote.FediScrobbleApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class TrackLoveKey(
    val normalizedArtist: String,
    val normalizedTrack: String,
) {
    companion object {
        fun of(artist: String, track: String): TrackLoveKey = TrackLoveKey(
            normalizedArtist = TagRuleEngine.normalizeKeyPart(artist),
            normalizedTrack = TagRuleEngine.normalizeKeyPart(track),
        )
    }
}

sealed interface LoveSyncResult {
    data object Synced : LoveSyncResult
    data object Queued : LoveSyncResult
    data object AuthExpired : LoveSyncResult
    data object NotConnected : LoveSyncResult
    data class PermanentError(val message: String) : LoveSyncResult
}

class LoveSyncRepository(
    private val pendingLoveDao: PendingLoveDao,
    private val api: FediScrobbleApi,
    private val settingsRepository: SettingsRepository,
    private val tokenStore: SecureTokenStore,
    private val enqueueSync: () -> Unit,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    private val submitMutex = Mutex()

    suspend fun submitLove(
        artist: String,
        track: String,
        album: String?,
        recordingMsid: String?,
        loved: Boolean,
        visibilityOverride: String? = null,
    ): LoveSyncResult {
        val cleanArtist = artist.trim()
        val cleanTrack = track.trim()
        if (cleanArtist.isBlank() || cleanTrack.isBlank()) {
            return LoveSyncResult.PermanentError("Missing artist or track name")
        }

        val settings = settingsRepository.current()
        val token = tokenStore.getToken()
        if (!settings.isConnected || settings.serverOrigin.isBlank() || token.isNullOrBlank()) {
            return LoveSyncResult.NotConnected
        }

        val key = TrackLoveKey.of(cleanArtist, cleanTrack)
        val cleanAlbum = album?.trim()?.takeIf { it.isNotBlank() }
        val cleanMsid = recordingMsid?.trim()?.takeIf { it.isNotBlank() }
        val cleanVis = visibilityOverride?.trim()?.takeIf { it.isNotBlank() }

        return submitMutex.withLock {
            val requestStartedAtMs = clockMs()
            try {
                api.setFeedback(
                    origin = settings.serverOrigin,
                    token = token,
                    recordingMsid = cleanMsid,
                    loved = loved,
                    artist = cleanArtist,
                    track = cleanTrack,
                    album = cleanAlbum,
                    visibilityOverride = cleanVis,
                )
                pendingLoveDao.deleteByNormalizedKeyIfNotNewer(
                    normalizedArtist = key.normalizedArtist,
                    normalizedTrack = key.normalizedTrack,
                    maxUpdatedAtMs = requestStartedAtMs,
                )
                LoveSyncResult.Synced
            } catch (err: CancellationException) {
                throw err
            } catch (err: ApiException) {
                when {
                    err.isAuthFailure() -> {
                        settingsRepository.setAuthExpired(true)
                        pendingLoveDao.upsertPreservingMetadata(
                            normalizedArtist = key.normalizedArtist,
                            normalizedTrack = key.normalizedTrack,
                            artist = cleanArtist,
                            track = cleanTrack,
                            album = cleanAlbum,
                            recordingMsid = cleanMsid,
                            loved = loved,
                            lastError = err.message,
                            updatedAtMs = clockMs(),
                            visibilityOverride = cleanVis,
                        )
                        LoveSyncResult.AuthExpired
                    }
                    err.isTransient() -> {
                        queuePendingLoveLocked(
                            key = key,
                            artist = cleanArtist,
                            track = cleanTrack,
                            album = cleanAlbum,
                            recordingMsid = cleanMsid,
                            loved = loved,
                            lastError = err.message,
                            visibilityOverride = cleanVis,
                        )
                        LoveSyncResult.Queued
                    }
                    else -> LoveSyncResult.PermanentError(err.message)
                }
            } catch (err: Exception) {
                queuePendingLoveLocked(
                    key = key,
                    artist = cleanArtist,
                    track = cleanTrack,
                    album = cleanAlbum,
                    recordingMsid = cleanMsid,
                    loved = loved,
                    lastError = err.message ?: "Offline",
                    visibilityOverride = cleanVis,
                )
                LoveSyncResult.Queued
            }
        }
    }

    suspend fun queuePendingLove(
        artist: String,
        track: String,
        album: String?,
        recordingMsid: String?,
        loved: Boolean,
        lastError: String?,
        visibilityOverride: String? = null,
    ) {
        val cleanArtist = artist.trim()
        val cleanTrack = track.trim()
        if (cleanArtist.isBlank() || cleanTrack.isBlank()) return
        val key = TrackLoveKey.of(cleanArtist, cleanTrack)
        submitMutex.withLock {
            queuePendingLoveLocked(
                key = key,
                artist = cleanArtist,
                track = cleanTrack,
                album = album?.trim()?.takeIf { it.isNotBlank() },
                recordingMsid = recordingMsid?.trim()?.takeIf { it.isNotBlank() },
                loved = loved,
                lastError = lastError,
                visibilityOverride = visibilityOverride?.trim()?.takeIf { it.isNotBlank() },
            )
        }
    }

    private suspend fun queuePendingLoveLocked(
        key: TrackLoveKey,
        artist: String,
        track: String,
        album: String?,
        recordingMsid: String?,
        loved: Boolean,
        lastError: String?,
        visibilityOverride: String? = null,
    ) {
        pendingLoveDao.upsertPreservingMetadata(
            normalizedArtist = key.normalizedArtist,
            normalizedTrack = key.normalizedTrack,
            artist = artist,
            track = track,
            album = album,
            recordingMsid = recordingMsid,
            loved = loved,
            lastError = lastError,
            updatedAtMs = clockMs(),
            visibilityOverride = visibilityOverride,
        )
        enqueueSync()
    }

    companion object {
        internal fun ApiException.isAuthFailure(): Boolean =
            isAuthError

        internal fun ApiException.isTransient(): Boolean =
            statusCode == null || statusCode >= 500 || statusCode == 429
    }
}
