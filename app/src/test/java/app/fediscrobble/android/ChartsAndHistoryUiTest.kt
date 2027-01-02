package app.fediscrobble.android

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import app.fediscrobble.android.data.remote.ActorActivityResponse
import app.fediscrobble.android.data.remote.ActorChartsResponse
import app.fediscrobble.android.data.remote.ActorTagCloudResponse
import app.fediscrobble.android.data.remote.ChartEntryDto
import app.fediscrobble.android.data.remote.MobileListenDto
import app.fediscrobble.android.data.remote.TagCloudItemDto
import app.fediscrobble.android.ui.screens.ChartsScreen
import app.fediscrobble.android.ui.screens.ChartsUiState
import app.fediscrobble.android.ui.screens.EntityLookupTarget
import app.fediscrobble.android.ui.screens.HistoryScreen
import app.fediscrobble.android.ui.screens.HistoryUiState
import app.fediscrobble.android.ui.theme.FediScrobbleTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ChartsAndHistoryUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `ChartsScreen reloading Albums over Artists binds to response category, shows linear progress, and disables rows and pagination`() {
        var openedEntity: EntityLookupTarget? = null
        var loadedPage: Int? = null

        val staleArtistsResponse = ActorChartsResponse(
            category = "artists",
            period = "7d",
            page = 2,
            totalPages = 4,
            items = listOf(
                ChartEntryDto(
                    rank = 1,
                    artistName = "Radiohead",
                    albumName = null,
                    trackName = null,
                    playCount = 48,
                    rankDelta = 2,
                ),
            ),
        )

        composeRule.setContent {
            FediScrobbleTheme {
                ChartsScreen(
                    state = ChartsUiState(
                        secondaryTab = 0,
                        period = "30d",
                        category = "albums",
                        chartsLoading = true,
                        charts = staleArtistsResponse,
                    ),
                    onSelectSecondaryTab = {},
                    onSelectPeriod = {},
                    onSelectCategory = {},
                    onLoadPage = { loadedPage = it },
                    onSelectReportPeriod = {},
                    onOpenCollage = {},
                    onOpenEntity = { openedEntity = it },
                    onSelectTag = {},
                    onClearSelectedTag = {},
                    onRefreshCurrent = {},
                )
            }
        }

        // Linear progress indicator is displayed during reload even though prior data exists
        composeRule.onNodeWithContentDescription("Loading charts").assertIsDisplayed()

        // Artist name appears only once (not duplicated as title + subtitle under pending "albums")
        composeRule.onAllNodesWithText("Radiohead").assertCountEquals(1)

        // Clicking stale row while loading does not dispatch entity lookup
        composeRule.onNodeWithText("Radiohead").performClick()
        assertNull(openedEntity)

        // Pagination buttons are disabled while loading
        composeRule.onNodeWithText("Previous").assertIsNotEnabled()
        composeRule.onNodeWithText("Next").assertIsNotEnabled()
        assertNull(loadedPage)
    }

    @Test
    fun `ChartsScreen dispatches EntityLookupTarget using response category when idle`() {
        var openedEntity: EntityLookupTarget? = null

        val artistsResponse = ActorChartsResponse(
            category = "artists",
            period = "7d",
            page = 1,
            totalPages = 2,
            items = listOf(
                ChartEntryDto(
                    rank = 1,
                    artistName = "Cocteau Twins",
                    playCount = 39,
                    isNew = true,
                ),
            ),
        )

        composeRule.setContent {
            FediScrobbleTheme {
                ChartsScreen(
                    state = ChartsUiState(
                        secondaryTab = 0,
                        period = "7d",
                        category = "albums", // even if pending differs, response metadata wins
                        chartsLoading = false,
                        charts = artistsResponse,
                    ),
                    onSelectSecondaryTab = {},
                    onSelectPeriod = {},
                    onSelectCategory = {},
                    onLoadPage = {},
                    onSelectReportPeriod = {},
                    onOpenCollage = {},
                    onOpenEntity = { openedEntity = it },
                    onSelectTag = {},
                    onClearSelectedTag = {},
                    onRefreshCurrent = {},
                )
            }
        }

        composeRule.onNodeWithContentDescription("Loading charts").assertDoesNotExist()
        composeRule.onNodeWithText("Next").assertIsEnabled()
        composeRule.onNodeWithText("Cocteau Twins").performClick()
        assertEquals(
            EntityLookupTarget(entityType = "artist", artist = "Cocteau Twins", album = null, track = null),
            openedEntity,
        )
    }

    @Test
    fun `ChartsScreen Activity and Tags tabs show linear progress when reloading existing data`() {
        composeRule.setContent {
            FediScrobbleTheme {
                ChartsScreen(
                    state = ChartsUiState(
                        secondaryTab = 1,
                        period = "30d",
                        activityLoading = true,
                        activity = ActorActivityResponse(period = "7d", totalScrobbles = 40),
                    ),
                    onSelectSecondaryTab = {},
                    onSelectPeriod = {},
                    onSelectCategory = {},
                    onLoadPage = {},
                    onSelectReportPeriod = {},
                    onOpenCollage = {},
                    onOpenEntity = {},
                    onSelectTag = {},
                    onClearSelectedTag = {},
                    onRefreshCurrent = {},
                )
            }
        }

        composeRule.onNodeWithContentDescription("Loading activity").assertIsDisplayed()
        composeRule.onNodeWithText("Discovery & volume").assertIsDisplayed()
    }

    @Test
    fun `ChartsScreen Tags tab shows linear progress when reloading existing tag cloud`() {
        composeRule.setContent {
            FediScrobbleTheme {
                ChartsScreen(
                    state = ChartsUiState(
                        secondaryTab = 2,
                        tagCloudLoading = true,
                        tagCloud = ActorTagCloudResponse(
                            tags = listOf(TagCloudItemDto(tag = "shoegaze", count = 5, weight = 0.8)),
                        ),
                    ),
                    onSelectSecondaryTab = {},
                    onSelectPeriod = {},
                    onSelectCategory = {},
                    onLoadPage = {},
                    onSelectReportPeriod = {},
                    onOpenCollage = {},
                    onOpenEntity = {},
                    onSelectTag = {},
                    onClearSelectedTag = {},
                    onRefreshCurrent = {},
                )
            }
        }

        composeRule.onNodeWithContentDescription("Loading tags").assertIsDisplayed()
        composeRule.onNodeWithText("shoegaze (5)").assertIsDisplayed()
    }

    @Test
    fun `HistoryScreen shows linear progress when reloading with visible items and wires Retry to onRetry`() {
        var retryClicks = 0
        var loadInitialClicks = 0

        val existingItem = MobileListenDto(
            id = "listen-1",
            track = "Everything In Its Right Place",
            artist = "Radiohead",
            album = "Kid A",
            listenedAt = "2026-01-15T12:00:00Z",
        )

        composeRule.setContent {
            FediScrobbleTheme {
                HistoryScreen(
                    state = HistoryUiState(
                        items = listOf(existingItem),
                        loading = true,
                        error = "Network timeout",
                        jumpLabel = "Jan 2026",
                        jumpMinEpochSec = 1767225600L,
                        jumpMaxExclusiveEpochSec = 1769904000L,
                    ),
                    onBack = {},
                    onLoadInitial = { loadInitialClicks++ },
                    onLoadMore = {},
                    onQueryChanged = {},
                    onJumpToDateUtcMillis = {},
                    onJumpToMonth = { _, _ -> },
                    onClearDateFilter = {},
                    onOpenInfo = {},
                    onToggleLove = {},
                    onEditSpin = { _, _, _, _ -> },
                    onShareSpin = {},
                    onDeleteSpin = {},
                    onRetry = { retryClicks++ },
                )
            }
        }

        composeRule.onNodeWithContentDescription("Loading scrobble history").assertIsDisplayed()
        composeRule.onNodeWithText("Everything In Its Right Place").assertIsDisplayed()
        composeRule.onNodeWithText("Retry").performClick()
        assertEquals(1, retryClicks)
        assertTrue(loadInitialClicks == 0)
    }

    @Test
    fun `HistoryScreen keeps FixTagDialog open for selected scrobble after state restoration`() {
        val restorationTester = StateRestorationTester(composeRule)
        var savedId: String? = null
        var savedTrack: String? = null
        var savedApplyToMatching: Boolean? = null

        val firstItem = MobileListenDto(
            id = "listen-1",
            track = "Everything In Its Right Place",
            artist = "Radiohead",
            album = "Kid A",
            albumArtist = "Radiohead",
            listenedAt = "2026-01-15T12:00:00Z",
        )
        val secondItem = MobileListenDto(
            id = "listen-2",
            track = "Idioteque",
            artist = "Radiohead",
            album = "Kid A",
            albumArtist = "Radiohead",
            listenedAt = "2026-01-15T12:05:00Z",
        )

        restorationTester.setContent {
            FediScrobbleTheme {
                HistoryScreen(
                    state = HistoryUiState(
                        items = listOf(firstItem, secondItem),
                        loading = false,
                    ),
                    onBack = {},
                    onLoadInitial = {},
                    onLoadMore = {},
                    onQueryChanged = {},
                    onJumpToDateUtcMillis = {},
                    onJumpToMonth = { _, _ -> },
                    onClearDateFilter = {},
                    onOpenInfo = {},
                    onToggleLove = {},
                    onEditSpin = { _, _, _, _ -> },
                    onEditSpinExtended = { item, _, track, _, _, _, applyToMatching ->
                        savedId = item.id
                        savedTrack = track
                        savedApplyToMatching = applyToMatching
                    },
                    onShareSpin = {},
                    onDeleteSpin = {},
                )
            }
        }

        composeRule.onNodeWithContentDescription("More actions for Idioteque").performClick()
        composeRule.onNodeWithText("Edit tags").performClick()
        composeRule.onNodeWithText("Edit scrobble tags").assertIsDisplayed()

        composeRule.onNode(hasText("Track") and hasSetTextAction())
            .performTextReplacement("Idioteque (Remastered)")
        composeRule.onNode(hasText("Apply to matching plays in history") and isToggleable())
            .performScrollTo()
            .performClick()

        restorationTester.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithText("Edit scrobble tags").assertIsDisplayed()
        composeRule.onNode(hasText("Idioteque (Remastered)") and hasSetTextAction()).assertExists()
        composeRule.onNode(hasText("Apply to matching plays in history") and isToggleable())
            .performScrollTo()
            .assertIsOn()

        composeRule.onNodeWithText("Save").performClick()

        assertEquals("listen-2", savedId)
        assertEquals("Idioteque (Remastered)", savedTrack)
        assertEquals(true, savedApplyToMatching)
    }
}
