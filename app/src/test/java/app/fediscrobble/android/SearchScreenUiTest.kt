package app.fediscrobble.android

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.fediscrobble.android.data.remote.SearchActorDto
import app.fediscrobble.android.data.remote.SearchAlbumDto
import app.fediscrobble.android.data.remote.SearchArtistDto
import app.fediscrobble.android.data.remote.SearchResultsDto
import app.fediscrobble.android.data.remote.SearchTagDto
import app.fediscrobble.android.data.remote.SearchTrackDto
import app.fediscrobble.android.ui.screens.EntityLookupTarget
import app.fediscrobble.android.ui.screens.SearchScreen
import app.fediscrobble.android.ui.screens.SearchUiState
import app.fediscrobble.android.ui.theme.FediScrobbleTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h1400dp")
class SearchScreenUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `SearchScreen renders same-titled albums with blank releaseId without key collision`() {
        val openedEntities = mutableListOf<EntityLookupTarget>()

        val results = SearchResultsDto(
            query = "Greatest Hits",
            scope = "me",
            albums = listOf(
                SearchAlbumDto(artist = "Queen", album = "Greatest Hits", releaseId = "", plays = 12),
                SearchAlbumDto(artist = "The Cure", album = "Greatest Hits", releaseId = "", plays = 7),
            ),
        )

        composeRule.setContent {
            FediScrobbleTheme {
                SearchScreen(
                    state = SearchUiState(query = "Greatest Hits", results = results),
                    recentSearches = emptyList(),
                    onBack = {},
                    onQueryChange = {},
                    onScopeChange = {},
                    onSubmitSearch = {},
                    onClearRecentSearches = {},
                    onPickRandom = { _, _ -> },
                    onOpenEntity = { openedEntities += it },
                    onOpenTag = {},
                    onOpenUrl = {},
                )
            }
        }

        composeRule.onAllNodesWithText("Greatest Hits").assertCountEquals(3) // query field + 2 rows
        composeRule.onNodeWithText("Album · Queen · 12 plays").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Album · The Cure · 7 plays").assertIsDisplayed().performClick()

