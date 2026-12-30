package app.fediscrobble.android

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.fediscrobble.android.data.AppSettings
import app.fediscrobble.android.ui.screens.SettingsScreen
import app.fediscrobble.android.ui.screens.formatTimingDuration
import app.fediscrobble.android.ui.theme.FediScrobbleTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class SettingsScreenScrobblingTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `Scrobbling card renders all three timing sliders with formatted values, filter switches, and ad note`() {
        var smartShuffleChanged: Boolean? = null
        var spotifyNonMusicChanged: Boolean? = null
        var remotePlaybackChanged: Boolean? = null

        composeRule.setContent {
            FediScrobbleTheme {
                SettingsScreen(
                    settings = AppSettings(
                        thresholdPercent = 50,
                        minDurationSeconds = 30,
                        maxDelaySeconds = 240,
                        cleanYouTubeTags = true,
                        cleanSpotifySmartShuffle = true,
                        scrobbleSpotifyNonMusic = false,
                        scrobbleRemotePlayback = false,
                    ),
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
                    onOpenPendingQueue = {},
                    onSyncNow = {},
                    onRetryFailed = {},
                    onClearFailed = {},
                    onSignOut = {},
                    onCleanSpotifySmartShuffleChanged = { smartShuffleChanged = it },
                    onScrobbleSpotifyNonMusicChanged = { spotifyNonMusicChanged = it },
                    onScrobbleRemotePlaybackChanged = { remotePlaybackChanged = it },
                )
            }
        }

        // Three timing sliders & formatted readouts
        composeRule.onNodeWithText("Scrobble threshold").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("50%").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithText("Minimum track duration").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Skip tracks shorter than this").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("30s").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithText("Maximum scrobble delay").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Scrobble long tracks after this delay").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("4m 0s").performScrollTo().assertIsDisplayed()

        // Four filter switches + automatic ad-filtering note
        composeRule.onNodeWithText("Clean YouTube Music tags").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Clean Spotify Smart Shuffle tags").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Scrobble Spotify podcasts & audiobooks").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Scrobble remote & Cast playback").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Audio ads are always filtered automatically.").performScrollTo().assertIsDisplayed()

        // Clicking each new switch triggers its callback with the inverted state
        composeRule.onNodeWithText("Clean Spotify Smart Shuffle tags").performScrollTo().performClick()
        assertEquals(false, smartShuffleChanged)

        composeRule.onNodeWithText("Scrobble Spotify podcasts & audiobooks").performScrollTo().performClick()
        assertEquals(true, spotifyNonMusicChanged)

        composeRule.onNodeWithText("Scrobble remote & Cast playback").performScrollTo().performClick()
        assertEquals(true, remotePlaybackChanged)
    }

    @Test
    fun `formatTimingDuration formats seconds and minute-second pairs cleanly`() {
        assertEquals("10s", formatTimingDuration(10))
        assertEquals("30s", formatTimingDuration(30))
        assertEquals("1m 0s", formatTimingDuration(60))
        assertEquals("1m 30s", formatTimingDuration(90))
        assertEquals("4m 0s", formatTimingDuration(240))
        assertEquals("8m 0s", formatTimingDuration(480))
    }
}
