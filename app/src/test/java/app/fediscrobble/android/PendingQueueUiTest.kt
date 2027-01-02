package app.fediscrobble.android

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import app.fediscrobble.android.data.AppSettings
import app.fediscrobble.android.data.local.PendingLoveEntity
import app.fediscrobble.android.data.local.PendingScrobbleEntity
import app.fediscrobble.android.ui.TurntableUiState
import app.fediscrobble.android.ui.components.PendingQueueSheetContent
import app.fediscrobble.android.ui.screens.OfflineQueueSystemScreen
import app.fediscrobble.android.ui.screens.SettingsScreen
import app.fediscrobble.android.ui.screens.TurntableScreen
import app.fediscrobble.android.ui.theme.FediScrobbleTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PendingQueueUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `PendingQueueSheetContent displays failed errors and triggers retry, edit, delete, and bulk actions`() {
        val nowSec = System.currentTimeMillis() / 1000L
        val items = listOf(
            PendingScrobbleEntity(
                id = 1L,
                artist = "Radiohead",
                track = "Everything In Its Right Place",
                album = "Kid A",
                durationMs = 251_000L,
                listenedAtEpochSec = nowSec - 840L,
                visibilityOverride = null,
                sourcePackage = "com.example.player",
                attempts = 5,
                lastError = "HTTP 503 Service Unavailable",
            ),
            PendingScrobbleEntity(
                id = 2L,
                artist = "Massive Attack",
                track = "Teardrop",
                album = "Mezzanine",
                durationMs = 329_000L,
                listenedAtEpochSec = nowSec - 120L,
                visibilityOverride = null,
                sourcePackage = "com.example.player",
                attempts = 0,
                lastError = null,
            ),
        )

        var syncNowClicked = false
        var retryAllClicked = false
        var retriedId: Long? = null
        var deletedId: Long? = null
        var editedPayload: Triple<Long, String, String>? = null

        composeRule.setContent {
            FediScrobbleTheme {
                PendingQueueSheetContent(
                    items = items,
                    onSyncNow = { syncNowClicked = true },
                    onRetryAll = { retryAllClicked = true },
                    onRetryItem = { retriedId = it },
                    onEditAndRetry = { id, artist, track, _ ->
                        editedPayload = Triple(id, artist, track)
                    },
                    onDeleteItem = { deletedId = it },
                )
            }
        }

        composeRule.onNodeWithText("Pending queue").assertIsDisplayed()
        composeRule.onNodeWithText("1 queued · 1 failed").assertIsDisplayed()
        composeRule.onNodeWithText("Everything In Its Right Place").assertIsDisplayed()
        composeRule.onNodeWithText("Failed (5/5)").assertIsDisplayed()
        composeRule.onNodeWithText("HTTP 503 Service Unavailable").assertIsDisplayed()
        composeRule.onNodeWithText("Teardrop").assertIsDisplayed()
        composeRule.onNodeWithText("Queued · waiting for connection").assertIsDisplayed()

        composeRule.onNodeWithText("Sync now").performClick()
        assertTrue(syncNowClicked)

        composeRule.onNodeWithText("Retry all").performClick()
        assertTrue(retryAllClicked)

        composeRule.onNodeWithText("Retry").performClick()
        assertEquals(1L, retriedId)

        composeRule.onNodeWithContentDescription("Delete Teardrop").performClick()
        assertEquals(2L, deletedId)

        // Open Edit dialog, update track name, and save
        composeRule.onNodeWithText("Edit").performClick()
        composeRule.onNodeWithText("Edit & retry").assertIsDisplayed()
        composeRule.onNode(hasText("Everything In Its Right Place") and hasSetTextAction())
            .performTextReplacement("Kid A")
        composeRule.onNodeWithText("Save & retry").performClick()
        assertEquals(Triple(1L, "Radiohead", "Kid A"), editedPayload)
    }

    @Test
    fun `TurntableScreen queue banner shows queued and failed counts and opens queue on tap`() {
        var openedQueue = false

        composeRule.setContent {
            FediScrobbleTheme {
                TurntableScreen(
                    settings = AppSettings(onboardingCompleted = true, username = "alice"),
                    uiState = TurntableUiState(),
                    activeTrack = null,
                    recentSpins = emptyList(),
                    pendingCount = 5,
                    failedCount = 2,
                    listenerGranted = true,
                    onRefresh = {},
                    onTogglePaused = {},
                    onTogglePrivateSession = {},
                    onOpenPendingQueue = { openedQueue = true },
                    onToggleNowPlayingLove = {},
                    onSkipActive = {},
                    onEditActive = { _, _, _, _ -> },
                    onEditRecentSpin = { _, _, _, _, _ -> },
                    onShareActive = { _, _, _ -> },
                    onShareRecent = { _, _, _, _ -> },
                    onToggleSpinLove = {},
                    onDeleteSpin = {},
                    onOpenSettingsForReauth = {},
                )
            }
        }

        composeRule.onNodeWithText("5 spins queued · 2 failed").assertIsDisplayed()
        composeRule.onNodeWithText("5 spins queued · 2 failed").performClick()
        assertTrue(openedQueue)
    }

    @Test
    fun `OfflineQueueSystemScreen supports View queue, Retry failed, and confirms before Clear failed`() {
        var openedQueue = false
        var retriedFailed = false
        var clearedFailed = false

        composeRule.setContent {
            FediScrobbleTheme {
                OfflineQueueSystemScreen(
                    pendingCount = 4,
                    failedCount = 2,
                    listenerGranted = true,
                    listenerBound = true,
                    batteryUnrestricted = true,
                    onBack = {},
                    onOpenPendingQueue = { openedQueue = true },
                    onSyncNow = {},
                    onRetryFailed = { retriedFailed = true },
                    onClearFailed = { clearedFailed = true },
                    onRequestRebind = {},
                )
            }
        }

        composeRule.onNodeWithText("View queue").performScrollTo().performClick()
        assertTrue(openedQueue)

        composeRule.onNodeWithText("Retry failed").performScrollTo().performClick()
        assertTrue(retriedFailed)

        composeRule.onNodeWithText("Clear failed").performScrollTo().performClick()
        // Should require confirmation first
        assertFalse(clearedFailed)
        composeRule.onNodeWithText("Clear failed queue items?").assertIsDisplayed()
        composeRule.onNodeWithText(
            "Permanently remove 2 failed items (scrobbles and loves) from the offline queue? You can inspect or retry them from View queue instead.",
        ).assertIsDisplayed()

        // Confirm destructive clear
        composeRule.onNode(hasText("Clear failed") and hasAnyAncestor(isDialog())).performClick()
        assertTrue(clearedFailed)
    }

    @Test
    fun `PendingQueueSheetContent renders per-love retry and delete controls without edit`() {
        val nowMs = System.currentTimeMillis()
        val loves = listOf(
            PendingLoveEntity(
                id = 10L,
                normalizedArtist = "m83",
                normalizedTrack = "midnight city",
                artist = "M83",
                track = "Midnight City",
                loved = true,
                attempts = 5,
                lastError = "HTTP 500 Server Error",
                updatedAtMs = nowMs - 8 * 60_000L,
            ),
            PendingLoveEntity(
                id = 11L,
                normalizedArtist = "daft punk",
                normalizedTrack = "digital love",
                artist = "Daft Punk",
                track = "Digital Love",
                loved = false,
                attempts = 0,
                lastError = null,
                updatedAtMs = nowMs - 3 * 60_000L,
            ),
        )

        var retriedLoveId: Long? = null
        var deletedLoveId: Long? = null

        composeRule.setContent {
            FediScrobbleTheme {
                PendingQueueSheetContent(
                    items = emptyList(),
                    pendingLoves = loves,
                    onSyncNow = {},
                    onRetryAll = {},
                    onRetryItem = {},
                    onEditAndRetry = { _, _, _, _ -> },
                    onDeleteItem = {},
                    onRetryLove = { retriedLoveId = it },
                    onDeleteLove = { deletedLoveId = it },
                )
            }
        }

        composeRule.onNodeWithText("QUEUED LOVES (2)").assertIsDisplayed()
        composeRule.onNodeWithText("1 queued · 1 failed").assertIsDisplayed()
        composeRule.onNodeWithText("Love: Midnight City").assertIsDisplayed()
        composeRule.onNodeWithText("Failed (5/5)").assertIsDisplayed()
        composeRule.onNodeWithText("HTTP 500 Server Error").assertIsDisplayed()
        composeRule.onNodeWithText("Unlove: Digital Love").assertIsDisplayed()
        composeRule.onNodeWithText("Queued · waiting for connection").assertIsDisplayed()
        composeRule.onAllNodesWithText("Edit").assertCountEquals(0)

        composeRule.onNodeWithText("Retry").performClick()
        assertEquals(10L, retriedLoveId)

        composeRule.onNodeWithContentDescription("Delete queued unlove for Digital Love").performClick()
        assertEquals(11L, deletedLoveId)

        composeRule.onNodeWithContentDescription("Delete queued love for Midnight City").performClick()
        assertEquals(10L, deletedLoveId)
    }

    @Test
    fun `SettingsScreen shows queued loves in offline queue summary and expired-session banner`() {
        composeRule.setContent {
            FediScrobbleTheme {
                SettingsScreen(
                    settings = AppSettings(
                        onboardingCompleted = true,
                        username = "alice",
                        handle = "@alice@mastodon.social",
                        authExpired = true,
                    ),
                    pendingCount = 0,
                    failedCount = 0,
                    pendingLoveCount = 2,
                    simpleRuleCount = 0,
                    regexRuleCount = 0,
                    listenerGranted = true,
                    listenerBound = true,
                    onBack = {},
                    onOpenUrl = {},
                    onOpenTagRules = {},
                    onUpdateVisibility = {},
                    onTogglePaused = {},
                    onThresholdChanged = {},
                    onCleanYouTubeChanged = {},
                    onSignOut = {},
                )
            }
        }

        composeRule.onNodeWithText(
            "Sign in again to resume syncing your 2 queued loves without losing them.",
        ).assertIsDisplayed()
        composeRule.onNodeWithText("2 loves queued · Listener active")
            .performScrollTo()
            .assertIsDisplayed()
    }
}
