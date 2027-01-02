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
import app.fediscrobble.android.data.local.PendingScrobbleEntity
import app.fediscrobble.android.data.remote.FediScrobbleApi
import app.fediscrobble.android.ui.MainViewModel
import app.fediscrobble.android.ui.screens.EntityLookupTarget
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
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReauthAndSignOutViewModelTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var tokenStore: InMemoryTokenStore
    private lateinit var server: MockWebServer
    private lateinit var api: FediScrobbleApi
    private val mainExecutor = Executors.newSingleThreadExecutor()
    private val mainDispatcher = mainExecutor.asCoroutineDispatcher()
    private val viewModelStores = mutableListOf<ViewModelStore>()
    private val createdViewModels = mutableListOf<MainViewModel>()

    private class InMemoryTokenStore(context: Context) : SecureTokenStore(context) {
        @Volatile
        var currentToken: String? = "expired-token"

        @Volatile
        var currentPkceVerifier: String? = null

        override suspend fun getToken(): String? = currentToken

        override suspend fun saveToken(token: String) {
            currentToken = token
        }

        override suspend fun clearToken() {
            currentToken = null
        }

        override suspend fun getPendingPkceVerifier(): String? = currentPkceVerifier

        override suspend fun savePendingPkceVerifier(verifier: String) {
            currentPkceVerifier = verifier
        }

        override suspend fun clearPendingPkceVerifier() {
            currentPkceVerifier = null
        }

        override suspend fun getProxyUsername(): String? = null
        override suspend fun getProxyPassword(): String? = null
        override suspend fun getAutomationSecret(): String? = null
    }

    @Before
    fun setUp() = runBlocking {
        Dispatchers.setMain(mainDispatcher)
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        settingsRepository = SettingsRepository(context)
        tokenStore = InMemoryTokenStore(context)
        server = MockWebServer()
        server.start()
        api = FediScrobbleApi(allowCleartextLocalhost = true)

        val origin = server.url("/").toString().trimEnd('/')
        settingsRepository.saveConnectedAccount(
            origin = origin,
            username = "alice",
            handle = "@alice@mastodon.social",
            displayName = "Alice",
            avatarUrl = null,
            profileUrl = "$origin/@alice",
            instanceDomain = "mastodon.social",
            defaultVisibility = "public",
            requireFollowApproval = false,
        )
        settingsRepository.setOnboardingCompleted(true)
        settingsRepository.setAuthExpired(true)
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

    private fun createViewModel(syncCalls: AtomicInteger): MainViewModel {
        val store = ViewModelStore()
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return MainViewModel(
                    container = buildContainer(syncCalls),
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

    private fun buildContainer(enqueueSyncCount: AtomicInteger): AppContainer = AppContainer(
        context = context,
        database = database,
        settingsRepository = settingsRepository,
        tokenStore = tokenStore,
        api = api,
        enqueueSyncOverride = { enqueueSyncCount.incrementAndGet() },
    )

    private fun enqueuePendingScrobble(track: String = "Midnight City") = runBlocking {
        database.pendingScrobbleDao().insert(
            PendingScrobbleEntity(
                artist = "M83",
                track = track,
                album = "Hurry Up, We're Dreaming",
                durationMs = 243_000L,
                listenedAtEpochSec = 1_700_000_000L,
                visibilityOverride = null,
                sourcePackage = "com.example.player",
                attempts = 0,
                lastError = null,
            )
        )
    }

    private fun configureServerForAccount(username: String, handle: String, token: String) {
        val origin = server.url("/").toString().trimEnd('/')
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                val auth = request.getHeader("Authorization").orEmpty()
                if (auth.contains("expired-token") && path != "/api/v1/mobile/logout") {
                    return MockResponse().setResponseCode(401).setBody("""{"error":"Token expired"}""")
                }
                return when {
                    path == "/.well-known/fediscrobble" -> MockResponse().setBody(
                        """
                        {
                          "version": "1.0",
                          "software": "fediscrobble",
                          "endpoint": "$origin/1/submit-listens",
                          "mobile_auth": "$origin/auth/mobile",
                          "mobile_api": "$origin/api/v1/mobile"
                        }
                        """.trimIndent()
                    )
                    path == "/api/v1/mobile/token" -> MockResponse().setBody(
                        """
                        {
                          "token": "$token",
                          "actor": {
                            "username": "$username",
                            "handle": "$handle",
                            "display_name": "$username",
                            "avatar_url": null,
                            "profile_url": "$origin/@$username",
                            "instance_domain": "mastodon.social",
                            "default_visibility": "public",
                            "require_follow_approval": false
                          }
                        }
                        """.trimIndent()
                    )
                    path == "/1/validate-token" -> MockResponse().setBody(
                        """{"valid":true,"user_name":"$username","message":"Token valid."}"""
                    )
                    path.startsWith("/api/v1/mobile/home") -> MockResponse().setBody(
                        """
                        {
                          "account": {
                            "username": "$username",
                            "handle": "$handle",
                            "display_name": "$username",
                            "profile_url": "$origin/@$username",
                            "instance_domain": "mastodon.social",
                            "default_visibility": "public",
                            "require_follow_approval": false,
                            "total_scrobbles": 42
                          },
                          "now_playing": null,
                          "recent_spins": []
                        }
                        """.trimIndent()
                    )
                    path == "/api/v1/mobile/logout" -> MockResponse().setResponseCode(200).setBody("{}")
                    else -> MockResponse().setResponseCode(200).setBody("{}")
                }
            }
        }
    }

    @Test
    fun `handleAuthCallbackUri for same account clears authExpired, preserves pending queue, and enqueues sync`() = runBlocking {
        val origin = server.url("/").toString().trimEnd('/')
        configureServerForAccount("alice", "@alice@mastodon.social", "refreshed-pkce-token")
        enqueuePendingScrobble("Track 1")
        enqueuePendingScrobble("Track 2")

        val syncCalls = AtomicInteger(0)
        val viewModel = createViewModel(syncCalls)
        // Wait for initial init coroutine to settle before resetting sync counter
        withTimeout(5_000) {
            viewModel.settings.first { it.isConnected }
        }
        syncCalls.set(0)

        tokenStore.savePendingPkceVerifier("ver-123")
        settingsRepository.savePendingPkceStateOnly(origin = origin, state = "state-abc")
        viewModel.handleAuthCallbackUri("fediscrobble://auth/callback?code=code-1&state=state-abc")

        withTimeout(5_000) {
            viewModel.reauthCompletedEvents.first()
            viewModel.settings.first { !it.authExpired }
            viewModel.reauthCompletedEvents.first()
        }
        assertEquals("refreshed-pkce-token", tokenStore.currentToken)
        assertEquals(2, database.pendingScrobbleDao().observeCount().first())
        assertTrue("Expected immediate enqueueSync() after PKCE re-auth", syncCalls.get() >= 1)
        assertNull(viewModel.reauthAccountMismatch.value)
    }

    @Test
    fun `connectWithManualToken for same account clears authExpired, preserves pending queue, and enqueues sync`() = runBlocking {
        val origin = server.url("/").toString().trimEnd('/')
        configureServerForAccount("alice", "@alice@mastodon.social", "refreshed-manual-token")
        enqueuePendingScrobble("Track A")

        val syncCalls = AtomicInteger(0)
        val viewModel = createViewModel(syncCalls)
        withTimeout(5_000) {
            viewModel.settings.first { it.isConnected }
        }
        syncCalls.set(0)

        viewModel.connectWithManualToken(origin, "refreshed-manual-token")

        withTimeout(5_000) {
            viewModel.reauthCompletedEvents.first()
            viewModel.settings.first { !it.authExpired }
            viewModel.reauthCompletedEvents.first()
        }
        assertEquals("refreshed-manual-token", tokenStore.currentToken)
        assertEquals(1, database.pendingScrobbleDao().observeCount().first())
        assertTrue("Expected immediate enqueueSync() after manual token re-auth", syncCalls.get() >= 1)
        assertNull(viewModel.reauthAccountMismatch.value)
    }

    @Test
    fun `account mismatch with queued plays pauses for confirmation and clears stale state when confirmed`() = runBlocking {
        val origin = server.url("/").toString().trimEnd('/')
        configureServerForAccount("bob", "@bob@mastodon.social", "bob-token")
        enqueuePendingScrobble("Alice Queued Track")

        val syncCalls = AtomicInteger(0)
        val viewModel = createViewModel(syncCalls)
        withTimeout(5_000) {
            viewModel.settings.first { it.username == "alice" }
        }
        // Populate some in-memory state to ensure it is cleared on account switch
        viewModel.updateSearchQuery("alice-query")
        viewModel.setHistoryFilterQuery("alice-filter")
        viewModel.emitFeedback("stale banner")
        syncCalls.set(0)

        viewModel.connectWithManualToken(origin, "bob-token")

        val mismatch = withTimeout(5_000) {
            viewModel.reauthAccountMismatch.first { it != null }
        }!!
        assertEquals("@alice@mastodon.social", mismatch.currentHandle)
        assertEquals("@bob@mastodon.social", mismatch.newHandle)
        assertEquals(1, mismatch.pendingCount)
        // Old account and queue remain intact until confirmed
        assertEquals("alice", settingsRepository.current().username)
        assertEquals("expired-token", tokenStore.currentToken)
        assertEquals(1, database.pendingScrobbleDao().observeCount().first())

        // Confirm discard & switch
        viewModel.confirmAccountSwitchDiscardQueue()

        withTimeout(5_000) {
            viewModel.reauthCompletedEvents.first()
            viewModel.settings.first { it.username == "bob" && !it.authExpired }
        }
        assertEquals("bob-token", tokenStore.currentToken)
        assertEquals(0, database.pendingScrobbleDao().observeCount().first())
        assertEquals("", viewModel.searchState.value.query)
        assertEquals("", viewModel.historyState.value.filterQuery)
        assertNull(viewModel.activeFeedback.value)
    }

    @Test
    fun `account mismatch cancel leaves original account and queued plays untouched`() = runBlocking {
        val origin = server.url("/").toString().trimEnd('/')
        configureServerForAccount("bob", "@bob@mastodon.social", "bob-token")
        enqueuePendingScrobble("Alice Queued Track")

        val syncCalls = AtomicInteger(0)
        val viewModel = createViewModel(syncCalls)
        withTimeout(5_000) {
            viewModel.settings.first { it.username == "alice" }
        }

        viewModel.connectWithManualToken(origin, "bob-token")
        withTimeout(5_000) {
            viewModel.reauthAccountMismatch.first { it != null }
        }

        viewModel.cancelAccountSwitch()
        assertNull(viewModel.reauthAccountMismatch.value)
        assertEquals("alice", settingsRepository.current().username)
        assertEquals("expired-token", tokenStore.currentToken)
        assertEquals(1, database.pendingScrobbleDao().observeCount().first())
    }

    @Test
    fun `account mismatch confirmAccountSwitchKeepQueue preserves queue, clears stale state, and enqueues sync`() = runBlocking {
        val origin = server.url("/").toString().trimEnd('/')
        configureServerForAccount("bob", "@bob@mastodon.social", "bob-token")
        enqueuePendingScrobble("Queued Track For Reassign")

        val syncCalls = AtomicInteger(0)
        val viewModel = createViewModel(syncCalls)
        withTimeout(5_000) {
            viewModel.settings.first { it.username == "alice" }
        }
        viewModel.updateSearchQuery("stale-query")
        syncCalls.set(0)

        viewModel.connectWithManualToken(origin, "bob-token")
        withTimeout(5_000) {
            viewModel.reauthAccountMismatch.first { it != null }
        }

        viewModel.confirmAccountSwitchKeepQueue()

        withTimeout(5_000) {
            viewModel.reauthCompletedEvents.first()
            viewModel.settings.first { it.username == "bob" && !it.authExpired }
            viewModel.reauthCompletedEvents.first()
        }
        assertEquals("bob-token", tokenStore.currentToken)
        assertEquals(1, database.pendingScrobbleDao().observeCount().first())
        assertEquals("", viewModel.searchState.value.query)
        assertTrue("Expected enqueueSync() when keeping queue on account switch", syncCalls.get() >= 1)
    }

    @Test
    fun `signOut resets all in-memory ViewModel state flows and clears pending queue`() = runBlocking {
        configureServerForAccount("alice", "@alice@mastodon.social", "expired-token")
        enqueuePendingScrobble("Unsynced Track")

        val syncCalls = AtomicInteger(0)
        val viewModel = createViewModel(syncCalls)
        withTimeout(5_000) {
            viewModel.settings.first { it.isConnected }
        }

        // Populate every in-memory ViewModel state flow
        viewModel.emitFeedback("Previous account banner", app.fediscrobble.android.ui.FeedbackSeverity.ERROR)
        viewModel.setHistoryFilterQuery("kate bush")
        viewModel.setChartsPeriod("30d")
        viewModel.setChartsSecondaryTab(2)
        viewModel.updateSearchQuery("radiohead")
        viewModel.openEntityInfo(EntityLookupTarget(entityType = "artist", artist = "M83"))
        assertNotNull(viewModel.entityInfoState.value.target)

        viewModel.signOut()

        withTimeout(5_000) {
            viewModel.settings.first { !it.isConnected }
        }
        assertNull(tokenStore.currentToken)
        assertEquals(0, database.pendingScrobbleDao().observeCount().first())
        assertNull(viewModel.activeFeedback.value)
        assertEquals("", viewModel.historyState.value.filterQuery)
        assertEquals("7d", viewModel.chartsState.value.period)
        assertEquals(0, viewModel.chartsState.value.secondaryTab)
        assertNull(viewModel.friendsState.value.feed)
        assertNull(viewModel.friendsState.value.selectedFriend)
        assertEquals("", viewModel.searchState.value.query)
        assertNull(viewModel.entityInfoState.value.target)
        assertNull(viewModel.collageState.value.previewBitmap)
    }
}
