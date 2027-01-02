package app.fediscrobble.android

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import app.fediscrobble.android.data.AppSettings
import app.fediscrobble.android.ui.TurntableUiState
import app.fediscrobble.android.ui.components.ReauthSheetContent
import app.fediscrobble.android.ui.screens.SettingsScreen
import app.fediscrobble.android.ui.screens.TurntableScreen
import app.fediscrobble.android.ui.theme.FediScrobbleTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ReauthAndSignOutUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `TurntableScreen expired-session banner exposes direct Sign in action instead of Settings`() {
        var openedReauth = false

        composeRule.setContent {
            FediScrobbleTheme {
                TurntableScreen(
                    settings = AppSettings(
                        onboardingCompleted = true,
                        username = "alice",
                        handle = "@alice@mastodon.social",
                        authExpired = true,
                    ),
                    uiState = TurntableUiState(),
                    activeTrack = null,
                    recentSpins = emptyList(),
                    pendingCount = 12,
                    failedCount = 0,
                    listenerGranted = true,
                    onRefresh = {},
                    onTogglePaused = {},
                    onTogglePrivateSession = {},
                    onOpenPendingQueue = {},
                    onToggleNowPlayingLove = {},
                    onSkipActive = {},
                    onEditActive = { _, _, _, _ -> },
                    onEditRecentSpin = { _, _, _, _, _ -> },
                    onShareActive = { _, _, _ -> },
                    onShareRecent = { _, _, _, _ -> },
                    onToggleSpinLove = {},
                    onDeleteSpin = {},
                    onOpenReauth = { openedReauth = true },
                )
            }
        }

        composeRule.onNodeWithText("Session token expired").assertIsDisplayed()
        composeRule.onNodeWithText("Sign back in to keep syncing your 12 queued plays.").assertIsDisplayed()
        composeRule.onNodeWithText("Sign in").assertIsDisplayed().performClick()
        assertTrue(openedReauth)
    }

    @Test
    fun `SettingsScreen shows expired-session warning and Sign in again button in Account and privacy`() {
        var openedReauth = false

        composeRule.setContent {
            FediScrobbleTheme {
                SettingsScreen(
                    settings = AppSettings(
                        onboardingCompleted = true,
                        username = "alice",
                        handle = "@alice@mastodon.social",
                        authExpired = true,
                    ),
                    pendingCount = 7,
                    failedCount = 1,
                    simpleRuleCount = 0,
                    regexRuleCount = 0,
                    listenerGranted = true,
                    onBack = {},
                    onOpenUrl = {},
                    onOpenTagRules = {},
                    onUpdateVisibility = {},
                    onTogglePaused = {},
                    onThresholdChanged = {},
                    onCleanYouTubeChanged = {},
                    onSignOut = {},
                    onOpenReauth = { openedReauth = true },
                )
            }
        }

        composeRule.onNodeWithText("Session expired").assertIsDisplayed()
        composeRule.onNodeWithText("Sign in again").assertIsDisplayed().performClick()
        assertTrue(openedReauth)
    }

    @Test
    fun `ReauthSheetContent pre-fills server and handle, shows preserved queue count, and supports one-tap and manual token`() {
        var dismissed = false
        var oneTapArgs: Pair<String, String>? = null
        var manualTokenArgs: Pair<String, String>? = null

        composeRule.setContent {
            FediScrobbleTheme {
                ReauthSheetContent(
                    settings = AppSettings(
                        serverOrigin = "https://fediscrobble.com",
                        username = "alex",
                        handle = "@alex@mastodon.social",
                        authExpired = true,
                    ),
                    uiState = TurntableUiState(),
                    pendingCount = 12,
                    onDismiss = { dismissed = true },
                    onSignInWithFediverse = { server, handle -> oneTapArgs = server to handle },
                    onConnectToken = { server, token -> manualTokenArgs = server to token },
                    feedback = null,
                    onDismissFeedback = {},
                )
            }
        }

        composeRule.onNodeWithText("Reconnect your session").assertIsDisplayed()
        composeRule.onNodeWithText(
            "12 offline scrobbles are safely queued and will sync automatically once you sign in."
        ).assertIsDisplayed()
        composeRule.onNode(hasText("https://fediscrobble.com") and hasSetTextAction()).assertIsDisplayed()
        composeRule.onNode(hasText("@alex@mastodon.social") and hasSetTextAction()).assertIsDisplayed()

        // One-tap Fediverse sign-in
        composeRule.onNodeWithText("Sign in with Fediverse").performClick()
        assertEquals("https://fediscrobble.com" to "@alex@mastodon.social", oneTapArgs)

        // Expand manual token section and connect
        composeRule.onNodeWithText("Paste a personal scrobble token instead").performScrollTo().performClick()
        composeRule.onNode(hasText("Personal scrobble token") and hasSetTextAction())
            .performScrollTo()
            .performTextInput("fs_personal_token_123")
        composeRule.onNodeWithText("Connect token").performScrollTo().performClick()
        assertEquals("https://fediscrobble.com" to "fs_personal_token_123", manualTokenArgs)

        // Close icon button
        composeRule.onNodeWithContentDescription("Close").performScrollTo().performClick()
        assertTrue(dismissed)
    }

    @Test
    fun `SettingsScreen sign-out dialog displays exact pending and failed counts and offers Reconnect instead`() {
        var openedReauth = false
        var signedOut = false

        composeRule.setContent {
            FediScrobbleTheme {
                SettingsScreen(
                    settings = AppSettings(
                        onboardingCompleted = true,
                        username = "alice",
                        handle = "@alice@mastodon.social",
                        authExpired = true,
                    ),
                    pendingCount = 9,
                    failedCount = 2,
                    simpleRuleCount = 0,
                    regexRuleCount = 0,
                    listenerGranted = true,
                    onBack = {},
                    onOpenUrl = {},
                    onOpenTagRules = {},
                    onUpdateVisibility = {},
                    onTogglePaused = {},
                    onThresholdChanged = {},
                    onCleanYouTubeChanged = {},
                    onSignOut = { signedOut = true },
                    onOpenReauth = { openedReauth = true },
                )
            }
        }

        composeRule.onNodeWithText("Sign out of this device").performScrollTo().performClick()
        composeRule.onNodeWithText("Sign out?").assertIsDisplayed()
        composeRule.onNodeWithText(
            "9 unsynced plays (2 failed) in your offline queue will be permanently deleted."
        ).assertIsDisplayed()

        // Tap Reconnect instead inside dialog
        composeRule.onNode(hasText("Reconnect instead") and hasAnyAncestor(isDialog())).performClick()
        assertTrue(openedReauth)

        // Re-open dialog and confirm sign out
        composeRule.onNodeWithText("Sign out of this device").performScrollTo().performClick()
        composeRule.onNode(hasText("Sign out") and hasAnyAncestor(isDialog())).performClick()
        assertTrue(signedOut)
    }
}
