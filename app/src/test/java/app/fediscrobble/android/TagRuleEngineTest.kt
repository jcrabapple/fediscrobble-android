package app.fediscrobble.android

import app.fediscrobble.android.data.local.RegexTagRuleEntity
import app.fediscrobble.android.data.local.SimpleTagRuleEntity
import app.fediscrobble.android.scrobble.RegexValidationResult
import app.fediscrobble.android.scrobble.TagRuleEngine
import app.fediscrobble.android.scrobble.TagRulesCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TagRuleEngineTest {

    @Test
    fun `pipeline executes YouTube cleanup then ordered regex rules then simple rules`() {
        val regexRules = listOf(
            RegexTagRuleEntity(
                id = 1,
                name = "Strip Remastered",
                pattern = """\s*\((?:[0-9]{4}\s*)?Remaster(?:ed)?\)""",
                replacement = "",
                applyToTrack = true,
                orderIndex = 0,
                enabled = true,
            ),
            RegexTagRuleEntity(
                id = 2,
                name = "Spotify live suffix",
                pattern = """\s+-\s+Live at .*$""",
                replacement = "",
                applyToTrack = true,
                packageFilter = "com.spotify.music",
                orderIndex = 1,
                enabled = true,
            ),
        )
        val simpleRules = listOf(
            SimpleTagRuleEntity(
                id = 1,
                origArtistNormalized = "radiohead",
                origTrackNormalized = "karma police",
                origAlbumNormalized = "ok computer oknotok",
                origArtist = "Radiohead",
                origTrack = "Karma Police",
                origAlbum = "OK Computer OKNOTOK",
                newArtist = "Radiohead",
                newTrack = "Karma Police",
                newAlbum = "OK Computer",
                enabled = true,
            )
        )

        val result = TagRuleEngine.applyPipeline(
            artist = "Radiohead - Topic",
            track = "Karma Police (2017 Remastered) (Official Audio)",
            album = "OK Computer OKNOTOK",
            packageName = "com.google.android.apps.youtube.music",
            cleanYouTubeTags = true,
            regexRules = regexRules,
            simpleRules = simpleRules,
        )

        assertEquals("Radiohead", result.artist)
        assertEquals("Karma Police", result.track)
        assertEquals("OK Computer", result.album)

        // Package-scoped rule applies to Spotify but not YouTube Music
        val spotifyLive = TagRuleEngine.applyPipeline(
            artist = "Portishead",
            track = "Glory Box - Live at Roseland",
            album = "Roseland NYC Live",
            packageName = "com.spotify.music",
            cleanYouTubeTags = false,
            regexRules = regexRules,
            simpleRules = emptyList(),
        )
        assertEquals("Glory Box", spotifyLive.track)

        val ytmLive = TagRuleEngine.applyPipeline(
            artist = "Portishead",
            track = "Glory Box - Live at Roseland",
            album = "Roseland NYC Live",
            packageName = "com.google.android.apps.youtube.music",
            cleanYouTubeTags = false,
            regexRules = regexRules,
            simpleRules = emptyList(),
        )
        assertEquals("Glory Box - Live at Roseland", ytmLive.track)
    }

    @Test
    fun `validateRegexRule rejects empty patterns, syntax errors, oversized patterns, and bad group refs`() {
        assertTrue(TagRuleEngine.validateRegexRule("", "") is RegexValidationResult.Invalid)
        assertTrue(TagRuleEngine.validateRegexRule("[unclosed", "") is RegexValidationResult.Invalid)
        assertTrue(TagRuleEngine.validateRegexRule("a".repeat(201), "") is RegexValidationResult.Invalid)
        assertTrue(TagRuleEngine.validateRegexRule("(foo)", "$2") is RegexValidationResult.Invalid)
        assertTrue(TagRuleEngine.validateRegexRule("(foo)", "\${missing}") is RegexValidationResult.Invalid)
        assertTrue(TagRuleEngine.validateRegexRule("(foo)", "bar\\") is RegexValidationResult.Invalid)

        assertEquals(
            RegexValidationResult.Valid,
            TagRuleEngine.validateRegexRule("""\((?:[0-9]{4}\s*)?Remaster(?:ed)?\)""", ""),
        )
        assertEquals(
            RegexValidationResult.Valid,
            TagRuleEngine.validateRegexRule("""(.+)\s+-\s+(.+)""", "$1"),
        )
    }

    @Test
    fun `catastrophic backtracking regex times out safely without blocking`() {
        val evilRule = RegexTagRuleEntity(
            id = 99,
            name = "Evil backtracking",
            pattern = """(a+)+b""",
            replacement = "",
            applyToTrack = true,
            enabled = true,
        )
        val evilInput = "a".repeat(35) + "!"
        val start = System.currentTimeMillis()
        val result = TagRuleEngine.applySingleRegexSafe(evilInput, evilRule, timeoutMs = 20L)
        val elapsed = System.currentTimeMillis() - start

        // Should skip the timed-out rule and return original input promptly
        assertEquals(evilInput, result)
        assertTrue("Expected fast timeout, took ${elapsed}ms", elapsed < 2_000L)
    }

    @Test
    fun `JSON export and import round-trips simple and regex rules preserving order and package filters`() {
        val simple = listOf(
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
                enabled = true,
            )
        )
        val regex = listOf(
            RegexTagRuleEntity(
                id = 10,
                name = "Rule A",
                pattern = """\s*\(Remastered\)""",
                replacement = "",
                applyToTrack = true,
                applyToArtist = false,
                applyToAlbum = true,
                caseSensitive = true,
                packageFilter = "com.spotify.music",
                enabled = true,
                orderIndex = 0,
            ),
            RegexTagRuleEntity(
                id = 11,
                name = "Rule B",
                pattern = """\s*-\s*Live$""",
                replacement = "",
                applyToTrack = true,
                packageFilter = null,
                enabled = false,
                orderIndex = 1,
            ),
        )

        val exported = TagRulesCodec.exportToJson(simple, regex)
        val imported = TagRulesCodec.importFromJson(exported)

        assertEquals(0, imported.skippedInvalidCount)
        assertEquals(1, imported.simpleRules.size)
        assertEquals("Björk", imported.simpleRules.first().newArtist)
        assertEquals(2, imported.regexRules.size)
        assertEquals("Rule A", imported.regexRules[0].name)
        assertEquals("com.spotify.music", imported.regexRules[0].packageFilter)
        assertEquals(true, imported.regexRules[0].caseSensitive)
        assertEquals(true, imported.regexRules[0].applyToAlbum)
        assertEquals(0, imported.regexRules[0].orderIndex)
        assertEquals("Rule B", imported.regexRules[1].name)
        assertEquals(null, imported.regexRules[1].packageFilter)
        assertEquals(false, imported.regexRules[1].enabled)
        assertEquals(1, imported.regexRules[1].orderIndex)
    }

    @Test
    fun `extractMode captures named groups across artist, track, album, and albumArtist`() {
        val splitPreset = TagRuleEngine.STARTER_PRESETS.first { it.id == "split_artist_track" }
        val splitRule = RegexTagRuleEntity(
            id = 1,
            name = splitPreset.title,
            pattern = splitPreset.pattern,
            replacement = splitPreset.replacement,
            extractMode = splitPreset.extractMode,
            extractSourceField = splitPreset.extractSourceField,
            orderIndex = 0,
            enabled = true,
        )
        val combinedRule = RegexTagRuleEntity(
            id = 2,
            name = "Extract album and albumArtist",
            pattern = """^(?<albumArtist>.+?)\s+—\s+(?<track>.+?)\s+\[(?<album>.+?)\]$""",
            replacement = "",
            extractMode = true,
            extractSourceField = TagRuleEngine.SOURCE_COMBINED,
            orderIndex = 1,
            enabled = true,
        )

        val splitRes = TagRuleEngine.applyPipeline(
            artist = "Unknown Stream",
            track = "Boards of Canada - Roygbiv",
            album = "",
            packageName = "org.videolan.vlc",
            cleanYouTubeTags = false,
            regexRules = listOf(splitRule),
            simpleRules = emptyList(),
        )
        assertEquals("Boards of Canada", splitRes.artist)
        assertEquals("Roygbiv", splitRes.track)

        val combinedRes = TagRuleEngine.applyPipeline(
            artist = "Various Artists",
            track = "Clipper [Tri Repetae]",
            album = "",
            packageName = "com.spotify.music",
            cleanYouTubeTags = false,
            regexRules = listOf(combinedRule),
            simpleRules = emptyList(),
        )
        assertEquals("Various Artists", combinedRes.albumArtist)
        assertEquals("Clipper", combinedRes.track)
        assertEquals("Tri Repetae", combinedRes.album)
    }

    @Test
    fun `validateRegexRule rejects nested quantifier ReDoS patterns, quantified alternations, lookbehinds, and backreferences`() {
        assertTrue(TagRuleEngine.validateRegexRule("(a+)+", "") is RegexValidationResult.Invalid)
        assertTrue(TagRuleEngine.validateRegexRule("([a-zA-Z]+)*", "") is RegexValidationResult.Invalid)
        assertTrue(TagRuleEngine.validateRegexRule("(a|aa)+b", "") is RegexValidationResult.Invalid)
        assertTrue(TagRuleEngine.validateRegexRule("(a|a)*x", "") is RegexValidationResult.Invalid)
        assertTrue(TagRuleEngine.validateRegexRule("(a|a?)*b", "") is RegexValidationResult.Invalid)
        assertTrue(TagRuleEngine.validateRegexRule("(ab|a|b)*c", "") is RegexValidationResult.Invalid)
        assertTrue(TagRuleEngine.validateRegexRule("(?<=foo)bar", "") is RegexValidationResult.Invalid)
        assertTrue(TagRuleEngine.validateRegexRule("""(\w+)\1""", "") is RegexValidationResult.Invalid)
        for (preset in TagRuleEngine.STARTER_PRESETS) {
            assertEquals(
                "Starter preset ${preset.id} should be valid",
                RegexValidationResult.Valid,
                TagRuleEngine.validateRegexRule(
                    pattern = preset.pattern,
                    replacement = preset.replacement,
                    extractMode = preset.extractMode,
                    extractSourceField = preset.extractSourceField,
                ),
            )
        }
        assertTrue(
            TagRuleEngine.validateRegexRule(
                pattern = "^(.+)$",
                replacement = "",
                extractMode = true,
                extractSourceField = TagRuleEngine.SOURCE_TRACK,
            ) is RegexValidationResult.Invalid
        )
        assertEquals(
            RegexValidationResult.Valid,
            TagRuleEngine.validateRegexRule(
                pattern = """^(?<artist>.+?)\s+-\s+(?<track>.+)$""",
                replacement = "",
                extractMode = true,
                extractSourceField = TagRuleEngine.SOURCE_TRACK,
            )
        )
    }

    @Test
    fun `applyPipelineDetailed tracks fetchAlbumRequested for matching extract and replace rules`() {
        val splitRule = RegexTagRuleEntity(
            id = 1,
            name = "Split Artist - Track",
            pattern = """^(?<artist>.+?)\s+-\s+(?<track>.+)$""",
            replacement = "",
            extractMode = true,
            extractSourceField = TagRuleEngine.SOURCE_TRACK,
            orderIndex = 0,
            enabled = true,
            fetchAlbum = true,
        )
        val clearJunkAlbumRule = RegexTagRuleEntity(
            id = 2,
            name = "Clear YouTube album",
            pattern = """^YouTube$""",
            replacement = "",
            applyToTrack = false,
            applyToArtist = false,
            applyToAlbum = true,
            orderIndex = 1,
            enabled = true,
            fetchAlbum = true,
        )

        val matchedExtract = TagRuleEngine.applyPipelineDetailed(
            artist = "Radio Stream",
            track = "Boards of Canada - Roygbiv",
            album = "",
            packageName = "org.videolan.vlc",
            cleanYouTubeTags = false,
            regexRules = listOf(splitRule),
            simpleRules = emptyList(),
        )
        assertTrue(matchedExtract.fetchAlbumRequested)
        assertEquals("Boards of Canada", matchedExtract.cleaned.artist)
        assertEquals("Roygbiv", matchedExtract.cleaned.track)

        val matchedReplace = TagRuleEngine.applyPipelineDetailed(
            artist = "Radiohead",
            track = "Let Down",
            album = "YouTube",
            packageName = "com.google.android.youtube",
            cleanYouTubeTags = false,
            regexRules = listOf(clearJunkAlbumRule),
            simpleRules = emptyList(),
        )
        assertTrue(matchedReplace.fetchAlbumRequested)
        assertEquals("", matchedReplace.cleaned.album)

        val unmatched = TagRuleEngine.applyPipelineDetailed(
            artist = "Radiohead",
            track = "Let Down",
            album = "OK Computer",
            packageName = "com.spotify.music",
            cleanYouTubeTags = false,
            regexRules = listOf(splitRule, clearJunkAlbumRule),
            simpleRules = emptyList(),
        )
        assertFalse(unmatched.fetchAlbumRequested)
    }
}
