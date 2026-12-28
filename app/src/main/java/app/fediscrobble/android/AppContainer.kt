package app.fediscrobble.android

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import app.fediscrobble.android.data.SecureTokenStore
import app.fediscrobble.android.data.SettingsRepository
import app.fediscrobble.android.data.local.AppDatabase
import app.fediscrobble.android.data.remote.FediScrobbleApi
import app.fediscrobble.android.data.remote.ProxyClientFactory
import app.fediscrobble.android.data.remote.ProxyConfig
import app.fediscrobble.android.scrobble.OngoingNotificationManager
import app.fediscrobble.android.scrobble.PlaybackMuteGuard
import app.fediscrobble.android.scrobble.RecognitionDeduplicator
import app.fediscrobble.android.scrobble.ScrobbleSyncWorker
import app.fediscrobble.android.scrobble.ScrobbleTracker
import app.fediscrobble.android.scrobble.SystemAudioMuteController
import coil.ImageLoader
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class AppContainer(
    context: Context,
    val database: AppDatabase = AppDatabase.build(context.applicationContext),
    val settingsRepository: SettingsRepository = SettingsRepository(context.applicationContext),
    val tokenStore: SecureTokenStore = SecureTokenStore(context.applicationContext),
    val api: FediScrobbleApi = FediScrobbleApi(
        allowCleartextLocalhost = BuildConfig.DEBUG
    ),
    val tracker: ScrobbleTracker = ScrobbleTracker(),
    private val enqueueSyncOverride: (() -> Unit)? = null,
    val ongoingNotificationManager: OngoingNotificationManager = OngoingNotificationManager(context.applicationContext),
    val playbackMuteGuard: PlaybackMuteGuard = PlaybackMuteGuard(SystemAudioMuteController(context.applicationContext)),
    val recognitionDeduplicator: RecognitionDeduplicator = RecognitionDeduplicator(),
) {
    val appContext: Context = context.applicationContext

    @Volatile
    var okHttpClient: OkHttpClient = FediScrobbleApi.defaultOkHttpClient()
        private set

    @Volatile
    var imageLoader: ImageLoader = ProxyClientFactory.buildImageLoader(appContext, okHttpClient)
        private set

    private val _nowPlayingLoved = MutableStateFlow(false)
    val nowPlayingLoved: StateFlow<Boolean> = _nowPlayingLoved.asStateFlow()

    fun setNowPlayingLoved(loved: Boolean) {
        _nowPlayingLoved.value = loved
    }

    suspend fun refreshProxyClientFromSettings() {
        val settings = settingsRepository.current()
        val config = ProxyConfig(
            type = settings.proxyType,
            host = settings.proxyHost,
            port = settings.proxyPort,
            username = if (settings.proxyType == app.fediscrobble.android.data.AppSettings.PROXY_NONE) null else tokenStore.getProxyUsername(),
            password = if (settings.proxyType == app.fediscrobble.android.data.AppSettings.PROXY_NONE) null else tokenStore.getProxyPassword(),
        )
        val newClient = ProxyClientFactory.buildOkHttpClient(config)
        okHttpClient = newClient
        api.updateClient(newClient)
        imageLoader = ProxyClientFactory.buildImageLoader(appContext, newClient)
    }

    fun enqueueSync() {
        enqueueSyncOverride?.let {
            it()
            return
        }
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = OneTimeWorkRequestBuilder<ScrobbleSyncWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(appContext).enqueueUniqueWork(
            ScrobbleSyncWorker.WORK_NAME,
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            request
        )
    }
}
