package app.fediscrobble.android.scrobble

import app.fediscrobble.android.data.local.RegexTagRuleEntity
import app.fediscrobble.android.data.local.SimpleTagRuleEntity
import java.util.regex.Matcher
import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException

sealed interface RegexValidationResult {
    data object Valid : RegexValidationResult
    data class Invalid(val message: String) : RegexValidationResult
}

data class RegexStarterPreset(
    val id: String,
    val title: String,
    val description: String,
    val pattern: String,
    val replacement: String,
    val applyToTrack: Boolean,
    val applyToArtist: Boolean,
    val applyToAlbum: Boolean,
    val applyToAlbumArtist: Boolean = false,
    val extractMode: Boolean = false,
    val extractSourceField: String = "track",
    val blockAction: String? = null,
    val sampleArtist: String,
    val sampleTrack: String,
    val sampleAlbum: String = "",
)

data class RegexBlockMatch(
    val action: String,
    val ruleName: String,
)

data class PipelineTraceResult(
    val metadata: CleanedMetadata,
    val matchedRuleNames: List<String>,
    val blockMatch: RegexBlockMatch? = null,
    val fetchAlbumRequested: Boolean = false,
)

data class SamplePreviewResult(
    val artist: String,
    val track: String,
    val album: String,
    val albumArtist: String,
    val matchedRuleNames: List<String>,
    val blockedAction: String? = null,
    val blockedRuleName: String? = null,
    val fetchAlbumRequested: Boolean = false,
)

data class TagRulePipelineResult(
    val cleaned: CleanedMetadata,
    val matchedRuleNames: List<String>,
    val fetchAlbumRequested: Boolean = false,
    val blockMatch: RegexBlockMatch? = null,
)

object TagRuleEngine {
    const val MAX_FIELD_LENGTH = 300
    const val MAX_PATTERN_LENGTH = 200
    const val MAX_REPLACEMENT_LENGTH = 200
    private const val MAX_MATCHES_PER_RULE = 20
    private const val REGEX_TIMEOUT_MS = 50L
    private const val DEADLINE_CHECK_MASK = 0xFF

    const val SOURCE_TRACK = "track"
    const val SOURCE_ARTIST = "artist"
    const val SOURCE_ALBUM = "album"
    const val SOURCE_COMBINED = "combined"

    const val BLOCK_ACTION_NONE = "none"
    const val BLOCK_ACTION_SKIP_SCROBBLE = BlocklistEngine.ACTION_SKIP_SCROBBLE
    const val BLOCK_ACTION_SKIP_TRACK = BlocklistEngine.ACTION_SKIP_TRACK
    const val BLOCK_ACTION_MUTE_PLAYBACK = BlocklistEngine.ACTION_MUTE_PLAYBACK

    val VALID_EXTRACT_SOURCES = setOf(SOURCE_TRACK, SOURCE_ARTIST, SOURCE_ALBUM, SOURCE_COMBINED)
    val VALID_BLOCK_ACTIONS = setOf(BLOCK_ACTION_SKIP_SCROBBLE, BLOCK_ACTION_SKIP_TRACK, BLOCK_ACTION_MUTE_PLAYBACK)
    private val VALID_CAPTURE_NAMES = setOf("artist", "track", "album", "albumArtist")

    private val WHITESPACE_RE = Regex("""\s+""")
    private val NAMED_GROUP_DEF_RE = Regex("""\(\?<([a-zA-Z][a-zA-Z0-9]*)>""")
    private val BACKREFERENCE_RE = Regex("""(?<!\\)\\[1-9]""")

