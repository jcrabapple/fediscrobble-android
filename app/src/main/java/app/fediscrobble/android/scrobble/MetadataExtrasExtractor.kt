package app.fediscrobble.android.scrobble

import android.media.MediaMetadata
import android.media.Rating
import android.os.Bundle
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.net.URI

data class ExtractedMediaExtras(
    val albumArtist: String = "",
    val recordingMbid: String? = null,
    val releaseMbid: String? = null,
    val trackMbid: String? = null,
    val artistMbids: List<String> = emptyList(),
    val isrc: String? = null,
    val originUrl: String? = null,
    val userRatingLoved: Boolean? = null,
) {
    val artistMbidsJson: String?
        get() = artistMbids.takeIf { it.isNotEmpty() }?.let { Json.encodeToString(it) }
}

object MetadataExtrasExtractor {
    private val UUID_RE = Regex(
        """^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$""",
        RegexOption.IGNORE_CASE,
    )
    private val ISRC_RE = Regex("""^[A-Z]{2}[A-Z0-9]{3}[0-9]{7}$""")
    private const val MAX_ORIGIN_URL_LENGTH = 500
    private const val MAX_ARTIST_MBIDS = 20

    private val RECORDING_MBID_KEYS = listOf(
        "recording_mbid",
        "musicbrainz_recording_id",
        "mb_recording_id",
        "recordingId",
    )
    private val RELEASE_MBID_KEYS = listOf(
        "release_mbid",
        "musicbrainz_release_id",
        "mb_release_id",
        "releaseId",
    )
    private val TRACK_MBID_KEYS = listOf(
        "track_mbid",
        "musicbrainz_track_id",
        "mb_track_id",
        "trackId",
    )
    private val ARTIST_MBIDS_KEYS = listOf(
        "artist_mbids",
        "musicbrainz_artist_ids",
        "musicbrainz_artist_id",
        "mb_artist_id",
    )
    private val ISRC_KEYS = listOf("isrc", "ISRC")
    private val ORIGIN_URL_KEYS = listOf("origin_url", "originUrl", "url")

    fun extract(metadata: MediaMetadata?, controllerExtras: Bundle? = null): ExtractedMediaExtras {
        if (metadata == null && controllerExtras == null) return ExtractedMediaExtras()

        val albumArtist = metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?.trim()
            ?.take(TagRuleEngine.MAX_FIELD_LENGTH)
            .orEmpty()

        val descExtras = runCatching { metadata?.description?.extras }.getOrNull()
        val combinedExtras = mergeBundles(controllerExtras, descExtras)

        val recordingMbid = firstValidUuid(combinedExtras, RECORDING_MBID_KEYS)
        val releaseMbid = firstValidUuid(combinedExtras, RELEASE_MBID_KEYS)
        val trackMbid = firstValidUuid(combinedExtras, TRACK_MBID_KEYS)
        val artistMbids = extractArtistMbids(combinedExtras)
        val isrc = firstValidIsrc(combinedExtras, ISRC_KEYS)
        val originUrl = firstValidOriginUrl(combinedExtras, ORIGIN_URL_KEYS)
        val userRatingLoved = extractUserRatingLoved(metadata)

        return ExtractedMediaExtras(
            albumArtist = albumArtist,
            recordingMbid = recordingMbid,
            releaseMbid = releaseMbid,
            trackMbid = trackMbid,
            artistMbids = artistMbids,
            isrc = isrc,
            originUrl = originUrl,
            userRatingLoved = userRatingLoved,
        )
    }

    fun extractFromBundle(extras: Bundle?): ExtractedMediaExtras {
        if (extras == null) return ExtractedMediaExtras()
        return ExtractedMediaExtras(
            recordingMbid = firstValidUuid(extras, RECORDING_MBID_KEYS),
            releaseMbid = firstValidUuid(extras, RELEASE_MBID_KEYS),
            trackMbid = firstValidUuid(extras, TRACK_MBID_KEYS),
            artistMbids = extractArtistMbids(extras),
            isrc = firstValidIsrc(extras, ISRC_KEYS),
            originUrl = firstValidOriginUrl(extras, ORIGIN_URL_KEYS),
        )
    }

    fun extractUserRatingLoved(metadata: MediaMetadata?): Boolean? {
        val rating = runCatching { metadata?.getRating(MediaMetadata.METADATA_KEY_USER_RATING) }.getOrNull()
            ?: return null
        return interpretRating(rating)
    }

    fun interpretRating(rating: Rating?): Boolean? {
        if (rating == null || !rating.isRated) return null
        return interpretRatingValues(
            style = rating.ratingStyle,
            isRated = rating.isRated,
            hasHeart = rating.hasHeart(),
            isThumbUp = rating.isThumbUp,
            starRating = rating.starRating,
            percentRating = rating.percentRating,
        )
    }

