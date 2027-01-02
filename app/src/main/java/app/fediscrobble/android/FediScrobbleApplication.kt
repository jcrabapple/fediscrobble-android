package app.fediscrobble.android

import android.app.Application
import app.fediscrobble.android.scrobble.DigestSchedulePlanner
import app.fediscrobble.android.scrobble.NotificationChannels
import app.fediscrobble.android.ui.widget.WidgetRefreshWorker
import coil.ImageLoader
import coil.ImageLoaderFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class FediScrobbleApplication : Application(), ImageLoaderFactory {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        NotificationChannels.ensureCreated(this)
        container = AppContainer(this, awaitProxyReadyOnInit = true)
        runCatching { container.playbackMuteGuard.recoverCrashMuteIfNeeded() }
        appScope.launch {
            try {
                runCatching { container.refreshProxyClientFromSettings() }
            } finally {
                container.markProxyReady()
            }
            runCatching {
                val settings = container.settingsRepository.current()
                DigestSchedulePlanner.syncSchedule(this@FediScrobbleApplication, settings)
            }
            runCatching { WidgetRefreshWorker.ensurePeriodicScheduled(this@FediScrobbleApplication) }
        }
    }

    override fun newImageLoader(): ImageLoader = container.imageLoader
}
