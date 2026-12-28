package app.fediscrobble.android

import app.fediscrobble.android.data.AppSettings
import app.fediscrobble.android.scrobble.AutomationCommandProcessor
import app.fediscrobble.android.scrobble.AutomationResult
import app.fediscrobble.android.scrobble.AutomationTarget
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutomationIntentReceiverTest {

    private class RecordingTarget : AutomationTarget {
        val calls = mutableListOf<String>()
        override suspend fun setPaused(paused: Boolean) { calls += "paused=$paused" }
        override suspend fun setPrivateSession(enabled: Boolean) { calls += "private=$enabled" }
        override suspend fun setLoveCurrent(loved: Boolean) { calls += "love=$loved" }
        override fun skipCurrent() { calls += "skip" }
        override fun editCurrent(artist: String, track: String, album: String) {
            calls += "edit=$artist|$track|$album"
        }
        override fun syncNow() { calls += "sync" }
    }

    @Test
    fun `drops all commands when automation_intents_enabled is false`() = runTest {
        val target = RecordingTarget()
        val settings = AppSettings(automationIntentsEnabled = false)

        val res = AutomationCommandProcessor.process(
            action = AutomationCommandProcessor.ACTION_PAUSE,
            settings = settings,
            expectedSecret = null,
            providedSecret = null,
            target = target,
        )

        assertEquals(AutomationResult.IgnoredDisabled, res)
        assertTrue(target.calls.isEmpty())
    }

    @Test
    fun `rejects missing or mismatched secret when automation_require_secret is true`() = runTest {
        val target = RecordingTarget()
        val settings = AppSettings(
            automationIntentsEnabled = true,
            automationRequireSecret = true,
        )

        val missing = AutomationCommandProcessor.process(
            action = AutomationCommandProcessor.ACTION_LOVE_CURRENT,
            settings = settings,
            expectedSecret = "top_secret_hex_1234",
            providedSecret = null,
            target = target,
        )
        assertEquals(AutomationResult.RejectedBadSecret, missing)

        val wrong = AutomationCommandProcessor.process(
            action = AutomationCommandProcessor.ACTION_LOVE_CURRENT,
            settings = settings,
            expectedSecret = "top_secret_hex_1234",
            providedSecret = "wrong_secret",
            target = target,
        )
        assertEquals(AutomationResult.RejectedBadSecret, wrong)
        assertTrue(target.calls.isEmpty())

        val valid = AutomationCommandProcessor.process(
            action = AutomationCommandProcessor.ACTION_LOVE_CURRENT,
            settings = settings,
            expectedSecret = "top_secret_hex_1234",
            providedSecret = "top_secret_hex_1234",
            target = target,
        )
        assertEquals(AutomationResult.Executed(AutomationCommandProcessor.ACTION_LOVE_CURRENT), valid)
        assertEquals(listOf("love=true"), target.calls)
    }

    @Test
    fun `executes pause, resume, toggle_pause, private, skip, edit, and sync when authorized`() = runTest {
        val target = RecordingTarget()
        val settings = AppSettings(
            automationIntentsEnabled = true,
            automationRequireSecret = false,
            scrobblingPaused = false,
        )

        AutomationCommandProcessor.process(AutomationCommandProcessor.ACTION_PAUSE, settings, null, null, target = target)
        AutomationCommandProcessor.process(AutomationCommandProcessor.ACTION_RESUME, settings, null, null, target = target)
        AutomationCommandProcessor.process(AutomationCommandProcessor.ACTION_TOGGLE_PAUSE, settings, null, null, target = target)
        AutomationCommandProcessor.process(AutomationCommandProcessor.ACTION_PRIVATE_ON, settings, null, null, target = target)
        AutomationCommandProcessor.process(AutomationCommandProcessor.ACTION_PRIVATE_OFF, settings, null, null, target = target)
        AutomationCommandProcessor.process(AutomationCommandProcessor.ACTION_UNLOVE_CURRENT, settings, null, null, target = target)
        AutomationCommandProcessor.process(AutomationCommandProcessor.ACTION_SKIP_CURRENT, settings, null, null, target = target)
        AutomationCommandProcessor.process(AutomationCommandProcessor.ACTION_SYNC_NOW, settings, null, null, target = target)

        val badEdit = AutomationCommandProcessor.process(
            action = AutomationCommandProcessor.ACTION_EDIT_CURRENT,
            settings = settings,
            expectedSecret = null,
            providedSecret = null,
            extraArtist = "",
            extraTrack = "Roygbiv",
            target = target,
        )
        assertEquals(AutomationResult.RejectedInvalidArgs, badEdit)

        val goodEdit = AutomationCommandProcessor.process(
            action = AutomationCommandProcessor.ACTION_EDIT_CURRENT,
            settings = settings,
            expectedSecret = null,
            providedSecret = null,
            extraArtist = "Boards of Canada",
            extraTrack = "Roygbiv",
            extraAlbum = "MHTRTC",
            target = target,
        )
        assertEquals(AutomationResult.Executed(AutomationCommandProcessor.ACTION_EDIT_CURRENT), goodEdit)

        assertEquals(
            listOf(
                "paused=true",
                "paused=false",
                "paused=true",
                "private=true",
                "private=false",
                "love=false",
                "skip",
                "sync",
                "edit=Boards of Canada|Roygbiv|MHTRTC",
            ),
            target.calls,
        )
        assertFalse(AutomationCommandProcessor.constantTimeEquals("abc", "abd"))
    }
}
