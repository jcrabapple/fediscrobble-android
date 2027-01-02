package app.fediscrobble.android

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.fediscrobble.android.data.AppSettings
import app.fediscrobble.android.scrobble.RecognitionCatalog
import app.fediscrobble.android.ui.screens.AutomationSettingsScreen
import app.fediscrobble.android.ui.screens.MusicRecognitionSettingsScreen
import app.fediscrobble.android.ui.screens.SettingsScreen
import app.fediscrobble.android.ui.screens.automationSummary
import app.fediscrobble.android.ui.screens.musicRecognitionSummary
import app.fediscrobble.android.ui.screens.networkProxySummary
import app.fediscrobble.android.ui.screens.offlineQueueSummary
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
class SettingsSubScreensUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `SettingsScreen renders five compact sections without inline proxy or automation forms`() {
        var openedMusicRecognition = false
        var openedTagRules = false
        var openedBlocklist = false
        var openedOfflineQueue = false
        var openedLocalLog = false
        var openedAutomation = false
        var openedProxy = false

        composeRule.setContent {
            FediScrobbleTheme {
                SettingsScreen(
                    settings = AppSettings(
                        username = "alex",
                        displayName = "Alex Mercer",
                        handle = "@alex",
                        serverOrigin = "https://music.social",
                        proxyType = AppSettings.PROXY_HTTP,
                        proxyHost = "127.0.0.1",
                        proxyPort = 8118,
                        automationIntentsEnabled = true,
                        automationRequireSecret = true,
                        localLogEnabled = true,
                    ),
                    pendingCount = 2,
                    failedCount = 1,
                    simpleRuleCount = 4,
                    regexRuleCount = 2,
                    blocklistCount = 3,
                    localLogCount = 142,
                    listenerGranted = true,
                    listenerBound = false,
                    automationSecretPreview = "secret123456",
                    onBack = {},
                    onOpenUrl = {},
                    onOpenTagRules = { openedTagRules = true },
                    onOpenBlocklist = { openedBlocklist = true },
                    onOpenLocalLogBackup = { openedLocalLog = true },
                    onOpenMusicRecognition = { openedMusicRecognition = true },
                    onOpenOfflineQueueSystem = { openedOfflineQueue = true },
                    onOpenAutomation = { openedAutomation = true },
                    onOpenNetworkProxy = { openedProxy = true },
                    onUpdateVisibility = {},
                    onTogglePaused = {},
                    onThresholdChanged = {},
                    onCleanYouTubeChanged = {},
                    onSignOut = {},
                )
            }
        }

        // Five compact section headers + Sign out
        composeRule.onNodeWithText("ACCOUNT & PRIVACY").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("SCROBBLING").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("NOTIFICATIONS").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("APPEARANCE & APP").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("ADVANCED & TOOLS").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Sign out of this device").performScrollTo().assertIsDisplayed()

        // Inline power-user forms must not be present on main SettingsScreen
        composeRule.onNodeWithText("Proxy host (e.g. 127.0.0.1)").assertDoesNotExist()
        composeRule.onNodeWithText("Save proxy").assertDoesNotExist()
        composeRule.onNodeWithText("Allow broadcast intents").assertDoesNotExist()
        composeRule.onNodeWithText("View broadcast intent actions").assertDoesNotExist()
        composeRule.onNodeWithText("Duplicate cooldown").assertDoesNotExist()

        // Live subtitles and navigation callbacks
        composeRule.onNodeWithText("Off · Shazam, Audile, Now Playing").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Music recognition").performScrollTo().performClick()
        assertTrue(openedMusicRecognition)

        composeRule.onNodeWithText("4 simple · 2 regex & extraction").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Tag rules").performScrollTo().performClick()
        assertTrue(openedTagRules)

        composeRule.onNodeWithText("3 blocked · auto-skip & mute rules").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Blocklist").performScrollTo().performClick()
        assertTrue(openedBlocklist)

        composeRule.onNodeWithText("2 queued · 1 needing attention · Listener disconnected")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Offline queue & system").performScrollTo().performClick()
        assertTrue(openedOfflineQueue)

        composeRule.onNodeWithText("142 local entries · CSV/JSONL export & settings restore")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Local log & JSON backup").performScrollTo().performClick()
        assertTrue(openedLocalLog)

        composeRule.onNodeWithText("On · Secret required").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Automation (Tasker / MacroDroid)").performScrollTo().performClick()
        assertTrue(openedAutomation)

