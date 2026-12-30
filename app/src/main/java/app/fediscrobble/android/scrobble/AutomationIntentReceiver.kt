package app.fediscrobble.android.scrobble

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.fediscrobble.android.FediScrobbleApplication
import app.fediscrobble.android.data.AppSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

sealed interface AutomationResult {
    data object IgnoredDisabled : AutomationResult
    data object RejectedBadSecret : AutomationResult
    data object RejectedInvalidArgs : AutomationResult
    data class Executed(val action: String) : AutomationResult
    data object UnknownAction : AutomationResult
}

interface AutomationTarget {
    suspend fun setPaused(paused: Boolean)
    suspend fun setPrivateSession(enabled: Boolean)
    suspend fun setLoveCurrent(loved: Boolean)
    fun skipCurrent()
    fun editCurrent(artist: String, track: String, album: String)
    fun syncNow()
}

object AutomationCommandProcessor {
    const val ACTION_PAUSE = "app.fediscrobble.android.action.PAUSE"
    const val ACTION_RESUME = "app.fediscrobble.android.action.RESUME"
    const val ACTION_TOGGLE_PAUSE = "app.fediscrobble.android.action.TOGGLE_PAUSE"
    const val ACTION_PRIVATE_ON = "app.fediscrobble.android.action.PRIVATE_ON"
    const val ACTION_PRIVATE_OFF = "app.fediscrobble.android.action.PRIVATE_OFF"
    const val ACTION_LOVE_CURRENT = "app.fediscrobble.android.action.LOVE_CURRENT"
    const val ACTION_UNLOVE_CURRENT = "app.fediscrobble.android.action.UNLOVE_CURRENT"
    const val ACTION_SKIP_CURRENT = "app.fediscrobble.android.action.SKIP_CURRENT"
    const val ACTION_EDIT_CURRENT = "app.fediscrobble.android.action.EDIT_CURRENT"
    const val ACTION_SYNC_NOW = "app.fediscrobble.android.action.SYNC_NOW"

    const val EXTRA_SECRET = "extra_secret"
    const val EXTRA_ARTIST = "extra_artist"
    const val EXTRA_TRACK = "extra_track"
    const val EXTRA_ALBUM = "extra_album"

    val ALL_ACTIONS: List<String> = listOf(
        ACTION_PAUSE,
        ACTION_RESUME,
        ACTION_TOGGLE_PAUSE,
        ACTION_PRIVATE_ON,
        ACTION_PRIVATE_OFF,
        ACTION_LOVE_CURRENT,
        ACTION_UNLOVE_CURRENT,
        ACTION_SKIP_CURRENT,
        ACTION_EDIT_CURRENT,
        ACTION_SYNC_NOW,
    )

    fun constantTimeEquals(expected: String?, provided: String?): Boolean {
        if (expected.isNullOrEmpty() || provided.isNullOrEmpty()) return false
        val a = expected.toByteArray(StandardCharsets.UTF_8)
        val b = provided.toByteArray(StandardCharsets.UTF_8)
        return MessageDigest.isEqual(a, b)
    }

