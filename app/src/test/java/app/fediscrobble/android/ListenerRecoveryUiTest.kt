package app.fediscrobble.android

import android.app.Application
import android.provider.Settings
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import app.fediscrobble.android.data.AppSettings
import app.fediscrobble.android.scrobble.ListenerDiagnostics
import app.fediscrobble.android.ui.TurntableUiState
import app.fediscrobble.android.ui.screens.OnboardingScreen
import app.fediscrobble.android.ui.screens.PlayersScreen
import app.fediscrobble.android.ui.screens.SettingsScreen
import app.fediscrobble.android.ui.screens.TurntableScreen
import app.fediscrobble.android.ui.theme.FediScrobbleTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class ListenerRecoveryUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `OnboardingScreen Step 2 auto-expands Restricted Settings on Android 13+ and launches App info`() {
        val app = ApplicationProvider.getApplicationContext<Application>()

        composeRule.setContent {
            FediScrobbleTheme {
                OnboardingScreen(
                    settings = AppSettings(
                        serverOrigin = "https://fediscrobble.app",
                        username = "alice",
                        handle = "@alice@mastodon.social",
                        onboardingCompleted = false,
                    ),
                    uiState = TurntableUiState(),
                    listenerGranted = false,
                    batteryUnrestricted = false,
                    isAndroid13Plus = true,
                    onSignInWithFediverse = { _, _ -> },
                    onConnectToken = { _, _ -> },
                    onRecheckPermission = {},
                    onFinish = {},
                    onDismissBanner = {},
                )
            }
        }

        composeRule.onNodeWithText("Sideloaded on Android 13+? Allow Restricted Settings")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Battery optimization: Restricted")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Open App info")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()

        val startedIntent = shadowOf(app).nextStartedActivity
        assertNotNull(startedIntent)
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, startedIntent.action)
        assertEquals("package:${app.packageName}", startedIntent.dataString)
    }

    @Test
    fun `TurntableScreen shows disconnected banner and opens ListenerFixItSheet with recovery actions`() {
        var rebindClicks = 0
        var openedUrl: String? = null

        composeRule.setContent {
            FediScrobbleTheme {
                TurntableScreen(
                    settings = AppSettings(
                        serverOrigin = "https://fediscrobble.app",
                        handle = "@alice@mastodon.social",
                        onboardingCompleted = true,
                    ),
                    uiState = TurntableUiState(),
                    activeTrack = null,
                    recentSpins = emptyList(),
                    pendingCount = 0,
                    failedCount = 0,
                    listenerGranted = true,
                    diagnostics = ListenerDiagnostics(listenerBound = false),
                    batteryUnrestricted = false,
                    onRefresh = {},
                    onTogglePaused = {},
                    onTogglePrivateSession = {},
                    onOpenPendingQueue = {},
                    onToggleNowPlayingLove = {},
                    onSkipActive = {},
                    onEditActive = { _, _, _, _ -> },
                    onEditRecentSpin = { _, _, _, _, _ -> },
                    onShareActive = { _, _ -> },
                    onShareRecent = { _, _, _ -> },
                    onToggleSpinLove = {},
                    onDeleteSpin = {},
                    onOpenSettingsForReauth = {},
                    onDismissBanner = {},
                    onRequestRebind = { rebindClicks += 1 },
                    onOpenUrl = { openedUrl = it },
                )
            }
        }

        composeRule.onNodeWithText("Playback listener disconnected").assertIsDisplayed()
        composeRule.onNodeWithText("Fix it").performClick()

        composeRule.onNodeWithText("Fix playback listener").assertIsDisplayed()
        composeRule.onNodeWithText("Notification Access").assertIsDisplayed()
        composeRule.onNodeWithText("Granted").assertIsDisplayed()
        composeRule.onNodeWithText("Playback listener").assertIsDisplayed()
        composeRule.onNodeWithText("Disconnected").assertIsDisplayed()
        composeRule.onNodeWithText("Battery optimization").assertIsDisplayed()
        composeRule.onNodeWithText("Restricted").assertIsDisplayed()

        composeRule.onNodeWithText("Reconnect listener").performClick()
        assertEquals(1, rebindClicks)

        composeRule.onNodeWithText("Manufacturer battery guide (dontkillmyapp.com)").performClick()
        assertTrue(openedUrl.orEmpty().startsWith("https://dontkillmyapp.com/"))
    }

    @Test
    fun `SettingsScreen reports Listener disconnected when granted but unbound and offers Reconnect`() {
        var rebindClicks = 0

        composeRule.setContent {
            FediScrobbleTheme {
                SettingsScreen(
                    settings = AppSettings(),
                    pendingCount = 0,
                    failedCount = 0,
                    simpleRuleCount = 0,
                    regexRuleCount = 0,
                    listenerGranted = true,
                    listenerBound = false,
                    batteryUnrestricted = false,
                    onRequestRebind = { rebindClicks += 1 },
                    onBack = {},
                    onOpenUrl = {},
                    onOpenTagRules = {},
                    onUpdateVisibility = {},
                    onTogglePaused = {},
                    onThresholdChanged = {},
                    onCleanYouTubeChanged = {},
                    onOpenPendingQueue = {},
                    onSyncNow = {},
                    onRetryFailed = {},
                    onClearFailed = {},
                    onSignOut = {},
                )
            }
        }

        composeRule.onNodeWithText("0 queued · 0 needing attention · Listener disconnected")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Battery optimization: Restricted")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Reconnect listener")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        assertEquals(1, rebindClicks)
    }

    @Test
    fun `PlayersScreen shows Battery optimization row and Reconnect listener when unbound`() {
        var rebindClicks = 0

        composeRule.setContent {
            FediScrobbleTheme {
                PlayersScreen(
                    players = emptyList(),
                    diagnostics = ListenerDiagnostics(listenerBound = false),
                    listenerGranted = true,
                    batteryUnrestricted = true,
                    onTogglePlayer = { _, _, _ -> },
                    onRequestRebind = { rebindClicks += 1 },
                )
            }
        }

        composeRule.onNodeWithText("Battery optimization").assertIsDisplayed()
        composeRule.onNodeWithText("Unrestricted").assertIsDisplayed()
        composeRule.onNodeWithText("Reconnect listener").assertIsDisplayed().performClick()
        assertEquals(1, rebindClicks)
    }
}
