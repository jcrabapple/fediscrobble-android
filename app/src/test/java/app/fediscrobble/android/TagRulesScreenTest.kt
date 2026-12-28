package app.fediscrobble.android

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import app.fediscrobble.android.data.local.RegexTagRuleEntity
import app.fediscrobble.android.data.local.SimpleTagRuleEntity
import app.fediscrobble.android.ui.DiscoveredPlayerUi
import app.fediscrobble.android.ui.TurntableUiState
import app.fediscrobble.android.ui.screens.TagRulesScreen
import app.fediscrobble.android.ui.theme.FediScrobbleTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class TagRulesScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `TagRulesScreen displays live preview, regex cards, and switches to Simple edits tab`() {
        var toggledId = -1L
        val simpleRules = listOf(
            SimpleTagRuleEntity(
                id = 1,
                origArtistNormalized = "bjork",
                origTrackNormalized = "hyperballad (edit)",
                origAlbumNormalized = "",
                origArtist = "Bjork",
                origTrack = "Hyperballad (Edit)",
                origAlbum = "",
                newArtist = "Björk",
                newTrack = "Hyperballad",
                newAlbum = "Post",
            )
        )
        val regexRules = listOf(
            RegexTagRuleEntity(
                id = 10,
                name = "Strip Remastered suffix",
                pattern = """\((?:[0-9]{4}\s*)?Remaster(?:ed)?\)""",
                replacement = "",
                applyToTrack = true,
                enabled = true,
                orderIndex = 0,
            ),
            RegexTagRuleEntity(
                id = 11,
                name = "Strip Live at venue",
                pattern = """\s+-\s+Live at .*$""",
                replacement = "",
                applyToTrack = true,
                packageFilter = "com.google.android.apps.youtube.music",
                enabled = true,
                orderIndex = 1,
            ),
        )
        val players = listOf(
            DiscoveredPlayerUi(
                packageName = "com.google.android.apps.youtube.music",
                appName = "YouTube Music",
                enabled = true,
                icon = null,
                isActiveNow = false,
            )
        )

        composeRule.setContent {
            FediScrobbleTheme {
                TagRulesScreen(
                    simpleRules = simpleRules,
                    regexRules = regexRules,
                    players = players,
                    uiState = TurntableUiState(),
                    onBack = {},
                    onDismissBanner = {},
                    onSaveSimpleRule = { _, _, _, _, _, _, _, _ -> },
                    onToggleSimpleRule = { _, _ -> },
                    onDeleteSimpleRule = {},
                    onSaveRegexRule = { _, _, _, _, _, _, _, _, _, _ -> },
                    onToggleRegexRule = { id, _ -> toggledId = id },
                    onDeleteRegexRule = {},
                    onMoveRegexRule = { _, _ -> },
                    onExportJson = {},
                    onImportJson = {},
                )
            }
        }

        // Verify live preview transforms default "Karma Police (2017 Remastered)" -> "Karma Police"
        composeRule.onNodeWithText("Tag rules").assertIsDisplayed()
        composeRule.onNodeWithText("Live preview").assertIsDisplayed()
        composeRule.onNodeWithText("Karma Police").assertIsDisplayed()
        composeRule.onNodeWithText("Strip Remastered suffix").assertIsDisplayed()
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("YouTube Music"))
        composeRule.onNodeWithText("YouTube Music").assertIsDisplayed()

        // Switch to Simple edits tab
        composeRule.onNodeWithText("Simple edits (1)").performClick()
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Hyperballad (Edit)"))
        composeRule.onNodeWithText("Hyperballad (Edit)").assertIsDisplayed()
        composeRule.onNodeWithText("Hyperballad").assertIsDisplayed()
        assertTrue(toggledId == -1L)
    }
}
