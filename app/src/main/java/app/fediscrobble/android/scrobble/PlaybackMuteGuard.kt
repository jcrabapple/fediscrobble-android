package app.fediscrobble.android.scrobble

import android.content.Context
import android.content.SharedPreferences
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
 * unmuted when the track changes, playback stops, the listener disconnects, the
 * blocking rule is disabled, or the app restarts after a crash.
 */
class PlaybackMuteGuard(
    private val audioController: AudioMuteController,
    private val prefs: SharedPreferences? = null,
) {
    private var mutedByGuard: Boolean = prefs?.getBoolean(KEY_MUTED_BY_GUARD, false) ?: false
    private var mutedTrackIdentity: String? = null

    val isMutedByGuard: Boolean
        @Synchronized get() = mutedByGuard

    @Synchronized
    fun recoverCrashMuteIfNeeded() {
        val persisted = prefs?.getBoolean(KEY_MUTED_BY_GUARD, false) ?: false
        if (persisted || mutedByGuard) {
            runCatching { audioController.setMusicMuted(false) }
            mutedByGuard = false
            mutedTrackIdentity = null
            prefs?.edit()?.putBoolean(KEY_MUTED_BY_GUARD, false)?.apply()
        }
    }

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
                prefs?.edit()?.putBoolean(KEY_MUTED_BY_GUARD, true)?.apply()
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
            prefs?.edit()?.putBoolean(KEY_MUTED_BY_GUARD, false)?.apply()
            return
        }
        runCatching { audioController.setMusicMuted(false) }
        mutedByGuard = false
        mutedTrackIdentity = null
        prefs?.edit()?.putBoolean(KEY_MUTED_BY_GUARD, false)?.apply()
    }

    companion object {
        const val PREFS_NAME = "fediscrobble_mute_guard"
        const val KEY_MUTED_BY_GUARD = "muted_by_guard"
    }
}
