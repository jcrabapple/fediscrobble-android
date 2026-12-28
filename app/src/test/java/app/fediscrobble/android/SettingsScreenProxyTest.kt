package app.fediscrobble.android

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.fediscrobble.android.data.AppSettings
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
class SettingsScreenProxyTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `SOCKS5 mode hides proxy username and password fields and notes OkHttp limitation`() {
        var savedTuple: List<Any>? = null

        composeRule.setContent {
            FediScrobbleTheme {
                SettingsScreen(
                    settings = AppSettings(
                        proxyType = AppSettings.PROXY_HTTP,
                        proxyHost = "127.0.0.1",
                        proxyPort = 8118,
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
                    proxyUsernamePreview = "alice",
                    proxyHasPassword = true,
                    onSaveProxySettings = { type, host, port, user, pass ->
                        savedTuple = listOf(type, host, port, user, pass)
                    },
                )
            }
        }

        composeRule.onNodeWithText("Username (optional)").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Password (saved — enter to replace)").performScrollTo().assertIsDisplayed()

        // Switch to SOCKS5: credential fields must vanish and OkHttp note must appear
        composeRule.onNodeWithText("SOCKS5").performScrollTo().performClick()
        composeRule.onNodeWithText("Username (optional)").assertDoesNotExist()
        composeRule.onNodeWithText("Password (saved — enter to replace)").assertDoesNotExist()
        composeRule.onNodeWithText(
            "SOCKS5 authentication is not supported by OkHttp; only unauthenticated SOCKS5 proxies can be used."
        ).performScrollTo().assertIsDisplayed()

        // Saving in SOCKS5 mode does not pass stale HTTP username/password
        composeRule.onNodeWithText("Save proxy").performScrollTo().performClick()
        assertEquals(listOf(AppSettings.PROXY_SOCKS, "127.0.0.1", 8118, "", ""), savedTuple)
    }
}
