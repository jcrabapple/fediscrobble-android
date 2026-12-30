package app.fediscrobble.android

import android.content.Context
import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.fediscrobble.android.data.AppSettings
import app.fediscrobble.android.data.SecureTokenStore
import app.fediscrobble.android.data.SettingsRepository
import app.fediscrobble.android.data.local.AppDatabase
import app.fediscrobble.android.data.remote.FediScrobbleApi
import app.fediscrobble.android.ui.MainViewModel
import app.fediscrobble.android.ui.collage.CollageSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MainViewModelCollageTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var tokenStore: SecureTokenStore
    private lateinit var server: MockWebServer
    private lateinit var api: FediScrobbleApi
    private val mainExecutor = Executors.newSingleThreadExecutor()
    private val mainDispatcher = mainExecutor.asCoroutineDispatcher()
    private val viewModelStores = mutableListOf<ViewModelStore>()
    private val createdViewModels = mutableListOf<MainViewModel>()

    @Before
    fun setUp() = runBlocking {
        Dispatchers.setMain(mainDispatcher)
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        settingsRepository = SettingsRepository(context)
        tokenStore = object : SecureTokenStore(context) {
            override suspend fun getToken(): String = "test-token-collage"
            override suspend fun getProxyUsername(): String? = null
            override suspend fun getProxyPassword(): String? = null
            override suspend fun getAutomationSecret(): String? = null
        }
        server = MockWebServer()
        server.start()
        api = FediScrobbleApi(allowCleartextLocalhost = true)

        val origin = server.url("/").toString().trimEnd('/')
        settingsRepository.saveConnectedAccount(
            origin = origin,
            username = "alice",
            handle = "@alice@example.social",
            displayName = "Alice",
            avatarUrl = null,
            profileUrl = "$origin/@alice",
            instanceDomain = "example.social",
            defaultVisibility = "public",
            requireFollowApproval = false,
        )
    }

    @After
    fun tearDown() {
        val jobs = createdViewModels.mapNotNull { it.viewModelScope.coroutineContext[Job] }
        viewModelStores.forEach { it.clear() }
        viewModelStores.clear()
        createdViewModels.clear()
        runBlocking {
            withTimeout(5_000) {
                jobs.forEach { it.join() }
            }
        }
        server.shutdown()
        database.close()
        Dispatchers.resetMain()
        mainExecutor.shutdownNow()
    }

    private fun samplePngBytes(): ByteArray {
        val bmp = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(0xFFFF8A5B.toInt())
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        bmp.recycle()
        return out.toByteArray()
    }

    private fun chartJson(prefix: String, count: Int, baseUrl: String): String {
        val items = (1..count).joinToString(",") { i ->
            """
            {
              "rank": $i,
              "artistName": "$prefix Artist $i",
              "albumName": "$prefix Album $i",
              "coverUrl": "$baseUrl/cover/$prefix-$i.png",
              "playCount": ${100 - i}
            }
            """.trimIndent()
        }
        return """{"category":"albums","period":"7d","items":[$items]}"""
    }

    private fun buildContainer(): AppContainer = AppContainer(
        context = context,
        database = database,
        settingsRepository = settingsRepository,
        tokenStore = tokenStore,
        api = api,
        enqueueSyncOverride = {},
    )

    private fun createViewModel(): MainViewModel {
        val store = ViewModelStore()
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return MainViewModel(buildContainer()) as T
            }
        }
        val vm = ViewModelProvider(store, factory)[MainViewModel::class.java]
        viewModelStores.add(store)
        createdViewModels.add(vm)
        return vm
    }

    @Test
    fun `toggling showLabels and showCounts re-renders with zero HTTP requests while forceRefresh fetches again`() = runBlocking {
        val pngBytes = samplePngBytes()
        val chartRequests = AtomicInteger(0)
        val coverRequests = AtomicInteger(0)
        val origin = server.url("/").toString().trimEnd('/')

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.contains("/charts") -> {
                        val callNum = chartRequests.incrementAndGet()
                        MockResponse()
                            .setResponseCode(200)
                            .setBody(chartJson("Load$callNum", 9, origin))
                    }
                    path.startsWith("/cover/") -> {
                        coverRequests.incrementAndGet()
                        MockResponse()
                            .setResponseCode(200)
                            .addHeader("Content-Type", "image/png")
                            .addHeader("Cache-Control", "public, max-age=3600")
                            .setBody(Buffer().write(pngBytes))
                    }
                    else -> MockResponse().setResponseCode(200).setBody("{}")
                }
            }
        }

        val viewModel = createViewModel()
        val initialSpec = CollageSpec(gridSize = 3, category = "albums", period = "7d", showLabels = true, showCounts = true, tileSizePx = 120)

        viewModel.generateCollage(initialSpec)
        val firstState = withTimeout(10_000) {
            viewModel.collageState.first { !it.loading && it.previewBitmap != null }
        }
        assertEquals(9, firstState.items.size)
        assertEquals(1, chartRequests.get())
        assertEquals(9, coverRequests.get())

        // Toggle showLabels -> zero HTTP requests
        val noLabelsSpec = initialSpec.copy(showLabels = false)
        viewModel.generateCollage(noLabelsSpec)
        val afterLabelToggle = withTimeout(5_000) {
            viewModel.collageState.first { !it.loading && it.spec == noLabelsSpec && it.previewBitmap !== firstState.previewBitmap }
        }
        assertNotNull(afterLabelToggle.previewBitmap)
        assertEquals(1, chartRequests.get())
        assertEquals(9, coverRequests.get())

        // Toggle showCounts -> zero HTTP requests
        val noCountsSpec = noLabelsSpec.copy(showCounts = false)
        viewModel.generateCollage(noCountsSpec)
        val afterCountToggle = withTimeout(5_000) {
            viewModel.collageState.first { !it.loading && it.spec == noCountsSpec && it.previewBitmap !== afterLabelToggle.previewBitmap }
        }
        assertNotNull(afterCountToggle.previewBitmap)
        assertEquals(1, chartRequests.get())
        assertEquals(9, coverRequests.get())

        // Manual refresh -> forces a fresh chart fetch
        viewModel.generateCollage(noCountsSpec, forceRefresh = true)
        val afterRefresh = withTimeout(10_000) {
            viewModel.collageState.first { !it.loading && it.items.firstOrNull()?.title == "Load2 Album 1" }
        }
        assertEquals(2, chartRequests.get())
        assertEquals("Load2 Album 1", afterRefresh.items.first().title)
    }

    @Test
    fun `rapid generateCollage calls cancel prior job and prevent stale results from overwriting newer state`() = runBlocking {
        val pngBytes = samplePngBytes()
        val firstStartedLatch = CountDownLatch(1)
        val releaseFirstLatch = CountDownLatch(1)
        val origin = server.url("/").toString().trimEnd('/')

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.contains("period=7d") -> {
                        firstStartedLatch.countDown()
                        releaseFirstLatch.await(10, TimeUnit.SECONDS)
                        MockResponse()
                            .setResponseCode(200)
                            .setBody(chartJson("Stale7d", 9, origin))
                    }
                    path.contains("period=30d") -> {
                        MockResponse()
                            .setResponseCode(200)
                            .setBody(chartJson("Fresh30d", 9, origin))
                    }
                    path.startsWith("/cover/") -> {
                        MockResponse()
                            .setResponseCode(200)
                            .addHeader("Content-Type", "image/png")
                            .setBody(Buffer().write(pngBytes))
                    }
                    else -> MockResponse().setResponseCode(200).setBody("{}")
                }
            }
        }

        val viewModel = createViewModel()
        val staleSpec = CollageSpec(gridSize = 3, category = "albums", period = "7d", tileSizePx = 120)
        val freshSpec = CollageSpec(gridSize = 3, category = "albums", period = "30d", tileSizePx = 120)

        try {
            viewModel.generateCollage(staleSpec)
            assertTrue("Expected first chart request to start", firstStartedLatch.await(5, TimeUnit.SECONDS))

            // Immediately supersede with 30d selection
            viewModel.generateCollage(freshSpec)

            val resolved = withTimeout(10_000) {
                viewModel.collageState.first { !it.loading && it.previewBitmap != null && it.spec == freshSpec }
            }
            assertEquals("Fresh30d Album 1", resolved.items.first().title)
            assertNull(resolved.error)

            // Release the blocked server handler for the cancelled request and confirm state stays fresh
            releaseFirstLatch.countDown()
            Thread.sleep(150)

            assertEquals(freshSpec, viewModel.collageState.value.spec)
            assertEquals("Fresh30d Album 1", viewModel.collageState.value.items.first().title)
            assertNull(viewModel.collageState.value.error)
        } finally {
            releaseFirstLatch.countDown()
        }
    }

    @Test
    fun `AppContainer exposes cached coverArtOkHttpClient separate from uncached API client and rebuilds on proxy refresh`() = runBlocking {
        val container = buildContainer()

        // Authenticated API client stays off the HTTP disk cache; cover-art client has bounded disk cache & call timeout.
        assertNull(container.okHttpClient.cache)
        assertNotNull(container.coverArtOkHttpClient.cache)
        assertEquals(AppContainer.COVER_ART_CACHE_MAX_BYTES, container.coverArtOkHttpClient.cache!!.maxSize())
        assertTrue(container.coverArtOkHttpClient.callTimeoutMillis > 0)

        // Configure HTTP proxy and refresh
        settingsRepository.setProxyConfig(AppSettings.PROXY_HTTP, "proxy.example.internal", 8118)
        container.refreshProxyClientFromSettings()

        val httpProxy = container.coverArtOkHttpClient.proxy
        assertNotNull(httpProxy)
        assertEquals(Proxy.Type.HTTP, httpProxy!!.type())
        val addr = httpProxy.address() as InetSocketAddress
        assertEquals("proxy.example.internal", addr.hostString)
        assertEquals(8118, addr.port)
        assertNull(container.okHttpClient.cache)
        assertNotNull(container.coverArtOkHttpClient.cache)

        // Invalid proxy config must fail closed with Proxy.NO_PROXY
        settingsRepository.setProxyConfig(AppSettings.PROXY_SOCKS, "", 0)
        container.refreshProxyClientFromSettings()
        assertEquals(Proxy.NO_PROXY, container.okHttpClient.proxy)
        assertEquals(Proxy.NO_PROXY, container.coverArtOkHttpClient.proxy)
    }
}
