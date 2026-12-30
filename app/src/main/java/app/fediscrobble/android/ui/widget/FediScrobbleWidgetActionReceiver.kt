package app.fediscrobble.android.ui.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.fediscrobble.android.AppContainer
import app.fediscrobble.android.FediScrobbleApplication
import app.fediscrobble.android.scrobble.LoveSyncResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class FediScrobbleWidgetActionReceiver : BroadcastReceiver() {
    internal var containerOverride: AppContainer? = null
    internal var enqueueRefreshOverride: ((Context) -> Unit)? = null

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        when (action) {
            WidgetRenderer.ACTION_REFRESH -> {
                enqueueRefreshOverride?.invoke(context) ?: WidgetRefreshWorker.enqueueImmediate(context)
            }
            WidgetRenderer.ACTION_LOVE -> {
                val container = containerOverride
                    ?: (context.applicationContext as? FediScrobbleApplication)?.container
                    ?: return
                val pending = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        runCatching {
                            handleLove(container, timeoutMs = BROADCAST_TIMEOUT_MS)
                        }
                        runCatching {
                            enqueueRefreshOverride?.invoke(context) ?: WidgetRefreshWorker.enqueueImmediate(context)
                        }
                    } finally {
                        pending.finish()
                    }
                }
            }
        }
    }

    internal suspend fun handleLove(container: AppContainer, timeoutMs: Long? = null) {
        val active = container.tracker.activeState.value ?: return
        val previousLoved = container.nowPlayingLoved.value
        val nextLoved = !previousLoved
        container.setNowPlayingLoved(nextLoved)
        val result = if (timeoutMs != null) {
            withTimeoutOrNull(timeoutMs) {
                container.loveSyncRepository.submitLove(
                    artist = active.artist,
                    track = active.track,
                    album = active.album.takeIf { it.isNotBlank() },
                    recordingMsid = active.committedScrobbleId,
                    loved = nextLoved,
                )
            } ?: run {
                container.loveSyncRepository.queuePendingLove(
                    artist = active.artist,
                    track = active.track,
                    album = active.album.takeIf { it.isNotBlank() },
                    recordingMsid = active.committedScrobbleId,
                    loved = nextLoved,
                    lastError = "Timed out",
                )
                LoveSyncResult.Queued
            }
        } else {
            container.loveSyncRepository.submitLove(
                artist = active.artist,
                track = active.track,
                album = active.album.takeIf { it.isNotBlank() },
                recordingMsid = active.committedScrobbleId,
                loved = nextLoved,
            )
        }
        if (result !is LoveSyncResult.Synced && result !is LoveSyncResult.Queued) {
            val currentActive = container.tracker.activeState.value
            if (currentActive == null || (currentActive.artist == active.artist && currentActive.track == active.track)) {
                container.setNowPlayingLoved(previousLoved)
            }
        }
    }

    companion object {
        private const val BROADCAST_TIMEOUT_MS = 7_000L
    }
}
