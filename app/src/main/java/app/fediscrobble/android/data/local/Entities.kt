package app.fediscrobble.android.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "pending_scrobbles")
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
)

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