    val STARTER_PRESETS: List<RegexStarterPreset> = listOf(
        RegexStarterPreset(
            id = "strip_remastered",
            title = "Strip Remastered / Deluxe",
            description = "Removes edition tags like (2017 Remastered) or [Deluxe Edition] from track and album titles.",
            pattern = """\s*[\(\[]\s*(?:\d{4}\s+)?(?:remaster(?:ed)?|deluxe(?:\s+edition)?|expanded(?:\s+edition)?|bonus\s+track(?:\s+version)?)\s*[\)\]]""",
            replacement = "",
            applyToTrack = true,
            applyToArtist = false,
            applyToAlbum = true,
            sampleArtist = "Radiohead",
            sampleTrack = "Karma Police (2017 Remastered)",
            sampleAlbum = "OK Computer (Deluxe Edition)",
        ),
        RegexStarterPreset(
            id = "extract_first_artist",
            title = "Extract first artist (Legacy regex)",
            description = "Legacy regex rule without allowlist protection. Prefer the First artist tab for allowlisted extraction and album artist sync.",
            pattern = """\s*(?:,|feat\.?|ft\.?|&|with)\s+.+$""",
            replacement = "",
            applyToTrack = false,
            applyToArtist = true,
            applyToAlbum = false,
            sampleArtist = "Kendrick Lamar feat. SZA",
            sampleTrack = "All The Stars",
            sampleAlbum = "Black Panther",
        ),
        RegexStarterPreset(
            id = "split_artist_track",
            title = "Split Artist - Track",
            description = "Extracts artist and track when a radio stream or uploader puts \"Artist - Track\" into the title.",
            pattern = """^(?<artist>.+?)\s+[-—–]\s+(?<track>.+)$""",
            replacement = "",
            applyToTrack = true,
            applyToArtist = true,
            applyToAlbum = false,
            extractMode = true,
            extractSourceField = SOURCE_TRACK,
            sampleArtist = "Unknown Stream",
            sampleTrack = "Boards of Canada - Roygbiv",
            sampleAlbum = "",
        ),
        RegexStarterPreset(
            id = "block_sleep_ambient",
            title = "Mute sleep & ambient noise",
            description = "Mutes playback and skips scrobbling for rain sounds, white noise, and sleep tracks.",
            pattern = """\b(rain sounds|white noise|brown noise|pink noise|sleep sounds?)\b""",
            replacement = "",
            applyToTrack = true,
            applyToArtist = false,
            applyToAlbum = true,
            blockAction = BLOCK_ACTION_MUTE_PLAYBACK,
            sampleArtist = "Nature Sounds",
            sampleTrack = "Rain Sounds for Deep Sleep (10 Hours)",
            sampleAlbum = "Deep Sleep",
        ),
        RegexStarterPreset(
            id = "block_karaoke",
            title = "Skip karaoke versions",
            description = "Skips playback and scrobbling for karaoke and instrumental backing tracks.",
            pattern = """\b(karaoke|instrumental\s+version)\b""",
            replacement = "",
            applyToTrack = true,
            applyToArtist = false,
            applyToAlbum = false,
            blockAction = BLOCK_ACTION_SKIP_TRACK,
            sampleArtist = "Karaoke Studio",
            sampleTrack = "Bohemian Rhapsody (Karaoke Version)",
            sampleAlbum = "",
        ),
    )

    fun normalizeBlockAction(raw: String?): String? {
        val trimmed = raw?.trim()?.lowercase()?.takeIf { it.isNotEmpty() && it != BLOCK_ACTION_NONE }
        return trimmed?.takeIf { it in VALID_BLOCK_ACTIONS }
    }

    fun isBlockingRule(rule: RegexTagRuleEntity): Boolean =
        normalizeBlockAction(rule.blockAction) != null

    fun normalizeKeyPart(value: String): String =
        value.trim().replace(WHITESPACE_RE, " ").lowercase()

