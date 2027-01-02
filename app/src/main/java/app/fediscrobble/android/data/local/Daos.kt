package app.fediscrobble.android.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface PendingScrobbleDao {
    @Insert
    suspend fun insert(item: PendingScrobbleEntity): Long

    @Query("SELECT COUNT(*) FROM pending_scrobbles")
    fun observeCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM pending_scrobbles WHERE attempts >= 5")
    fun observeFailedCount(): Flow<Int>

    @Query(
        "SELECT * FROM pending_scrobbles " +
            "ORDER BY CASE WHEN attempts >= :maxAttempts THEN 0 ELSE 1 END ASC, " +
            "listenedAtEpochSec DESC, id DESC"
    )
    fun observeAll(maxAttempts: Int = 5): Flow<List<PendingScrobbleEntity>>

    @Query(
        "SELECT * FROM pending_scrobbles " +
            "WHERE attempts < :maxAttempts " +
            "ORDER BY listenedAtEpochSec ASC, id ASC LIMIT :limit"
    )
    suspend fun listOldest(limit: Int = 50, maxAttempts: Int = 5): List<PendingScrobbleEntity>

    @Query(
        "SELECT * FROM pending_scrobbles WHERE attempts < :maxAttempts " +
            "ORDER BY listenedAtEpochSec ASC, id ASC LIMIT :limit"
    )
    suspend fun listEligibleOldest(
        maxAttempts: Int = 5,
        limit: Int = 100,
    ): List<PendingScrobbleEntity>

    @Query(
        "SELECT * FROM pending_scrobbles WHERE attempts < :maxAttempts " +
            "AND (listenedAtEpochSec > :afterListenedAtEpochSec " +
            "OR (listenedAtEpochSec = :afterListenedAtEpochSec AND id > :afterId)) " +
            "ORDER BY listenedAtEpochSec ASC, id ASC LIMIT :limit"
    )
    suspend fun listEligibleOldestAfter(
        maxAttempts: Int = 5,
        afterListenedAtEpochSec: Long,
        afterId: Long,
        limit: Int = 100,
    ): List<PendingScrobbleEntity>

    @Query("UPDATE pending_scrobbles SET attempts = attempts + 1, lastError = :error WHERE id = :id")
    suspend fun recordFailure(id: Long, error: String)

    @Query("UPDATE pending_scrobbles SET attempts = attempts + 1, lastError = :error WHERE id IN (:ids)")
    suspend fun recordFailureByIds(ids: List<Long>, error: String)

    @Query("UPDATE pending_scrobbles SET lastError = :error WHERE id = :id")
    suspend fun recordTransientError(id: Long, error: String)

    @Query("UPDATE pending_scrobbles SET lastError = :error WHERE id IN (:ids)")
    suspend fun recordTransientErrorByIds(ids: List<Long>, error: String)

    @Query("UPDATE pending_scrobbles SET attempts = 0, lastError = NULL WHERE id = :id")
    suspend fun resetAttempts(id: Long)

    @Query("UPDATE pending_scrobbles SET attempts = 0, lastError = NULL WHERE attempts > 0 OR lastError IS NOT NULL")
    suspend fun resetAllFailed()

    @Query(
        "UPDATE pending_scrobbles " +
            "SET artist = :artist, track = :track, album = :album, attempts = 0, lastError = NULL " +
            "WHERE id = :id"
    )
    suspend fun updateMetadataAndReset(id: Long, artist: String, track: String, album: String)

    @Query(
        "SELECT * FROM pending_scrobbles " +
            "WHERE listenedAtEpochSec = :listenedAtEpochSec AND sourcePackage = :sourcePackage " +
            "ORDER BY id DESC LIMIT 1"
    )
    suspend fun findByStartedAtAndPackage(
        listenedAtEpochSec: Long,
        sourcePackage: String,
    ): PendingScrobbleEntity?

    @Query("DELETE FROM pending_scrobbles WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM pending_scrobbles WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("DELETE FROM pending_scrobbles WHERE attempts >= 5")
    suspend fun clearFailed()

    @Query("DELETE FROM pending_scrobbles")
    suspend fun clearAll()
}

@Dao
interface CachedSpinDao {
    @Query("SELECT * FROM cached_spins ORDER BY orderIndex ASC")
    fun observeAll(): Flow<List<CachedSpinEntity>>

    @Query("SELECT * FROM cached_spins ORDER BY orderIndex ASC")
    suspend fun listAllOnce(): List<CachedSpinEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<CachedSpinEntity>)

    @Query("DELETE FROM cached_spins")
    suspend fun clearAll()

    @Transaction
    suspend fun replaceAll(items: List<CachedSpinEntity>) {
        clearAll()
        if (items.isNotEmpty()) {
            insertAll(items)
        }
    }

    @Query("UPDATE cached_spins SET loved = :loved WHERE id = :id")
    suspend fun setLoved(id: String, loved: Boolean)

    @Query("UPDATE cached_spins SET track = :track, artist = :artist, album = :album, coverUrl = :coverUrl WHERE id = :id")
    suspend fun updateMetadata(id: String, track: String, artist: String, album: String?, coverUrl: String?)

    @Query("DELETE FROM cached_spins WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface PlayerRuleDao {
    @Query("SELECT * FROM player_rules ORDER BY enabled DESC, appName COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<PlayerRuleEntity>>

    @Query("SELECT * FROM player_rules ORDER BY enabled DESC, appName COLLATE NOCASE ASC")
    suspend fun listAll(): List<PlayerRuleEntity>

    @Query("SELECT * FROM player_rules WHERE packageName = :packageName LIMIT 1")
    suspend fun getByPackage(packageName: String): PlayerRuleEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rule: PlayerRuleEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(rules: List<PlayerRuleEntity>)

    @Query("UPDATE player_rules SET enabled = :enabled WHERE packageName = :packageName")
    suspend fun setEnabled(packageName: String, enabled: Boolean)

    @Query("UPDATE player_rules SET prompted = 1 WHERE packageName = :packageName")
    suspend fun markPrompted(packageName: String)

    @Query("UPDATE player_rules SET appName = :appName, lastSeenAtMs = :lastSeenAtMs WHERE packageName = :packageName")
    suspend fun updateSeen(packageName: String, appName: String, lastSeenAtMs: Long)

    @Query("DELETE FROM player_rules")
    suspend fun clearAll()

    @Transaction
    suspend fun replaceAll(rules: List<PlayerRuleEntity>) {
        clearAll()
        if (rules.isNotEmpty()) {
            upsertAll(rules)
        }
    }
}

@Dao
interface SimpleTagRuleDao {
    @Query("SELECT * FROM simple_tag_rules ORDER BY updatedAtMs DESC, id DESC")
    fun observeAll(): Flow<List<SimpleTagRuleEntity>>

    @Query("SELECT * FROM simple_tag_rules ORDER BY updatedAtMs DESC, id DESC")
    suspend fun listAll(): List<SimpleTagRuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rule: SimpleTagRuleEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(rules: List<SimpleTagRuleEntity>)

    @Query("UPDATE simple_tag_rules SET enabled = :enabled, updatedAtMs = :updatedAtMs WHERE id = :id")
    suspend fun setEnabled(id: Long, enabled: Boolean, updatedAtMs: Long = System.currentTimeMillis())

    @Query("UPDATE simple_tag_rules SET remoteRuleId = :remoteRuleId WHERE id = :id")
    suspend fun setRemoteRuleId(id: Long, remoteRuleId: String?)

    @Query("DELETE FROM simple_tag_rules WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM simple_tag_rules")
    suspend fun clearAll()

    @Transaction
    suspend fun replaceAll(rules: List<SimpleTagRuleEntity>) {
        clearAll()
        if (rules.isNotEmpty()) {
            upsertAll(rules)
        }
    }
}

@Dao
interface RegexTagRuleDao {
    @Query("SELECT * FROM regex_tag_rules ORDER BY orderIndex ASC, id ASC")
    fun observeAll(): Flow<List<RegexTagRuleEntity>>

    @Query("SELECT * FROM regex_tag_rules ORDER BY orderIndex ASC, id ASC")
    suspend fun listAll(): List<RegexTagRuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rule: RegexTagRuleEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(rules: List<RegexTagRuleEntity>)

    @Query("UPDATE regex_tag_rules SET enabled = :enabled, updatedAtMs = :updatedAtMs WHERE id = :id")
    suspend fun setEnabled(id: Long, enabled: Boolean, updatedAtMs: Long = System.currentTimeMillis())

    @Query("UPDATE regex_tag_rules SET remoteRuleId = :remoteRuleId WHERE id = :id")
    suspend fun setRemoteRuleId(id: Long, remoteRuleId: String?)

    @Query("UPDATE regex_tag_rules SET orderIndex = :orderIndex WHERE id = :id")
    suspend fun setOrderIndex(id: Long, orderIndex: Int)

    @Transaction
    suspend fun reorder(orderedIds: List<Long>) {
        orderedIds.forEachIndexed { idx, id ->
            setOrderIndex(id, idx)
        }
    }

    @Query("DELETE FROM regex_tag_rules WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM regex_tag_rules")
    suspend fun clearAll()

    @Transaction
    suspend fun replaceAll(rules: List<RegexTagRuleEntity>) {
        clearAll()
        if (rules.isNotEmpty()) {
            upsertAll(rules)
        }
    }
}

@Dao
interface BlocklistDao {
    @Query("SELECT * FROM blocklist_entries ORDER BY createdAtMs DESC, id DESC")
    fun observeAll(): Flow<List<BlocklistEntryEntity>>

    @Query("SELECT * FROM blocklist_entries ORDER BY createdAtMs DESC, id DESC")
    suspend fun listAll(): List<BlocklistEntryEntity>

    @Query("SELECT * FROM blocklist_entries WHERE enabled = 1 ORDER BY id ASC")
    suspend fun listEnabled(): List<BlocklistEntryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: BlocklistEntryEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entries: List<BlocklistEntryEntity>)

    @Query("UPDATE blocklist_entries SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: Long, enabled: Boolean)

    @Query("UPDATE blocklist_entries SET action = :action WHERE id = :id")
    suspend fun setAction(id: Long, action: String)

    @Query("DELETE FROM blocklist_entries WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM blocklist_entries")
    suspend fun clearAll()

    @Transaction
    suspend fun replaceAll(entries: List<BlocklistEntryEntity>) {
        clearAll()
        if (entries.isNotEmpty()) {
            upsertAll(entries)
        }
    }
}

@Dao
interface LocalScrobbleLogDao {
    @Query("SELECT * FROM local_scrobble_log ORDER BY listenedAtEpochSec DESC, id DESC LIMIT :limit")
    fun observeRecent(limit: Int = 200): Flow<List<LocalScrobbleLogEntity>>

    @Query("SELECT COUNT(*) FROM local_scrobble_log")
    fun observeCount(): Flow<Int>

    @Query("SELECT * FROM local_scrobble_log ORDER BY listenedAtEpochSec DESC, id DESC")
    suspend fun listAllDesc(): List<LocalScrobbleLogEntity>

    @Query("SELECT * FROM local_scrobble_log ORDER BY listenedAtEpochSec ASC, id ASC")
    suspend fun listAllAsc(): List<LocalScrobbleLogEntity>

    @Query(
        "SELECT * FROM local_scrobble_log " +
            "WHERE normalizedArtist = :normalizedArtist AND normalizedTrack = :normalizedTrack AND TRIM(album) != '' " +
            "ORDER BY listenedAtEpochSec DESC, id DESC LIMIT 1"
    )
    suspend fun findLatestWithAlbum(
        normalizedArtist: String,
        normalizedTrack: String,
    ): LocalScrobbleLogEntity?

    @Insert
    suspend fun insert(entry: LocalScrobbleLogEntity): Long

    @Query("DELETE FROM local_scrobble_log WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM local_scrobble_log")
    suspend fun clearAll()
}

@Dao
interface WidgetConfigDao {
    @Query("SELECT * FROM widget_configs ORDER BY appWidgetId ASC")
    fun observeAll(): Flow<List<WidgetConfigEntity>>

    @Query("SELECT * FROM widget_configs ORDER BY appWidgetId ASC")
    suspend fun listAll(): List<WidgetConfigEntity>

    @Query("SELECT * FROM widget_configs WHERE appWidgetId = :appWidgetId LIMIT 1")
    suspend fun getById(appWidgetId: Int): WidgetConfigEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(config: WidgetConfigEntity)

    @Query("DELETE FROM widget_configs WHERE appWidgetId = :appWidgetId")
    suspend fun deleteById(appWidgetId: Int)

    @Query("DELETE FROM widget_configs WHERE appWidgetId IN (:appWidgetIds)")
    suspend fun deleteByIds(appWidgetIds: List<Int>)
}

@Dao
interface PendingLoveDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: PendingLoveEntity): Long

    @Transaction
    suspend fun upsertPreservingMetadata(
        normalizedArtist: String,
        normalizedTrack: String,
        artist: String,
        track: String,
        album: String?,
        recordingMsid: String?,
        loved: Boolean,
        lastError: String?,
        updatedAtMs: Long,
        visibilityOverride: String? = null,
    ): Long {
        val existing = getByNormalizedKey(normalizedArtist, normalizedTrack)
        return upsert(
            PendingLoveEntity(
                normalizedArtist = normalizedArtist,
                normalizedTrack = normalizedTrack,
                artist = artist,
                track = track,
                album = album ?: existing?.album,
                recordingMsid = recordingMsid ?: existing?.recordingMsid,
                loved = loved,
                attempts = 0,
                lastError = lastError,
                updatedAtMs = updatedAtMs,
                visibilityOverride = visibilityOverride ?: existing?.visibilityOverride,
            )
        )
    }

    @Query("SELECT COUNT(*) FROM pending_loves")
    fun observeCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM pending_loves WHERE attempts >= :maxAttempts")
    fun observeFailedCount(maxAttempts: Int = 5): Flow<Int>

    @Query("SELECT * FROM pending_loves ORDER BY updatedAtMs DESC, id DESC")
    fun observeAll(): Flow<List<PendingLoveEntity>>

    @Query("SELECT * FROM pending_loves ORDER BY updatedAtMs ASC, id ASC")
    suspend fun listAll(): List<PendingLoveEntity>

    @Query(
        "SELECT * FROM pending_loves " +
            "WHERE normalizedArtist = :normalizedArtist AND normalizedTrack = :normalizedTrack " +
            "LIMIT 1"
    )
    suspend fun getByNormalizedKey(
        normalizedArtist: String,
        normalizedTrack: String,
    ): PendingLoveEntity?

    @Query(
        "SELECT * FROM pending_loves " +
            "WHERE attempts < :maxAttempts " +
            "ORDER BY updatedAtMs ASC, id ASC LIMIT :limit"
    )
    suspend fun listEligibleOldest(
        maxAttempts: Int = 5,
        limit: Int = 100,
    ): List<PendingLoveEntity>

    @Query("UPDATE pending_loves SET attempts = attempts + 1, lastError = :error WHERE id = :id")
    suspend fun recordFailure(id: Long, error: String)

    @Query("UPDATE pending_loves SET lastError = :error WHERE id = :id")
    suspend fun recordTransientError(id: Long, error: String)

    @Query("UPDATE pending_loves SET attempts = 0, lastError = NULL WHERE id = :id")
    suspend fun resetAttempts(id: Long)

    @Query("UPDATE pending_loves SET attempts = 0, lastError = NULL WHERE attempts > 0 OR lastError IS NOT NULL")
    suspend fun resetAllFailed()

    @Query("DELETE FROM pending_loves WHERE attempts >= :maxAttempts")
    suspend fun deleteFailed(maxAttempts: Int = 5)

    @Query("DELETE FROM pending_loves WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query(
        "DELETE FROM pending_loves " +
            "WHERE normalizedArtist = :normalizedArtist AND normalizedTrack = :normalizedTrack"
    )
    suspend fun deleteByNormalizedKey(
        normalizedArtist: String,
        normalizedTrack: String,
    )

    @Query(
        "DELETE FROM pending_loves " +
            "WHERE normalizedArtist = :normalizedArtist " +
            "AND normalizedTrack = :normalizedTrack " +
            "AND updatedAtMs <= :maxUpdatedAtMs"
    )
    suspend fun deleteByNormalizedKeyIfNotNewer(
        normalizedArtist: String,
        normalizedTrack: String,
        maxUpdatedAtMs: Long,
    )

    @Query("DELETE FROM pending_loves")
    suspend fun clearAll()
}

@Dao
interface AlbumCacheDao {
    @Query(
        "SELECT * FROM album_cache " +
            "WHERE normalizedArtist = :normalizedArtist AND normalizedTrack = :normalizedTrack " +
            "LIMIT 1"
    )
    suspend fun get(
        normalizedArtist: String,
        normalizedTrack: String,
    ): AlbumCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: AlbumCacheEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entries: List<AlbumCacheEntity>)

    @Query("SELECT COUNT(*) FROM album_cache")
    fun observeCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM album_cache")
    suspend fun count(): Int

    @Query("DELETE FROM album_cache")
    suspend fun clearAll()
}
