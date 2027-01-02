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
import java.util.concurrent.CopyOnWriteArrayList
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
        val janIso = Instant.ofEpochSecond(janMin + 3600).toString()
        val febIso = Instant.ofEpochSecond(febMin + 3600).toString()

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
                            """{"listens":[{"id":"jan-1","artist":"Jan Artist","track":"Jan Track","listened_at":"$janIso"}],"total":1,"offset":0}"""
                        )
                    }
                    path.contains("max_ts=$febMax") -> {
                        if (febAttempts.incrementAndGet() == 1) {
                            MockResponse().setResponseCode(503).setBody("""{"error":"temporary outage"}""")
                        } else {
                            MockResponse().setResponseCode(200).setBody(
                                """{"listens":[{"id":"feb-1","artist":"Feb Artist","track":"Feb Track","listened_at":"$febIso"}],"total":1,"offset":0}"""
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

    @Test
    fun `slow initial load, date jump, and loadMoreHistory cannot overwrite or append onto newer search results`() = runBlocking {
        val (janMin, janMax) = HistoryFilterHelper.monthBoundsEpochSec(2025, 1)
        val janIso = Instant.ofEpochSecond(janMin + 3600).toString()

        val slowInitialStarted = CountDownLatch(1)
        val releaseSlowInitial = CountDownLatch(1)
        val slowJumpStarted = CountDownLatch(1)
        val releaseSlowJump = CountDownLatch(1)
        val slowLoadMoreStarted = CountDownLatch(1)
        val releaseSlowLoadMore = CountDownLatch(1)

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.contains("/api/v1/mobile/listens") && path.contains("q=boards") && path.contains("offset=0") -> {
                        MockResponse().setResponseCode(200).setBody(
                            """{"listens":[{"id":"search-1","artist":"Boards of Canada","track":"Roygbiv","listened_at":"2025-03-01T12:00:00Z"}],"total":10,"offset":0,"has_more":true}"""
                        )
                    }
                    path.contains("/api/v1/mobile/listens") && path.contains("q=boards") && path.contains("offset=1") -> {
                        slowLoadMoreStarted.countDown()
                        releaseSlowLoadMore.await(10, TimeUnit.SECONDS)
                        MockResponse().setResponseCode(200).setBody(
                            """{"listens":[{"id":"stale-page-2","artist":"Boards of Canada","track":"Stale Page Two","listened_at":"2025-02-01T12:00:00Z"}],"total":10,"offset":1,"has_more":false}"""
                        )
                    }
                    path.contains("/api/v1/mobile/listens") && path.contains("max_ts=$janMax") -> {
                        slowJumpStarted.countDown()
                        releaseSlowJump.await(10, TimeUnit.SECONDS)
                        MockResponse().setResponseCode(200).setBody(
                            """{"listens":[{"id":"stale-jan","artist":"Stale Jan","track":"Stale Jan Track","listened_at":"$janIso"}],"total":1,"offset":0,"has_more":false}"""
                        )
                    }
                    path.contains("/api/v1/mobile/listens") && path.contains("q=aphex") -> {
                        MockResponse().setResponseCode(200).setBody(
                            """{"listens":[{"id":"aphex-1","artist":"Aphex Twin","track":"Xtal","listened_at":"2025-03-02T12:00:00Z"}],"total":1,"offset":0,"has_more":false}"""
                        )
                    }
                    path.contains("/api/v1/mobile/listens") -> {
                        slowInitialStarted.countDown()
                        releaseSlowInitial.await(10, TimeUnit.SECONDS)
                        MockResponse().setResponseCode(200).setBody(
                            """{"listens":[{"id":"stale-init","artist":"Stale Init","track":"Stale Init Track","listened_at":"2025-03-03T12:00:00Z"}],"total":1,"offset":0,"has_more":false}"""
                        )
                    }
                    path.contains("/activity") -> {
                        MockResponse().setResponseCode(200).setBody(
                            """{"period":"all","total_scrobbles":10,"calendar_months":[{"year":2025,"month":1,"count":5}]}"""
                        )
                    }
                    else -> MockResponse().setResponseCode(200).setBody("{}")
                }
            }
        }

        val vm = createViewModel()

        // 1. Slow initial load superseded by search
        vm.loadHistoryInitial()
        assertTrue(slowInitialStarted.await(5, TimeUnit.SECONDS))
        vm.setHistoryFilterQuery("boards")
        assertTrue(vm.historyState.value.loading)

        val searchSettled = withTimeout(5_000) {
            vm.historyState.first { !it.loading && it.items.any { item -> item.id == "search-1" } }
        }
        assertEquals("boards", searchSettled.filterQuery)
        assertTrue(searchSettled.hasMore)

        releaseSlowInitial.countDown()
        delay(150)
        assertEquals(listOf("search-1"), vm.historyState.value.items.map { it.id })

        // 2. Slow loadMoreHistory superseded by newer search
        vm.loadMoreHistory()
        assertTrue(slowLoadMoreStarted.await(5, TimeUnit.SECONDS))
        vm.setHistoryFilterQuery("aphex")
        val aphexSettled = withTimeout(5_000) {
            vm.historyState.first { !it.loading && it.items.any { item -> item.id == "aphex-1" } }
        }
        assertEquals(listOf("aphex-1"), aphexSettled.items.map { it.id })
        assertFalse(aphexSettled.loadingMore)

        releaseSlowLoadMore.countDown()
        delay(150)
        assertEquals(listOf("aphex-1"), vm.historyState.value.items.map { it.id })

        // 3. Slow date jump superseded by search
        vm.jumpHistoryToMonth(2025, 1)
        assertTrue(slowJumpStarted.await(5, TimeUnit.SECONDS))
        vm.setHistoryFilterQuery("boards")
        val afterJumpSearch = withTimeout(5_000) {
            vm.historyState.first { !it.loading && it.items.any { item -> item.id == "search-1" } }
        }
        assertEquals(listOf("search-1"), afterJumpSearch.items.map { it.id })

        releaseSlowJump.countDown()
        delay(150)
        assertEquals(listOf("search-1"), vm.historyState.value.items.map { it.id })
    }

    @Test
    fun `slow debounced search cannot overwrite newer date jump or initial load`() = runBlocking {
        val (febMin, febMax) = HistoryFilterHelper.monthBoundsEpochSec(2025, 2)
        val febIso = Instant.ofEpochSecond(febMin + 3600).toString()

        val slowSearchStarted = CountDownLatch(1)
        val releaseSlowSearch = CountDownLatch(1)
        val secondSlowSearchStarted = CountDownLatch(1)
        val releaseSecondSlowSearch = CountDownLatch(1)

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.contains("/api/v1/mobile/listens") && path.contains("q=cocteau") -> {
                        if (secondSlowSearchStarted.count > 0) {
                            secondSlowSearchStarted.countDown()
                            releaseSecondSlowSearch.await(10, TimeUnit.SECONDS)
                            MockResponse().setResponseCode(200).setBody(
                                """{"listens":[{"id":"stale-search-2","artist":"Cocteau Twins","track":"Stale Search 2","listened_at":"2025-03-01T00:00:00Z"}],"total":1,"offset":0,"has_more":false}"""
                            )
                        } else {
                            MockResponse().setResponseCode(200).setBody(
                                """{"listens":[{"id":"fresh-initial","artist":"Cocteau Twins","track":"Heaven or Las Vegas","listened_at":"2025-03-05T00:00:00Z"}],"total":1,"offset":0,"has_more":false}"""
                            )
                        }
                    }
                    path.contains("/api/v1/mobile/listens") && path.contains("max_ts=$febMax") -> {
                        MockResponse().setResponseCode(200).setBody(
                            """{"listens":[{"id":"feb-match","artist":"Slowdive","track":"Alison","listened_at":"$febIso"}],"total":1,"offset":0,"has_more":false}"""
                        )
                    }
                    path.contains("/api/v1/mobile/listens") && path.contains("q=slowdive") -> {
                        slowSearchStarted.countDown()
                        releaseSlowSearch.await(10, TimeUnit.SECONDS)
                        MockResponse().setResponseCode(200).setBody(
                            """{"listens":[{"id":"stale-search-1","artist":"Slowdive","track":"Stale Search 1","listened_at":"2025-03-01T00:00:00Z"}],"total":1,"offset":0,"has_more":false}"""
                        )
                    }
                    path.contains("/activity") -> {
                        MockResponse().setResponseCode(200).setBody("""{"period":"all","total_scrobbles":1,"calendar_months":[]}""")
                    }
                    else -> MockResponse().setResponseCode(200).setBody("""{"listens":[],"total":0,"offset":0,"has_more":false}""")
                }
            }
        }

        val vm = createViewModel()

        // 1. Slow search superseded by date jump
        vm.setHistoryFilterQuery("slowdive")
        assertTrue(slowSearchStarted.await(5, TimeUnit.SECONDS))
        vm.jumpHistoryToMonth(2025, 2)
        val jumpSettled = withTimeout(5_000) {
            vm.historyState.first { !it.loading && it.items.any { item -> item.id == "feb-match" } }
        }
        assertEquals(febMin, jumpSettled.jumpMinEpochSec)
        assertEquals(febMax, jumpSettled.jumpMaxExclusiveEpochSec)

        releaseSlowSearch.countDown()
        delay(150)
        assertEquals(listOf("feb-match"), vm.historyState.value.items.map { it.id })

        // 2. Slow search superseded by loadHistoryInitial
        vm.setHistoryFilterQuery("cocteau")
        assertTrue(secondSlowSearchStarted.await(5, TimeUnit.SECONDS))
        vm.loadHistoryInitial()
        val initialSettled = withTimeout(5_000) {
            vm.historyState.first { !it.loading && it.items.any { item -> item.id == "fresh-initial" } }
        }
        assertNull(initialSettled.jumpLabel)
        assertEquals("cocteau", initialSettled.filterQuery)

        releaseSecondSlowSearch.countDown()
        delay(150)
        assertEquals(listOf("fresh-initial"), vm.historyState.value.items.map { it.id })
    }

    @Test
    fun `search error surfaces error banner, retryHistoryLoad replays active query, and calendarMonths are not refetched on keystrokes`() = runBlocking {
        val searchAttempts = AtomicInteger(0)
        val activityRequests = AtomicInteger(0)

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.contains("/activity") -> {
                        activityRequests.incrementAndGet()
                        MockResponse().setResponseCode(200).setBody(
                            """{"period":"all","total_scrobbles":42,"calendar_months":[{"year":2025,"month":2,"count":12}]}"""
                        )
                    }
                    path.contains("/api/v1/mobile/listens") && path.contains("q=mbv") -> {
                        if (searchAttempts.incrementAndGet() == 1) {
                            MockResponse().setResponseCode(500).setBody("""{"error":"search backend unavailable"}""")
                        } else {
                            MockResponse().setResponseCode(200).setBody(
                                """{"listens":[{"id":"mbv-1","artist":"My Bloody Valentine","track":"Only Shallow","listened_at":"2025-02-10T10:00:00Z"}],"total":1,"offset":0,"has_more":false}"""
                            )
                        }
                    }
                    path.contains("/api/v1/mobile/listens") -> {
                        MockResponse().setResponseCode(200).setBody(
                            """{"listens":[{"id":"init-1","artist":"Portishead","track":"Roads","listened_at":"2025-02-11T10:00:00Z"}],"total":1,"offset":0,"has_more":false}"""
                        )
                    }
                    else -> MockResponse().setResponseCode(200).setBody("{}")
                }
            }
        }

        val vm = createViewModel()
        vm.loadHistoryInitial()
        val initial = withTimeout(5_000) {
            vm.historyState.first { !it.loading && it.items.isNotEmpty() && it.calendarMonths.isNotEmpty() }
        }
        assertEquals(1, initial.calendarMonths.size)
        assertEquals(1, activityRequests.get())

        // Trigger a failing search
        vm.setHistoryFilterQuery("mbv")
        assertTrue(vm.historyState.value.loading)
        val failed = withTimeout(5_000) {
            vm.historyState.first { !it.loading && !it.error.isNullOrBlank() }
        }
        assertEquals("mbv", failed.filterQuery)
        assertNotNull(failed.error)
        assertEquals(1, searchAttempts.get())
        assertEquals(1, activityRequests.get())

        // Retry should replay the active search query immediately without re-fetching calendarMonths
        vm.retryHistoryLoad()
        val retried = withTimeout(5_000) {
            vm.historyState.first { !it.loading && it.error == null && it.items.any { item -> item.id == "mbv-1" } }
        }
        assertEquals(2, searchAttempts.get())
        assertEquals("mbv", retried.filterQuery)
        assertEquals("Only Shallow", retried.items.first().track)
        assertEquals(1, retried.calendarMonths.size)
        assertEquals(1, activityRequests.get())
    }

    @Test
    fun `clearing date filter with active search query fetches server-side matches without date bounds`() = runBlocking {
        val (febMin, febMax) = HistoryFilterHelper.monthBoundsEpochSec(2025, 2)
        val febIso = Instant.ofEpochSecond(febMin + 3600).toString()
        val recordedListenPaths = CopyOnWriteArrayList<String>()

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                if (path.contains("/api/v1/mobile/listens")) {
                    recordedListenPaths.add(path)
                }
                return when {
                    path.contains("/api/v1/mobile/listens") && path.contains("max_ts=$febMax") && path.contains("q=radiohead") -> {
                        MockResponse().setResponseCode(200).setBody(
                            """{"listens":[{"id":"feb-rh","artist":"Radiohead","track":"Nude","listened_at":"$febIso"}],"total":1,"offset":0,"has_more":false}"""
                        )
                    }
                    path.contains("/api/v1/mobile/listens") && path.contains("max_ts=$febMax") -> {
                        MockResponse().setResponseCode(200).setBody(
                            """{"listens":[{"id":"feb-other","artist":"Other","track":"Other Track","listened_at":"$febIso"}],"total":1,"offset":0,"has_more":false}"""
                        )
                    }
                    path.contains("/api/v1/mobile/listens") && path.contains("q=radiohead") -> {
                        MockResponse().setResponseCode(200).setBody(
                            """{"listens":[{"id":"all-rh-1","artist":"Radiohead","track":"Reckoner","listened_at":"2024-06-01T12:00:00Z"},{"id":"all-rh-2","artist":"Radiohead","track":"Weird Fishes","listened_at":"2024-05-01T12:00:00Z"}],"total":75,"offset":0,"has_more":true}"""
                        )
                    }
                    path.contains("/activity") -> {
                        MockResponse().setResponseCode(200).setBody("""{"period":"all","total_scrobbles":75,"calendar_months":[]}""")
                    }
                    else -> MockResponse().setResponseCode(200).setBody("""{"listens":[],"total":0,"offset":0,"has_more":false}""")
                }
            }
        }

        val vm = createViewModel()

        // Jump to Feb 2025 and apply a search query
        vm.jumpHistoryToMonth(2025, 2)
        withTimeout(5_000) {
            vm.historyState.first { !it.loading && it.jumpMaxExclusiveEpochSec == febMax }
        }

        vm.setHistoryFilterQuery("radiohead")
        val scoped = withTimeout(5_000) {
            vm.historyState.first { !it.loading && it.items.any { item -> item.id == "feb-rh" } }
        }
        assertEquals(febMin, scoped.jumpMinEpochSec)
        assertEquals(febMax, scoped.jumpMaxExclusiveEpochSec)
        assertEquals(1, scoped.total)
        assertFalse(scoped.hasMore)

        // Clear the date filter while keeping the active search query
        vm.clearHistoryDateFilter()
        val cleared = withTimeout(5_000) {
            vm.historyState.first { !it.loading && it.jumpLabel == null && it.items.any { item -> item.id == "all-rh-1" } }
        }
        assertNull(cleared.jumpLabel)
        assertNull(cleared.jumpMinEpochSec)
        assertNull(cleared.jumpMaxExclusiveEpochSec)
        assertEquals("radiohead", cleared.filterQuery)
        assertEquals(listOf("all-rh-1", "all-rh-2"), cleared.items.map { it.id })
        assertEquals(75, cleared.total)
        assertTrue(cleared.hasMore)

        val lastListenPath = recordedListenPaths.last()
        assertTrue("Expected query parameter on date clear, got: $lastListenPath", lastListenPath.contains("q=radiohead"))
        assertFalse("Expected no max_ts on date clear, got: $lastListenPath", lastListenPath.contains("max_ts="))
        assertFalse("Expected no min_ts on date clear, got: $lastListenPath", lastListenPath.contains("min_ts="))
    }
}
