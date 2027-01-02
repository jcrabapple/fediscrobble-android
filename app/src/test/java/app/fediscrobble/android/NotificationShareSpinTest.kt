package app.fediscrobble.android

import android.app.Application
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.fediscrobble.android.data.AppSettings
import app.fediscrobble.android.data.local.CachedSpinEntity
import app.fediscrobble.android.scrobble.ActiveTrackUiState
import app.fediscrobble.android.ui.NotificationShareRequest
import app.fediscrobble.android.ui.TurntableUiState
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
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class NotificationShareSpinTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun testSettings() = AppSettings(
        serverOrigin = "https://fediscrobble.app",
        username = "alice",
        instanceDomain = "mastodon.social",
        showOngoingNotification = true,
        notificationThirdAction = AppSettings.NOTIF_THIRD_ACTION_CANCEL_OR_SHARE,
    )

    private fun testSpin(
        id: String = "spin-42",
        artist: String = "Boards of Canada",
        track: String = "Roygbiv",
    ) = CachedSpinEntity(
        id = id,
        track = track,
        artist = artist,
        album = "Music Has the Right to Children",
        coverUrl = null,
        durationMs = 151_000L,
        visibility = "public",
        listenedAtIso = "2027-01-02T10:00:00Z",
        loved = false,
        source = "FediScrobble Android",
        orderIndex = 0,
    )

    private fun testActiveTrack(
        scrobbled: Boolean = false,
        committedScrobbleId: String? = null,
    ) = ActiveTrackUiState(
        packageName = "com.spotify.music",
        appName = "Spotify",
        artist = "Boards of Canada",
        track = "Roygbiv",
        album = "Music Has the Right to Children",
        isPlaying = false,
        activePlayMs = 45_000L,
        targetScrobbleMs = 75_000L,
        durationMs = 151_000L,
        tooShort = false,
        scrobbled = scrobbled,
        committedScrobbleId = committedScrobbleId,
        skipped = false,
        privateOverride = false,
    )

    @Test
    fun `pendingNotificationShare routes active uncommitted track to onShareActive and triggers system share`() {
        var activeShared = false
        var consumedCount = 0
        var shareRequest by mutableStateOf<NotificationShareRequest?>(null)

        composeRule.setContent {
            FediScrobbleTheme {
                TurntableScreen(
                    settings = testSettings(),
                    uiState = TurntableUiState(),
                    activeTrack = testActiveTrack(scrobbled = false, committedScrobbleId = null),
                    recentSpins = emptyList(),
                    pendingCount = 0,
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
                    onShareActive = { _, _, _ -> activeShared = true },
                    onShareRecent = { _, _, _, _ -> },
                    onToggleSpinLove = {},
                    onDeleteSpin = {},
                    pendingNotificationShare = shareRequest,
                    onConsumeNotificationShare = {
                        consumedCount++
                        shareRequest = null
                    },
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.runOnIdle {
            shareRequest = NotificationShareRequest(
                artist = "Boards of Canada",
                track = "Roygbiv",
                album = "Music Has the Right to Children",
                packageName = "com.spotify.music",
                scrobbled = false,
                committedScrobbleId = null,
            )
        }

        composeRule.onNode(hasText("Share spin") and hasClickAction()).assertIsDisplayed()
        composeRule.onNodeWithText("Boards of Canada — Roygbiv").assertIsDisplayed()
        assertEquals(1, consumedCount)

        // Confirming shares as active now-playing spin
        composeRule.onNode(hasText("Share spin") and hasClickAction()).performClick()
        assertTrue(activeShared)

        // Re-open via notification share and trigger system share chooser
        val app = ApplicationProvider.getApplicationContext<Application>()
        Shadows.shadowOf(app).clearNextStartedActivities()
        shareRequest = NotificationShareRequest(
            artist = "Boards of Canada",
            track = "Roygbiv",
            album = "Music Has the Right to Children",
            packageName = "com.spotify.music",
            scrobbled = false,
            committedScrobbleId = null,
        )
        composeRule.onNodeWithText("Share link with another app").performClick()

        val chooser = Shadows.shadowOf(app).nextStartedActivity
        assertNotNull(chooser)
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        @Suppress("DEPRECATION")
        val targetIntent = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
        assertNotNull(targetIntent)
        assertEquals(Intent.ACTION_SEND, targetIntent!!.action)
        val sharedText = targetIntent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        assertTrue(sharedText.contains("Listening to \"Roygbiv\" by Boards of Canada"))
        assertTrue(sharedText.contains("https://fediscrobble.app/users/alice"))
    }

    @Test
    fun `pendingNotificationShare routes active committed track to onShareRecent with listen URL`() {
        var sharedSpinId: String? = null
        var shareRequest by mutableStateOf<NotificationShareRequest?>(null)

        composeRule.setContent {
            FediScrobbleTheme {
                TurntableScreen(
                    settings = testSettings(),
                    uiState = TurntableUiState(),
                    activeTrack = testActiveTrack(scrobbled = true, committedScrobbleId = "committed-99"),
                    recentSpins = emptyList(),
                    pendingCount = 0,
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
                    onShareRecent = { id, _, _, _ -> sharedSpinId = id },
                    onToggleSpinLove = {},
                    onDeleteSpin = {},
                    pendingNotificationShare = shareRequest,
                    onConsumeNotificationShare = { shareRequest = null },
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.runOnIdle {
            shareRequest = NotificationShareRequest(
                artist = "Boards of Canada",
                track = "Roygbiv",
                album = "Music Has the Right to Children",
                packageName = "com.spotify.music",
                scrobbled = true,
                committedScrobbleId = null,
            )
        }

        val app = ApplicationProvider.getApplicationContext<Application>()
        Shadows.shadowOf(app).clearNextStartedActivities()
        composeRule.onNodeWithText("Share link with another app").performClick()

        val chooser = Shadows.shadowOf(app).nextStartedActivity
        @Suppress("DEPRECATION")
        val targetIntent = chooser?.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
        assertTrue(
            targetIntent?.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
                .contains("https://fediscrobble.app/users/alice/listens/committed-99"),
        )

        // Confirm routing to onShareRecent
        shareRequest = NotificationShareRequest(
            artist = "Boards of Canada",
            track = "Roygbiv",
            album = "Music Has the Right to Children",
            packageName = "com.spotify.music",
            scrobbled = true,
            committedScrobbleId = null,
        )
        composeRule.onNode(hasText("Share spin") and hasClickAction()).performClick()
        assertEquals("committed-99", sharedSpinId)
    }

    @Test
    fun `pendingNotificationShare resolves ended track via committedId, recentSpins fallback, or stale notice`() {
        var sharedSpinId: String? = null
        var staleNotice: String? = null
        var shareRequest by mutableStateOf<NotificationShareRequest?>(null)

        composeRule.setContent {
            FediScrobbleTheme {
                TurntableScreen(
                    settings = testSettings(),
                    uiState = TurntableUiState(),
                    activeTrack = null,
                    recentSpins = listOf(testSpin(id = "recent-12", artist = "Autechre", track = "Clipper")),
                    pendingCount = 0,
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
                    onShareRecent = { id, _, _, _ -> sharedSpinId = id },
                    onToggleSpinLove = {},
                    onDeleteSpin = {},
                    pendingNotificationShare = shareRequest,
                    onConsumeNotificationShare = { shareRequest = null },
                    onShowStaleTrackNotice = { staleNotice = it },
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.runOnIdle {
            shareRequest = NotificationShareRequest(
                artist = "Kate Bush",
                track = "Cloudbusting",
                album = "Hounds of Love",
                packageName = "com.spotify.music",
                scrobbled = true,
                committedScrobbleId = "ended-77",
            )
        }

        // Case (c): ended track with committedScrobbleId
        composeRule.onNodeWithText("Kate Bush — Cloudbusting").assertIsDisplayed()
        composeRule.onNode(hasText("Share spin") and hasClickAction()).performClick()
        assertEquals("ended-77", sharedSpinId)

        // Case (d): ended track matched case-insensitively in recentSpins
        sharedSpinId = null
        shareRequest = NotificationShareRequest(
            artist = "autechre",
            track = "clipper",
            album = "",
            packageName = "com.spotify.music",
            scrobbled = true,
            committedScrobbleId = null,
        )
        composeRule.onNodeWithText("Autechre — Clipper").assertIsDisplayed()
        composeRule.onNode(hasText("Share spin") and hasClickAction()).performClick()
        assertEquals("recent-12", sharedSpinId)

        // Case (e): unmatched ended track shows stale notice
        shareRequest = NotificationShareRequest(
            artist = "Unknown Artist",
            track = "Ghost Track",
            album = "",
            packageName = "com.spotify.music",
            scrobbled = false,
            committedScrobbleId = null,
        )
        composeRule.waitForIdle()
        assertEquals(
            "\"Ghost Track\" has ended. Share it from Recent spins if needed.",
            staleNotice,
        )
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun `SettingsScreen renders three-way third notification button picker with 48dp touch targets`() {
        val selections = mutableListOf<String>()

        composeRule.setContent {
            FediScrobbleTheme {
                SettingsScreen(
                    settings = testSettings(),
                    pendingCount = 0,
                    failedCount = 0,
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
                    onSelectNotificationThirdAction = { selections += it },
                )
            }
        }

        // Scroll past the chip row in the outer vertical Column so both the heading and nested horizontal Row are visible.
        composeRule.onNodeWithText("Prompt for new media apps")
            .performScrollTo()
            .assertIsDisplayed()

        composeRule.onNodeWithText("Third notification button")
            .assertIsDisplayed()

        composeRule.onNodeWithText("Cancel → Share")
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        composeRule.onNodeWithText("Always Share")
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        composeRule.onNodeWithText("Block")
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        assertEquals(
            listOf(
                AppSettings.NOTIF_THIRD_ACTION_CANCEL_OR_SHARE,
                AppSettings.NOTIF_THIRD_ACTION_SHARE,
                AppSettings.NOTIF_THIRD_ACTION_BLOCK,
            ),
            selections,
        )
    }
}
