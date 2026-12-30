package app.fediscrobble.android

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.fediscrobble.android.data.AppSettings
import app.fediscrobble.android.scrobble.ListenerDiagnostics
import app.fediscrobble.android.ui.DiscoveredPlayerUi
import app.fediscrobble.android.ui.screens.PlayersScreen
import app.fediscrobble.android.ui.screens.SettingsScreen
import app.fediscrobble.android.ui.theme.FediScrobbleTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class NewAppPromptUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `PlayersScreen displays NEEDS DECISION section with inline Scrobble and Ignore actions and updated intro copy`() {
        val decisions = mutableListOf<Triple<String, Boolean, String>>()
        val samplePlayers = listOf(
            DiscoveredPlayerUi(
                packageName = "org.oxycblt.auxio",
                appName = "Auxio",
                enabled = false,
                icon = null,
                isActiveNow = false,
                needsDecision = true,
            ),
            DiscoveredPlayerUi(
                packageName = "com.spotify.music",
                appName = "Spotify",
                enabled = true,
                icon = null,
                isActiveNow = true,
                needsDecision = false,
            ),
            DiscoveredPlayerUi(
                packageName = "com.google.android.youtube",
                appName = "YouTube",
                enabled = false,
                icon = null,
                isActiveNow = false,
                needsDecision = false,
            ),
        )

        composeRule.setContent {
            FediScrobbleTheme {
                PlayersScreen(
                    players = samplePlayers,
                    diagnostics = ListenerDiagnostics(listenerBound = true, activePackage = "com.spotify.music", activeAppName = "Spotify"),
                    listenerGranted = true,
                    onTogglePlayer = { pkg, enabled, name -> decisions += Triple(pkg, enabled, name) },
                )
            }
        }

        composeRule.onNodeWithText(
            "Choose which apps FediScrobble listens to. Known music apps enable automatically; unlisted apps prompt before scrobbling."
        ).assertIsDisplayed()
        composeRule.onNodeWithText("NEEDS DECISION (1)").assertIsDisplayed()
        composeRule.onNodeWithText("Auxio").assertIsDisplayed()
        composeRule.onNodeWithText("SCROBBLING (1)").assertIsDisplayed()
        composeRule.onNodeWithText("IGNORED (1)").assertIsDisplayed()

        composeRule.onNodeWithText("Scrobble").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Ignore").assertIsDisplayed().performClick()

        assertEquals(
            listOf(
                Triple("org.oxycblt.auxio", true, "Auxio"),
                Triple("org.oxycblt.auxio", false, "Auxio"),
            ),
            decisions,
        )
    }

    @Test
    fun `SettingsScreen shows Prompt for new media apps toggle under Notifications and invokes callback`() {
        var toggledValue: Boolean? = null

        composeRule.setContent {
            FediScrobbleTheme {
                SettingsScreen(
                    settings = AppSettings(promptNewMediaApps = true),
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
                    onTogglePromptNewMediaApps = { toggledValue = it },
                )
            }
        }

        composeRule.onNodeWithText("Prompt for new media apps")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()

        assertEquals(false, toggledValue)
    }
}
