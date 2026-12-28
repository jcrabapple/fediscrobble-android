package app.fediscrobble.android.data.backup

import app.fediscrobble.android.data.local.LocalScrobbleLogEntity
import app.fediscrobble.android.scrobble.MetadataExtrasExtractor
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.Writer
import java.time.Instant

@Serializable
private data class JsonlAdditionalInfo(
    @SerialName("duration_ms") val durationMs: Long? = null,
    @SerialName("media_player") val mediaPlayer: String? = null,
    @SerialName("source_package") val sourcePackage: String? = null,
    @SerialName("album_artist") val albumArtist: String? = null,
    @SerialName("fediscrobble_visibility") val visibility: String? = null,
    @SerialName("recording_mbid") val recordingMbid: String? = null,
    @SerialName("release_mbid") val releaseMbid: String? = null,
    @SerialName("track_mbid") val trackMbid: String? = null,
    @SerialName("artist_mbids") val artistMbids: List<String>? = null,
    val isrc: String? = null,
    @SerialName("origin_url") val originUrl: String? = null,
)

@Serializable
private data class JsonlTrackMetadata(
    @SerialName("artist_name") val artistName: String,
    @SerialName("track_name") val trackName: String,
    @SerialName("release_name") val releaseName: String? = null,
    @SerialName("additional_info") val additionalInfo: JsonlAdditionalInfo,
)

@Serializable
private data class JsonlListenRow(
    @SerialName("listened_at") val listenedAt: Long,
    @SerialName("listened_at_iso") val listenedAtIso: String,
    @SerialName("track_metadata") val trackMetadata: JsonlTrackMetadata,
)

object LocalLogExporter {
    private val FORMULA_PREFIX_CHARS = setOf('=', '+', '-', '@', '\t', '\r')
    private val compactJson = Json {
        prettyPrint = false
        encodeDefaults = false
    }

    const val CSV_HEADER =
        "listened_at,artist,track,album,album_artist,duration_ms,media_player,source_package,visibility,recording_mbid,release_mbid,track_mbid,artist_mbids,isrc,origin_url"

    fun neutralizeCsvFormula(raw: String): String {
        if (raw.isEmpty()) return raw
        return if (raw[0] in FORMULA_PREFIX_CHARS) "'$raw" else raw
    }

    fun escapeCsvCell(raw: String?): String {
        val safe = neutralizeCsvFormula(raw.orEmpty())
        val needsQuotes = safe.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        if (!needsQuotes) return safe
        val escaped = safe.replace("\"", "\"\"")
        return "\"$escaped\""
    }

    fun toCsv(entries: List<LocalScrobbleLogEntity>): String = buildString {
        writeCsv(entries, this)
    }

    fun writeCsv(entries: List<LocalScrobbleLogEntity>, out: Appendable) {
        out.append(CSV_HEADER).append("\r\n")
        for (entry in entries) {
            val iso = Instant.ofEpochSecond(entry.listenedAtEpochSec).toString()
            val artistMbidsJoined = MetadataExtrasExtractor.decodeArtistMbidsJson(entry.artistMbidsJson)
                .joinToString(";")
            val row = listOf(
                escapeCsvCell(iso),
                escapeCsvCell(entry.artist),
                escapeCsvCell(entry.track),
                escapeCsvCell(entry.album),
                escapeCsvCell(entry.albumArtist),
                escapeCsvCell(entry.durationMs?.toString()),
                escapeCsvCell(entry.mediaPlayer),
                escapeCsvCell(entry.sourcePackage),
                escapeCsvCell(entry.visibility),
                escapeCsvCell(entry.recordingMbid),
                escapeCsvCell(entry.releaseMbid),
                escapeCsvCell(entry.trackMbid),
                escapeCsvCell(artistMbidsJoined),
                escapeCsvCell(entry.isrc),
                escapeCsvCell(entry.originUrl),
            ).joinToString(",")
            out.append(row).append("\r\n")
        }
    }

    fun writeCsv(entries: List<LocalScrobbleLogEntity>, writer: Writer) {
        writeCsv(entries, writer as Appendable)
        writer.flush()
    }

    fun toJsonl(entries: List<LocalScrobbleLogEntity>): String = buildString {
        writeJsonl(entries, this)
    }

    fun writeJsonl(entries: List<LocalScrobbleLogEntity>, out: Appendable) {
        for (entry in entries) {
            val mbids = MetadataExtrasExtractor.decodeArtistMbidsJson(entry.artistMbidsJson)
                .takeIf { it.isNotEmpty() }
            val row = JsonlListenRow(
                listenedAt = entry.listenedAtEpochSec,
                listenedAtIso = Instant.ofEpochSecond(entry.listenedAtEpochSec).toString(),
                trackMetadata = JsonlTrackMetadata(
                    artistName = entry.artist,
                    trackName = entry.track,
                    releaseName = entry.album.takeIf { it.isNotBlank() },
                    additionalInfo = JsonlAdditionalInfo(
                        durationMs = entry.durationMs,
                        mediaPlayer = entry.mediaPlayer.takeIf { it.isNotBlank() },
                        sourcePackage = entry.sourcePackage.takeIf { it.isNotBlank() },
                        albumArtist = entry.albumArtist.takeIf { it.isNotBlank() },
                        visibility = entry.visibility.takeIf { it.isNotBlank() },
                        recordingMbid = entry.recordingMbid,
                        releaseMbid = entry.releaseMbid,
                        trackMbid = entry.trackMbid,
                        artistMbids = mbids,
                        isrc = entry.isrc,
                        originUrl = entry.originUrl,
                    ),
                ),
            )
            out.append(compactJson.encodeToString(JsonlListenRow.serializer(), row)).append('\n')
        }
    }

    fun writeJsonl(entries: List<LocalScrobbleLogEntity>, writer: Writer) {
        writeJsonl(entries, writer as Appendable)
        writer.flush()
    }
}
