package app.fediscrobble.android

import app.fediscrobble.android.scrobble.MediaMetadataCleaner
import org.junit.Assert.assertEquals
import org.junit.Test

class MediaMetadataCleanerTest {

    @Test
    fun `preserves clean metadata regardless of flag`() {
        val cleaned = MediaMetadataCleaner.clean(
            artist = "  The Cure ",
            track = " Just Like Heaven ",
            album = " Kiss Me, Kiss Me, Kiss Me ",
            cleanYouTubeTags = true,
        )
        assertEquals("The Cure", cleaned.artist)
        assertEquals("Just Like Heaven", cleaned.track)
        assertEquals("Kiss Me, Kiss Me, Kiss Me", cleaned.album)

        val untouched = MediaMetadataCleaner.clean(
            artist = "The Cure",
            track = "Just Like Heaven",
            album = "Kiss Me, Kiss Me, Kiss Me",
            cleanYouTubeTags = false,
        )
        assertEquals(cleaned, untouched)
    }

    @Test
    fun `strips YouTube Topic artist suffix and video noise when enabled`() {
        val topicAndVideo = MediaMetadataCleaner.clean(
            artist = "Charli XCX - Topic",
            track = "360 (Official Video)",
            album = "BRAT",
            cleanYouTubeTags = true,
        )
        assertEquals("Charli XCX", topicAndVideo.artist)
        assertEquals("360", topicAndVideo.track)
        assertEquals("BRAT", topicAndVideo.album)

        val officialAudio = MediaMetadataCleaner.clean(
            artist = "Kate Bush",
            track = "Running Up That Hill [Official Audio]",
            album = "Hounds of Love",
            cleanYouTubeTags = true,
        )
        assertEquals("Running Up That Hill", officialAudio.track)

        val lyrics = MediaMetadataCleaner.clean(
            artist = "Chappell Roan",
            track = "Good Luck, Babe! (Lyric Video)",
            album = "",
            cleanYouTubeTags = true,
        )
        assertEquals("Good Luck, Babe!", lyrics.track)
    }

    @Test
    fun `preserves meaningful edition or remix suffixes when cleaning YouTube tags`() {
        val live = MediaMetadataCleaner.clean(
            artist = "Talking Heads",
            track = "Once in a Lifetime (Live)",
            album = "Stop Making Sense",
            cleanYouTubeTags = true,
        )
        assertEquals("Once in a Lifetime (Live)", live.track)

        val remix = MediaMetadataCleaner.clean(
            artist = "Jamie xx",
            track = "Loud Places (Special Request Remix)",
            album = "In Colour",
            cleanYouTubeTags = true,
        )
        assertEquals("Loud Places (Special Request Remix)", remix.track)
    }

    @Test
    fun `leaves YouTube suffixes intact when cleaning is disabled`() {
        val raw = MediaMetadataCleaner.clean(
            artist = "Charli XCX - Topic",
            track = "360 (Official Video)",
            album = "BRAT",
            cleanYouTubeTags = false,
        )
        assertEquals("Charli XCX - Topic", raw.artist)
        assertEquals("360 (Official Video)", raw.track)
    }

    @Test
    fun `strips Spotify Smart Shuffle artist suffixes when enabled without altering normal artists`() {
        val recommended = MediaMetadataCleaner.clean(
            artist = "Boards of Canada • Smart Shuffle",
            track = "Roygbiv",
            album = "Music Has the Right to Children",
            cleanYouTubeTags = false,
            albumArtist = "Boards of Canada • Recommended",
            cleanSpotifySmartShuffle = true,
        )
        assertEquals("Boards of Canada", recommended.artist)
        assertEquals("Boards of Canada", recommended.albumArtist)
        assertEquals("Roygbiv", recommended.track)

        val localized = MediaMetadataCleaner.clean(
            artist = "Kate Bush • Empfohlen",
            track = "Cloudbusting",
            album = "Hounds of Love",
            cleanYouTubeTags = true,
            cleanSpotifySmartShuffle = true,
        )
        assertEquals("Kate Bush", localized.artist)

        val normalArtistWithBullets = MediaMetadataCleaner.clean(
            artist = "M•A•R•R•S",
            track = "Pump Up the Volume",
            album = "Single",
            cleanYouTubeTags = true,
            cleanSpotifySmartShuffle = true,
        )
        assertEquals("M•A•R•R•S", normalArtistWithBullets.artist)

        val normalArtist = MediaMetadataCleaner.clean(
            artist = "The Cure",
            track = "Just Like Heaven",
            album = "Kiss Me, Kiss Me, Kiss Me",
            cleanYouTubeTags = true,
            cleanSpotifySmartShuffle = true,
        )
        assertEquals("The Cure", normalArtist.artist)
    }

    @Test
    fun `leaves Spotify Smart Shuffle suffix intact when Smart Shuffle cleanup is disabled`() {
        val raw = MediaMetadataCleaner.clean(
            artist = "Boards of Canada • Smart Shuffle",
            track = "Roygbiv",
            album = "Music Has the Right to Children",
            cleanYouTubeTags = true,
            cleanSpotifySmartShuffle = false,
        )
        assertEquals("Boards of Canada • Smart Shuffle", raw.artist)
    }
}
