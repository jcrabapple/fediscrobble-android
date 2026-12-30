package app.fediscrobble.android

import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import app.fediscrobble.android.data.AppSettings
import app.fediscrobble.android.data.local.PendingScrobbleEntity
import app.fediscrobble.android.ui.FeedbackEvent
import app.fediscrobble.android.ui.FeedbackSeverity
import app.fediscrobble.android.ui.components.FloatingFeedbackOverlay
import app.fediscrobble.android.ui.components.PendingQueueSheetContent
import app.fediscrobble.android.ui.screens.AutomationSettingsScreen
import app.fediscrobble.android.ui.theme.FediScrobbleTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class FeedbackOverlayUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `FloatingFeedbackOverlay sets liveRegion semantics, 48dp touch targets, and invokes Retry and OK`() {
        var dismissed = 0
        var retried = 0
        val errorEvent = FeedbackEvent(
            id = 1L,
            message = "Could not update scrobble",
            severity = FeedbackSeverity.ERROR,
            actionLabel = "Retry",
            onAction = { retried += 1 },
        )

        composeRule.setContent {
            FediScrobbleTheme {
                FloatingFeedbackOverlay(
                    event = errorEvent,
                    onDismiss = { dismissed += 1 },
                )
            }
        }

        composeRule.onNode(
            SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Assertive)
        ).assertIsDisplayed()
        composeRule.onNodeWithText("Could not update scrobble").assertIsDisplayed()
        composeRule.onNodeWithText("OK").assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText("Retry").assertHeightIsAtLeast(48.dp).performClick()

        assertEquals(1, retried)
        assertEquals(1, dismissed)
    }

    @Test
    fun `FloatingFeedbackOverlay uses Polite liveRegion for info confirmations`() {
        val infoEvent = FeedbackEvent(
            id = 2L,
            message = "Default scope updated to followers",
            severity = FeedbackSeverity.INFO,
        )

        composeRule.setContent {
            FediScrobbleTheme(themeMode = AppSettings.THEME_LIGHT) {
                FloatingFeedbackOverlay(
                    event = infoEvent,
                    onDismiss = {},
                )
            }
        }

        composeRule.onNode(
            SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)
        ).assertIsDisplayed()
        composeRule.onNodeWithText("Default scope updated to followers").assertIsDisplayed()
    }

    @Test
    fun `PendingQueueSheetContent displays active feedback above queue list and dismisses it`() {
        var dismissed = false
        val item = PendingScrobbleEntity(
            id = 1L,
            artist = "Massive Attack",
            track = "Teardrop",
            album = "Mezzanine",
            durationMs = 329_000L,
            listenedAtEpochSec = 1_700_000_000L,
            visibilityOverride = null,
            sourcePackage = "com.example.player",
            attempts = 0,
            lastError = null,
        )

        composeRule.setContent {
            FediScrobbleTheme {
                PendingQueueSheetContent(
                    items = listOf(item),
                    onSyncNow = {},
                    onRetryAll = {},
                    onRetryItem = {},
                    onEditAndRetry = { _, _, _, _ -> },
                    onDeleteItem = {},
                    feedback = FeedbackEvent(
                        id = 10L,
                        message = "Queued offline sync",
                        severity = FeedbackSeverity.INFO,
                    ),
                    onDismissFeedback = { dismissed = true },
                )
            }
        }

        composeRule.onNodeWithText("Queued offline sync").assertIsDisplayed()
        composeRule.onNodeWithText("OK").performClick()
        assertTrue(dismissed)
    }

    @Test
    fun `AutomationSettingsScreen invokes onAutomationSecretCopied when tapping Copy`() {
        var copied = false

        composeRule.setContent {
            FediScrobbleTheme {
                AutomationSettingsScreen(
                    settings = AppSettings(
                        onboardingCompleted = true,
                        username = "alice",
                        automationIntentsEnabled = true,
                        automationRequireSecret = true,
                    ),
                    automationSecretPreview = "a9f3c2secretvalue",
                    onBack = {},
                    onToggleAutomationEnabled = {},
                    onToggleAutomationRequireSecret = {},
                    onRotateAutomationSecret = {},
                    onClearAutomationSecret = {},
                    onAutomationSecretCopied = { copied = true },
                )
            }
        }

        composeRule.onNodeWithText("Copy").performScrollTo().assertIsDisplayed().performClick()
        assertTrue(copied)
    }
}
