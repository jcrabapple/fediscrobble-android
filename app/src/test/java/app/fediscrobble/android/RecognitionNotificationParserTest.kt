package app.fediscrobble.android

import app.fediscrobble.android.scrobble.RecognitionCatalog
import app.fediscrobble.android.scrobble.RecognitionDeduplicator
import app.fediscrobble.android.scrobble.RecognitionNotificationParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecognitionNotificationParserTest {

    @Test
    fun `parses Shazam, Audile, Ambient Music Mod, and Pixel Now Playing notifications`() {
        val shazam = RecognitionNotificationParser.parseFields(
            packageName = RecognitionCatalog.PKG_SHAZAM,
            title = "Midnight City",
            text = "by M83",
            postTimeMs = 1_700_000_000_000L,
        )
        assertNotNull(shazam)
        assertEquals("M83", shazam?.artist)
        assertEquals("Midnight City", shazam?.track)
        assertEquals("Shazam", shazam?.appName)

        val audile = RecognitionNotificationParser.parseFields(
            packageName = RecognitionCatalog.PKG_AUDILE,
            title = "Teardrop",
            text = "Massive Attack • Mezzanine",
            postTimeMs = 1_700_000_000_000L,
        )
        assertNotNull(audile)
        assertEquals("Massive Attack", audile?.artist)
        assertEquals("Teardrop", audile?.track)
        assertEquals("Mezzanine", audile?.album)
        assertEquals("Audile", audile?.appName)

        val ambient = RecognitionNotificationParser.parseFields(
            packageName = RecognitionCatalog.PKG_AMBIENT_MUSIC_MOD,
            title = "Roygbiv by Boards of Canada",
            text = "Tap to see song history",
            isOngoing = true,
            postTimeMs = 1_700_000_000_000L,
        )
        assertNotNull(ambient)
        assertEquals("Boards of Canada", ambient?.artist)
        assertEquals("Roygbiv", ambient?.track)

        val pixel = RecognitionNotificationParser.parseFields(
            packageName = RecognitionCatalog.PKG_PIXEL_NOW_PLAYING,
            title = "Everything In Its Right Place",
            text = "Radiohead",
            isOngoing = true,
            postTimeMs = 1_700_000_000_000L,
        )
        assertNotNull(pixel)
        assertEquals("Radiohead", pixel?.artist)
        assertEquals("Everything In Its Right Place", pixel?.track)
    }

    @Test
    fun `rejects non-music status prompts and unsupported packages`() {
        assertNull(
            RecognitionNotificationParser.parseFields(
                packageName = RecognitionCatalog.PKG_SHAZAM,
                title = "Auto Shazam is on",
                text = "Listening for music",
                isOngoing = true,
            )
        )
        assertNull(
            RecognitionNotificationParser.parseFields(
                packageName = RecognitionCatalog.PKG_AUDILE,
                title = "Listening...",
                text = "Tap to cancel",
                isOngoing = true,
            )
        )
        assertNull(
            RecognitionNotificationParser.parseFields(
                packageName = RecognitionCatalog.PKG_PIXEL_NOW_PLAYING,
                title = "Now Playing history",
                text = "Tap to see song history",
                isOngoing = true,
            )
        )
        assertNull(
            RecognitionNotificationParser.parseFields(
                packageName = "com.example.messaging",
                title = "Alice",
                text = "Hello by Adele",
            )
        )
    }

    @Test
    fun `deduplicator enforces configurable cooldown window`() {
        var clock = 1_700_000_000_000L
        val dedup = RecognitionDeduplicator { clock }

        assertTrue(dedup.shouldAccept("Radiohead", "Karma Police", cooldownMinutes = 30))
        // Duplicate 10 minutes later is suppressed
        clock += 10 * 60_000L
        assertFalse(dedup.shouldAccept("  radiohead ", "KARMA   POLICE", cooldownMinutes = 30))

        // After 30 minutes elapse, it is accepted again
        clock += 21 * 60_000L
        assertTrue(dedup.shouldAccept("Radiohead", "Karma Police", cooldownMinutes = 30))
    }
}
