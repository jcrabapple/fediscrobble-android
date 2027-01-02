package app.fediscrobble.android.scrobble

import java.io.DataInputStream
import java.io.EOFException
import java.io.InputStream
import java.util.Locale

enum class FirstArtistMatchSource {
    NONE,
    BUNDLED_ALLOWLIST,
    USER_EXCEPTION,
    SPLIT_DELIMITER,
}

data class FirstArtistExtractionResult(
    val artist: String,
    val changed: Boolean,
    val matchSource: FirstArtistMatchSource,
)

/**
 * Offline, allowlist-backed first-artist extractor.
 *
 * Loads a compact bundled MusicBrainz delimiter-artist 64-bit FNV-1a hash table into a [HashSet]
 * for O(1) constant-time lookup per prefix candidate, merges it with user-defined artist exceptions,
 * normalizes ampersand/conjunction variants, handles localized YouTube Music conjunction delimiters,
 * and preserves the longest allowlisted artist prefix before splitting.
 */
class FirstArtistExtractor(
    private val bundledHashes: Set<Long>,
) {
    val bundledAllowlistSize: Int
        get() = bundledHashes.size

    fun extract(
        artist: String,
        userExceptions: Collection<String> = emptyList(),
    ): FirstArtistExtractionResult {
        val userHashes = if (userExceptions.isEmpty()) {
            emptySet()
        } else {
            buildExceptionHashSet(userExceptions)
        }
        return extractWithHashes(artist, userHashes)
    }

    fun extractWithHashes(
        artist: String,
        userExceptionHashes: Set<Long>,
    ): FirstArtistExtractionResult {
        val trimmed = artist.trim()
        if (trimmed.isEmpty()) {
            return FirstArtistExtractionResult(
                artist = "",
                changed = false,
                matchSource = FirstArtistMatchSource.NONE,
            )
        }

        // 1. Check full artist string against user exceptions and bundled MusicBrainz allowlist (O(1))
        val fullMatch = matchAllowlistSource(trimmed, userExceptionHashes)
        if (fullMatch != null) {
            return FirstArtistExtractionResult(
                artist = trimmed,
                changed = false,
                matchSource = fullMatch,
            )
        }

        // 2. Locate all delimiter spans in left-to-right order
        val delimiterMatches = DELIMITER_REGEX.findAll(trimmed).toList()
        if (delimiterMatches.isEmpty()) {
            return FirstArtistExtractionResult(
                artist = trimmed,
                changed = false,
                matchSource = FirstArtistMatchSource.NONE,
            )
        }

        // 3. Longest-prefix matching: check candidate prefixes from longest to shortest (O(1) per candidate)
        for (i in delimiterMatches.indices.reversed()) {
            val candidate = trimmed.substring(0, delimiterMatches[i].range.first).trim()
            if (candidate.isEmpty()) continue
            val candidateMatch = matchAllowlistSource(candidate, userExceptionHashes)
            if (candidateMatch != null) {
                return FirstArtistExtractionResult(
                    artist = candidate,
                    changed = candidate != trimmed,
                    matchSource = candidateMatch,
                )
            }
        }

        // 4. Fallback: extract the first non-blank artist segment before the earliest delimiter
        val firstSegment = trimmed.substring(0, delimiterMatches.first().range.first).trim()
        if (firstSegment.isEmpty()) {
            return FirstArtistExtractionResult(
                artist = trimmed,
                changed = false,
                matchSource = FirstArtistMatchSource.NONE,
            )
        }

        return FirstArtistExtractionResult(
            artist = firstSegment,
            changed = firstSegment != trimmed,
            matchSource = FirstArtistMatchSource.SPLIT_DELIMITER,
        )
    }

    private fun matchAllowlistSource(
        candidate: String,
        userExceptionHashes: Set<Long>,
    ): FirstArtistMatchSource? {
        val hash = hash64(normalizeForAllowlist(candidate))
        if (userExceptionHashes.isNotEmpty() && hash in userExceptionHashes) {
            return FirstArtistMatchSource.USER_EXCEPTION
        }
        if (hash in bundledHashes) {
            return FirstArtistMatchSource.BUNDLED_ALLOWLIST
        }
        return null
    }

    companion object {
        const val BUNDLED_HASHES_RESOURCE = "/musicbrainz_artist_hashes.bin"

        private val WHITESPACE_RE = Regex("""\s+""")
        private val COMMA_SPACE_RE = Regex("""\s*,\s*""")

        /**
         * Delimiters separating multiple artists across streaming apps, including:
         * - Commas (ASCII `,`, fullwidth `，`, CJK ideographic `、`) and semicolons (`;`)
         * - Spaced slashes (` / `), preserving names like `AC/DC`
         * - Spaced ampersands (` & `, ` ＆ `)
         * - Collaboration markers (`feat.`, `ft.`, `featuring`, `with`, `vs.`, `versus`)
         * - English & localized YouTube Music conjunctions (`and`, `y`, `e`, `et`, `und`, `en`,
         *   `och`, `og`, `ve`, `dan`, `ja`, `és`, `și`, `και`, `и`, `та`, `和`, `與`, `与`, `と`)
         */
        private val DELIMITER_REGEX = Regex(
            pattern = """(?:\s*[,;、，]\s*|\s+[/&＆]\s+|\s+(?:feat\.?|ft\.?|featuring|with|vs\.?|versus|and|y|e|et|und|en|och|og|ve|dan|ja|és|și|και|и|та)\s+|\s*[和與与と]\s*)""",
            option = RegexOption.IGNORE_CASE,
        )

        private const val FNV1A_64_OFFSET_BASIS: Long = -3750763034362895579L // 0xcbf29ce484222325UL
        private const val FNV1A_64_PRIME: Long = 1099511628211L // 0x100000001b3UL

        val default: FirstArtistExtractor by lazy(LazyThreadSafetyMode.PUBLICATION) {
            val stream = FirstArtistExtractor::class.java.getResourceAsStream(BUNDLED_HASHES_RESOURCE)
            val hashes = if (stream != null) {
                stream.use { readHashes(it) }
            } else {
                emptySet()
            }
            FirstArtistExtractor(hashes)
        }

        fun fromStream(input: InputStream): FirstArtistExtractor =
            FirstArtistExtractor(readHashes(input))

        fun normalizeForAllowlist(artist: String): String {
            val base = artist
                .trim()
                .lowercase(Locale.ROOT)
                .replace('\uFF06', '&')
                .replace('\uFF0C', ',')
                .replace(WHITESPACE_RE, " ")
                .replace(" & ", " and ")
            return COMMA_SPACE_RE.replace(base, ", ")
        }

        fun hash64(normalized: String): Long {
            var hash = FNV1A_64_OFFSET_BASIS
            val bytes = normalized.toByteArray(Charsets.UTF_8)
            for (b in bytes) {
                hash = hash xor (b.toLong() and 0xFFL)
                hash *= FNV1A_64_PRIME
            }
            return hash
        }

        fun buildExceptionHashSet(exceptions: Collection<String>): Set<Long> {
            if (exceptions.isEmpty()) return emptySet()
            val set = HashSet<Long>(exceptions.size * 2)
            for (entry in exceptions) {
                val norm = normalizeForAllowlist(entry)
                if (norm.isNotEmpty()) {
                    set.add(hash64(norm))
                }
            }
            return set
        }

        internal fun readHashes(input: InputStream): Set<Long> {
            val data = DataInputStream(input.buffered())
            val out = HashSet<Long>(512)
            while (true) {
                val value = try {
                    data.readLong()
                } catch (_: EOFException) {
                    break
                }
                out.add(value)
            }
            return out
        }
    }
}