        composeRule.onNodeWithText("HTTP · 127.0.0.1:8118").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Network proxy").performScrollTo().performClick()
        assertTrue(openedProxy)
    }

    @Test
    fun `MusicRecognitionSettingsScreen shows supported apps and cooldown slider in Light theme`() {
        var backClicked = false
        var toggledPackage: Pair<String, Boolean>? = null

        composeRule.setContent {
            FediScrobbleTheme(themeMode = AppSettings.THEME_LIGHT) {
                MusicRecognitionSettingsScreen(
                    settings = AppSettings(
                        themeMode = AppSettings.THEME_LIGHT,
                        recognitionScrobblingEnabled = true,
                        recognitionEnabledPackages = setOf(RecognitionCatalog.PKG_SHAZAM),
                        recognitionCooldownMinutes = 30,
                    ),
                    onBack = { backClicked = true },
                    onToggleRecognitionScrobbling = {},
                    onToggleRecognitionPackage = { pkg, enabled -> toggledPackage = pkg to enabled },
                    onRecognitionCooldownChanged = {},
                )
            }
        }

        composeRule.onNodeWithText("Music recognition").assertIsDisplayed()
        composeRule.onNodeWithText("Scrobble recognized songs").assertIsDisplayed()
        composeRule.onNodeWithText("Duplicate cooldown").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("30 min").performScrollTo().assertIsDisplayed()

        val shazam = RecognitionCatalog.SUPPORTED_APPS.first { it.packageName == RecognitionCatalog.PKG_SHAZAM }
        composeRule.onNodeWithText(shazam.displayName).performScrollTo().performClick()
        assertEquals(RecognitionCatalog.PKG_SHAZAM to false, toggledPackage)

        composeRule.onNodeWithContentDescription("Back").performClick()
        assertTrue(backClicked)
    }

    @Test
    fun `AutomationSettingsScreen controls secret actions and opens intent help dialog`() {
        var rotated = false
        var revoked = false
        var backClicked = false

        composeRule.setContent {
            FediScrobbleTheme {
                AutomationSettingsScreen(
                    settings = AppSettings(
                        automationIntentsEnabled = true,
                        automationRequireSecret = true,
                    ),
                    automationSecretPreview = "abcdef123456",
                    onBack = { backClicked = true },
                    onToggleAutomationEnabled = {},
                    onToggleAutomationRequireSecret = {},
                    onRotateAutomationSecret = { rotated = true },
                    onClearAutomationSecret = { revoked = true },
                )
            }
        }

        composeRule.onNodeWithText("Automation").assertIsDisplayed()
        composeRule.onNodeWithText("Secret active (abcdef••••)").assertIsDisplayed()
        composeRule.onNodeWithText("Rotate").performClick()
        assertTrue(rotated)
        composeRule.onNodeWithText("Revoke").performClick()
        assertTrue(revoked)

        composeRule.onNodeWithText("View broadcast intent actions").performClick()
        composeRule.onNodeWithText("Automation broadcast intents").assertIsDisplayed()
        composeRule.onNodeWithText("Close").performClick()

        composeRule.onNodeWithContentDescription("Back").performClick()
        assertTrue(backClicked)
    }

    @Test
    fun `Settings summary helpers reflect live state changes`() {
        assertEquals(
            "Off · Shazam, Audile, Now Playing",
            musicRecognitionSummary(AppSettings(recognitionScrobblingEnabled = false)),
        )
        assertEquals(
            "On · 1 app · 15 min cooldown",
            musicRecognitionSummary(
                AppSettings(
                    recognitionScrobblingEnabled = true,
                    recognitionEnabledPackages = setOf(RecognitionCatalog.PKG_SHAZAM),
                    recognitionCooldownMinutes = 15,
                ),
            ),
        )
        assertEquals(
            "0 queued · Listener active",
            offlineQueueSummary(pendingCount = 0, failedCount = 0, listenerGranted = true, listenerBound = true),
        )
        assertEquals(
            "2 loves queued · Listener active",
            offlineQueueSummary(
                pendingCount = 0,
                failedCount = 0,
                listenerGranted = true,
                listenerBound = true,
                pendingLoveCount = 2,
            ),
        )
        assertEquals(
            "1 love queued · 1 needing attention · Listener active",
            offlineQueueSummary(
                pendingCount = 0,
                failedCount = 1,
                listenerGranted = true,
                listenerBound = true,
                pendingLoveCount = 1,
            ),
        )
        assertEquals(
            "3 queued · 2 loves · 1 needing attention · Listener disconnected",
            offlineQueueSummary(
                pendingCount = 3,
                failedCount = 1,
                listenerGranted = true,
                listenerBound = false,
                pendingLoveCount = 2,
            ),
        )
        assertEquals(
            "2 loves queued · 0 needing attention · Listener active",
            offlineQueueSummary(
                pendingCount = 0,
                failedCount = 0,
                listenerGranted = true,
                listenerBound = true,
                pendingLoveCount = 2,
                includeZeroFailed = true,
            ),
        )
        assertEquals(
            "3 queued · 2 needing attention · Listener disconnected",
            offlineQueueSummary(pendingCount = 3, failedCount = 2, listenerGranted = true, listenerBound = false),
        )
        assertEquals(
            "Off",
            automationSummary(AppSettings(automationIntentsEnabled = false), null),
        )
        assertEquals(
            "On · No secret required",
            automationSummary(
                AppSettings(automationIntentsEnabled = true, automationRequireSecret = false),
                null,
            ),
        )
        assertEquals(
            "Direct (None)",
            networkProxySummary(AppSettings(proxyType = AppSettings.PROXY_NONE)),
        )
        assertEquals(
            "SOCKS5 · 127.0.0.1:9050",
            networkProxySummary(
                AppSettings(
                    proxyType = AppSettings.PROXY_SOCKS,
                    proxyHost = "127.0.0.1",
                    proxyPort = 9050,
                ),
            ),
        )
    }
}
