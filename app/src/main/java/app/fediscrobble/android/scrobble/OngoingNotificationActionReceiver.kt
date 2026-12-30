package app.fediscrobble.android.scrobble

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.fediscrobble.android.AppContainer
import app.fediscrobble.android.FediScrobbleApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class OngoingNotificationActionReceiver : BroadcastReceiver() {
    internal var containerOverride: AppContainer? = null

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val container = containerOverride
            ?: (context.applicationContext as? FediScrobbleApplication)?.container
            ?: return

        val pendingResult = goAsync()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope.launch {
            try {
                handleIntent(container, intent, action, timeoutMs = BROADCAST_TIMEOUT_MS)
            } finally {
                pendingResult.finish()
            }
        }
    }

    internal suspend fun handleIntent(
        container: AppContainer,
        intent: Intent,
        action: String,
        timeoutMs: Long? = null,
    ) {
        val targetArtist = intent.getStringExtra(OngoingNotificationManager.EXTRA_TARGET_ARTIST).orEmpty()
        val targetTrack = intent.getStringExtra(OngoingNotificationManager.EXTRA_TARGET_TRACK).orEmpty()
        val targetAlbum = intent.getStringExtra(OngoingNotificationManager.EXTRA_TARGET_ALBUM).orEmpty()
        val targetPackage = intent.getStringExtra(OngoingNotificationManager.EXTRA_TARGET_PACKAGE).orEmpty()
        val committedId = intent.getStringExtra(OngoingNotificationManager.EXTRA_TARGET_COMMITTED_ID)
        val settings = container.settingsRepository.current()
        val active = container.tracker.activeState.value

        when (action) {
            ACTION_CANCEL -> {
                if (active != null &&
                    !active.scrobbled &&
                    active.artist == targetArtist &&
                    active.track == targetTrack &&
                    active.packageName == targetPackage
                ) {
                    container.tracker.skipCurrent()
                    val updated = container.tracker.activeState.value
                    container.ongoingNotificationManager.updateOnBackground(
                        active = updated,
                        enabled = settings.showOngoingNotification,
                        paused = settings.scrobblingPaused,
                        loved = container.nowPlayingLoved.value,
                        showBlockAction = settings.notificationShowBlockAction,
                    )
                }
            }

            ACTION_LOVE -> {
                if (targetArtist.isBlank() || targetTrack.isBlank()) return
                val nextLoved = intent.getBooleanExtra(OngoingNotificationManager.EXTRA_LOVED, true)
                val result = if (timeoutMs != null) {
                    withTimeoutOrNull(timeoutMs) {
                        container.loveSyncRepository.submitLove(
                            artist = targetArtist,
                            track = targetTrack,
                            album = targetAlbum.takeIf { it.isNotBlank() },
                            recordingMsid = committedId,
                            loved = nextLoved,
                        )
                    } ?: run {
                        container.loveSyncRepository.queuePendingLove(
                            artist = targetArtist,
                            track = targetTrack,
                            album = targetAlbum.takeIf { it.isNotBlank() },
                            recordingMsid = committedId,
                            loved = nextLoved,
                            lastError = "Timed out",
                        )
                        LoveSyncResult.Queued
                    }
                } else {
                    container.loveSyncRepository.submitLove(
                        artist = targetArtist,
                        track = targetTrack,
                        album = targetAlbum.takeIf { it.isNotBlank() },
                        recordingMsid = committedId,
                        loved = nextLoved,
                    )
                }
                if (result is LoveSyncResult.Synced || result is LoveSyncResult.Queued) {
                    val currentActive = container.tracker.activeState.value
                    if (currentActive != null && currentActive.artist == targetArtist && currentActive.track == targetTrack) {
                        container.setNowPlayingLoved(nextLoved)
                        container.ongoingNotificationManager.updateOnBackground(
                            active = currentActive,
                            enabled = settings.showOngoingNotification,
                            paused = settings.scrobblingPaused,
                            loved = nextLoved,
                            showBlockAction = settings.notificationShowBlockAction,
                        )
                    }
                }
            }
        }
    }

    companion object {
        const val ACTION_LOVE = "app.fediscrobble.android.internal.NOTIF_LOVE"
        const val ACTION_CANCEL = "app.fediscrobble.android.internal.NOTIF_CANCEL"
        private const val BROADCAST_TIMEOUT_MS = 7_000L
    }
}
