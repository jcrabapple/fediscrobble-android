package app.fediscrobble.android

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import app.fediscrobble.android.data.local.RegexTagRuleEntity
import app.fediscrobble.android.data.local.SimpleTagRuleEntity
import app.fediscrobble.android.scrobble.BlocklistEngine
import app.fediscrobble.android.ui.DiscoveredPlayerUi
import app.fediscrobble.android.ui.screens.TagRulesScreen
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
                    onBack = {},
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

    @Test
    fun `TagRulesScreen shows block badge and live preview block verdict`() {
        val blockingRule = RegexTagRuleEntity(
            id = 20,
            name = "Mute sleep & karaoke",
            pattern = """(?i)\b(karaoke|white noise|rain sounds)\b""",
            replacement = "",
            applyToTrack = true,
            enabled = true,
            orderIndex = 0,
            blockAction = BlocklistEngine.ACTION_MUTE_PLAYBACK,
        )

        composeRule.setContent {
            FediScrobbleTheme {
                TagRulesScreen(
                    simpleRules = emptyList(),
                    regexRules = listOf(blockingRule),
                    players = emptyList(),
                    onBack = {},
                    onSaveSimpleRule = { _, _, _, _, _, _, _, _ -> },
                    onToggleSimpleRule = { _, _ -> },
                    onDeleteSimpleRule = {},
                    onSaveRegexRule = { _, _, _, _, _, _, _, _, _, _ -> },
                    onSaveRegexRuleExtended = { _, _, _, _, _, _, _, _, _, _, _, _, _, _ -> },
                    onToggleRegexRule = { _, _ -> },
                    onDeleteRegexRule = {},
                    onMoveRegexRule = { _, _ -> },
                    onExportJson = {},
                    onImportJson = {},
                )
            }
        }

        // RegexRuleCard displays semantic action badge and hides Replace: row
        composeRule.onNodeWithText("Mute sleep & karaoke").assertIsDisplayed()
        composeRule.onNodeWithText("Mute playback").assertIsDisplayed()
        composeRule.onNodeWithText("Replace:").assertDoesNotExist()

        // Typing a matching sample track shows Blocked: Mute playback banner in LivePreviewCard
        composeRule.onNodeWithText("Sample track").performTextClearance()
        composeRule.onNodeWithText("Sample track").performTextInput("Rain Sounds for Deep Sleep")
        composeRule.onNodeWithText("Blocked: Mute playback").assertIsDisplayed()
        composeRule.onNodeWithText("Matched: Mute sleep & karaoke").assertIsDisplayed()
    }

    @Test
    fun `TagRulesScreen Block match editor hides replacement, rejects ReDoS, and saves blockAction`() {
        var savedBlockAction: String? = null
        var savedPattern: String? = null

        composeRule.setContent {
            FediScrobbleTheme {
                app.fediscrobble.android.ui.screens.RegexRuleEditorDialog(
                    existing = null,
                    preset = null,
                    players = emptyList(),
                    initialSampleArtist = "Sleep Lab",
                    initialSampleTrack = "Rain Sounds for Deep Sleep",
                    initialSampleAlbum = "Night",
                    initialSampleAlbumArtist = "",
                    onDismiss = {},
                    onSave = { _, pattern, _, _, _, _, _, _, _, blockAction, _, _ ->
                        savedPattern = pattern
                        savedBlockAction = blockAction
                    },
                    useAlertDialog = false,
                )
            }
        }

        // Switch to Block match mode
        composeRule.onNodeWithText("Block match").performClick()
        composeRule.onNodeWithText("Replace with (blank to strip)").assertDoesNotExist()
        composeRule.onNodeWithText("Only skip scrobbling").assertExists()
        composeRule.onNodeWithText("Skip playback").assertExists()
        composeRule.onNodeWithText("Mute playback").assertExists()

        // Unsafe ReDoS pattern disables Save and displays inline error
        composeRule.onNodeWithText("Match regex").performTextInput("(a+)+")
        composeRule.onNodeWithText("Save").assertIsNotEnabled()
        composeRule.onNodeWithText(
            "This pattern can take too long to evaluate. Simplify repeated groups such as (a+)+ or (a|aa)+.",
        ).assertExists()

        // Valid pattern with Mute playback enables Save, shows blocked preview, and saves blockAction
        composeRule.onNodeWithText("Match regex").performTextClearance()
        composeRule.onNodeWithText("Match regex")
            .performTextInput("""(?i)\b(karaoke|white noise|rain sounds)\b""")
        composeRule.onNodeWithText("Mute playback").performClick()
        composeRule.onNodeWithText("Blocked: Mute playback").assertExists()
        composeRule.onNodeWithText("Save").assertIsEnabled()
        composeRule.onNodeWithText("Save").performClick()

        assertEquals("""(?i)\b(karaoke|white noise|rain sounds)\b""", savedPattern)
        assertEquals(BlocklistEngine.ACTION_MUTE_PLAYBACK, savedBlockAction)
    }
}
