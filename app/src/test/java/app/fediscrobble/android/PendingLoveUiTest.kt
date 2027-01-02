package app.fediscrobble.android

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import app.fediscrobble.android.data.AppSettings
import app.fediscrobble.android.data.local.CachedSpinEntity
import app.fediscrobble.android.data.local.PendingLoveEntity
import app.fediscrobble.android.scrobble.ActiveTrackUiState
import app.fediscrobble.android.scrobble.TrackLoveKey
import app.fediscrobble.android.ui.TurntableUiState
import app.fediscrobble.android.ui.components.PendingQueueSheetContent
import app.fediscrobble.android.ui.screens.TurntableScreen
import app.fediscrobble.android.ui.theme.FediScrobbleTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class PendingLoveUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `TurntableScreen shows combined offline banner and Queued badges on Now Playing and Recent spins`() {
        val activeTrack = ActiveTrackUiState(
            packageName = "com.bandcamp.android",
            appName = "Bandcamp",
            artist = "Neon Harbor",
            track = "Midnight Drive",
            album = "After Hours",
            durationMs = 260_000L,
            activePlayMs = 102_000L,
            targetScrobbleMs = 130_000L,
            isPlaying = true,
            scrobbled = false,
            skipped = false,
            tooShort = false,
            privateOverride = false,
        )
        val recentSpins = listOf(
            CachedSpinEntity(
                id = "spin-1",
                track = "Glass Coastline",
                artist = "Velvet Static",
                album = null,
                coverUrl = null,
                durationMs = 210_000L,
                visibility = "public",
                listenedAtIso = "2026-12-30T10:00:00Z",
                loved = true,
                source = "FediScrobble Android",
                orderIndex = 0,
            ),
            CachedSpinEntity(
                id = "spin-2",
                track = "Static Bloom",
                artist = "Solaris",
                album = null,
                coverUrl = null,
                durationMs = 220_000L,
                visibility = "public",
                listenedAtIso = "2026-12-30T09:50:00Z",
                loved = false,
                source = "FediScrobble Android",
                orderIndex = 1,
            ),
        )
        val pendingKeys = setOf(
            TrackLoveKey.of("Neon Harbor", "Midnight Drive"),
            TrackLoveKey.of("Velvet Static", "Glass Coastline"),
        )

        composeRule.setContent {
            FediScrobbleTheme {
                TurntableScreen(
                    settings = AppSettings(onboardingCompleted = true, username = "alice"),
                    uiState = TurntableUiState(nowPlayingLoved = true),
                    activeTrack = activeTrack,
                    recentSpins = recentSpins,
                    pendingCount = 2,
                    failedCount = 0,
                    pendingLoveCount = 2,
                    pendingLoveKeys = pendingKeys,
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
                    onOpenSettingsForReauth = {},
                )
            }
        }

        composeRule.onNodeWithText("2 spins · 2 loves queued offline").assertIsDisplayed()
        composeRule.onNodeWithText("Tap to view queue · auto-syncs on reconnect").assertIsDisplayed()
        composeRule.onNodeWithText("Loved").assertIsDisplayed()
        composeRule.onAllNodesWithText("Queued").assertCountEquals(1)
        composeRule.onNodeWithContentDescription("Unlove Midnight Drive, queued offline")
            .assertIsDisplayed()
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Glass Coastline"))
        composeRule.onNodeWithContentDescription("Unlove Glass Coastline, queued offline")
            .assertIsDisplayed()
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Static Bloom"))
        composeRule.onNodeWithContentDescription("Love Static Bloom")
            .assertIsDisplayed()
    }

    @Test
    fun `TurntableScreen shows loves-only offline banner and clears Queued badges when empty`() {
        val activeTrack = ActiveTrackUiState(
            packageName = "com.bandcamp.android",
            appName = "Bandcamp",
            artist = "Neon Harbor",
            track = "Midnight Drive",
            album = "After Hours",
            durationMs = 260_000L,
            activePlayMs = 102_000L,
            targetScrobbleMs = 130_000L,
            isPlaying = true,
            scrobbled = false,
            skipped = false,
            tooShort = false,
            privateOverride = false,
        )

        composeRule.setContent {
            FediScrobbleTheme {
                TurntableScreen(
                    settings = AppSettings(onboardingCompleted = true, username = "alice"),
                    uiState = TurntableUiState(nowPlayingLoved = true),
                    activeTrack = activeTrack,
                    recentSpins = emptyList(),
                    pendingCount = 0,
                    failedCount = 0,
                    pendingLoveCount = 1,
                    pendingLoveKeys = emptySet(),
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
                    onOpenSettingsForReauth = {},
                )
            }
        }

        composeRule.onNodeWithText("1 love queued offline").assertIsDisplayed()
        composeRule.onNodeWithText("Auto-syncs on reconnect").assertIsDisplayed()
        composeRule.onAllNodesWithText("Queued").assertCountEquals(0)
    }

    @Test
    fun `PendingQueueSheetContent renders retry and delete controls for queued loves`() {
        var retriedId: Long? = null
        var deletedId: Long? = null
        val love = PendingLoveEntity(
            id = 42L,
            normalizedArtist = "burial",
            normalizedTrack = "archangel",
            artist = "Burial",
            track = "Archangel",
            album = "Untrue",
            recordingMsid = "msid-burial",
            loved = true,
            attempts = 2,
            lastError = "Timeout",
            updatedAtMs = 1_700_000_000_000L,
        )

        composeRule.setContent {
            FediScrobbleTheme {
                PendingQueueSheetContent(
                    items = emptyList(),
                    onSyncNow = {},
                    onRetryAll = {},
                    onRetryItem = {},
                    onEditAndRetry = { _, _, _, _ -> },
                    onDeleteItem = {},
                    pendingLoves = listOf(love),
                    onRetryLove = { retriedId = it },
                    onDeleteLove = { deletedId = it },
                )
            }
        }

        composeRule.onNodeWithContentDescription("Retry love for Archangel")
            .assertIsDisplayed()
            .performClick()
        composeRule.onNodeWithContentDescription("Delete queued love for Archangel")
            .assertIsDisplayed()
            .performClick()

        assertEquals(42L, retriedId)
        assertEquals(42L, deletedId)
    }
}
