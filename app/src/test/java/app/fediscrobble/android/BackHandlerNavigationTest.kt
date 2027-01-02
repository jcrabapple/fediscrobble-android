package app.fediscrobble.android

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.ComponentDialog
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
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
import app.fediscrobble.android.data.remote.FollowingActorDto
import app.fediscrobble.android.data.remote.FriendsFeedResponse
import app.fediscrobble.android.ui.MainViewModel
import app.fediscrobble.android.ui.screens.FriendsScreen
import app.fediscrobble.android.ui.screens.FriendsUiState
import app.fediscrobble.android.ui.theme.FediScrobbleTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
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
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class BackHandlerNavigationTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var tokenStore: SecureTokenStore
    private val viewModelStores = mutableListOf<ViewModelStore>()
    private val createdViewModels = mutableListOf<MainViewModel>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        settingsRepository = SettingsRepository(context)
        tokenStore = object : SecureTokenStore(context) {
            override suspend fun getToken(): String = "test-token"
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
        val deadlineNanos = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (jobs.any { !it.isCompleted } && System.nanoTime() < deadlineNanos) {
            ShadowLooper.idleMainLooper()
            Thread.sleep(10)
        }
        ShadowLooper.idleMainLooper()
        database.close()
    }

    private fun createViewModel(onboarded: Boolean): MainViewModel {
        if (onboarded) {
            runBlocking {
                settingsRepository.saveConnectedAccount(
                    origin = "https://fediscrobble.example",
                    username = "alice",
                    handle = "@alice@example.social",
                    displayName = "Alice",
                    avatarUrl = null,
                    profileUrl = "https://fediscrobble.example/@alice",
                    instanceDomain = "example.social",
                    defaultVisibility = "public",
                    requireFollowApproval = false,
                )
                settingsRepository.setOnboardingCompleted(true)
            }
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
        viewModelStores.add(store)
        createdViewModels.add(vm)
        return vm
    }

    private fun dispatchSystemBack() {
        composeRule.runOnIdle {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()
    }

    private fun hasEnabledBackCallback(): Boolean {
        var enabled = false
        composeRule.runOnIdle {
            enabled = composeRule.activity.onBackPressedDispatcher.hasEnabledCallbacks()
        }
        return enabled
    }

    @Test
    fun `top-level secondary screens close on system Back and restore prior main tab`() {
        val viewModel = createViewModel(onboarded = true)

        composeRule.setContent {
            FediScrobbleTheme {
                FediScrobbleRoot(
                    viewModel = viewModel,
                    requestedTabFromIntent = null,
                    onConsumeRequestedTab = {},
                    onOpenUrl = {},
                )
            }
        }
        composeRule.waitForIdle()

        // Root Turntable tab should not register a BackHandler
        composeRule.onNodeWithText("FediScrobble").assertIsDisplayed()
        assertFalse(hasEnabledBackCallback())

        // 1. Settings -> Back -> Turntable
        composeRule.onNodeWithContentDescription("Settings").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Settings").assertIsDisplayed()
        assertTrue(hasEnabledBackCallback())
        dispatchSystemBack()
        composeRule.onNodeWithText("FediScrobble").assertIsDisplayed()
        assertFalse(hasEnabledBackCallback())

        // 2. Search -> Back -> Turntable
        composeRule.onNodeWithContentDescription("Search").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Search & discover").assertIsDisplayed()
        assertTrue(hasEnabledBackCallback())
        dispatchSystemBack()
        composeRule.onNodeWithText("FediScrobble").assertIsDisplayed()
        assertFalse(hasEnabledBackCallback())

        // 3. History -> Back -> Turntable
        composeRule.onNodeWithText("History").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Scrobble history").assertIsDisplayed()
        assertTrue(hasEnabledBackCallback())
        dispatchSystemBack()
        composeRule.onNodeWithText("FediScrobble").assertIsDisplayed()
        assertFalse(hasEnabledBackCallback())

        // 4. Switch to Charts tab -> Collage -> Back -> Charts tab preserved
        composeRule.onNodeWithText("Charts").performClick()
        composeRule.waitForIdle()
        assertFalse(hasEnabledBackCallback())
        composeRule.onNodeWithText("Collage").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Collage generator").assertIsDisplayed()
        assertTrue(hasEnabledBackCallback())
        dispatchSystemBack()
        composeRule.onNodeWithText("Collage").assertIsDisplayed()
        assertFalse(hasEnabledBackCallback())
    }

    @Test
    fun `nested Settings sub-screens return to SettingsScreen on first Back and main tab on second Back`() {
        val viewModel = createViewModel(onboarded = true)

        composeRule.setContent {
            FediScrobbleTheme {
                FediScrobbleRoot(
                    viewModel = viewModel,
                    requestedTabFromIntent = null,
                    onConsumeRequestedTab = {},
                    onOpenUrl = {},
                )
            }
        }
        composeRule.waitForIdle()

        // Open Settings
        composeRule.onNodeWithContentDescription("Settings").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Settings").assertIsDisplayed()

        // 1. Settings -> Tag rules -> Back -> Settings
        composeRule.onNodeWithText("Tag rules").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Live preview").assertIsDisplayed()
        assertTrue(hasEnabledBackCallback())
        dispatchSystemBack()
        composeRule.onNodeWithText("Settings").assertIsDisplayed()
        assertTrue(hasEnabledBackCallback())

        // 2. Settings -> Blocklist -> Back -> Settings
        composeRule.onNodeWithText("Blocklist").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Blocklist").assertIsDisplayed()
        assertTrue(hasEnabledBackCallback())
        dispatchSystemBack()
        composeRule.onNodeWithText("Settings").assertIsDisplayed()
        assertTrue(hasEnabledBackCallback())

        // 3. Settings -> Local log & JSON backup -> Back -> Settings
        composeRule.onNodeWithText("Local log & JSON backup").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Data & backup").assertIsDisplayed()
        assertTrue(hasEnabledBackCallback())
        dispatchSystemBack()
        composeRule.onNodeWithText("Settings").assertIsDisplayed()
        assertTrue(hasEnabledBackCallback())

        // 4. Second Back from Settings returns to main Turntable tab
        dispatchSystemBack()
        composeRule.onNodeWithText("FediScrobble").assertIsDisplayed()
        assertFalse(hasEnabledBackCallback())
    }

    @Test
    fun `FriendDetailView registers BackHandler that invokes onCloseFriend and returns to friends list`() {
        val friend = FollowingActorDto(
            followId = "f1",
            handle = "@alice@example.social",
            displayName = "Alice",
            state = "accepted",
        )
        var uiState by mutableStateOf(
            FriendsUiState(
                feed = FriendsFeedResponse(
                    following = listOf(friend),
                ),
            )
        )
        var closeCount = 0

        composeRule.setContent {
            FediScrobbleTheme {
                FriendsScreen(
                    state = uiState,
                    serverOrigin = "https://fediscrobble.example",
                    onRefresh = {},
                    onOpenFriend = { selected -> uiState = uiState.copy(selectedFriend = selected) },
                    onCloseFriend = {
                        closeCount++
                        uiState = uiState.copy(selectedFriend = null)
                    },
                    onCompareTaste = { _, _ -> },
                    onOpenEntity = {},
                    onOpenUrl = {},
                )
            }
        }
        composeRule.waitForIdle()

        // Friends list should not intercept system Back
        composeRule.onNodeWithText("Spinning now").assertIsDisplayed()
        assertFalse(hasEnabledBackCallback())

        // Open friend profile
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Alice"))
        composeRule.onNodeWithText("Alice").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Compare taste").assertIsDisplayed()
        assertTrue(hasEnabledBackCallback())

        // System Back closes friend profile and returns to friends list
        dispatchSystemBack()
        assertEquals(1, closeCount)
        assertNull(uiState.selectedFriend)
        composeRule.onNodeWithText("Spinning now").assertIsDisplayed()
        assertFalse(hasEnabledBackCallback())
    }

    @Test
    fun `OnboardingScreen does not register secondary screen BackHandlers`() {
        val viewModel = createViewModel(onboarded = false)

        composeRule.setContent {
            FediScrobbleTheme {
                FediScrobbleRoot(
                    viewModel = viewModel,
                    requestedTabFromIntent = null,
                    onConsumeRequestedTab = {},
                    onOpenUrl = {},
                )
            }
        }
        composeRule.waitForIdle()

        assertFalse(hasEnabledBackCallback())
    }

    @Test
    fun `Back on PendingQueueSheet over SettingsScreen dismisses only the sheet`() {
        val viewModel = createViewModel(onboarded = true)

        composeRule.setContent {
            FediScrobbleTheme {
                FediScrobbleRoot(
                    viewModel = viewModel,
                    requestedTabFromIntent = null,
                    onConsumeRequestedTab = {},
                    onOpenUrl = {},
                )
            }
        }
        composeRule.waitForIdle()

        // Open Settings -> Offline queue & system -> PendingQueueSheet (ModalBottomSheet)
        composeRule.onNodeWithContentDescription("Settings").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Offline queue & system").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("View queue").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Pending queue").assertIsDisplayed()

        // Back on the modal sheet window dismisses only PendingQueueSheet, keeping Offline queue & system open
        composeRule.runOnIdle {
            val modalDialog = ShadowDialog.getLatestDialog() as? ComponentDialog
            assertNotNull("Expected active ModalBottomSheet dialog", modalDialog)
            modalDialog!!.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Pending queue").assertDoesNotExist()
        composeRule.onNodeWithText("Offline queue & system").assertIsDisplayed()

        // Subsequent Back returns to SettingsScreen
        dispatchSystemBack()
        composeRule.onNodeWithText("Settings").assertIsDisplayed()
        assertTrue(hasEnabledBackCallback())

        // Subsequent Back closes SettingsScreen -> main tab
        dispatchSystemBack()
        composeRule.onNodeWithText("FediScrobble").assertIsDisplayed()
        assertFalse(hasEnabledBackCallback())
    }

    @Test
    fun `Back returns to SettingsScreen from split advanced Settings sub-screens`() {
        val viewModel = createViewModel(onboarded = true)

        composeRule.setContent {
            FediScrobbleTheme {
                FediScrobbleRoot(
                    viewModel = viewModel,
                    requestedTabFromIntent = null,
                    onConsumeRequestedTab = {},
                    onOpenUrl = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription("Settings").performClick()
        composeRule.waitForIdle()

        listOf(
            "Music recognition" to "Scrobble recognized songs",
            "Offline queue & system" to "View queue",
            "Automation (Tasker / MacroDroid)" to "Allow broadcast intents",
            "Network proxy" to "Direct (None)",
        ).forEach { (rowLabel, innerMarker) ->
            composeRule.onNodeWithText(rowLabel).performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText(innerMarker).performScrollTo().assertIsDisplayed()
            assertTrue("Expected BackHandler on $rowLabel", hasEnabledBackCallback())

            dispatchSystemBack()
            composeRule.onNodeWithText("Settings").assertIsDisplayed()
            assertTrue(hasEnabledBackCallback())
        }

        dispatchSystemBack()
        composeRule.onNodeWithText("FediScrobble").assertIsDisplayed()
        assertFalse(hasEnabledBackCallback())
    }

    @Test
    fun `Back on AlertDialog over SettingsScreen dismisses only the dialog`() {
        val viewModel = createViewModel(onboarded = true)

        composeRule.setContent {
            FediScrobbleTheme {
                FediScrobbleRoot(
                    viewModel = viewModel,
                    requestedTabFromIntent = null,
                    onConsumeRequestedTab = {},
                    onOpenUrl = {},
                )
            }
        }
        composeRule.waitForIdle()

        // Open Settings -> "Sign out?" AlertDialog
        composeRule.onNodeWithContentDescription("Settings").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Sign out of this device").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Sign out?").assertIsDisplayed()

        // Back on the AlertDialog window dismisses only the dialog, keeping SettingsScreen open
        composeRule.runOnIdle {
            val alertDialog = ShadowDialog.getLatestDialog() as? ComponentDialog
            assertNotNull("Expected active AlertDialog", alertDialog)
            alertDialog!!.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Sign out?").assertDoesNotExist()
        composeRule.onNodeWithText("Settings").assertIsDisplayed()

        // Subsequent Back closes SettingsScreen -> main tab
        dispatchSystemBack()
        composeRule.onNodeWithText("FediScrobble").assertIsDisplayed()
        assertFalse(hasEnabledBackCallback())
    }
}
