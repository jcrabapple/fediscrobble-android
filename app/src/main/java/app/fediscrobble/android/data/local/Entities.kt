package app.fediscrobble.android.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "pending_scrobbles",
    indices = [
        Index(
            value = ["attempts", "listenedAtEpochSec", "id"],
            name = PendingScrobbleEntity.INDEX_ATTEMPTS_LISTENED_AT_ID,
        ),
    ],
)
data class PendingScrobbleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val artist: String,
    val track: String,
    val album: String,
    val durationMs: Long?,
    val listenedAtEpochSec: Long,
    val visibilityOverride: String?,
    val sourcePackage: String,
    val attempts: Int = 0,
    val lastError: String? = null,
    val createdAtMs: Long = System.currentTimeMillis(),
    val albumArtist: String? = null,
    val mediaPlayer: String? = null,
    val recordingMbid: String? = null,
    val releaseMbid: String? = null,
    val trackMbid: String? = null,
    val artistMbidsJson: String? = null,
    val isrc: String? = null,
    val originUrl: String? = null,
    @ColumnInfo(defaultValue = "0")
    val fetchAlbum: Boolean = false,
) {
    companion object {
        const val INDEX_ATTEMPTS_LISTENED_AT_ID =
            "index_pending_scrobbles_attempts_listenedAtEpochSec_id"
    }
}

@Entity(tableName = "cached_spins")
data class CachedSpinEntity(
    @PrimaryKey val id: String,
    val track: String,
    val artist: String,
    val album: String?,
    val coverUrl: String?,
    val durationMs: Long?,
    val visibility: String,
    val listenedAtIso: String,
    val loved: Boolean,
    val source: String,
    val orderIndex: Int,
    val albumArtist: String? = null,
    val mediaPlayer: String? = null,
    val sourcePackage: String? = null,
)

@Entity(tableName = "player_rules")
data class PlayerRuleEntity(
    @PrimaryKey val packageName: String,
    val appName: String,
    val enabled: Boolean,
    val autoDetected: Boolean,
    val lastSeenAtMs: Long,
    @ColumnInfo(defaultValue = "1")
    val reviewed: Boolean = true,
    @ColumnInfo(defaultValue = "0")
    val prompted: Boolean = false,
)

@Entity(
    tableName = "simple_tag_rules",
    indices = [
        Index(
            value = ["origArtistNormalized", "origTrackNormalized", "origAlbumNormalized"],
            unique = true,
        )
    ],
)
data class SimpleTagRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val origArtistNormalized: String,
    val origTrackNormalized: String,
    val origAlbumNormalized: String,
    val origArtist: String,
    val origTrack: String,
    val origAlbum: String,
    val newArtist: String,
    val newTrack: String,
    val newAlbum: String,
    val enabled: Boolean = true,
    val updatedAtMs: Long = System.currentTimeMillis(),
    val remoteRuleId: String? = null,
)

@Entity(
    tableName = "regex_tag_rules",
    indices = [Index(value = ["orderIndex"])],
)
data class RegexTagRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val pattern: String,
    val replacement: String,
    val applyToTrack: Boolean = true,
    val applyToArtist: Boolean = false,
    val applyToAlbum: Boolean = false,
    val caseSensitive: Boolean = false,
    val packageFilter: String? = null,
    val enabled: Boolean = true,
    val orderIndex: Int = 0,
    val updatedAtMs: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "0")
    val applyToAlbumArtist: Boolean = false,
    @ColumnInfo(defaultValue = "0")
    val extractMode: Boolean = false,
    @ColumnInfo(defaultValue = "'track'")
    val extractSourceField: String = "track",
    val remoteRuleId: String? = null,
    val blockAction: String? = null, // null / "none" | "skip_scrobble" | "skip_track" | "mute_playback"
    @ColumnInfo(defaultValue = "0")
    val fetchAlbum: Boolean = false,
)

