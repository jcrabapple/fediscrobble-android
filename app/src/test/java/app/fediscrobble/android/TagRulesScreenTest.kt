package app.fediscrobble.android

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import app.fediscrobble.android.data.local.FirstArtistExceptionEntity
import app.fediscrobble.android.data.local.RegexTagRuleEntity
import app.fediscrobble.android.data.local.SimpleTagRuleEntity
import app.fediscrobble.android.scrobble.FirstArtistExtractor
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