    fun validateRegexRule(
        pattern: String,
        replacement: String,
        caseSensitive: Boolean = false,
        extractMode: Boolean = false,
        extractSourceField: String = SOURCE_TRACK,
        blockAction: String? = null,
    ): RegexValidationResult {
        val trimmedBlock = blockAction?.trim()?.lowercase()?.takeIf { it.isNotEmpty() && it != BLOCK_ACTION_NONE }
        if (trimmedBlock != null && trimmedBlock !in VALID_BLOCK_ACTIONS) {
            return RegexValidationResult.Invalid("Select a valid block action.")
        }
        val isBlockMode = trimmedBlock != null

        if (pattern.isEmpty()) {
            return RegexValidationResult.Invalid("Search pattern cannot be empty.")
        }
        if (pattern.length > MAX_PATTERN_LENGTH) {
            return RegexValidationResult.Invalid("Search pattern must be $MAX_PATTERN_LENGTH characters or fewer.")
        }
        if (!isBlockMode && !extractMode && replacement.length > MAX_REPLACEMENT_LENGTH) {
            return RegexValidationResult.Invalid("Replacement must be $MAX_REPLACEMENT_LENGTH characters or fewer.")
        }
        if (!isBlockMode && extractMode && extractSourceField !in VALID_EXTRACT_SOURCES) {
            return RegexValidationResult.Invalid("Select a valid extraction source field.")
        }
        val redosError = checkStaticRedosRisk(pattern)
        if (redosError != null) {
            return RegexValidationResult.Invalid(redosError)
        }

        val flags = if (caseSensitive) 0 else Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE
        val compiled = try {
            Pattern.compile(pattern, flags)
        } catch (err: PatternSyntaxException) {
            return RegexValidationResult.Invalid(err.description ?: "Invalid regular expression syntax.")
        }

        if (isBlockMode) {
            return RegexValidationResult.Valid
        }

        val groupCount = compiled.matcher("").groupCount()
        val namedGroups = NAMED_GROUP_DEF_RE.findAll(pattern).map { it.groupValues[1] }.toSet()

        if (extractMode) {
            val usable = namedGroups.intersect(VALID_CAPTURE_NAMES)
            if (usable.isEmpty()) {
                return RegexValidationResult.Invalid(
                    "Add at least one named group, for example (?<track>...), so extraction has somewhere to put the result."
                )
            }
            return RegexValidationResult.Valid
        }

        val refError = validateReplacementReferences(replacement, groupCount, namedGroups)
        if (refError != null) {
            return RegexValidationResult.Invalid(refError)
        }

        try {
            val m = compiled.matcher("")
            val sb = StringBuffer()
            if (m.find()) {
                m.appendReplacement(sb, replacement)
            }
            m.appendTail(sb)
        } catch (err: IllegalArgumentException) {
            return RegexValidationResult.Invalid(err.message ?: "Invalid replacement reference.")
        } catch (err: IndexOutOfBoundsException) {
            return RegexValidationResult.Invalid(err.message ?: "Invalid capture group reference.")
        }

        return RegexValidationResult.Valid
    }

    /**
     * Static ReDoS guard run BEFORE Pattern.compile: rejects nested quantifiers like `(a+)+` or `([a-z]+)*`,
     * quantified groups containing alternation or optional branches like `(a|aa)+b` or `(a|a?)*b`,
     * backreferences, and lookbehinds.
     */
    internal fun checkStaticRedosRisk(pattern: String): String? {
        if (pattern.contains("(?<=") || pattern.contains("(?<!")) {
            return "Lookbehind assertions are not supported in cleanup rules."
        }
        if (BACKREFERENCE_RE.containsMatchIn(pattern)) {
            return "Backreferences such as \\1 are not supported in cleanup rules."
        }

        data class GroupState(
            var hasInnerQuantifier: Boolean = false,
            var hasAlternation: Boolean = false,
        )

        val stack = ArrayDeque<GroupState>()
        var inCharClass = false
        var i = 0
        while (i < pattern.length) {
            val ch = pattern[i]
            if (ch == '\\') {
                i += 2
                continue
            }
            if (inCharClass) {
                if (ch == ']') inCharClass = false
                i++
                continue
            }
            if (ch == '[') {
                inCharClass = true
                i++
                continue
            }
            if (ch == '(') {
                stack.addLast(GroupState())
                i++
                continue
            }
            if (ch == ')') {
                val state = if (stack.isNotEmpty()) stack.removeLast() else GroupState()
                val nextIdx = i + 1
                val hasOuterRepeat = nextIdx < pattern.length && isRepeatingQuantifierStart(pattern, nextIdx)
                if ((state.hasInnerQuantifier || state.hasAlternation) && hasOuterRepeat) {
                    return "This pattern can take too long to evaluate. Simplify repeated groups such as (a+)+ or (a|aa)+."
                }
                if (stack.isNotEmpty()) {
                    if (hasOuterRepeat || state.hasInnerQuantifier) {
                        stack.last().hasInnerQuantifier = true
                    }
                    if (state.hasAlternation && !hasOuterRepeat) {
                        stack.last().hasAlternation = true
                    }
                }
                i++
                continue
            }
            if (ch == '|' && stack.isNotEmpty()) {
                stack.last().hasAlternation = true
                i++
                continue
            }
            if ((ch == '+' || ch == '*' || ch == '?' || ch == '{') && stack.isNotEmpty()) {
                val isLazyOrPossessiveMarker = (ch == '?' || ch == '+') && i > 0 &&
                    (pattern[i - 1] == '*' || pattern[i - 1] == '+' || pattern[i - 1] == '?' || pattern[i - 1] == '}')
                val isGroupPrefix = ch == '?' && i > 0 && pattern[i - 1] == '('
                if (!isLazyOrPossessiveMarker && !isGroupPrefix) {
                    if (ch != '{' || isCurlyQuantifier(pattern, i)) {
                        stack.last().hasInnerQuantifier = true
                    }
                }
            }
            i++
        }
        return null
    }

