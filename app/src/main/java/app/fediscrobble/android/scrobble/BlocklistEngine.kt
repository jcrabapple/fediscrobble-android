package app.fediscrobble.android.scrobble

import app.fediscrobble.android.data.local.BlocklistEntryEntity

data class BlocklistMatch(
    val entry: BlocklistEntryEntity,
    val action: String,
)

object BlocklistEngine {
    const val KIND_ARTIST = "artist"
    const val KIND_TRACK = "track"
    const val KIND_ALBUM = "album"
    const val KIND_ALBUM_ARTIST = "album_artist"
    const val KIND_APP = "app"

    const val ACTION_SKIP_SCROBBLE = "skip_scrobble"
    const val ACTION_SKIP_TRACK = "skip_track"
    const val ACTION_MUTE_PLAYBACK = "mute_playback"

    val VALID_KINDS = setOf(KIND_ARTIST, KIND_TRACK, KIND_ALBUM, KIND_ALBUM_ARTIST, KIND_APP)
    val VALID_ACTIONS = setOf(ACTION_SKIP_SCROBBLE, ACTION_SKIP_TRACK, ACTION_MUTE_PLAYBACK)

    fun createEntry(
        kind: String,
        artist: String = "",
        track: String = "",
        album: String = "",
        packageName: String = "",
        action: String = ACTION_SKIP_SCROBBLE,
        enabled: Boolean = true,
        createdAtMs: Long = System.currentTimeMillis(),
    ): BlocklistEntryEntity {
        val cleanKind = kind.takeIf { it in VALID_KINDS } ?: KIND_ARTIST
        val cleanAction = action.takeIf { it in VALID_ACTIONS } ?: ACTION_SKIP_SCROBBLE
        val cleanArtist = artist.trim()
        val cleanTrack = track.trim()
        val cleanAlbum = album.trim()
        val cleanPkg = packageName.trim()

        val normArtist = when (cleanKind) {
            KIND_APP -> cleanPkg.lowercase()
            else -> TagRuleEngine.normalizeKeyPart(cleanArtist)
        }
        val normTrack = if (cleanKind == KIND_TRACK) TagRuleEngine.normalizeKeyPart(cleanTrack) else ""
        val normAlbum = if (cleanKind == KIND_ALBUM) TagRuleEngine.normalizeKeyPart(cleanAlbum) else ""

        return BlocklistEntryEntity(
            kind = cleanKind,
            artist = cleanArtist,
            track = cleanTrack,
            album = cleanAlbum,
            packageName = cleanPkg,
            normalizedArtist = normArtist,
            normalizedTrack = normTrack,
            normalizedAlbum = normAlbum,
            action = cleanAction,
            enabled = enabled,
            createdAtMs = createdAtMs,
        )
    }

    fun findMatch(
        artist: String,
        track: String,
        album: String,
        albumArtist: String = "",
        packageName: String,
        entries: List<BlocklistEntryEntity>,
        rawArtist: String = artist,
        rawTrack: String = track,
        rawAlbum: String = album,
        rawAlbumArtist: String = albumArtist,
    ): BlocklistMatch? {
        if (entries.isEmpty()) return null

        val normArtists = setOfNotNull(
            TagRuleEngine.normalizeKeyPart(artist).takeIf { it.isNotEmpty() },
            TagRuleEngine.normalizeKeyPart(rawArtist).takeIf { it.isNotEmpty() },
        )
        val normTracks = setOfNotNull(
            TagRuleEngine.normalizeKeyPart(track).takeIf { it.isNotEmpty() },
            TagRuleEngine.normalizeKeyPart(rawTrack).takeIf { it.isNotEmpty() },
        )
        val normAlbums = setOfNotNull(
            TagRuleEngine.normalizeKeyPart(album).takeIf { it.isNotEmpty() },
            TagRuleEngine.normalizeKeyPart(rawAlbum).takeIf { it.isNotEmpty() },
        )
        val normAlbumArtists = setOfNotNull(
            TagRuleEngine.normalizeKeyPart(albumArtist).takeIf { it.isNotEmpty() },
            TagRuleEngine.normalizeKeyPart(rawAlbumArtist).takeIf { it.isNotEmpty() },
        ) + normArtists
        val normPkg = packageName.trim().lowercase()

        val enabled = entries.filter { it.enabled }

        // Precedence: track -> album -> artist -> album_artist -> app
        for (entry in enabled) {
            if (entry.kind == KIND_TRACK &&
                entry.normalizedTrack in normTracks &&
                (entry.normalizedArtist.isEmpty() || entry.normalizedArtist in normArtists)
            ) {
                return BlocklistMatch(entry, normalizeAction(entry.action))
            }
        }
        for (entry in enabled) {
            if (entry.kind == KIND_ALBUM &&
                entry.normalizedAlbum in normAlbums &&
                (entry.normalizedArtist.isEmpty() || entry.normalizedArtist in normArtists)
            ) {
                return BlocklistMatch(entry, normalizeAction(entry.action))
            }
        }
        for (entry in enabled) {
            if (entry.kind == KIND_ARTIST && entry.normalizedArtist in normArtists) {
                return BlocklistMatch(entry, normalizeAction(entry.action))
            }
        }
        for (entry in enabled) {
            if (entry.kind == KIND_ALBUM_ARTIST && entry.normalizedArtist in normAlbumArtists) {
                return BlocklistMatch(entry, normalizeAction(entry.action))
            }
        }
        for (entry in enabled) {
            if (entry.kind == KIND_APP && normPkg.isNotEmpty() && entry.normalizedArtist == normPkg) {
                return BlocklistMatch(entry, normalizeAction(entry.action))
            }
        }

        return null
    }

    fun normalizeAction(raw: String): String =
        raw.takeIf { it in VALID_ACTIONS } ?: ACTION_SKIP_SCROBBLE

    fun describeAction(action: String): String = when (normalizeAction(action)) {
        ACTION_SKIP_TRACK -> "Skip playback"
        ACTION_MUTE_PLAYBACK -> "Mute playback"
        else -> "Only skip scrobbling"
    }
}