        assertEquals(
            listOf(
                EntityLookupTarget(entityType = "album", artist = "Queen", album = "Greatest Hits"),
                EntityLookupTarget(entityType = "album", artist = "The Cure", album = "Greatest Hits"),
            ),
            openedEntities,
        )
    }

    @Test
    fun `SearchScreen renders multi-album tracks and blank album without key collision`() {
        val openedEntities = mutableListOf<EntityLookupTarget>()

        val results = SearchResultsDto(
            query = "Heroes",
            scope = "me",
            tracks = listOf(
                SearchTrackDto(artist = "David Bowie", track = "Heroes", album = "Heroes", plays = 15),
                SearchTrackDto(artist = "David Bowie", track = "Heroes", album = "Best of Bowie", plays = 8),
                SearchTrackDto(artist = "David Bowie", track = "Heroes", album = "", plays = 3),
            ),
        )

        composeRule.setContent {
            FediScrobbleTheme {
                SearchScreen(
                    state = SearchUiState(query = "Heroes", results = results),
                    recentSearches = emptyList(),
                    onBack = {},
                    onQueryChange = {},
                    onScopeChange = {},
                    onSubmitSearch = {},
                    onClearRecentSearches = {},
                    onPickRandom = { _, _ -> },
                    onOpenEntity = { openedEntities += it },
                    onOpenTag = {},
                    onOpenUrl = {},
                )
            }
        }

        composeRule.onNodeWithText("Track · David Bowie · Heroes · 15 plays").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Track · David Bowie · Best of Bowie · 8 plays").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Track · David Bowie · 3 plays").assertIsDisplayed().performClick()

        assertEquals(
            listOf(
                EntityLookupTarget(entityType = "track", artist = "David Bowie", album = "Heroes", track = "Heroes"),
                EntityLookupTarget(entityType = "track", artist = "David Bowie", album = "Best of Bowie", track = "Heroes"),
                EntityLookupTarget(entityType = "track", artist = "David Bowie", album = null, track = "Heroes"),
            ),
            openedEntities,
        )
    }

    @Test
    fun `SearchScreen renders exact duplicates and underscore values across all sections without crashing`() {
        val openedTags = mutableListOf<String>()
        val openedListeners = mutableListOf<SearchActorDto>()

        val results = SearchResultsDto(
            query = "test",
            scope = "global",
            artists = listOf(
                SearchArtistDto(artist = "A_B", plays = 4),
                SearchArtistDto(artist = "A_B", plays = 4),
            ),
            albums = listOf(
                SearchAlbumDto(artist = "A_B", album = "C_D", releaseId = "", plays = 2),
                SearchAlbumDto(artist = "A_B", album = "C_D", releaseId = "", plays = 2),
            ),
            tracks = listOf(
                SearchTrackDto(artist = "A_B", album = "C_D", track = "E_F", plays = 1),
                SearchTrackDto(artist = "A_B", album = "C_D", track = "E_F", plays = 1),
            ),
            tags = listOf(
                SearchTagDto(tag = "post_punk", count = 9),
                SearchTagDto(tag = "post_punk", count = 9),
            ),
            actors = listOf(
                SearchActorDto(handle = "@alice_1@music.example", displayName = "Alice"),
                SearchActorDto(handle = "@alice_1@music.example", displayName = "Alice"),
            ),
        )

        composeRule.setContent {
            FediScrobbleTheme {
                SearchScreen(
                    state = SearchUiState(query = "test", results = results),
                    recentSearches = emptyList(),
                    onBack = {},
                    onQueryChange = {},
                    onScopeChange = {},
                    onSubmitSearch = {},
                    onClearRecentSearches = {},
                    onPickRandom = { _, _ -> },
                    onOpenEntity = {},
                    onOpenTag = { openedTags += it },
                    onOpenUrl = {},
                    onOpenListener = { openedListeners += it },
                )
            }
        }

        composeRule.onAllNodesWithText("Artist · 4 plays").assertCountEquals(2)
        composeRule.onAllNodesWithText("Album · A_B · 2 plays").assertCountEquals(2)
        composeRule.onAllNodesWithText("Track · A_B · C_D · 1 plays").assertCountEquals(2)
        composeRule.onAllNodesWithText("#post_punk").assertCountEquals(2)
        composeRule.onAllNodesWithText("Listener · @alice_1@music.example").assertCountEquals(2)
    }

    @Test
    fun `SearchScreen renders duplicate tags and listeners and dispatches callbacks`() {
        val openedTags = mutableListOf<String>()
        val openedListeners = mutableListOf<SearchActorDto>()

        val results = SearchResultsDto(
            query = "shoegaze",
            scope = "global",
            tags = listOf(
                SearchTagDto(tag = "shoegaze", count = 14),
                SearchTagDto(tag = "shoegaze", count = 14),
            ),
            actors = listOf(
                SearchActorDto(handle = "@listener@example.org", displayName = "Listener"),
                SearchActorDto(handle = "@listener@example.org", displayName = "Listener"),
            ),
        )

        composeRule.setContent {
            FediScrobbleTheme {
                SearchScreen(
                    state = SearchUiState(query = "shoegaze", results = results),
                    recentSearches = emptyList(),
                    onBack = {},
                    onQueryChange = {},
                    onScopeChange = {},
                    onSubmitSearch = {},
                    onClearRecentSearches = {},
                    onPickRandom = { _, _ -> },
                    onOpenEntity = {},
                    onOpenTag = { openedTags += it },
                    onOpenUrl = {},
                    onOpenListener = { openedListeners += it },
                )
            }
        }

        val tagNodes = composeRule.onAllNodesWithText("#shoegaze")
        tagNodes.assertCountEquals(2)
        tagNodes[0].performClick()
        tagNodes[1].performClick()
        assertEquals(listOf("shoegaze", "shoegaze"), openedTags)

        val listenerNodes = composeRule.onAllNodesWithText("Listener · @listener@example.org")
        listenerNodes.assertCountEquals(2)
        listenerNodes[0].performClick()
        assertEquals(listOf("@listener@example.org"), openedListeners.map { it.handle })
    }
}