    fun interpretRatingValues(
        style: Int,
        isRated: Boolean,
        hasHeart: Boolean = false,
        isThumbUp: Boolean = false,
        starRating: Float = -1f,
        percentRating: Float = -1f,
    ): Boolean? {
        if (!isRated) return null
        return when (style) {
            Rating.RATING_HEART -> hasHeart
            Rating.RATING_THUMB_UP_DOWN -> isThumbUp
            Rating.RATING_3_STARS -> when {
                starRating < 0f -> null
                starRating >= 2.5f -> true
                else -> false
            }
            Rating.RATING_4_STARS -> when {
                starRating < 0f -> null
                starRating >= 3.2f -> true
                else -> false
            }
            Rating.RATING_5_STARS -> when {
                starRating < 0f -> null
                starRating >= 4.0f -> true
                else -> false
            }
            Rating.RATING_PERCENTAGE -> when {
                percentRating < 0f -> null
                percentRating >= 80f -> true
                else -> false
            }
            else -> null
        }
    }

    private val MB_URL_PREFIX_RE = Regex(
        """^https://musicbrainz\.org/(?:(?:recording|release|release-group|artist|track)/)?""",
        RegexOption.IGNORE_CASE,
    )

    fun sanitizeUuid(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val cleaned = trimmed.removePrefix("urn:mbid:").replace(MB_URL_PREFIX_RE, "")
        return if (UUID_RE.matches(cleaned)) cleaned.lowercase() else null
    }

    fun sanitizeIsrc(raw: String?): String? {
        val collapsed = raw?.trim()
            ?.replace("-", "")
            ?.replace(" ", "")
            ?.uppercase()
            .orEmpty()
        return if (ISRC_RE.matches(collapsed)) collapsed else null
    }

    fun sanitizeOriginUrl(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed.length > MAX_ORIGIN_URL_LENGTH) return null
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
        if (!uri.scheme.equals("https", ignoreCase = true)) return null
        val host = uri.host?.trim().orEmpty()
        if (host.isEmpty()) return null
        return uri.toASCIIString()
    }

    fun decodeArtistMbidsJson(jsonText: String?): List<String> {
        if (jsonText.isNullOrBlank()) return emptyList()
        return runCatching {
            Json.decodeFromString<List<String>>(jsonText)
                .mapNotNull { sanitizeUuid(it) }
                .distinct()
                .take(MAX_ARTIST_MBIDS)
        }.getOrDefault(emptyList())
    }

    private fun mergeBundles(primary: Bundle?, secondary: Bundle?): Bundle? = when {
        primary == null && secondary == null -> null
        primary == null -> secondary
        secondary == null -> primary
        else -> Bundle(primary).apply { putAll(secondary) }
    }

    private fun firstValidUuid(bundle: Bundle?, keys: List<String>): String? {
        if (bundle == null) return null
        for (key in keys) {
            val value = readStringExtra(bundle, key) ?: continue
            val valid = sanitizeUuid(value)
            if (valid != null) return valid
        }
        return null
    }

    private fun firstValidIsrc(bundle: Bundle?, keys: List<String>): String? {
        if (bundle == null) return null
        for (key in keys) {
            val value = readStringExtra(bundle, key) ?: continue
            val valid = sanitizeIsrc(value)
            if (valid != null) return valid
        }
        return null
    }

    private fun firstValidOriginUrl(bundle: Bundle?, keys: List<String>): String? {
        if (bundle == null) return null
        for (key in keys) {
            val value = readStringExtra(bundle, key) ?: continue
            val valid = sanitizeOriginUrl(value)
            if (valid != null) return valid
        }
        return null
    }

    private fun extractArtistMbids(bundle: Bundle?): List<String> {
        if (bundle == null) return emptyList()
        val out = LinkedHashSet<String>()
        for (key in ARTIST_MBIDS_KEYS) {
            val list = runCatching { bundle.getStringArrayList(key) }.getOrNull()
            if (list != null) {
                for (entry in list) {
                    sanitizeUuid(entry)?.let { out.add(it) }
                }
            }
            val array = runCatching { bundle.getStringArray(key) }.getOrNull()
            if (array != null) {
                for (entry in array) {
                    sanitizeUuid(entry)?.let { out.add(it) }
                }
            }
            val scalar = readStringExtra(bundle, key)
            if (scalar != null) {
                for (part in scalar.split(',', ';', ' ')) {
                    sanitizeUuid(part)?.let { out.add(it) }
                }
            }
        }
        return out.take(MAX_ARTIST_MBIDS)
    }

    @Suppress("DEPRECATION")
    private fun readStringExtra(bundle: Bundle, key: String): String? {
        val raw = bundle.get(key) ?: return null
        return raw.toString()
    }
}