    private fun isRepeatingQuantifierStart(pattern: String, index: Int): Boolean {
        return when (pattern[index]) {
            '+', '*' -> true
            '{' -> isCurlyRepeatingQuantifier(pattern, index)
            else -> false
        }
    }

    private fun isCurlyQuantifier(pattern: String, openIdx: Int): Boolean {
        val closeIdx = pattern.indexOf('}', startIndex = openIdx + 1)
        if (closeIdx == -1) return false
        val inner = pattern.substring(openIdx + 1, closeIdx)
        val commaIdx = inner.indexOf(',')
        if (commaIdx == -1) {
            return inner.toIntOrNull() != null
        }
        val minOk = inner.substring(0, commaIdx).trim().let { it.isEmpty() || it.toIntOrNull() != null }
        val maxPart = inner.substring(commaIdx + 1).trim()
        val maxOk = maxPart.isEmpty() || maxPart.toIntOrNull() != null
        return minOk && maxOk
    }

    private fun isCurlyRepeatingQuantifier(pattern: String, openIdx: Int): Boolean {
        val closeIdx = pattern.indexOf('}', startIndex = openIdx + 1)
        if (closeIdx == -1) return false
        val inner = pattern.substring(openIdx + 1, closeIdx)
        val commaIdx = inner.indexOf(',')
        if (commaIdx == -1) {
            val exact = inner.toIntOrNull() ?: return false
            return exact > 1
        }
        val maxPart = inner.substring(commaIdx + 1).trim()
        if (maxPart.isEmpty()) return true // {n,}
        val maxVal = maxPart.toIntOrNull() ?: return false
        return maxVal > 1
    }

    private fun validateReplacementReferences(
        replacement: String,
        groupCount: Int,
        namedGroups: Set<String>,
    ): String? {
        var i = 0
        while (i < replacement.length) {
            val ch = replacement[i]
            if (ch == '\\') {
                if (i == replacement.lastIndex) {
                    return "Replacement cannot end with a trailing backslash."
                }
                i += 2
                continue
            }
            if (ch == '$') {
                if (i == replacement.lastIndex) {
                    return "Replacement contains an incomplete group reference ($)."
                }
                val next = replacement[i + 1]
                if (next == '{') {
                    val close = replacement.indexOf('}', startIndex = i + 2)
                    if (close == -1) {
                        return "Unclosed named group reference in replacement."
                    }
                    val name = replacement.substring(i + 2, close)
                    if (name.isEmpty() || name !in namedGroups) {
                        return "Unknown named capture group \${$name}."
                    }
                    i = close + 1
                    continue
                } else if (next.isDigit()) {
                    var end = i + 1
                    var num = 0
                    while (end < replacement.length && replacement[end].isDigit()) {
                        val nextNum = num * 10 + (replacement[end] - '0')
                        if (nextNum > groupCount && end > i + 1) {
                            break
                        }
                        num = nextNum
                        end++
                    }
                    if (num > groupCount) {
                        return "Capture group \$$num does not exist in pattern."
                    }
                    i = end
                    continue
                } else {
                    return "Invalid group reference \$$next in replacement (escape literal \$ as \\$)."
                }
            }
            i++
        }
        return null
    }

    fun applyPipeline(
        artist: String,
        track: String,
        album: String,
        packageName: String?,
        cleanYouTubeTags: Boolean,
        regexRules: List<RegexTagRuleEntity>,
        simpleRules: List<SimpleTagRuleEntity>,
        albumArtist: String = "",
        cleanSpotifySmartShuffle: Boolean = false,
        extractFirstArtistPackages: Set<String> = emptySet(),
        firstArtistExceptions: Collection<String> = emptyList(),
        firstArtistExceptionHashes: Set<Long>? = null,
        firstArtistExtractor: FirstArtistExtractor = FirstArtistExtractor.default,
    ): CleanedMetadata {
        return applyPipelineWithTrace(
            artist = artist,
            track = track,
            album = album,
            albumArtist = albumArtist,
            packageName = packageName,
            cleanYouTubeTags = cleanYouTubeTags,
            cleanSpotifySmartShuffle = cleanSpotifySmartShuffle,
            regexRules = regexRules,
            simpleRules = simpleRules,
            extractFirstArtistPackages = extractFirstArtistPackages,
            firstArtistExceptions = firstArtistExceptions,
            firstArtistExceptionHashes = firstArtistExceptionHashes,
            firstArtistExtractor = firstArtistExtractor,
        ).metadata
    }

