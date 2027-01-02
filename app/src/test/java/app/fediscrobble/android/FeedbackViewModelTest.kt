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
import app.fediscrobble.android.data.remote.MobileListenDto
import app.fediscrobble.android.scrobble.BlocklistEngine
import app.fediscrobble.android.ui.FeedbackEvent
import app.fediscrobble.android.ui.FeedbackSeverity
import app.fediscrobble.android.ui.MainViewModel
import app.fediscrobble.android.ui.screens.EntityLookupTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.filterNotNull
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.Executors

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FeedbackViewModelTest {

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
            override suspend fun getToken(): String = "test-token-feedback"
            override suspend fun getProxyUsername(): String? = null
            override suspend fun getProxyPassword(): String? = null
            override suspend fun getAutomationSecret(): String? = null
        }
        server = MockWebServer()
        server.start()
        setPathDispatcher { MockResponse().setResponseCode(200).setBody("""{"ok":true}""") }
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
        server.shutdown()
        runBlocking {
            withTimeout(5_000) {
                jobs.forEach { it.join() }
            }
        }
        database.close()
        Dispatchers.resetMain()
        mainExecutor.shutdownNow()
    }

    private fun newViewModel(): MainViewModel {
        val container = AppContainer(
            context = context,
            database = database,
            settingsRepository = settingsRepository,
            tokenStore = tokenStore,
            api = api,
            enqueueSyncOverride = {},
        )
        val store = ViewModelStore()
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return MainViewModel(
                    container = container,
                    isNotificationAccessGranted = { true },
                    isBatteryUnrestrictedProvider = { true },
                    requestRebindAction = { true },
                ) as T
            }
        }
        val vm = ViewModelProvider(store, factory)[MainViewModel::class.java]
        viewModelStores.add(store)
        createdViewModels.add(vm)
        return vm
    }

    private fun sampleListen(id: String = "spin-1", loved: Boolean = false) = MobileListenDto(
        id = id,
        track = "Everything In Its Right Place",
        artist = "Radiohead",
        album = "Kid A",
        coverUrl = null,
        durationMs = 251_000L,
        visibility = "public",
        listenedAt = "2026-12-30T10:00:00Z",
        loved = loved,
        source = "android",
    )

    private fun setPathDispatcher(handler: (String) -> MockResponse) {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return if (path.startsWith("/api/v1/mobile/home")) {
                    MockResponse().setResponseCode(200).setBody(
                        """{"account":{"username":"alice","handle":"@alice@example.social","displayName":"Alice","instanceDomain":"example.social","defaultVisibility":"public","requireFollowApproval":false,"totalScrobbles":1},"recentSpins":[]}"""
                    )
                } else {
                    handler(path)
                }
            }
        }
    }

    @Test
    fun `toggleHistorySpinLove emits error feedback with Retry on permanent 400 and queues offline on 500`() = runBlocking {
        var responseCode = 400
        setPathDispatcher { path ->
            if (path.contains("recording-feedback")) {
                MockResponse().setResponseCode(responseCode).setBody("""{"error":"Server error"}""")
            } else {
                MockResponse().setResponseCode(200).setBody("""{"ok":true}""")
            }
        }
        val vm = newViewModel()

        vm.toggleHistorySpinLove(sampleListen(loved = false))

        val event = withTimeout(5_000) { vm.activeFeedback.filterNotNull().first() }
        assertEquals(FeedbackSeverity.ERROR, event.severity)
        assertTrue(event.isError)
        assertEquals("Retry", event.actionLabel)
        assertNotNull(event.onAction)

        responseCode = 500
        vm.clearFeedback()
        vm.toggleHistorySpinLove(sampleListen(loved = false))
        val queuedEvent = withTimeout(5_000) { vm.activeFeedback.filterNotNull().first() }
        assertEquals(FeedbackSeverity.INFO, queuedEvent.severity)
        assertFalse(queuedEvent.isError)
        assertTrue(queuedEvent.message.contains("Queued love", ignoreCase = true))
        assertEquals(1, database.pendingLoveDao().listAll().size)
    }

    @Test
    fun `editHistorySpin emits confirmation on success and error with Retry on failure`() = runBlocking {
        var shouldFail = false
        setPathDispatcher { path ->
            if (path.contains("/api/v1/mobile/scrobbles/")) {
                if (shouldFail) {
                    MockResponse().setResponseCode(503).setBody("""{"error":"Try again later"}""")
                } else {
                    MockResponse().setResponseCode(200).setBody(
                        """{"id":"spin-1","track":"Kid A","artist":"Radiohead","album":"Kid A"}"""
                    )
                }
            } else {
                MockResponse().setResponseCode(200).setBody("""{"ok":true}""")
            }
        }
        val vm = newViewModel()
        val item = sampleListen()

        vm.editHistorySpin(item, "Radiohead", "Kid A", "Kid A")
        val successEvent = withTimeout(5_000) { vm.activeFeedback.filterNotNull().first() }
        assertEquals(FeedbackSeverity.INFO, successEvent.severity)
        assertFalse(successEvent.isError)
        assertTrue(successEvent.message.contains("Kid A"))

        shouldFail = true
        vm.clearFeedback()
        vm.editHistorySpin(item, "Radiohead", "Kid A", "Kid A")
        val errorEvent = withTimeout(5_000) { vm.activeFeedback.filterNotNull().first() }
        assertEquals(FeedbackSeverity.ERROR, errorEvent.severity)
        assertEquals("Retry", errorEvent.actionLabel)
        assertNotNull(errorEvent.onAction)
    }

    @Test
    fun `deleteHistorySpin emits confirmation on success and error with Retry on failure`() = runBlocking {
        var shouldFail = false
        setPathDispatcher { path ->
            if (path.contains("delete-listen")) {
                if (shouldFail) {
                    MockResponse().setResponseCode(500).setBody("""{"error":"Delete failed"}""")
                } else {
                    MockResponse().setResponseCode(200).setBody("""{"ok":true}""")
                }
            } else {
                MockResponse().setResponseCode(200).setBody("""{"ok":true}""")
            }
        }
        val vm = newViewModel()
        val item = sampleListen()

        vm.deleteHistorySpin(item)
        val successEvent = withTimeout(5_000) { vm.activeFeedback.filterNotNull().first() }
        assertEquals(FeedbackSeverity.INFO, successEvent.severity)
        assertTrue(successEvent.message.contains("Deleted"))

        shouldFail = true
        vm.clearFeedback()
        vm.deleteHistorySpin(item)
        val errorEvent = withTimeout(5_000) { vm.activeFeedback.filterNotNull().first() }
        assertEquals(FeedbackSeverity.ERROR, errorEvent.severity)
        assertEquals("Retry", errorEvent.actionLabel)
        assertNotNull(errorEvent.onAction)
    }

    @Test
    fun `addBlocklistEntry and syncNow emit typed feedback events`() = runBlocking {
        val vm = newViewModel()

        vm.addBlocklistEntry(kind = BlocklistEngine.KIND_ARTIST, artist = "   ")
        val invalidEvent = withTimeout(5_000) { vm.activeFeedback.filterNotNull().first() }
        assertEquals(FeedbackSeverity.ERROR, invalidEvent.severity)
        assertTrue(invalidEvent.message.contains("valid target", ignoreCase = true))

        vm.syncNow()
        val syncEvent = withTimeout(5_000) {
            vm.activeFeedback.filterNotNull().first { it.id != invalidEvent.id }
        }
        assertEquals(FeedbackSeverity.INFO, syncEvent.severity)
        assertEquals("Queued offline sync", syncEvent.message)
    }

    @Test
    fun `setObsessionFromInfo emits error with Retry on failure and recovers on retry`() = runBlocking {
        var shouldFail = true
        setPathDispatcher { path ->
            when {
                path.contains("/api/v1/mobile/obsession") -> {
                    if (shouldFail) {
                        MockResponse().setResponseCode(503).setBody("""{"error":"Server busy"}""")
                    } else {
                        MockResponse().setResponseCode(200).setBody(
                            """{"active":{"id":"obs-1","track":"Midnight City","artist":"M83","album":"Hurry Up, We're Dreaming","active":true}}"""
                        )
                    }
                }
                path.contains("/api/v1/entities/track/") -> {
                    MockResponse().setResponseCode(200).setBody(
                        """{"entity_type":"track","artist":"M83","track":"Midnight City","album":"Hurry Up, We're Dreaming","stats":{"total_plays":142,"total_listeners":38,"love_count":9,"viewer_plays":12,"viewer_loved":false}}"""
                    )
                }
                else -> MockResponse().setResponseCode(200).setBody("""{"ok":true}""")
            }
        }
        val vm = newViewModel()
        vm.openEntityInfo(
            EntityLookupTarget(
                entityType = "track",
                artist = "M83",
                album = "Hurry Up, We're Dreaming",
                track = "Midnight City",
            )
        )
        withTimeout(5_000) {
            vm.entityInfoState.first { !it.loading && it.info != null }
        }

        vm.setObsessionFromInfo("On repeat")

        val errorEvent = withTimeout(5_000) { vm.activeFeedback.filterNotNull().first() }
        assertEquals(FeedbackSeverity.ERROR, errorEvent.severity)
        assertTrue(errorEvent.isError)
        assertEquals("Retry", errorEvent.actionLabel)
        assertNotNull(errorEvent.onAction)
        assertFalse(vm.entityInfoState.value.obsessionBusy)

        shouldFail = false
        vm.clearFeedback()
        errorEvent.onAction!!.invoke()

        val updated = withTimeout(5_000) {
            vm.entityInfoState.first { !it.obsessionBusy && it.activeObsession?.id == "obs-1" }
        }
        assertEquals("Midnight City", updated.activeObsession?.track)
    }

    @Test
    fun `clearObsessionFromInfo emits error with Retry on failure and clears on retry`(): Unit = runBlocking {
        var shouldFail = true
        setPathDispatcher { path ->
            when {
                path.contains("/api/v1/mobile/obsession") -> {
                    if (shouldFail) {
                        MockResponse().setResponseCode(500).setBody("""{"error":"Could not clear obsession"}""")
                    } else {
                        MockResponse().setResponseCode(200).setBody("""{"ok":true}""")
                    }
                }
                else -> MockResponse().setResponseCode(200).setBody("""{"ok":true}""")
            }
        }
        val vm = newViewModel()

        vm.clearObsessionFromInfo()

        val errorEvent = withTimeout(5_000) { vm.activeFeedback.filterNotNull().first() }
        assertEquals(FeedbackSeverity.ERROR, errorEvent.severity)
        assertEquals("Retry", errorEvent.actionLabel)
        assertNotNull(errorEvent.onAction)
        assertFalse(vm.entityInfoState.value.obsessionBusy)

        shouldFail = false
        vm.clearFeedback()
        errorEvent.onAction!!.invoke()

        withTimeout(5_000) {
            vm.entityInfoState.first { !it.obsessionBusy && it.activeObsession == null }
        }
    }

    @Test
    fun `setObsessionFromInfo and clearObsessionFromInfo emit sign-in error when token is missing`() = runBlocking {
        tokenStore = object : SecureTokenStore(context) {
            override suspend fun getToken(): String? = null
            override suspend fun getProxyUsername(): String? = null
            override suspend fun getProxyPassword(): String? = null
            override suspend fun getAutomationSecret(): String? = null
        }
        val vm = newViewModel()
        vm.openEntityInfo(
            EntityLookupTarget(
                entityType = "track",
                artist = "M83",
                album = "Hurry Up, We're Dreaming",
                track = "Midnight City",
            )
        )

        vm.setObsessionFromInfo("")
        val pinEvent = withTimeout(5_000) { vm.activeFeedback.filterNotNull().first() }
        assertEquals(FeedbackSeverity.ERROR, pinEvent.severity)
        assertTrue(pinEvent.message.contains("Sign in", ignoreCase = true))
        assertFalse(vm.entityInfoState.value.obsessionBusy)

        vm.clearFeedback()
        vm.clearObsessionFromInfo()
        val clearEvent = withTimeout(5_000) { vm.activeFeedback.filterNotNull().first() }
        assertEquals(FeedbackSeverity.ERROR, clearEvent.severity)
        assertTrue(clearEvent.message.contains("Sign in", ignoreCase = true))
        assertFalse(vm.entityInfoState.value.obsessionBusy)
    }

    @Test
    fun `toggleTrackLoveFromInfo emits queued confirmation on 500 and error with Retry on 400`() = runBlocking {
        var loveCode = 500
        setPathDispatcher { path ->
            when {
                path.contains("recording-feedback") -> {
                    MockResponse().setResponseCode(loveCode).setBody("""{"error":"Bad request"}""")
                }
                path.contains("/api/v1/entities/track/") -> {
                    MockResponse().setResponseCode(200).setBody(
                        """{"entity_type":"track","artist":"M83","track":"Midnight City","album":"Hurry Up, We're Dreaming","stats":{"total_plays":142,"total_listeners":38,"love_count":9,"viewer_plays":12,"viewer_loved":false}}"""
                    )
                }
                else -> MockResponse().setResponseCode(200).setBody("""{"ok":true}""")
            }
        }
        val vm = newViewModel()
        vm.openEntityInfo(
            EntityLookupTarget(
                entityType = "track",
                artist = "M83",
                album = "Hurry Up, We're Dreaming",
                track = "Midnight City",
            )
        )
        withTimeout(5_000) {
            vm.entityInfoState.first { !it.loading && it.info != null }
        }

        vm.toggleTrackLoveFromInfo()
        val queuedEvent = withTimeout(5_000) { vm.activeFeedback.filterNotNull().first() }
        assertEquals(FeedbackSeverity.INFO, queuedEvent.severity)
        assertTrue(queuedEvent.message.contains("Queued love", ignoreCase = true))

        loveCode = 400
        vm.clearFeedback()
        vm.toggleTrackLoveFromInfo()
        val errorEvent = withTimeout(5_000) { vm.activeFeedback.filterNotNull().first() }
        assertEquals(FeedbackSeverity.ERROR, errorEvent.severity)
        assertEquals("Retry", errorEvent.actionLabel)
        assertNotNull(errorEvent.onAction)
    }
}
