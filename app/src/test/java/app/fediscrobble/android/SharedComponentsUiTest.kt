package app.fediscrobble.android

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import app.fediscrobble.android.scrobble.TagRuleEngine
import app.fediscrobble.android.ui.components.FeedbackBanner
import app.fediscrobble.android.ui.components.FixTagDialog
import app.fediscrobble.android.ui.components.MASTODON_MODE_BOOST
import app.fediscrobble.android.ui.components.MASTODON_MODE_NATIVE
import app.fediscrobble.android.ui.components.ShareSpinDialog
import app.fediscrobble.android.ui.theme.FediScrobbleTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SharedComponentsUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `FeedbackBanner default configuration renders OK button and invokes onDismiss`() {
        var dismissed = false

        composeRule.setContent {
            FediScrobbleTheme {
                FeedbackBanner(
                    message = "Rule saved",
                    isError = false,
                    onDismiss = { dismissed = true },
                )
            }
        }

        composeRule.onNodeWithText("Rule saved").assertIsDisplayed()
        composeRule.onNodeWithText("OK").assertIsDisplayed().performClick()
        assertTrue(dismissed)
    }

    @Test
    fun `FeedbackBanner onboarding configuration renders Dismiss label and invokes onDismiss`() {
        var dismissed = false

        composeRule.setContent {
            FediScrobbleTheme {
                FeedbackBanner(
                    message = "Could not connect to server",
                    isError = true,
                    onDismiss = { dismissed = true },
                    dismissLabel = "Dismiss",
                    verticalPadding = 10.dp,
                    infoBackgroundAlpha = 0.14f,
                    infoBorderAlpha = 0.45f,
                )
            }
        }

        composeRule.onNodeWithText("Could not connect to server").assertIsDisplayed()
        composeRule.onNodeWithText("OK").assertDoesNotExist()
        composeRule.onNodeWithText("Dismiss").assertIsDisplayed().performClick()
        assertTrue(dismissed)
    }

    @Test
    fun `FixTagDialog 3-arg overload hides remember checkbox and does not clamp when maxFieldLength is null`() {
        var saved: Triple<String, String, String>? = null
        val longTrack = "a".repeat(TagRuleEngine.MAX_FIELD_LENGTH + 15)

        composeRule.setContent {
            FediScrobbleTheme {
                FixTagDialog(
                    initialArtist = "Radiohead",
                    initialTrack = "Subterranean Homesick Alien",
                    initialAlbum = "OK Computer",
                    title = "Edit & retry",
                    subtitle = "Updates track tags, resets retry attempts, and syncs this spin.",
                    confirmLabel = "Save & retry",
                    onDismiss = {},
                    onSave = { artist, track, album ->
                        saved = Triple(artist, track, album)
                    },
                )
            }
        }

        composeRule.onNodeWithText("Remember this edit for future plays").assertDoesNotExist()
        composeRule.onNode(hasText("Subterranean Homesick Alien") and hasSetTextAction())
            .performTextReplacement("")
        composeRule.onNodeWithText("Save & retry").assertIsNotEnabled()

        composeRule.onNode(hasText("Track") and hasSetTextAction())
            .performTextReplacement(longTrack)
        composeRule.onNodeWithText("Save & retry").assertIsEnabled().performClick()

        assertEquals(Triple("Radiohead", longTrack, "OK Computer"), saved)
    }

    @Test
    fun `FixTagDialog 4-arg overload shows remember checkbox and clamps input to maxFieldLength`() {
        var savedArtist = ""
        var savedTrack = ""
        var savedAlbum = ""
        var savedRemember: Boolean? = null
        val oversizedTrack = "b".repeat(TagRuleEngine.MAX_FIELD_LENGTH + 25)

        composeRule.setContent {
            FediScrobbleTheme {
                FixTagDialog(
                    initialArtist = "Björk",
                    initialTrack = "Hyperballad",
                    initialAlbum = "Post",
                    maxFieldLength = TagRuleEngine.MAX_FIELD_LENGTH,
                    showRememberOption = true,
                    defaultRemember = true,
                    onDismiss = {},
                    onSave = { artist, track, album, rememberRule ->
                        savedArtist = artist
                        savedTrack = track
                        savedAlbum = album
                        savedRemember = rememberRule
                    },
                )
            }
        }

        val rememberRow = composeRule.onNode(isToggleable())
        composeRule.onNodeWithText("Remember this edit for future plays").assertExists()
        rememberRow.assertIsOn()
        rememberRow.performSemanticsAction(SemanticsActions.OnClick)
        rememberRow.assertIsOff()

        composeRule.onNode(hasText("Hyperballad") and hasSetTextAction())
            .performTextReplacement(oversizedTrack)
        composeRule.onNodeWithText("Save").assertIsEnabled().performClick()

        assertEquals("Björk", savedArtist)
        assertEquals(TagRuleEngine.MAX_FIELD_LENGTH, savedTrack.length)
        assertEquals("b".repeat(TagRuleEngine.MAX_FIELD_LENGTH), savedTrack)
        assertEquals("Post", savedAlbum)
        assertFalse(savedRemember!!)
    }

    @Test
    fun `FixTagDialog 4-arg overload disables Save when initial value exceeds maxFieldLength`() {
        val oversizedInitial = "x".repeat(TagRuleEngine.MAX_FIELD_LENGTH + 5)

        composeRule.setContent {
            FediScrobbleTheme {
                FixTagDialog(
                    initialArtist = "Massive Attack",
                    initialTrack = oversizedInitial,
                    initialAlbum = "Mezzanine",
                    maxFieldLength = TagRuleEngine.MAX_FIELD_LENGTH,
                    showRememberOption = true,
                    defaultRemember = false,
                    onDismiss = {},
                    onSave = { _, _, _, _ -> },
                )
            }
        }

        composeRule.onNode(isToggleable()).assertIsOff()
        composeRule.onNodeWithText("Save").assertIsNotEnabled()

        composeRule.onNode(hasText(oversizedInitial) and hasSetTextAction())
            .performTextReplacement("Teardrop")
        composeRule.onNodeWithText("Save").assertIsEnabled()
    }

    @Test
    fun `FixTagDialog preserves in-progress edits when initial props update during recomposition`() {
        var initialTrack by mutableStateOf("Initial Track")
        var savedTrack = ""

        composeRule.setContent {
            FediScrobbleTheme {
                FixTagDialog(
                    initialArtist = "Portishead",
                    initialTrack = initialTrack,
                    initialAlbum = "Dummy",
                    maxFieldLength = TagRuleEngine.MAX_FIELD_LENGTH,
                    showRememberOption = true,
                    defaultRemember = true,
                    onDismiss = {},
                    onSave = { _, track, _, _ -> savedTrack = track },
                )
            }
        }

        composeRule.onNode(hasText("Initial Track") and hasSetTextAction())
            .performTextReplacement("User Edited Track")

        initialTrack = "Background Updated Track"
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Save").performClick()
        assertEquals("User Edited Track", savedTrack)
    }

    @Test
    fun `FixTagDialog scrolls to reveal lower checkboxes on compact height`() {
        var savedApplyToMatching: Boolean? = null

        composeRule.setContent {
            FediScrobbleTheme {
                FixTagDialog(
                    initialArtist = "Boards of Canada",
                    initialTrack = "Roygbiv",
                    initialAlbum = "Music Has the Right to Children",
                    initialAlbumArtist = "Boards of Canada",
                    maxFieldLength = TagRuleEngine.MAX_FIELD_LENGTH,
                    showRememberOption = true,
                    defaultRemember = false,
                    showApplyToMatchingOption = true,
                    onDismiss = {},
                    onSave = { _, _, _, _ -> },
                    onSaveExtended = { _, _, _, _, _, applyToMatching ->
                        savedApplyToMatching = applyToMatching
                    },
                )
            }
        }

        val applyMatchingNode = composeRule.onNode(
            hasText("Apply to matching plays in history") and isToggleable(),
        )
        applyMatchingNode.assertIsNotDisplayed()
        applyMatchingNode.performScrollTo()
        applyMatchingNode.assertIsDisplayed()
        applyMatchingNode.performClick()
        applyMatchingNode.assertIsOn()

        composeRule.onNodeWithText("Cancel").assertIsDisplayed()
        composeRule.onNodeWithText("Save").assertIsDisplayed().performClick()
        assertEquals(true, savedApplyToMatching)
    }

    @Test
    fun `FixTagDialog preserves draft edits across state restoration`() {
        val restorationTester = StateRestorationTester(composeRule)
        var savedArtist = ""
        var savedTrack = ""
        var savedAlbum = ""
        var savedAlbumArtist = ""
        var savedRemember: Boolean? = null
        var savedApplyToMatching: Boolean? = null

        restorationTester.setContent {
            FediScrobbleTheme {
                FixTagDialog(
                    initialArtist = "Portishead",
                    initialTrack = "Roads",
                    initialAlbum = "Dummy",
                    initialAlbumArtist = "Portishead",
                    maxFieldLength = TagRuleEngine.MAX_FIELD_LENGTH,
                    showRememberOption = true,
                    defaultRemember = false,
                    showApplyToMatchingOption = true,
                    onDismiss = {},
                    onSave = { _, _, _, _ -> },
                    onSaveExtended = { artist, track, album, albumArtist, rememberRule, applyToMatching ->
                        savedArtist = artist
                        savedTrack = track
                        savedAlbum = album
                        savedAlbumArtist = albumArtist
                        savedRemember = rememberRule
                        savedApplyToMatching = applyToMatching
                    },
                )
            }
        }

        composeRule.onNode(hasText("Track") and hasSetTextAction())
            .performTextReplacement("Roads (Live)")
        composeRule.onNode(hasText("Artist") and hasSetTextAction())
            .performTextReplacement("Portishead Live")
        composeRule.onNode(hasText("Album (optional)") and hasSetTextAction())
            .performTextReplacement("Roseland NYC Live")
        composeRule.onNode(hasText("Album artist (optional)") and hasSetTextAction())
            .performTextReplacement("Portishead Collective")
        composeRule.onNode(hasText("Remember this edit for future plays") and isToggleable())
            .performScrollTo()
            .performClick()
        composeRule.onNode(hasText("Apply to matching plays in history") and isToggleable())
            .performScrollTo()
            .performClick()

        restorationTester.emulateSavedInstanceStateRestore()

        composeRule.onNode(hasText("Roads (Live)") and hasSetTextAction()).assertExists()
        composeRule.onNode(hasText("Portishead Live") and hasSetTextAction()).assertExists()
        composeRule.onNode(hasText("Roseland NYC Live") and hasSetTextAction()).assertExists()
        composeRule.onNode(hasText("Portishead Collective") and hasSetTextAction()).assertExists()
        composeRule.onNode(hasText("Remember this edit for future plays") and isToggleable())
            .performScrollTo()
            .assertIsOn()
        composeRule.onNode(hasText("Apply to matching plays in history") and isToggleable())
            .performScrollTo()
            .assertIsOn()

        composeRule.onNodeWithText("Save").performClick()

        assertEquals("Portishead Live", savedArtist)
        assertEquals("Roads (Live)", savedTrack)
        assertEquals("Roseland NYC Live", savedAlbum)
        assertEquals("Portishead Collective", savedAlbumArtist)
        assertEquals(true, savedRemember)
        assertEquals(true, savedApplyToMatching)
    }

    @Test
    fun `ShareSpinDialog toggles boost vs native Mastodon mode with concise explanations`() {
        var captured: Triple<String, Boolean, String>? = null

        composeRule.setContent {
            FediScrobbleTheme {
                ShareSpinDialog(
                    artist = "Burial",
                    track = "Archangel",
                    instanceDomain = "mastodon.social",
                    onDismiss = {},
                    onConfirm = { comment, crossPost, mode ->
                        captured = Triple(comment, crossPost, mode)
                    },
                )
            }
        }

        composeRule.onNodeWithText("Boost FediScrobble post").assertDoesNotExist()
        composeRule.onNodeWithText("Also cross-post to mastodon.social").performClick()
        composeRule.onNodeWithText("Boost FediScrobble post").assertIsDisplayed()
        composeRule.onNodeWithText("Post natively to Mastodon").assertIsDisplayed().performClick()
        // Click confirm button (title also says "Share spin")
        composeRule.onNode(hasText("Share spin") and androidx.compose.ui.test.hasClickAction()).performClick()
        assertEquals(Triple("", true, MASTODON_MODE_NATIVE), captured)
        assertEquals("boost", MASTODON_MODE_BOOST)
    }
}