    fun applyPipelineWithTrace(
        artist: String,
        track: String,
        album: String,
        albumArtist: String = "",
        packageName: String? = null,
        cleanYouTubeTags: Boolean = false,
        cleanSpotifySmartShuffle: Boolean = false,
        regexRules: List<RegexTagRuleEntity>,
        simpleRules: List<SimpleTagRuleEntity> = emptyList(),
        includeDisabled: Boolean = false,
        extractFirstArtistPackages: Set<String> = emptySet(),
        firstArtistExceptions: Collection<String> = emptyList(),
        firstArtistExceptionHashes: Set<Long>? = null,
        firstArtistExtractor: FirstArtistExtractor = FirstArtistExtractor.default,
    ): PipelineTraceResult {
        val base = MediaMetadataCleaner.clean(
            artist = artist,
            track = track,
            album = album,
            cleanYouTubeTags = cleanYouTubeTags,
            albumArtist = albumArtist,
            cleanSpotifySmartShuffle = cleanSpotifySmartShuffle,
        )

        var workingArtist = base.artist
        var workingTrack = base.track
        var workingAlbum = base.album
        var workingAlbumArtist = base.albumArtist
        val matchedRuleNames = mutableListOf<String>()
        var fetchAlbumRequested = false

        if (packageName != null &&
            packageName in extractFirstArtistPackages &&
            workingArtist.isNotBlank()
        ) {
            val originalArtist = workingArtist
            val extraction = if (firstArtistExceptionHashes != null) {
                firstArtistExtractor.extractWithHashes(originalArtist, firstArtistExceptionHashes)
            } else {
                firstArtistExtractor.extract(originalArtist, firstArtistExceptions)
            }
            if (extraction.artist.isNotBlank() && extraction.artist != originalArtist) {
                workingArtist = extraction.artist
                if (workingAlbumArtist.isNotBlank() &&
                    workingAlbumArtist.trim().equals(originalArtist.trim(), ignoreCase = true)
                ) {
                    workingAlbumArtist = extraction.artist
                }
                matchedRuleNames += "First artist"
            }
        }

        val orderedRegex = regexRules
            .asSequence()
            .filter { includeDisabled || it.enabled }
            .filter { packageName == null || it.packageFilter.isNullOrBlank() || it.packageFilter == packageName }
            .sortedBy { it.orderIndex }

        for (rule in orderedRegex) {
            val blockAction = normalizeBlockAction(rule.blockAction)
            if (blockAction != null) {
                val matched = (rule.applyToTrack && workingTrack.isNotBlank() && matchesSingleRegexSafe(workingTrack, rule)) ||
                    (rule.applyToArtist && workingArtist.isNotBlank() && matchesSingleRegexSafe(workingArtist, rule)) ||
                    (rule.applyToAlbum && workingAlbum.isNotBlank() && matchesSingleRegexSafe(workingAlbum, rule)) ||
                    (rule.applyToAlbumArtist && workingAlbumArtist.isNotBlank() && matchesSingleRegexSafe(workingAlbumArtist, rule))
                if (matched) {
                    if (rule.name.isNotBlank()) {
                        matchedRuleNames += rule.name
                    }
                    return PipelineTraceResult(
                        metadata = CleanedMetadata(
                            artist = clampField(workingArtist),
                            track = clampField(workingTrack),
                            album = clampField(workingAlbum),
                            albumArtist = clampField(workingAlbumArtist),
                        ),
                        matchedRuleNames = matchedRuleNames,
                        blockMatch = RegexBlockMatch(
                            action = blockAction,
                            ruleName = rule.name,
                        ),
                    )
                }
                continue
            }
            if (rule.extractMode) {
                val sourceInput = when (rule.extractSourceField) {
                    SOURCE_ARTIST -> workingArtist
                    SOURCE_ALBUM -> workingAlbum
                    SOURCE_COMBINED -> when {
                        workingArtist.isNotBlank() && workingTrack.isNotBlank() -> "$workingArtist — $workingTrack"
                        workingTrack.isNotBlank() -> workingTrack
                        else -> workingArtist
                    }
                    else -> workingTrack
                }
                val extracted = applyExtractionSafe(sourceInput, rule)
                if (extracted != null) {
                    var changed = false
                    extracted.artist?.takeIf { it.isNotBlank() }?.let {
                        workingArtist = it
                        changed = true
                    }
                    extracted.track?.takeIf { it.isNotBlank() }?.let {
                        workingTrack = it
                        changed = true
                    }
                    extracted.album?.let {
                        workingAlbum = it
                        changed = true
                    }
                    extracted.albumArtist?.let {
                        workingAlbumArtist = it
                        changed = true
                    }
                    if (changed) {
                        if (rule.name.isNotBlank()) {
                            matchedRuleNames += rule.name
                        }
                        if (rule.fetchAlbum) {
                            fetchAlbumRequested = true
                        }
                    }
                }
            } else {
                var ruleMatched = false
                if (rule.applyToTrack && workingTrack.isNotBlank()) {
                    val next = applySingleRegexSafe(workingTrack, rule)
                    if (next.isNotBlank() && next != workingTrack) {
                        workingTrack = next
                        ruleMatched = true
                    }
                }
                if (rule.applyToArtist && workingArtist.isNotBlank()) {
                    val next = applySingleRegexSafe(workingArtist, rule)
                    if (next.isNotBlank() && next != workingArtist) {
                        workingArtist = next
                        ruleMatched = true
                    }
                }
                if (rule.applyToAlbum && workingAlbum.isNotBlank()) {
                    val next = applySingleRegexSafe(workingAlbum, rule)
                    if (next != workingAlbum) {
                        workingAlbum = next
                        ruleMatched = true
                    }
                }
                if (rule.applyToAlbumArtist && workingAlbumArtist.isNotBlank()) {
                    val next = applySingleRegexSafe(workingAlbumArtist, rule)
                    if (next != workingAlbumArtist) {
                        workingAlbumArtist = next
                        ruleMatched = true
                    }
                }
                if (ruleMatched) {
                    if (rule.name.isNotBlank()) {
                        matchedRuleNames += rule.name
                    }
                    if (rule.fetchAlbum) {
                        fetchAlbumRequested = true
                    }
                }
            }
        }

        val matchedSimple = findMatchingSimpleRule(
            artist = workingArtist,
            track = workingTrack,
            album = workingAlbum,
            simpleRules = simpleRules,
        ) ?: findMatchingSimpleRule(
            artist = base.artist,
            track = base.track,
            album = base.album,
            simpleRules = simpleRules,
        )

        if (matchedSimple != null) {
            if (matchedSimple.newArtist.isNotBlank()) {
                workingArtist = matchedSimple.newArtist
            }
            if (matchedSimple.newTrack.isNotBlank()) {
                workingTrack = matchedSimple.newTrack
            }
            workingAlbum = matchedSimple.newAlbum
            matchedRuleNames += "Simple rule"
        }

        return PipelineTraceResult(
            metadata = CleanedMetadata(
                artist = clampField(workingArtist),
                track = clampField(workingTrack),
                album = clampField(workingAlbum),
                albumArtist = clampField(workingAlbumArtist),
            ),
            matchedRuleNames = matchedRuleNames,
            blockMatch = null,
            fetchAlbumRequested = fetchAlbumRequested,
        )
    }

