package app.fediscrobble.android

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.fediscrobble.android.data.SecureTokenStore
import app.fediscrobble.android.data.SettingsRepository
import app.fediscrobble.android.data.local.AppDatabase
import app.fediscrobble.android.data.remote.FediScrobbleApi
import app.fediscrobble.android.ui.HistoryFilterHelper
import app.fediscrobble.android.ui.MainViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MainViewModelChartsAndHistoryTest {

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
            override suspend fun getToken(): String = "test-token-charts-history"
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
    fun `rapid chart category and period changes cancel stale requests and keep latest response`() = runBlocking {
        val staleStarted = CountDownLatch(1)
        val releaseStale = CountDownLatch(1)

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.contains("/charts") && path.contains("category=artists") && path.contains("period=7d") -> {
                        staleStarted.countDown()
                        releaseStale.await(10, TimeUnit.SECONDS)
                        MockResponse().setResponseCode(200).setBody(
                            """{"category":"artists","period":"7d","items":[{"rank":1,"artistName":"Stale Artist","playCount":10}]}"""
                        )
                    }
                    path.contains("/charts") && path.contains("category=albums") && path.contains("period=30d") -> {
                        MockResponse().setResponseCode(200).setBody(
                            """{"category":"albums","period":"30d","items":[{"rank":1,"artistName":"Radiohead","albumName":"In Rainbows","playCount":42}]}"""
                        )
                    }
                    else -> MockResponse().setResponseCode(200).setBody("""{"category":"albums","period":"7d","items":[]}""")
                }
            }
        }

        val vm = createViewModel()
        vm.loadChartsPage(1)
        assertTrue(staleStarted.await(5, TimeUnit.SECONDS))

        vm.setChartsCategory("albums")
        vm.setChartsPeriod("30d")

        val settled = withTimeout(5_000) {
            vm.chartsState.first { !it.chartsLoading && it.charts?.category == "albums" && it.charts?.period == "30d" }
        }
        assertEquals("In Rainbows", settled.charts?.items?.firstOrNull()?.albumName)

        // Release the slower earlier request and ensure it cannot overwrite the newer 30d albums state.
        releaseStale.countDown()
        delay(200)
        val afterStale = vm.chartsState.value
        assertEquals("albums", afterStale.charts?.category)
        assertEquals("30d", afterStale.charts?.period)
        assertEquals("In Rainbows", afterStale.charts?.items?.firstOrNull()?.albumName)
        assertNull(afterStale.chartsError)
    }

    @Test
    fun `stale activity, report, and tag detail requests are cancelled and discarded when superseded`() = runBlocking {
        val staleActStarted = CountDownLatch(1)
        val releaseStaleAct = CountDownLatch(1)
        val staleReportStarted = CountDownLatch(1)
        val releaseStaleReport = CountDownLatch(1)
        val staleTagStarted = CountDownLatch(1)
        val releaseStaleTag = CountDownLatch(1)

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.contains("/activity") && path.contains("period=7d") -> {
                        staleActStarted.countDown()
                        releaseStaleAct.await(10, TimeUnit.SECONDS)
                        MockResponse().setResponseCode(500).setBody("""{"error":"stale failure"}""")
                    }
                    path.contains("/activity") && path.contains("period=30d") -> {
                        MockResponse().setResponseCode(200).setBody(
                            """{"period":"30d","total_scrobbles":321}"""
                        )
                    }
                    path.contains("/report") && path.contains("period=week") -> {
                        staleReportStarted.countDown()
                        releaseStaleReport.await(10, TimeUnit.SECONDS)
                        MockResponse().setResponseCode(200).setBody(
                            """{"period":"week","ref":"2026-W01","total_scrobbles":12}"""
                        )
                    }
                    path.contains("/report") && path.contains("period=month") -> {
                        MockResponse().setResponseCode(200).setBody(
                            """{"period":"month","ref":"2026-01","total_scrobbles":99}"""
                        )
                    }
                    path.contains("/api/v1/tags/shoegaze") -> {
                        staleTagStarted.countDown()
                        releaseStaleTag.await(10, TimeUnit.SECONDS)
                        MockResponse().setResponseCode(200).setBody(
                            """{"tag":"shoegaze","total_count":1,"items":[{"entity_type":"artist","artist":"Slowdive","name":"Slowdive"}]}"""
                        )
                    }
                    path.contains("/api/v1/tags/ambient") -> {
                        MockResponse().setResponseCode(200).setBody(
                            """{"tag":"ambient","total_count":1,"items":[{"entity_type":"artist","artist":"Brian Eno","name":"Brian Eno"}]}"""
                        )
                    }
                    else -> MockResponse().setResponseCode(200).setBody("{}")
                }
            }
        }

        val vm = createViewModel()

        // Activity: 7d slow failure superseded by 30d success
        vm.loadActivity()
        assertTrue(staleActStarted.await(5, TimeUnit.SECONDS))
        vm.setChartsSecondaryTab(1)
        vm.setChartsPeriod("30d")
        val actState = withTimeout(5_000) {
            vm.chartsState.first { !it.activityLoading && it.activity?.period == "30d" }
        }
        assertEquals(321, actState.activity?.totalScrobbles)
        releaseStaleAct.countDown()
        delay(150)
        assertEquals(321, vm.chartsState.value.activity?.totalScrobbles)
        assertNull(vm.chartsState.value.activityError)

        // Report: week slow response superseded by month
        vm.loadReport("week")
        assertTrue(staleReportStarted.await(5, TimeUnit.SECONDS))
        vm.loadReport("month")
        val repState = withTimeout(5_000) {
            vm.chartsState.first { !it.reportLoading && it.report?.period == "month" }
        }
        assertEquals(99, repState.report?.totalScrobbles)
        releaseStaleReport.countDown()
        delay(150)
        assertEquals("month", vm.chartsState.value.report?.period)
        assertEquals(99, vm.chartsState.value.report?.totalScrobbles)

        // Tag detail: shoegaze superseded by ambient, then cleared
        vm.selectTagForDetail("shoegaze")
        assertTrue(staleTagStarted.await(5, TimeUnit.SECONDS))
        vm.selectTagForDetail("ambient")
        val tagState = withTimeout(5_000) {
            vm.chartsState.first { !it.tagDetailLoading && it.tagDetail?.tag == "ambient" }
        }
        assertEquals("Brian Eno", tagState.tagDetail?.items?.firstOrNull()?.artist)
        releaseStaleTag.countDown()
        delay(150)
        assertEquals("ambient", vm.chartsState.value.tagDetail?.tag)

        vm.clearSelectedTag()
        assertNull(vm.chartsState.value.selectedTag)
        assertNull(vm.chartsState.value.tagDetail)
        assertFalse(vm.chartsState.value.tagDetailLoading)
    }

    @Test
    fun `rapid history month jumps cancel stale requests and retryHistoryLoad preserves active jump bounds`() = runBlocking {
        val (janMin, janMax) = HistoryFilterHelper.monthBoundsEpochSec(2025, 1)
        val (febMin, febMax) = HistoryFilterHelper.monthBoundsEpochSec(2025, 2)
        val janTs = Instant.ofEpochSecond(janMin + 3600).epochSecond
        val febTs = Instant.ofEpochSecond(febMin + 3600).epochSecond

        val janStarted = CountDownLatch(1)
        val releaseJan = CountDownLatch(1)
        val febAttempts = AtomicInteger(0)

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.contains("max_ts=$janMax") -> {
                        janStarted.countDown()
                        releaseJan.await(10, TimeUnit.SECONDS)
                        MockResponse().setResponseCode(200).setBody(
                            """{"payload":{"listens":[{"listened_at":$janTs,"track_metadata":{"artist_name":"Jan Artist","track_name":"Jan Track"}}]}}"""
                        )
                    }
                    path.contains("max_ts=$febMax") -> {
                        if (febAttempts.incrementAndGet() == 1) {
                            MockResponse().setResponseCode(503).setBody("""{"error":"temporary outage"}""")
                        } else {
                            MockResponse().setResponseCode(200).setBody(
                                """{"payload":{"listens":[{"listened_at":$febTs,"track_metadata":{"artist_name":"Feb Artist","track_name":"Feb Track"}}]}}"""
                            )
                        }
                    }
                    else -> MockResponse().setResponseCode(200).setBody("""{"listens":[],"total":0,"offset":0}""")
                }
            }
        }

        val vm = createViewModel()
        vm.jumpHistoryToMonth(2025, 1)
        assertTrue(janStarted.await(5, TimeUnit.SECONDS))

        // Switch rapidly to Feb 2025 which fails on first attempt
        vm.jumpHistoryToMonth(2025, 2)
        val failedState = withTimeout(5_000) {
            vm.historyState.first { !it.loading && !it.error.isNullOrBlank() }
        }
        assertEquals(febMin, failedState.jumpMinEpochSec)
        assertEquals(febMax, failedState.jumpMaxExclusiveEpochSec)
        assertNotNull(failedState.jumpLabel)

        // Release stale Jan 2025 request and ensure it does not overwrite Feb 2025 state
        releaseJan.countDown()
        delay(150)
        assertEquals(febMin, vm.historyState.value.jumpMinEpochSec)
        assertTrue(vm.historyState.value.items.none { it.track == "Jan Track" })

        // Retry should replay Feb 2025 bounds without clearing jumpLabel/bounds
        val labelBeforeRetry = vm.historyState.value.jumpLabel
        vm.retryHistoryLoad()
        val retriedState = withTimeout(5_000) {
            vm.historyState.first { !it.loading && it.error == null && it.items.isNotEmpty() }
        }
        assertEquals(2, febAttempts.get())
        assertEquals(labelBeforeRetry, retriedState.jumpLabel)
        assertEquals(febMin, retriedState.jumpMinEpochSec)
        assertEquals(febMax, retriedState.jumpMaxExclusiveEpochSec)
        assertEquals("Feb Track", retriedState.items.first().track)
    }
}