@Entity(
    tableName = "blocklist_entries",
    indices = [
        Index(
            value = ["kind", "normalizedArtist", "normalizedTrack", "normalizedAlbum"],
            unique = true,
        ),
        Index(value = ["enabled"]),
    ],
)
data class BlocklistEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String, // "artist" | "track" | "album" | "album_artist" | "app"
    val artist: String = "",
    val track: String = "",
    val album: String = "",
    val packageName: String = "",
    val normalizedArtist: String = "",
    val normalizedTrack: String = "",
    val normalizedAlbum: String = "",
    val action: String = "skip_scrobble", // "skip_scrobble" | "skip_track" | "mute_playback"
    val enabled: Boolean = true,
    val createdAtMs: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "local_scrobble_log",
    indices = [
        Index(value = ["listenedAtEpochSec"]),
        Index(value = ["normalizedArtist", "normalizedTrack"]),
    ],
)
data class LocalScrobbleLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val listenedAtEpochSec: Long,
    val artist: String,
    val track: String,
    val album: String,
    val albumArtist: String = "",
    val normalizedArtist: String,
    val normalizedTrack: String,
    val durationMs: Long? = null,
    val sourcePackage: String,
    val mediaPlayer: String,
    val visibility: String,
    val recordingMbid: String? = null,
    val releaseMbid: String? = null,
    val trackMbid: String? = null,
    val artistMbidsJson: String? = null,
    val isrc: String? = null,
    val originUrl: String? = null,
    val createdAtMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "widget_configs")
data class WidgetConfigEntity(
    @PrimaryKey val appWidgetId: Int,
    val mode: String = MODE_NOW_PLAYING_RECENT,
    val period: String = "7d",
    val showAlbumArt: Boolean = true,
    val showPlayCounts: Boolean = true,
    val bgOpacityPercent: Int = 92,
    val themeOverride: String = THEME_FOLLOW_APP,
    val updatedAtMs: Long = System.currentTimeMillis(),
) {
    companion object {
        const val MODE_NOW_PLAYING_RECENT = "now_playing_recent"
        const val MODE_TOP_ARTISTS = "top_artists"
        const val MODE_TOP_ALBUMS = "top_albums"
        const val MODE_TOP_TRACKS = "top_tracks"

        const val THEME_FOLLOW_APP = "follow_app"
        const val THEME_NOCTURNAL = "nocturnal"
        const val THEME_DARK = "dark"
        const val THEME_LIGHT = "light"
        const val THEME_DYNAMIC = "dynamic"
    }
}

@Entity(
    tableName = "pending_loves",
    indices = [
        Index(
            value = ["normalizedArtist", "normalizedTrack"],
            unique = true,
            name = PendingLoveEntity.INDEX_UNIQUE_TRACK,
        ),
        Index(
            value = ["attempts", "updatedAtMs", "id"],
            name = PendingLoveEntity.INDEX_ATTEMPTS_UPDATED_AT_ID,
        ),
    ],
)
data class PendingLoveEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val normalizedArtist: String,
    val normalizedTrack: String,
    val artist: String,
    val track: String,
    val album: String? = null,
    val recordingMsid: String? = null,
    val loved: Boolean,
    val attempts: Int = 0,
    val lastError: String? = null,
    val updatedAtMs: Long = System.currentTimeMillis(),
    val visibilityOverride: String? = null,
) {
    companion object {
        const val INDEX_UNIQUE_TRACK =
            "index_pending_loves_normalizedArtist_normalizedTrack"
        const val INDEX_ATTEMPTS_UPDATED_AT_ID =
            "index_pending_loves_attempts_updatedAtMs_id"
    }
}

@Entity(
    tableName = "first_artist_exceptions",
    indices = [
        Index(
            value = ["normalizedArtist"],
            unique = true,
            name = FirstArtistExceptionEntity.INDEX_UNIQUE_NORMALIZED_ARTIST,
        ),
    ],
)
data class FirstArtistExceptionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val artist: String,
    val normalizedArtist: String,
    val createdAtMs: Long = System.currentTimeMillis(),
) {
    companion object {
        const val INDEX_UNIQUE_NORMALIZED_ARTIST =
            "index_first_artist_exceptions_normalizedArtist"
    }
}

@Entity(
    tableName = "album_cache",
    primaryKeys = ["normalizedArtist", "normalizedTrack"],
)
data class AlbumCacheEntity(
    val normalizedArtist: String,
    val normalizedTrack: String,
    val album: String,
    val albumArtist: String = "",
    val releaseMbid: String? = null,
    val hit: Boolean,
    val source: String,
    val updatedAtMs: Long = System.currentTimeMillis(),
    val expiresAtMs: Long,
) {
    companion object {
        const val SOURCE_LOCAL_SESSION = "local_session"
        const val SOURCE_SYNCED_SPIN = "synced_spin"
        const val SOURCE_LOCAL_LOG = "local_log"
        const val SOURCE_MUSICBRAINZ = "musicbrainz"
        const val SOURCE_ITUNES = "itunes"
        const val SOURCE_MISS_MUSICBRAINZ = "miss_musicbrainz"
        const val SOURCE_MISS_ALL = "miss_all"
    }
}