    suspend fun process(
        action: String?,
        settings: AppSettings,
        expectedSecret: String?,
        providedSecret: String?,
        extraArtist: String? = null,
        extraTrack: String? = null,
        extraAlbum: String? = null,
        target: AutomationTarget,
    ): AutomationResult {
        if (!settings.automationIntentsEnabled) {
            return AutomationResult.IgnoredDisabled
        }
        if (settings.automationRequireSecret) {
            if (!constantTimeEquals(expectedSecret, providedSecret)) {
                return AutomationResult.RejectedBadSecret
            }
        }
        return when (action) {
            ACTION_PAUSE -> {
                target.setPaused(true)
                AutomationResult.Executed(action)
            }
            ACTION_RESUME -> {
                target.setPaused(false)
                AutomationResult.Executed(action)
            }
            ACTION_TOGGLE_PAUSE -> {
                target.setPaused(!settings.scrobblingPaused)
                AutomationResult.Executed(action)
            }
            ACTION_PRIVATE_ON -> {
                target.setPrivateSession(true)
                AutomationResult.Executed(action)
            }
            ACTION_PRIVATE_OFF -> {
                target.setPrivateSession(false)
                AutomationResult.Executed(action)
            }
            ACTION_LOVE_CURRENT -> {
                target.setLoveCurrent(true)
                AutomationResult.Executed(action)
            }
            ACTION_UNLOVE_CURRENT -> {
                target.setLoveCurrent(false)
                AutomationResult.Executed(action)
            }
            ACTION_SKIP_CURRENT -> {
                target.skipCurrent()
                AutomationResult.Executed(action)
            }
            ACTION_EDIT_CURRENT -> {
                val artist = extraArtist?.trim().orEmpty()
                val track = extraTrack?.trim().orEmpty()
                val album = extraAlbum?.trim().orEmpty()
                if (artist.isEmpty() || track.isEmpty() ||
                    artist.length > TagRuleEngine.MAX_FIELD_LENGTH ||
                    track.length > TagRuleEngine.MAX_FIELD_LENGTH ||
                    album.length > TagRuleEngine.MAX_FIELD_LENGTH
                ) {
                    return AutomationResult.RejectedInvalidArgs
                }
                target.editCurrent(artist, track, album)
                AutomationResult.Executed(action)
            }
            ACTION_SYNC_NOW -> {
                target.syncNow()
                AutomationResult.Executed(action)
            }
            else -> AutomationResult.UnknownAction
        }
    }
}

class AutomationIntentReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action !in AutomationCommandProcessor.ALL_ACTIONS) return
        val app = context.applicationContext as? FediScrobbleApplication ?: return
        val container = app.container
        val pendingResult = goAsync()
        val providedSecret = intent.getStringExtra(AutomationCommandProcessor.EXTRA_SECRET)
        val extraArtist = intent.getStringExtra(AutomationCommandProcessor.EXTRA_ARTIST)
        val extraTrack = intent.getStringExtra(AutomationCommandProcessor.EXTRA_TRACK)
        val extraAlbum = intent.getStringExtra(AutomationCommandProcessor.EXTRA_ALBUM)

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                runCatching {
                    val settings = container.settingsRepository.current()
                    val expectedSecret = if (settings.automationRequireSecret) {
                        container.tokenStore.getAutomationSecret()
                    } else {
                        null
                    }
                    val target = object : AutomationTarget {
                        override suspend fun setPaused(paused: Boolean) {
                            container.settingsRepository.setScrobblingPaused(paused)
                        }

                        override suspend fun setPrivateSession(enabled: Boolean) {
                            container.settingsRepository.setPrivateSession(enabled)
                        }

                        override suspend fun setLoveCurrent(loved: Boolean) {
                            val active = container.tracker.activeState.value ?: return
                            val previousLoved = container.nowPlayingLoved.value
                            container.setNowPlayingLoved(loved)
                            val result = withTimeoutOrNull(7_000L) {
                                container.loveSyncRepository.submitLove(
                                    artist = active.artist,
                                    track = active.track,
                                    album = active.album.takeIf { it.isNotBlank() },
                                    recordingMsid = active.committedScrobbleId,
                                    loved = loved,
                                )
                            } ?: run {
                                container.loveSyncRepository.queuePendingLove(
                                    artist = active.artist,
                                    track = active.track,
                                    album = active.album.takeIf { it.isNotBlank() },
                                    recordingMsid = active.committedScrobbleId,
                                    loved = loved,
                                    lastError = "Timed out",
                                )
                                LoveSyncResult.Queued
                            }
                            if (result !is LoveSyncResult.Synced && result !is LoveSyncResult.Queued) {
                                val currentActive = container.tracker.activeState.value
                                if (currentActive == null || (currentActive.artist == active.artist && currentActive.track == active.track)) {
                                    container.setNowPlayingLoved(previousLoved)
                                }
                            }
                        }

                        override fun skipCurrent() {
                            container.tracker.skipCurrent()
                        }

                        override fun editCurrent(artist: String, track: String, album: String) {
                            container.tracker.editCurrent(artist, track, album)
                        }

                        override fun syncNow() {
                            container.enqueueSync()
                        }
                    }
                    AutomationCommandProcessor.process(
                        action = action,
                        settings = settings,
                        expectedSecret = expectedSecret,
                        providedSecret = providedSecret,
                        extraArtist = extraArtist,
                        extraTrack = extraTrack,
                        extraAlbum = extraAlbum,
                        target = target,
                    )
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
