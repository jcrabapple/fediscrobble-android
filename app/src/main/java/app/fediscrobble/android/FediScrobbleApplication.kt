package app.fediscrobble.android

import android.app.Application
import app.fediscrobble.android.scrobble.DigestSchedulePlanner
import app.fediscrobble.android.scrobble.NotificationChannels
import app.fediscrobble.android.ui.widget.WidgetRefreshWorker
import coil.ImageLoader
import coil.ImageLoaderFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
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
                try {
                    container.refreshProxyClientFromSettings()
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                }
            } finally {
                container.markProxyReady()
            }
            if (!isActive) return@launch
            runCatching {
                val settings = container.settingsRepository.current()
                DigestSchedulePlanner.syncSchedule(this@FediScrobbleApplication, settings)
            }
            if (!isActive) return@launch
            runCatching { WidgetRefreshWorker.ensurePeriodicScheduled(this@FediScrobbleApplication) }
        }
    }

    override fun onTerminate() {
        appScope.cancel()
        super.onTerminate()
    }

    override fun newImageLoader(): ImageLoader = container.imageLoader
}