    fun applyPipelineDetailed(
        artist: String,
        track: String,
        album: String,
        albumArtist: String = "",
        packageName: String? = null,
        cleanYouTubeTags: Boolean = false,
        cleanSpotifySmartShuffle: Boolean = false,
        regexRules: List<RegexTagRuleEntity>,
        simpleRules: List<SimpleTagRuleEntity> = emptyList(),
        includeDisabled: Boolean = false,
        extractFirstArtistPackages: Set<String> = emptySet(),
        firstArtistExceptions: Collection<String> = emptyList(),
        firstArtistExceptionHashes: Set<Long>? = null,
        firstArtistExtractor: FirstArtistExtractor = FirstArtistExtractor.default,
    ): TagRulePipelineResult {
        val result = applyPipelineWithTrace(
            artist = artist,
            track = track,
            album = album,
            albumArtist = albumArtist,
            packageName = packageName,
            cleanYouTubeTags = cleanYouTubeTags,
            cleanSpotifySmartShuffle = cleanSpotifySmartShuffle,
            regexRules = regexRules,
            simpleRules = simpleRules,
            includeDisabled = includeDisabled,
            extractFirstArtistPackages = extractFirstArtistPackages,
            firstArtistExceptions = firstArtistExceptions,
            firstArtistExceptionHashes = firstArtistExceptionHashes,
            firstArtistExtractor = firstArtistExtractor,
        )
        return TagRulePipelineResult(
            cleaned = result.metadata,
            matchedRuleNames = result.matchedRuleNames,
            fetchAlbumRequested = result.fetchAlbumRequested,
            blockMatch = result.blockMatch,
        )
    }

