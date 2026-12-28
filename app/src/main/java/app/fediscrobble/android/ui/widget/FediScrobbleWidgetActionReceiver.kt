package app.fediscrobble.android.ui.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.fediscrobble.android.AppContainer
import app.fediscrobble.android.FediScrobbleApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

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
                            handleLove(container)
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

    internal suspend fun handleLove(container: AppContainer) {
        val settings = container.settingsRepository.current()
        val token = container.tokenStore.getToken()
        val active = container.tracker.activeState.value
        if (settings.isConnected && !token.isNullOrBlank() && active != null) {
            val nextLoved = !container.nowPlayingLoved.value
            container.setNowPlayingLoved(nextLoved)
            runCatching {
                container.api.setFeedback(
                    origin = settings.serverOrigin,
                    token = token,
                    recordingMsid = active.committedScrobbleId,
                    loved = nextLoved,
                    artist = active.artist,
                    track = active.track,
                    album = active.album.takeIf { it.isNotBlank() },
                )
            }
        }
    }
}
