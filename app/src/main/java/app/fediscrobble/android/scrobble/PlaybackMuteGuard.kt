package app.fediscrobble.android.scrobble

import android.content.Context
import android.media.AudioManager

interface AudioMuteController {
    fun isMusicMuted(): Boolean
    fun setMusicMuted(muted: Boolean): Boolean
}

class SystemAudioMuteController(context: Context) : AudioMuteController {
    private val audioManager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    override fun isMusicMuted(): Boolean = runCatching {
        audioManager?.isStreamMute(AudioManager.STREAM_MUSIC) ?: false
    }.getOrDefault(false)

    override fun setMusicMuted(muted: Boolean): Boolean = runCatching {
        val mgr = audioManager ?: return@runCatching false
        val direction = if (muted) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE
        mgr.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, 0)
        true
    }.getOrDefault(false)
}

/**
 * Guarantees that any playback mute applied by a blocklist rule is automatically
 * unmuted when the track changes, playback stops, the listener disconnects, or the
 * blocking rule is disabled.
 */
class PlaybackMuteGuard(
    private val audioController: AudioMuteController,
) {
    private var mutedByGuard: Boolean = false
    private var mutedTrackIdentity: String? = null

    val isMutedByGuard: Boolean
        @Synchronized get() = mutedByGuard

    @Synchronized
    fun onPlaybackEvaluated(
        trackIdentity: String?,
        isPlaying: Boolean,
        shouldMute: Boolean,
    ) {
        if (!shouldMute || trackIdentity.isNullOrBlank() || !isPlaying) {
            unmuteIfNeeded()
            return
        }

        if (mutedByGuard && mutedTrackIdentity == trackIdentity) {
            return
        }

        // Only mute if the stream is not already user-muted.
        if (!audioController.isMusicMuted()) {
            val applied = runCatching { audioController.setMusicMuted(true) }.getOrDefault(false)
            if (applied) {
                mutedByGuard = true
                mutedTrackIdentity = trackIdentity
            }
        }
    }

    @Synchronized
    fun onListenerDisconnectedOrDestroyed() {
        unmuteIfNeeded()
    }

    @Synchronized
    fun unmuteIfNeeded() {
        if (!mutedByGuard) {
            mutedTrackIdentity = null
            return
        }
        runCatching { audioController.setMusicMuted(false) }
        mutedByGuard = false
        mutedTrackIdentity = null
    }
}
