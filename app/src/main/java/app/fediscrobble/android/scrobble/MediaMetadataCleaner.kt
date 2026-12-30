package app.fediscrobble.android.scrobble

data class CleanedMetadata(
    val artist: String,
    val track: String,
    val album: String,
    val albumArtist: String = "",
)

object MediaMetadataCleaner {
    private const val MAX_FIELD_LEN = 300
    private val YOUTUBE_TOPIC_RE = Regex("""\s+-\s+Topic$""", RegexOption.IGNORE_CASE)
    private val OFFICIAL_VIDEO_TAG_RE = Regex(
        """\s*(?:\((?:official\s+(?:music\s+|lyric\s+)?(?:video|audio)|lyric\s+video|audio|hd|4k)\)|\[(?:official\s+(?:music\s+|lyric\s+)?(?:video|audio)|lyric\s+video|audio)\])\s*$""",
        RegexOption.IGNORE_CASE,
    )

    fun clean(
        artist: String,
        track: String,
        album: String,
        cleanYouTubeTags: Boolean,
        albumArtist: String = "",
        cleanSpotifySmartShuffle: Boolean = cleanYouTubeTags,
    ): CleanedMetadata {
        var workingArtist = artist.trim()
        if (cleanYouTubeTags) {
            workingArtist = YOUTUBE_TOPIC_RE.replace(workingArtist, "")
        }
        if (cleanSpotifySmartShuffle) {
            workingArtist = stripSpotifySmartShuffle(workingArtist)
        }
        val cleanArtist = sanitize(workingArtist)

        var workingTrack = track.trim()
        if (cleanYouTubeTags) {
            repeat(2) {
                workingTrack = OFFICIAL_VIDEO_TAG_RE.replace(workingTrack, "").trim()
            }
        }
        val cleanTrack = sanitize(workingTrack)
        val cleanAlbum = sanitize(album.trim())

        var workingAlbumArtist = albumArtist.trim()
        if (cleanYouTubeTags) {
            workingAlbumArtist = YOUTUBE_TOPIC_RE.replace(workingAlbumArtist, "")
        }
        if (cleanSpotifySmartShuffle) {
            workingAlbumArtist = stripSpotifySmartShuffle(workingAlbumArtist)
        }
        val cleanAlbumArtist = sanitize(workingAlbumArtist)
        return CleanedMetadata(
            artist = cleanArtist,
            track = cleanTrack,
            album = cleanAlbum,
            albumArtist = cleanAlbumArtist,
        )
    }

    private fun stripSpotifySmartShuffle(input: String): String {
        val idx = input.indexOf(" • ")
        if (idx <= 0) return input
        val candidate = input.substring(0, idx).trimEnd()
        return candidate.ifBlank { input }
    }

    private fun sanitize(input: String): String {
        val collapsed = input.trim()
        return if (collapsed.length > MAX_FIELD_LEN) {
            collapsed.substring(0, MAX_FIELD_LEN).trimEnd()
        } else {
            collapsed
        }
    }
}
