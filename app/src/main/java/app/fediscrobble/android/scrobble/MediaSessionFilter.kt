package app.fediscrobble.android.scrobble

import android.media.MediaMetadata
import android.media.session.MediaController
import android.os.Build
import android.os.Bundle

object MediaSessionFilter {
    const val METADATA_KEY_ADVERTISEMENT = "android.media.metadata.ADVERTISEMENT"
    const val SPOTIFY_ACTIVE_PLAYBACK_LOCAL_KEY = "com.spotify.music.extra.ACTIVE_PLAYBACK_LOCAL"
    const val SPOTIFY_EPISODE_PREFIX = "spotify:episode:"
    const val SPOTIFY_CHAPTER_PREFIX = "spotify:chapter:"
    const val CAST_MEDIA_SESSION_TAG = "|CastMediaSession"

    val SPOTIFY_PACKAGES: Set<String> = setOf(
        "com.spotify.music",
        "com.spotify.lite",
    )

    fun isAdvertisement(metadata: MediaMetadata?): Boolean {
        if (metadata == null) return false
        return runCatching { metadata.getLong(METADATA_KEY_ADVERTISEMENT) != 0L }.getOrDefault(false)
    }

    fun isSpotifyNonMusic(packageName: String?, metadata: MediaMetadata?): Boolean {
        if (packageName !in SPOTIFY_PACKAGES || metadata == null) return false
        val mediaId = runCatching { metadata.getString(MediaMetadata.METADATA_KEY_MEDIA_ID) }
            .getOrNull()
            ?.trim()
            ?: return false
        return mediaId.startsWith(SPOTIFY_EPISODE_PREFIX, ignoreCase = true) ||
            mediaId.startsWith(SPOTIFY_CHAPTER_PREFIX, ignoreCase = true)
    }

    fun isRemotePlayback(
        packageName: String?,
        controllerTag: String? = null,
        playbackType: Int? = null,
        controllerExtras: Bundle? = null,
        playbackStateExtras: Bundle? = null,
    ): Boolean {
        if (playbackType == MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE) {
            return true
        }
        if (!controllerTag.isNullOrEmpty() && controllerTag.contains(CAST_MEDIA_SESSION_TAG, ignoreCase = true)) {
            return true
        }
        if (packageName in SPOTIFY_PACKAGES) {
            if (isSpotifyPlaybackExplicitlyRemote(controllerExtras) ||
                isSpotifyPlaybackExplicitlyRemote(playbackStateExtras)
            ) {
                return true
            }
        }
        return false
    }

    fun shouldSkipSession(
        packageName: String?,
        metadata: MediaMetadata?,
        controllerTag: String? = null,
        playbackType: Int? = null,
        controllerExtras: Bundle? = null,
        playbackStateExtras: Bundle? = null,
        scrobbleSpotifyNonMusic: Boolean = false,
        scrobbleRemotePlayback: Boolean = false,
    ): Boolean {
        if (isAdvertisement(metadata)) return true
        if (!scrobbleSpotifyNonMusic && isSpotifyNonMusic(packageName, metadata)) return true
        if (!scrobbleRemotePlayback && isRemotePlayback(
                packageName = packageName,
                controllerTag = controllerTag,
                playbackType = playbackType,
                controllerExtras = controllerExtras,
                playbackStateExtras = playbackStateExtras,
            )
        ) {
            return true
        }
        return false
    }

    fun shouldSkipController(
        controller: MediaController,
        scrobbleSpotifyNonMusic: Boolean,
        scrobbleRemotePlayback: Boolean,
    ): Boolean {
        val tag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { controller.tag }.getOrNull()
        } else {
            null
        }
        val playbackType = runCatching { controller.playbackInfo?.playbackType }.getOrNull()
        val controllerExtras = runCatching { controller.extras }.getOrNull()
        val playbackStateExtras = runCatching { controller.playbackState?.extras }.getOrNull()
        val metadata = runCatching { controller.metadata }.getOrNull()
        return shouldSkipSession(
            packageName = controller.packageName,
            metadata = metadata,
            controllerTag = tag,
            playbackType = playbackType,
            controllerExtras = controllerExtras,
            playbackStateExtras = playbackStateExtras,
            scrobbleSpotifyNonMusic = scrobbleSpotifyNonMusic,
            scrobbleRemotePlayback = scrobbleRemotePlayback,
        )
    }

    private fun isSpotifyPlaybackExplicitlyRemote(extras: Bundle?): Boolean {
        if (extras == null) return false
        return runCatching {
            if (!extras.containsKey(SPOTIFY_ACTIVE_PLAYBACK_LOCAL_KEY)) {
                false
            } else {
                !extras.getBoolean(SPOTIFY_ACTIVE_PLAYBACK_LOCAL_KEY, true)
            }
        }.getOrDefault(false)
    }
}
