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
import app.fediscrobble.android.scrobble.AlbumLookupService
import app.fediscrobble.android.scrobble.LoveSyncRepository
import app.fediscrobble.android.scrobble.NewAppPromptNotificationManager
import app.fediscrobble.android.scrobble.OngoingNotificationManager
import app.fediscrobble.android.scrobble.PlaybackMuteGuard
import app.fediscrobble.android.scrobble.RecognitionDeduplicator
import app.fediscrobble.android.scrobble.ScrobbleSyncWorker
import app.fediscrobble.android.scrobble.ScrobbleTracker
import app.fediscrobble.android.scrobble.SystemAudioMuteController
import coil.Coil
import coil.ImageLoader
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.Cache
import okhttp3.OkHttpClient
import java.io.File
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
    private val cancelSyncOverride: (() -> Unit)? = null,
    val ongoingNotificationManager: OngoingNotificationManager = OngoingNotificationManager(context.applicationContext),
    val newAppPromptNotificationManager: NewAppPromptNotificationManager = NewAppPromptNotificationManager(context.applicationContext),
    val playbackMuteGuard: PlaybackMuteGuard = PlaybackMuteGuard(
        audioController = SystemAudioMuteController(context.applicationContext),
        prefs = context.applicationContext.getSharedPreferences(
            PlaybackMuteGuard.PREFS_NAME,
            Context.MODE_PRIVATE,
        ),
    ),
    val recognitionDeduplicator: RecognitionDeduplicator = RecognitionDeduplicator(),
    private val awaitProxyReadyOnInit: Boolean = false,
) {
    val appContext: Context = context.applicationContext

    private val proxyReady = CompletableDeferred<Unit>()

    init {
        if (awaitProxyReadyOnInit) {
            api.setAwaitReady(::awaitProxyReady)
        } else {
            proxyReady.complete(Unit)
        }
    }

    suspend fun awaitProxyReady() {
        proxyReady.await()
    }

    fun markProxyReady() {
        proxyReady.complete(Unit)
    }

    val loveSyncRepository: LoveSyncRepository = LoveSyncRepository(
        pendingLoveDao = database.pendingLoveDao(),
        api = api,
        settingsRepository = settingsRepository,
        tokenStore = tokenStore,
        enqueueSync = ::enqueueSync,
    )

    private val coverArtCache: Cache = Cache(
        directory = File(appContext.cacheDir, COVER_ART_CACHE_DIR),
        maxSize = COVER_ART_CACHE_MAX_BYTES,
    )

    @Volatile
    var okHttpClient: OkHttpClient = FediScrobbleApi.defaultOkHttpClient()
        private set

    @Volatile
    var coverArtOkHttpClient: OkHttpClient = buildCoverArtOkHttpClient(okHttpClient)
        private set

    @Volatile
    var imageLoader: ImageLoader = ProxyClientFactory.buildImageLoader(appContext, okHttpClient)
        private set

    val albumLookupService: AlbumLookupService = AlbumLookupService(
        albumCacheDao = database.albumCacheDao(),
        localScrobbleLogDao = database.localScrobbleLogDao(),
        cachedSpinDao = database.cachedSpinDao(),
        clientProvider = { okHttpClient },
    )

    private val _nowPlayingLoved = MutableStateFlow(false)
    val nowPlayingLoved: StateFlow<Boolean> = _nowPlayingLoved.asStateFlow()

    fun setNowPlayingLoved(loved: Boolean) {
        _nowPlayingLoved.value = loved
    }

    suspend fun refreshProxyClientFromSettings() {
        try {
            val settings = settingsRepository.current()
            val config = ProxyConfig(
                type = settings.proxyType,
                host = settings.proxyHost,
                port = settings.proxyPort,
                username = if (settings.proxyType == app.fediscrobble.android.data.AppSettings.PROXY_NONE) null else tokenStore.getProxyUsername(),
                password = if (settings.proxyType == app.fediscrobble.android.data.AppSettings.PROXY_NONE) null else tokenStore.getProxyPassword(),
            )
            val oldClient = okHttpClient
            val oldCoverClient = coverArtOkHttpClient
            val oldImageLoader = imageLoader
            val newClient = ProxyClientFactory.buildOkHttpClient(config)
            val newCoverClient = buildCoverArtOkHttpClient(newClient)
            val newImageLoader = ProxyClientFactory.buildImageLoader(appContext, newClient)

            currentCoroutineContext().ensureActive()

            okHttpClient = newClient
            coverArtOkHttpClient = newCoverClient
            api.updateClient(newClient)
            imageLoader = newImageLoader
            Coil.setImageLoader(newImageLoader)

            if (oldImageLoader !== newImageLoader) {
                runCatching { oldImageLoader.shutdown() }
            }
            if (oldCoverClient !== oldClient && oldCoverClient !== newCoverClient) {
                runCatching { oldCoverClient.connectionPool.evictAll() }
            }
            if (oldClient !== newClient) {
                runCatching { oldClient.connectionPool.evictAll() }
            }
        } finally {
            proxyReady.complete(Unit)
        }
    }

    private fun buildCoverArtOkHttpClient(baseClient: OkHttpClient): OkHttpClient =
        baseClient.newBuilder()
            .cache(coverArtCache)
            .connectTimeout(COVER_ART_CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(COVER_ART_READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .callTimeout(COVER_ART_CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()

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

    fun cancelSync() {
        cancelSyncOverride?.let {
            it()
            return
        }
        if (enqueueSyncOverride != null) return
        WorkManager.getInstance(appContext).cancelUniqueWork(ScrobbleSyncWorker.WORK_NAME)
    }

    companion object {
        const val COVER_ART_CACHE_DIR = "collage_http_cache"
        const val COVER_ART_CACHE_MAX_BYTES = 25L * 1024L * 1024L
        const val COVER_ART_CONNECT_TIMEOUT_SECONDS = 8L
        const val COVER_ART_READ_TIMEOUT_SECONDS = 8L
        const val COVER_ART_CALL_TIMEOUT_SECONDS = 12L
    }
}