    fun previewPipelineOnSample(
        sampleArtist: String,
        sampleTrack: String,
        sampleAlbum: String = "",
        sampleAlbumArtist: String = "",
        regexRules: List<RegexTagRuleEntity>,
        packageName: String? = null,
        includeDisabled: Boolean = false,
    ): SamplePreviewResult {
        val result = applyPipelineWithTrace(
            artist = sampleArtist,
            track = sampleTrack,
            album = sampleAlbum,
            albumArtist = sampleAlbumArtist,
            packageName = packageName,
            cleanYouTubeTags = false,
            regexRules = regexRules,
            simpleRules = emptyList(),
            includeDisabled = includeDisabled,
        )
        return SamplePreviewResult(
            artist = result.metadata.artist,
            track = result.metadata.track,
            album = result.metadata.album,
            albumArtist = result.metadata.albumArtist,
            matchedRuleNames = result.matchedRuleNames,
            blockedAction = result.blockMatch?.action,
            blockedRuleName = result.blockMatch?.ruleName,
            fetchAlbumRequested = result.fetchAlbumRequested,
        )
    }

    data class ExtractedFields(
        val artist: String? = null,
        val track: String? = null,
        val album: String? = null,
        val albumArtist: String? = null,
    )

    fun applyExtractionSafe(
        input: String,
        rule: RegexTagRuleEntity,
        timeoutMs: Long = REGEX_TIMEOUT_MS,
    ): ExtractedFields? {
        if (input.isEmpty() || rule.pattern.isEmpty() || rule.pattern.length > MAX_PATTERN_LENGTH) {
            return null
        }
        if (checkStaticRedosRisk(rule.pattern) != null) {
            return null
        }
        val boundedInput = if (input.length > MAX_FIELD_LENGTH) input.substring(0, MAX_FIELD_LENGTH) else input
        return try {
            val flags = if (rule.caseSensitive) 0 else Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE
            val compiled = Pattern.compile(rule.pattern, flags)
            val namedGroups = NAMED_GROUP_DEF_RE.findAll(rule.pattern).map { it.groupValues[1] }.toSet()
            val deadlineNanos = System.nanoTime() + timeoutMs * 1_000_000L
            val guardedInput = TimeoutCharSequence(boundedInput, deadlineNanos)
            val matcher: Matcher = compiled.matcher(guardedInput)
            if (!matcher.find()) return null

            fun extractGroup(name: String): String? {
                if (name !in namedGroups) return null
                return runCatching { matcher.group(name)?.trim() }.getOrNull()
            }

            val artist = extractGroup("artist")
            val track = extractGroup("track")
            val album = extractGroup("album")
            val albumArtist = extractGroup("albumArtist")
            if (artist == null && track == null && album == null && albumArtist == null) {
                null
            } else {
                ExtractedFields(
                    artist = artist,
                    track = track,
                    album = album,
                    albumArtist = albumArtist,
                )
            }
        } catch (_: RegexTimeoutException) {
            null
        } catch (_: PatternSyntaxException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: IndexOutOfBoundsException) {
            null
        } catch (_: StackOverflowError) {
            null
        }
    }

