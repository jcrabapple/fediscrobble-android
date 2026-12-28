package app.fediscrobble.android.data.local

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
)

@Entity(tableName = "player_rules")
data class PlayerRuleEntity(
    @PrimaryKey val packageName: String,
    val appName: String,
    val enabled: Boolean,
    val autoDetected: Boolean,
    val lastSeenAtMs: Long,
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
)
