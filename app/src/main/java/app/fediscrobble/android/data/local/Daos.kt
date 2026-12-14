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

    @Query("SELECT * FROM pending_scrobbles ORDER BY listenedAtEpochSec ASC, id ASC LIMIT :limit")
    suspend fun listOldest(limit: Int = 50): List<PendingScrobbleEntity>

    @Query("UPDATE pending_scrobbles SET attempts = attempts + 1, lastError = :error WHERE id = :id")
    suspend fun recordFailure(id: Long, error: String)

    @Query("DELETE FROM pending_scrobbles WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM pending_scrobbles WHERE attempts >= 5")
    suspend fun clearFailed()

    @Query("DELETE FROM pending_scrobbles")
    suspend fun clearAll()
}

@Dao
interface CachedSpinDao {
    @Query("SELECT * FROM cached_spins ORDER BY orderIndex ASC")
    fun observeAll(): Flow<List<CachedSpinEntity>>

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

    @Query("DELETE FROM cached_spins WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface PlayerRuleDao {
    @Query("SELECT * FROM player_rules ORDER BY enabled DESC, appName COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<PlayerRuleEntity>>

    @Query("SELECT * FROM player_rules WHERE packageName = :packageName LIMIT 1")
    suspend fun getByPackage(packageName: String): PlayerRuleEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rule: PlayerRuleEntity)

    @Query("UPDATE player_rules SET enabled = :enabled WHERE packageName = :packageName")
    suspend fun setEnabled(packageName: String, enabled: Boolean)
}
