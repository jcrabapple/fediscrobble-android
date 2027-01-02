package app.fediscrobble.android

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import app.fediscrobble.android.data.local.FirstArtistExceptionEntity
import app.fediscrobble.android.data.local.RegexTagRuleEntity
import app.fediscrobble.android.data.local.SimpleTagRuleEntity
import app.fediscrobble.android.scrobble.BlocklistEngine
import app.fediscrobble.android.scrobble.FirstArtistExtractor
import app.fediscrobble.android.ui.DiscoveredPlayerUi
import app.fediscrobble.android.ui.screens.TagRulesScreen
import app.fediscrobble.android.ui.theme.FediScrobbleTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun `RegexRuleCard displays Fetch album badge`() {
        val regexRules = listOf(
            RegexTagRuleEntity(
                id = 20,
                name = "Clear YouTube album",
                pattern = """^YouTube$""",
                replacement = "",
                applyToTrack = false,
                applyToArtist = false,
                applyToAlbum = true,
                enabled = true,
                orderIndex = 0,
                fetchAlbum = true,
            )
        )

        composeRule.setContent {
            FediScrobbleTheme {
                TagRulesScreen(
                    simpleRules = emptyList(),
                    regexRules = regexRules,
                    players = emptyList(),
                    onBack = {},
                    onSaveSimpleRule = { _, _, _, _, _, _, _, _ -> },
                    onToggleSimpleRule = { _, _ -> },
                    onDeleteSimpleRule = {},
                    onSaveRegexRule = { _, _, _, _, _, _, _, _, _, _ -> },
                    onSaveRegexRuleExtended = { _, _, _, _, _, _, _, _, _, _, _, _, _, _, _ -> },
                    onToggleRegexRule = { _, _ -> },
                    onDeleteRegexRule = {},
                    onMoveRegexRule = { _, _ -> },
                    onExportJson = {},
                    onImportJson = {},
                )
            }
        }

        composeRule.onNodeWithText("Clear YouTube album").assertIsDisplayed()
        composeRule.onNodeWithText("Fetch album").assertIsDisplayed()
    }

    @Test
    fun `RegexRuleEditorDialog toggles Fetch missing album and hides it in Block match mode`() {
        var savedFetchAlbum: Boolean? = null

        composeRule.setContent {
            FediScrobbleTheme {
                app.fediscrobble.android.ui.screens.RegexRuleEditorDialog(
                    existing = null,
                    preset = null,
                    players = emptyList(),
                    initialSampleArtist = "Radio",
                    initialSampleTrack = "Boards of Canada - Roygbiv",
                    initialSampleAlbum = "",
                    initialSampleAlbumArtist = "",
                    onDismiss = {},
                    onSave = { _, _, _, _, _, _, _, _, _, _, _, _, fetchAlbum ->
                        savedFetchAlbum = fetchAlbum
                    },
                    useAlertDialog = false,
                )
            }
        }

        composeRule.onNodeWithText("Search regex").performTextInput("""^(?<artist>.+?)\s+-\s+(?<track>.+)$""")
        composeRule.onNodeWithText("Extract details").performClick()
        composeRule.onNodeWithText("Fetch missing album").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Fetch missing album").performClick()
        composeRule.onNodeWithText("Save").assertIsEnabled().performClick()
        assertEquals(true, savedFetchAlbum)

        savedFetchAlbum = null
        composeRule.onNodeWithText("Block match").performScrollTo().performClick()
        composeRule.onNodeWithText("Fetch missing album").assertDoesNotExist()
        composeRule.onNodeWithText("Save").assertIsEnabled().performClick()
        assertEquals(false, savedFetchAlbum)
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
            fetchAlbum = true,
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
                    onSaveRegexRuleExtended = { _, _, _, _, _, _, _, _, _, _, _, _, _, _, _ -> },
                    onToggleRegexRule = { _, _ -> },
                    onDeleteRegexRule = {},
                    onMoveRegexRule = { _, _ -> },
                    onExportJson = {},
                    onImportJson = {},
                )
            }
        }

        // RegexRuleCard displays semantic action badge and hides Replace: and Fetch album rows
        composeRule.onNodeWithText("Mute sleep & karaoke").assertIsDisplayed()
        composeRule.onNodeWithText("Mute playback").assertIsDisplayed()
        composeRule.onNodeWithText("Fetch album").assertDoesNotExist()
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
        var savedFetchAlbum = true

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
                    onSave = { _, pattern, _, _, _, _, _, _, _, blockAction, _, _, fetchAlbum ->
                        savedPattern = pattern
                        savedBlockAction = blockAction
                        savedFetchAlbum = fetchAlbum
                    },
                    useAlertDialog = false,
                )
            }
        }

        // Switch to Block match mode
        composeRule.onNodeWithText("Block match").performClick()
        composeRule.onNodeWithText("Replace with (blank to strip)").assertDoesNotExist()
        composeRule.onNodeWithText("Fetch missing album").assertDoesNotExist()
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
        assertFalse(savedFetchAlbum)
    }

    @Test
    fun `TagRulesScreen First artist tab toggles players, previews allowlist, and manages custom exceptions`() {
        val players = listOf(
            DiscoveredPlayerUi(
                packageName = "com.spotify.music",
                appName = "Spotify",
                enabled = true,
                icon = null,
                isActiveNow = false,
            ),
            DiscoveredPlayerUi(
                packageName = "com.google.android.apps.youtube.music",
                appName = "YouTube Music",
                enabled = true,
                icon = null,
                isActiveNow = false,
            ),
        )
        var enabledPackagesState by mutableStateOf(setOf("com.spotify.music"))
        var exceptionsState by mutableStateOf(
            listOf(
                FirstArtistExceptionEntity(
                    id = 1L,
                    artist = "Earth, Wind & Fire",
                    normalizedArtist = FirstArtistExtractor.normalizeForAllowlist("Earth, Wind & Fire"),
                ),
            ),
        )
        var nextId = 2L

        composeRule.setContent {
            FediScrobbleTheme {
                TagRulesScreen(
                    simpleRules = emptyList(),
                    regexRules = emptyList(),
                    players = players,
                    extractFirstArtistPackages = enabledPackagesState,
                    firstArtistExceptions = exceptionsState,
                    onBack = {},
                    onSaveSimpleRule = { _, _, _, _, _, _, _, _ -> },
                    onToggleSimpleRule = { _, _ -> },
                    onDeleteSimpleRule = {},
                    onSaveRegexRule = { _, _, _, _, _, _, _, _, _, _ -> },
                    onToggleRegexRule = { _, _ -> },
                    onDeleteRegexRule = {},
                    onMoveRegexRule = { _, _ -> },
                    onToggleFirstArtistPackage = { pkg, enabled ->
                        enabledPackagesState = if (enabled) enabledPackagesState + pkg else enabledPackagesState - pkg
                    },
                    onAddFirstArtistException = { artist ->
                        val normalized = FirstArtistExtractor.normalizeForAllowlist(artist)
                        if (normalized.isNotEmpty() && exceptionsState.none { it.normalizedArtist == normalized }) {
                            exceptionsState = exceptionsState + FirstArtistExceptionEntity(
                                id = nextId++,
                                artist = artist.trim(),
                                normalizedArtist = normalized,
                            )
                        }
                    },
                    onDeleteFirstArtistException = { id ->
                        exceptionsState = exceptionsState.filterNot { it.id == id }
                    },
                    onExportJson = {},
                    onImportJson = {},
                )
            }
        }

        // Switch to First artist tab
        composeRule.onNodeWithText("First artist").performClick()
        composeRule.onNodeWithText("Enabled players").assertIsDisplayed()
        composeRule.onNodeWithText("YouTube Music").performClick()
        assertEquals(
            setOf("com.spotify.music", "com.google.android.apps.youtube.music"),
            enabledPackagesState,
        )

        // Default live preview matches bundled allowlist
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Test artist name"))
        composeRule.onNodeWithText("Simon & Garfunkel").assertIsDisplayed()
        composeRule.onNodeWithText("Matched bundled MusicBrainz allowlist").assertIsDisplayed()

        // Add a custom artist exception and verify live preview + deletion
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Artist exceptions (1)"))
        composeRule.onNodeWithText("Search or add artist...").performTextInput("Nova & The Asteroids")
        composeRule.onNodeWithText("Add").performClick()
        composeRule.onNodeWithText("Artist exceptions (2)").assertIsDisplayed()
        composeRule.onNodeWithText("Nova & The Asteroids").assertIsDisplayed()

        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Test artist name"))
        composeRule.onNodeWithText("Simon & Garfunkel, Art Garfunkel").performTextClearance()
        composeRule.onNodeWithText("e.g. Simon & Garfunkel, Art Garfunkel")
            .performTextInput("Nova & The Asteroids, Guest")
        composeRule.onNodeWithText("Matched your artist exception").assertIsDisplayed()

        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Artist exceptions (2)"))
        composeRule.onNodeWithContentDescription("Remove Nova & The Asteroids").performClick()
        composeRule.onNodeWithText("Artist exceptions (1)").assertIsDisplayed()
        assertEquals(1, exceptionsState.size)
    }
}