    fun matchesSingleRegexSafe(
        input: String,
        rule: RegexTagRuleEntity,
        timeoutMs: Long = REGEX_TIMEOUT_MS,
    ): Boolean {
        if (input.isEmpty() || rule.pattern.isEmpty() || rule.pattern.length > MAX_PATTERN_LENGTH) {
            return false
        }
        if (checkStaticRedosRisk(rule.pattern) != null) {
            return false
        }
        val boundedInput = if (input.length > MAX_FIELD_LENGTH) input.substring(0, MAX_FIELD_LENGTH) else input
        return try {
            val flags = if (rule.caseSensitive) 0 else Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE
            val compiled = Pattern.compile(rule.pattern, flags)
            val deadlineNanos = System.nanoTime() + timeoutMs * 1_000_000L
            val guardedInput = TimeoutCharSequence(boundedInput, deadlineNanos)
            compiled.matcher(guardedInput).find()
        } catch (_: RegexTimeoutException) {
            false
        } catch (_: PatternSyntaxException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        } catch (_: IndexOutOfBoundsException) {
            false
        } catch (_: StackOverflowError) {
            false
        }
    }

    fun applySingleRegexSafe(
        input: String,
        rule: RegexTagRuleEntity,
        timeoutMs: Long = REGEX_TIMEOUT_MS,
    ): String {
        if (input.isEmpty() || rule.pattern.isEmpty() || rule.pattern.length > MAX_PATTERN_LENGTH) {
            return input
        }
        if (rule.replacement.length > MAX_REPLACEMENT_LENGTH) {
            return input
        }
        if (checkStaticRedosRisk(rule.pattern) != null) {
            return input
        }
        val boundedInput = if (input.length > MAX_FIELD_LENGTH) input.substring(0, MAX_FIELD_LENGTH) else input
        return try {
            val flags = if (rule.caseSensitive) 0 else Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE
            val compiled = Pattern.compile(rule.pattern, flags)
            val deadlineNanos = System.nanoTime() + timeoutMs * 1_000_000L
            val guardedInput = TimeoutCharSequence(boundedInput, deadlineNanos)
            val matcher: Matcher = compiled.matcher(guardedInput)
            val out = StringBuffer()
            var matchCount = 0
            while (matchCount < MAX_MATCHES_PER_RULE && matcher.find()) {
                matcher.appendReplacement(out, rule.replacement)
                matchCount++
            }
            matcher.appendTail(out)
            out.toString().trim()
        } catch (_: RegexTimeoutException) {
            input
        } catch (_: PatternSyntaxException) {
            input
        } catch (_: IllegalArgumentException) {
            input
        } catch (_: IndexOutOfBoundsException) {
            input
        } catch (_: StackOverflowError) {
            input
        }
    }

    private fun findMatchingSimpleRule(
        artist: String,
        track: String,
        album: String,
        simpleRules: List<SimpleTagRuleEntity>,
    ): SimpleTagRuleEntity? {
        val normArtist = normalizeKeyPart(artist)
        val normTrack = normalizeKeyPart(track)
        val normAlbum = normalizeKeyPart(album)

        var albumWildcardMatch: SimpleTagRuleEntity? = null
        for (rule in simpleRules) {
            if (!rule.enabled) continue
            if (rule.origArtistNormalized != normArtist || rule.origTrackNormalized != normTrack) continue
            if (rule.origAlbumNormalized == normAlbum) {
                return rule
            }
            if (rule.origAlbumNormalized.isEmpty() && albumWildcardMatch == null) {
                albumWildcardMatch = rule
            }
        }
        return albumWildcardMatch
    }

    private fun clampField(input: String): String {
        val trimmed = input.trim()
        return if (trimmed.length > MAX_FIELD_LENGTH) {
            trimmed.substring(0, MAX_FIELD_LENGTH).trimEnd()
        } else {
            trimmed
        }
    }

    private class RegexTimeoutException : RuntimeException("Regex evaluation timed out")

    private class TimeoutCharSequence(
        private val delegate: CharSequence,
        private val deadlineNanos: Long,
    ) : CharSequence {
        private var checks = 0

        override val length: Int
            get() = delegate.length

        override fun get(index: Int): Char {
            if ((checks++ and DEADLINE_CHECK_MASK) == 0 && System.nanoTime() > deadlineNanos) {
                throw RegexTimeoutException()
            }
            return delegate[index]
        }

        override fun subSequence(startIndex: Int, endIndex: Int): CharSequence =
            TimeoutCharSequence(delegate.subSequence(startIndex, endIndex), deadlineNanos)

        override fun toString(): String = delegate.toString()
    }
}
