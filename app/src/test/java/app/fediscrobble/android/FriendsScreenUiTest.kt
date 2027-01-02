package app.fediscrobble.android

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.fediscrobble.android.data.SecureTokenStore
import app.fediscrobble.android.data.SettingsRepository
import app.fediscrobble.android.data.local.AppDatabase
import app.fediscrobble.android.data.remote.ActorChartsResponse
import app.fediscrobble.android.data.remote.ChartEntryDto
import app.fediscrobble.android.data.remote.FediScrobbleApi
import app.fediscrobble.android.data.remote.FollowingActorDto
import app.fediscrobble.android.data.remote.FriendsFeedResponse
import app.fediscrobble.android.ui.MainViewModel
import app.fediscrobble.android.ui.screens.EntityLookupTarget
import app.fediscrobble.android.ui.screens.FriendsScreen
import app.fediscrobble.android.ui.screens.FriendsUiState
import app.fediscrobble.android.ui.theme.FediScrobbleTheme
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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalMaterial3Api::class, ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp", sdk = [34])
class FriendsScreenUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val sampleFriend = FollowingActorDto(
        followId = "f1",
        handle = "@alice@example.social",
        displayName = "Alice",
        state = "accepted",
    )

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var tokenStore: SecureTokenStore
    private var server: MockWebServer? = null
    private val mainExecutor = Executors.newSingleThreadExecutor()
    private val mainDispatcher = mainExecutor.asCoroutineDispatcher()
    private val viewModelStores = mutableListOf<ViewModelStore>()
    private val createdViewModels = mutableListOf<MainViewModel>()
    private var mainOverridden = false

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        settingsRepository = SettingsRepository(context)
        tokenStore = object : SecureTokenStore(context) {
            override suspend fun getToken(): String = "test-token-friends"
            override suspend fun getProxyUsername(): String? = null
            override suspend fun getProxyPassword(): String? = null
            override suspend fun getAutomationSecret(): String? = null
        }
    }

    @After
    fun tearDown() {
        val jobs = createdViewModels.mapNotNull { it.viewModelScope.coroutineContext[Job] }
        viewModelStores.forEach { it.clear() }
        viewModelStores.clear()
        createdViewModels.clear()
        if (jobs.isNotEmpty()) {
            runBlocking {
                withTimeout(5_000) {
                    jobs.forEach { it.join() }
                }
            }
        }
        server?.shutdown()
        server = null
        database.close()
        if (mainOverridden) {
            Dispatchers.resetMain()
            mainOverridden = false
        }
        mainExecutor.shutdownNow()
    }

    private fun startMockServerAndCreateViewModel(dispatcher: Dispatcher): MainViewModel {
        Dispatchers.setMain(mainDispatcher)
        mainOverridden = true
        val mockServer = MockWebServer().apply {
            this.dispatcher = dispatcher
            start()
        }
        server = mockServer
        val origin = mockServer.url("/").toString().trimEnd('/')
        runBlocking {
            settingsRepository.saveConnectedAccount(
                origin = origin,
                username = "me",
                handle = "@me@example.social",
                displayName = "Me",
                avatarUrl = null,
                profileUrl = "$origin/@me",
                instanceDomain = "example.social",
                defaultVisibility = "public",
                requireFollowApproval = false,
            )
            settingsRepository.setOnboardingCompleted(true)
        }
        val container = AppContainer(
            context = context,
            database = database,
            settingsRepository = settingsRepository,
            tokenStore = tokenStore,
            api = FediScrobbleApi(allowCleartextLocalhost = true),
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
        viewModelStores += store
        createdViewModels += vm
        return vm
    }

    @Test
    fun `FriendDetailView respects Scaffold top and bottom padding so Back clears TopAppBar`() {
        val uiState = FriendsUiState(
            feed = FriendsFeedResponse(following = listOf(sampleFriend)),
            selectedFriend = sampleFriend,
            friendChartsLoading = false,
            friendCharts = ActorChartsResponse(items = emptyList()),
        )

        composeRule.setContent {
            FediScrobbleTheme {
                Scaffold(
                    topBar = {
                        TopAppBar(
                            title = { Text("Friends") },
                            modifier = Modifier.testTag("top_bar"),
                        )
                    },
                    bottomBar = {
                        NavigationBar(modifier = Modifier.testTag("bottom_bar")) {
                            NavigationBarItem(
                                selected = true,
                                onClick = {},
                                icon = { Text("F") },
                                label = { Text("Friends") },
                            )
                        }
                    },
                ) { innerPadding ->
                    FriendsScreen(
                        state = uiState,
                        serverOrigin = "https://fediscrobble.example",
                        onRefresh = {},
                        onOpenFriend = {},
                        onCloseFriend = {},
                        onCompareTaste = { _, _ -> },
                        onOpenEntity = {},
                        onOpenUrl = {},
                        modifier = Modifier
                            .padding(innerPadding)
                            .testTag("friends_content"),
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val topBarBounds = composeRule.onNodeWithTag("top_bar").getUnclippedBoundsInRoot()
        val bottomBarBounds = composeRule.onNodeWithTag("bottom_bar").getUnclippedBoundsInRoot()
        val backButtonBounds = composeRule.onNodeWithContentDescription("Back to friends").getUnclippedBoundsInRoot()
        val contentBounds = composeRule.onNodeWithTag("friends_content").getUnclippedBoundsInRoot()

        assertTrue(
            "Expected Back button top (${backButtonBounds.top}) to clear TopAppBar bottom (${topBarBounds.bottom})",
            backButtonBounds.top >= topBarBounds.bottom,
        )
        assertTrue(
            "Expected FriendDetailView content bottom (${contentBounds.bottom}) to clear NavigationBar top (${bottomBarBounds.top})",
            contentBounds.bottom <= bottomBarBounds.top + 1.dp,
        )
    }

    @Test
    fun `FriendDetailView renders empty state when top artists are empty`() {
        val uiState = FriendsUiState(
            feed = FriendsFeedResponse(following = listOf(sampleFriend)),
            selectedFriend = sampleFriend,
            friendChartsLoading = false,
            friendCharts = ActorChartsResponse(items = emptyList()),
            friendChartsError = null,
        )

        composeRule.setContent {
            FediScrobbleTheme {
                FriendsScreen(
                    state = uiState,
                    serverOrigin = "https://fediscrobble.example",
                    onRefresh = {},
                    onOpenFriend = {},
                    onCloseFriend = {},
                    onCompareTaste = { _, _ -> },
                    onOpenEntity = {},
                    onOpenUrl = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Top artists (30 days)").assertIsDisplayed()
        composeRule.onNodeWithText("No top artists in the last 30 days.").assertIsDisplayed()
    }

    @Test
    fun `FriendDetailView renders error card with 48dp Retry button that invokes callback`() {
        var retryClicks = 0
        val uiState = FriendsUiState(
            feed = FriendsFeedResponse(following = listOf(sampleFriend)),
            selectedFriend = sampleFriend,
            friendChartsLoading = false,
            friendCharts = null,
            friendChartsError = "HTTP 503: upstream unavailable",
        )

        composeRule.setContent {
            FediScrobbleTheme {
                FriendsScreen(
                    state = uiState,
                    serverOrigin = "https://fediscrobble.example",
                    onRefresh = {},
                    onOpenFriend = {},
                    onCloseFriend = {},
                    onCompareTaste = { _, _ -> },
                    onOpenEntity = {},
                    onOpenUrl = {},
                    onRetryFriendCharts = { retryClicks++ },
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("HTTP 503: upstream unavailable").assertIsDisplayed()
        composeRule.onNodeWithText("No top artists in the last 30 days.").assertDoesNotExist()
        composeRule.onNodeWithText("Retry")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        assertEquals(1, retryClicks)
    }

    @Test
    fun `FriendDetailView renders top artists list and forwards entity clicks`() {
        var openedTarget: EntityLookupTarget? = null
        val uiState = FriendsUiState(
            feed = FriendsFeedResponse(following = listOf(sampleFriend)),
            selectedFriend = sampleFriend,
            friendChartsLoading = false,
            friendCharts = ActorChartsResponse(
                items = listOf(
                    ChartEntryDto(rank = 1, artistName = "Boards of Canada", playCount = 42),
                ),
            ),
            friendChartsError = null,
        )

        composeRule.setContent {
            FediScrobbleTheme {
                FriendsScreen(
                    state = uiState,
                    serverOrigin = "https://fediscrobble.example",
                    onRefresh = {},
                    onOpenFriend = {},
                    onCloseFriend = {},
                    onCompareTaste = { _, _ -> },
                    onOpenEntity = { openedTarget = it },
                    onOpenUrl = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("#1 Boards of Canada").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("42 plays").assertIsDisplayed()
        assertEquals(EntityLookupTarget("artist", "Boards of Canada"), openedTarget)
    }

    @Test
    fun `openFriendDetail sets friendChartsError on failure and retryFriendCharts recovers`() = runBlocking {
        val chartAttempts = AtomicInteger(0)
        val vm = startMockServerAndCreateViewModel(
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.path.orEmpty()
                    if (path.contains("/charts")) {
                        val attempt = chartAttempts.incrementAndGet()
                        return if (attempt == 1) {
                            MockResponse().setResponseCode(500).setBody("""{"error":"Server exploded"}""")
                        } else {
                            MockResponse().setResponseCode(200).setBody(
                                """{"category":"artists","period":"30d","items":[{"rank":1,"artistName":"Portishead","playCount":19}]}""",
                            )
                        }
                    }
                    return MockResponse().setResponseCode(200).setBody("{}")
                }
            },
        )

        vm.openFriendDetail(sampleFriend)
        val failedState = withTimeout(5_000) {
            vm.friendsState.first { it.selectedFriend == sampleFriend && !it.friendChartsLoading }
        }
        assertNotNull("Expected friendChartsError after HTTP 500", failedState.friendChartsError)
        assertNull(failedState.friendCharts)

        vm.retryFriendCharts()
        val recoveredState = withTimeout(5_000) {
            vm.friendsState.first { !it.friendChartsLoading && it.friendCharts != null }
        }
        assertNull(recoveredState.friendChartsError)
        assertEquals(1, recoveredState.friendCharts?.items?.size)
        assertEquals("Portishead", recoveredState.friendCharts?.items?.first()?.artistName)
        assertEquals(2, chartAttempts.get())
    }

    @Test
    fun `openFriendDetail ignores stale response when switching friends or closing detail`() = runBlocking {
        val friendA = FollowingActorDto(followId = "f1", handle = "@alice@example.social", displayName = "Alice", state = "accepted")
        val friendB = FollowingActorDto(followId = "f2", handle = "@bob@example.social", displayName = "Bob", state = "accepted")
        val aliceRequestStarted = CountDownLatch(1)
        val releaseAlice = CountDownLatch(1)

        val vm = startMockServerAndCreateViewModel(
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.path.orEmpty()
                    if (path.contains("alice") && path.contains("/charts")) {
                        aliceRequestStarted.countDown()
                        releaseAlice.await(5, TimeUnit.SECONDS)
                        return MockResponse().setResponseCode(200).setBody(
                            """{"category":"artists","period":"30d","items":[{"rank":1,"artistName":"Stale Alice Artist","playCount":99}]}""",
                        )
                    }
                    if (path.contains("bob") && path.contains("/charts")) {
                        return MockResponse().setResponseCode(200).setBody(
                            """{"category":"artists","period":"30d","items":[{"rank":1,"artistName":"Fresh Bob Artist","playCount":12}]}""",
                        )
                    }
                    return MockResponse().setResponseCode(200).setBody("{}")
                }
            },
        )

        vm.openFriendDetail(friendA)
        assertTrue("Alice chart request should start", aliceRequestStarted.await(5, TimeUnit.SECONDS))

        // Switch to Bob before Alice finishes
        vm.openFriendDetail(friendB)
        val bobState = withTimeout(5_000) {
            vm.friendsState.first { it.selectedFriend == friendB && !it.friendChartsLoading && it.friendCharts != null }
        }
        assertEquals("Fresh Bob Artist", bobState.friendCharts?.items?.first()?.artistName)

        // Now release Alice's delayed response and verify Bob's charts remain intact
        releaseAlice.countDown()
        val afterStale = vm.friendsState.value
        assertEquals(friendB, afterStale.selectedFriend)
        assertEquals("Fresh Bob Artist", afterStale.friendCharts?.items?.first()?.artistName)

        // Closing detail clears friendCharts, error, and loading
        vm.closeFriendDetail()
        val closedState = vm.friendsState.value
        assertNull(closedState.selectedFriend)
        assertFalse(closedState.friendChartsLoading)
        assertNull(closedState.friendCharts)
        assertNull(closedState.friendChartsError)
    }
}
