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

object TagRuleEngine {
    const val MAX_FIELD_LENGTH = 300
    const val MAX_PATTERN_LENGTH = 200
    const val MAX_REPLACEMENT_LENGTH = 200
    private const val MAX_MATCHES_PER_RULE = 20
    private const val REGEX_TIMEOUT_MS = 50L
    private const val DEADLINE_CHECK_MASK = 0xFF

    private val WHITESPACE_RE = Regex("""\s+""")
    private val NAMED_GROUP_DEF_RE = Regex("""\(\?<([a-zA-Z][a-zA-Z0-9]*)>""")

    fun normalizeKeyPart(value: String): String =
        value.trim().replace(WHITESPACE_RE, " ").lowercase()

    fun validateRegexRule(
        pattern: String,
        replacement: String,
        caseSensitive: Boolean = false,
    ): RegexValidationResult {
        if (pattern.isEmpty()) {
            return RegexValidationResult.Invalid("Search pattern cannot be empty.")
        }
        if (pattern.length > MAX_PATTERN_LENGTH) {
            return RegexValidationResult.Invalid("Search pattern must be $MAX_PATTERN_LENGTH characters or fewer.")
        }
        if (replacement.length > MAX_REPLACEMENT_LENGTH) {
            return RegexValidationResult.Invalid("Replacement must be $MAX_REPLACEMENT_LENGTH characters or fewer.")
        }

        val flags = if (caseSensitive) 0 else Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE
        val compiled = try {
            Pattern.compile(pattern, flags)
        } catch (err: PatternSyntaxException) {
            return RegexValidationResult.Invalid(err.description ?: "Invalid regular expression syntax.")
        }

        val groupCount = compiled.matcher("").groupCount()
        val namedGroups = NAMED_GROUP_DEF_RE.findAll(pattern).map { it.groupValues[1] }.toSet()

        val refError = validateReplacementReferences(replacement, groupCount, namedGroups)
        if (refError != null) {
            return RegexValidationResult.Invalid(refError)
        }

        // Dry-run replacement validation via Matcher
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
    ): CleanedMetadata {
        // Step 1: Base cleanup (optional YouTube tags + trim + 300-char clamp)
        val base = MediaMetadataCleaner.clean(
            artist = artist,
            track = track,
            album = album,
            cleanYouTubeTags = cleanYouTubeTags,
        )

        var workingArtist = base.artist
        var workingTrack = base.track
        var workingAlbum = base.album

        // Step 2: Enabled regex rules in orderIndex order
        val orderedRegex = regexRules
            .asSequence()
            .filter { it.enabled }
            .filter { it.packageFilter.isNullOrBlank() || it.packageFilter == packageName }
            .sortedBy { it.orderIndex }

        for (rule in orderedRegex) {
            if (rule.applyToTrack && workingTrack.isNotBlank()) {
                val next = applySingleRegexSafe(workingTrack, rule)
                if (next.isNotBlank()) {
                    workingTrack = next
                }
            }
            if (rule.applyToArtist && workingArtist.isNotBlank()) {
                val next = applySingleRegexSafe(workingArtist, rule)
                if (next.isNotBlank()) {
                    workingArtist = next
                }
            }
            if (rule.applyToAlbum && workingAlbum.isNotBlank()) {
                workingAlbum = applySingleRegexSafe(workingAlbum, rule)
            }
        }

        // Step 3: Enabled exact-match simple rules
        // Match against current metadata OR against base cleaned metadata so saved rules match original player tags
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
        }

        return CleanedMetadata(
            artist = clampField(workingArtist),
            track = clampField(workingTrack),
            album = clampField(workingAlbum),
        )
    }

    fun previewRegexOnSample(
        sampleTrack: String,
        regexRules: List<RegexTagRuleEntity>,
        packageName: String? = null,
        includeDisabled: Boolean = false,
    ): String {
        var result = sampleTrack.trim()
        val ordered = regexRules
            .asSequence()
            .filter { includeDisabled || it.enabled }
            .filter { it.applyToTrack }
            .filter { packageName == null || it.packageFilter.isNullOrBlank() || it.packageFilter == packageName }
            .sortedBy { it.orderIndex }

        for (rule in ordered) {
            result = applySingleRegexSafe(result, rule)
        }
        return clampField(result)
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
        return try {
            val flags = if (rule.caseSensitive) 0 else Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE
            val compiled = Pattern.compile(rule.pattern, flags)
            val deadlineNanos = System.nanoTime() + timeoutMs * 1_000_000L
            val guardedInput = TimeoutCharSequence(input, deadlineNanos)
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
