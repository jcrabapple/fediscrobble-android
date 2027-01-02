package app.fediscrobble.android

import app.fediscrobble.android.data.local.RegexTagRuleEntity
import app.fediscrobble.android.scrobble.FirstArtistExtractor
import app.fediscrobble.android.scrobble.FirstArtistMatchSource
import app.fediscrobble.android.scrobble.MediaSnapshot
import app.fediscrobble.android.scrobble.ScrobbleTracker
import app.fediscrobble.android.scrobble.TagRuleEngine
import app.fediscrobble.android.scrobble.TrackerConfig
import app.fediscrobble.android.scrobble.TrackerEffect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FirstArtistExtractorTest {

    @Test
    fun `bundled allowlist loads offline and preserves classic delimiter bands`() {
        val extractor = FirstArtistExtractor.default
        assertTrue("Bundled MusicBrainz allowlist should be non-empty", extractor.bundledAllowlistSize > 100)

        val simon = extractor.extract("Simon & Garfunkel")
        assertEquals("Simon & Garfunkel", simon.artist)
        assertFalse(simon.changed)
        assertEquals(FirstArtistMatchSource.BUNDLED_ALLOWLIST, simon.matchSource)

        val simonAnd = extractor.extract("Simon and Garfunkel")
        assertEquals("Simon and Garfunkel", simonAnd.artist)
        assertFalse(simonAnd.changed)
        assertEquals(FirstArtistMatchSource.BUNDLED_ALLOWLIST, simonAnd.matchSource)

        val tyler = extractor.extract("Tyler, The Creator")
        assertEquals("Tyler, The Creator", tyler.artist)
        assertFalse(tyler.changed)
        assertEquals(FirstArtistMatchSource.BUNDLED_ALLOWLIST, tyler.matchSource)

        val ewf = extractor.extract("Earth, Wind & Fire")
        assertEquals("Earth, Wind & Fire", ewf.artist)
        assertFalse(ewf.changed)
        assertEquals(FirstArtistMatchSource.BUNDLED_ALLOWLIST, ewf.matchSource)

        val csn = extractor.extract("Crosby, Stills & Nash")
        assertEquals("Crosby, Stills & Nash", csn.artist)
        assertFalse(csn.changed)
        assertEquals(FirstArtistMatchSource.BUNDLED_ALLOWLIST, csn.matchSource)
    }

    @Test
    fun `longest-prefix matching preserves allowlisted band before trailing collaborators`() {
        val extractor = FirstArtistExtractor.default

        val simonCollab = extractor.extract("Simon & Garfunkel, Art Garfunkel")
        assertEquals("Simon & Garfunkel", simonCollab.artist)
        assertTrue(simonCollab.changed)
        assertEquals(FirstArtistMatchSource.BUNDLED_ALLOWLIST, simonCollab.matchSource)

        val csnCollab = extractor.extract("Crosby, Stills, Nash & Young, Neil Young")
        assertEquals("Crosby, Stills, Nash & Young", csnCollab.artist)
        assertTrue(csnCollab.changed)
        assertEquals(FirstArtistMatchSource.BUNDLED_ALLOWLIST, csnCollab.matchSource)

        val tylerFeat = extractor.extract("Tyler, The Creator feat. Kali Uchis")
        assertEquals("Tyler, The Creator", tylerFeat.artist)
        assertTrue(tylerFeat.changed)
        assertEquals(FirstArtistMatchSource.BUNDLED_ALLOWLIST, tylerFeat.matchSource)
    }

    @Test
    fun `multi-artist strings split on commas, feat, ampersands, and localized YouTube Music conjunctions`() {
        val extractor = FirstArtistExtractor.default

        val commaSplit = extractor.extract("Kendrick Lamar, SZA")
        assertEquals("Kendrick Lamar", commaSplit.artist)
        assertTrue(commaSplit.changed)
        assertEquals(FirstArtistMatchSource.SPLIT_DELIMITER, commaSplit.matchSource)

        val featSplit = extractor.extract("Kendrick Lamar feat. SZA")
        assertEquals("Kendrick Lamar", featSplit.artist)
        assertEquals(FirstArtistMatchSource.SPLIT_DELIMITER, featSplit.matchSource)

        // Localized YouTube Music conjunctions
        assertEquals("Rosalía", extractor.extract("Rosalía y Rauw Alejandro").artist)
        assertEquals("Stromae", extractor.extract("Stromae et Pomme").artist)
        assertEquals("Rammstein", extractor.extract("Rammstein und Lindemann").artist)
        assertEquals("Кино", extractor.extract("Кино и Виктор Цой").artist)
        assertEquals("YOASOBI", extractor.extract("YOASOBI と Ayase").artist)
        assertEquals("YOASOBI", extractor.extract("YOASOBI、Ayase").artist)

        // Spaced slash splits, unspaced slash (AC/DC) stays intact
        assertEquals("Artist A", extractor.extract("Artist A / Artist B").artist)
        assertEquals("AC/DC", extractor.extract("AC/DC").artist)
    }

    @Test
    fun `user exceptions protect custom bands including ampersand normalization and longest-prefix matching`() {
        val extractor = FirstArtistExtractor.default
        val customBand = "Nova & The Asteroids"

        // Without exception it splits
        val before = extractor.extract(customBand)
        assertEquals("Nova", before.artist)
        assertEquals(FirstArtistMatchSource.SPLIT_DELIMITER, before.matchSource)

        // With exception it is preserved, including "and" variant and trailing guest
        val exact = extractor.extract(customBand, userExceptions = listOf(customBand))
        assertEquals(customBand, exact.artist)
        assertFalse(exact.changed)
        assertEquals(FirstArtistMatchSource.USER_EXCEPTION, exact.matchSource)

        val andVariant = extractor.extract("Nova and The Asteroids, Guest DJ", userExceptions = listOf(customBand))
        assertEquals("Nova and The Asteroids", andVariant.artist)
        assertTrue(andVariant.changed)
        assertEquals(FirstArtistMatchSource.USER_EXCEPTION, andVariant.matchSource)
    }

    @Test
    fun `TagRuleEngine runs first-artist extraction only for enabled packages, syncs matching albumArtist, and runs before regex rules`() {
        val regexRule = RegexTagRuleEntity(
            id = 1,
            name = "Uppercase Kendrick",
            pattern = """^Kendrick Lamar$""",
            replacement = "KENDRICK LAMAR",
            applyToArtist = true,
            applyToTrack = false,
            orderIndex = 0,
            enabled = true,
        )

        // Enabled package: extracts first artist, syncs matching albumArtist, then regex runs on extracted artist
        val enabledResult = TagRuleEngine.applyPipeline(
            artist = "Kendrick Lamar, SZA",
            track = "All The Stars",
            album = "Black Panther",
            albumArtist = "Kendrick Lamar, SZA",
            packageName = "com.spotify.music",
            cleanYouTubeTags = false,
            regexRules = listOf(regexRule),
            simpleRules = emptyList(),
            extractFirstArtistPackages = setOf("com.spotify.music"),
        )
        assertEquals("KENDRICK LAMAR", enabledResult.artist)
        assertEquals("Kendrick Lamar", enabledResult.albumArtist)

        // Enabled package with different albumArtist: albumArtist is NOT overwritten
        val diffAlbumArtist = TagRuleEngine.applyPipeline(
            artist = "Kendrick Lamar, SZA",
            track = "All The Stars",
            album = "Black Panther The Album",
            albumArtist = "Various Artists",
            packageName = "com.spotify.music",
            cleanYouTubeTags = false,
            regexRules = emptyList(),
            simpleRules = emptyList(),
            extractFirstArtistPackages = setOf("com.spotify.music"),
        )
        assertEquals("Kendrick Lamar", diffAlbumArtist.artist)
        assertEquals("Various Artists", diffAlbumArtist.albumArtist)

        // Non-enabled package: bypasses first-artist extraction completely
        val bypassed = TagRuleEngine.applyPipeline(
            artist = "Kendrick Lamar, SZA",
            track = "All The Stars",
            album = "Black Panther",
            albumArtist = "Kendrick Lamar, SZA",
            packageName = "com.aspiro.tidal",
            cleanYouTubeTags = false,
            regexRules = emptyList(),
            simpleRules = emptyList(),
            extractFirstArtistPackages = setOf("com.spotify.music"),
        )
        assertEquals("Kendrick Lamar, SZA", bypassed.artist)
        assertEquals("Kendrick Lamar, SZA", bypassed.albumArtist)
    }

    @Test
    fun `ScrobbleTracker extracts first artist and syncs albumArtist on enabled apps while bypassing unselected apps`() {
        var nowMs = 10_000L
        val tracker = ScrobbleTracker(clockMs = { nowMs })
        val config = TrackerConfig(
            thresholdPercent = 50,
            extractFirstArtistPackages = setOf("com.spotify.music"),
            firstArtistExceptions = listOf("Indie, Band"),
        )

        val spotifySnapshot = MediaSnapshot(
            packageName = "com.spotify.music",
            appName = "Spotify",
            artist = "Kendrick Lamar, SZA",
            track = "All The Stars",
            album = "Black Panther",
            durationMs = 200_000L,
            albumArtist = "Kendrick Lamar, SZA",
        )
        tracker.updatePlayback(spotifySnapshot, isPlaying = true, positionMs = 0L, config = config)
        nowMs += 110_000L
        val effects = tracker.tick(config)
        val commit = effects.filterIsInstance<TrackerEffect.CommitScrobble>().single()
        assertEquals("Kendrick Lamar", commit.artist)
        assertEquals("Kendrick Lamar", commit.albumArtist)

        // Non-enabled app bypasses extraction
        val tidalSnapshot = MediaSnapshot(
            packageName = "com.aspiro.tidal",
            appName = "Tidal",
            artist = "Kendrick Lamar, SZA",
            track = "Luther",
            album = "GNX",
            durationMs = 200_000L,
            albumArtist = "Kendrick Lamar, SZA",
        )
        tracker.updatePlayback(tidalSnapshot, isPlaying = true, positionMs = 0L, config = config)
        nowMs += 110_000L
        val tidalEffects = tracker.tick(config)
        val tidalCommit = tidalEffects.filterIsInstance<TrackerEffect.CommitScrobble>().single()
        assertEquals("Kendrick Lamar, SZA", tidalCommit.artist)
        assertEquals("Kendrick Lamar, SZA", tidalCommit.albumArtist)
    }
}
