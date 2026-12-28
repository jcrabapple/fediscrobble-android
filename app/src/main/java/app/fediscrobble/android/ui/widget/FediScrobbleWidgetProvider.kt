package app.fediscrobble.android.ui.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import app.fediscrobble.android.FediScrobbleApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class FediScrobbleWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        WidgetRefreshWorker.enqueueImmediate(context)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) {
        WidgetRefreshWorker.enqueueImmediate(context)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        val app = context.applicationContext as? FediScrobbleApplication ?: return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                app.container.database.widgetConfigDao().deleteByIds(appWidgetIds.toList())
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            WidgetRenderer.ACTION_REFRESH -> {
                WidgetRefreshWorker.enqueueImmediate(context)
            }
            WidgetRenderer.ACTION_LOVE -> {
                val app = context.applicationContext as? FediScrobbleApplication ?: return
                val container = app.container
                val pending = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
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
                        WidgetRefreshWorker.enqueueImmediate(context)
                    } finally {
                        pending.finish()
                    }
                }
            }
        }
    }

    companion object {
        fun getAllWidgetIds(context: Context): IntArray {
            val mgr = AppWidgetManager.getInstance(context)
            return mgr.getAppWidgetIds(ComponentName(context, FediScrobbleWidgetProvider::class.java))
        }
    }
}
