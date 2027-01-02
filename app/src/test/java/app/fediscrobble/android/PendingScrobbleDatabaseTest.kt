package app.fediscrobble.android

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import app.fediscrobble.android.data.local.AppDatabase
import app.fediscrobble.android.data.local.PendingScrobbleEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PendingScrobbleDatabaseTest {

    private lateinit var context: Context
    private var db: AppDatabase? = null

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        db?.close()
        db = null
    }

    @Test
    fun `migration 1 to 2 preserves existing rows and creates composite index`() = runTest {
        val dbName = "migration_test_${System.nanoTime()}.db"
        context.deleteDatabase(dbName)

        // Create a schema v1 database matching 1.json
        val v1Config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `pending_scrobbles` (" +
                            "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                            "`artist` TEXT NOT NULL, `track` TEXT NOT NULL, `album` TEXT NOT NULL, " +
                            "`durationMs` INTEGER, `listenedAtEpochSec` INTEGER NOT NULL, " +
                            "`visibilityOverride` TEXT, `sourcePackage` TEXT NOT NULL, " +
                            "`attempts` INTEGER NOT NULL, `lastError` TEXT, `createdAtMs` INTEGER NOT NULL)"
                    )
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `cached_spins` (" +
                            "`id` TEXT NOT NULL, `track` TEXT NOT NULL, `artist` TEXT NOT NULL, " +
                            "`album` TEXT, `coverUrl` TEXT, `durationMs` INTEGER, " +
                            "`visibility` TEXT NOT NULL, `listenedAtIso` TEXT NOT NULL, " +
                            "`loved` INTEGER NOT NULL, `source` TEXT NOT NULL, " +
                            "`orderIndex` INTEGER NOT NULL, PRIMARY KEY(`id`))"
                    )
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `player_rules` (" +
                            "`packageName` TEXT NOT NULL, `appName` TEXT NOT NULL, " +
                            "`enabled` INTEGER NOT NULL, `autoDetected` INTEGER NOT NULL, " +
                            "`lastSeenAtMs` INTEGER NOT NULL, PRIMARY KEY(`packageName`))"
                    )
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS room_master_table " +
                            "(id INTEGER PRIMARY KEY, identity_hash TEXT)"
                    )
                    db.execSQL(
                        "INSERT OR REPLACE INTO room_master_table (id, identity_hash) " +
                            "VALUES(42, '501f2df26c9aa43b33ef7575aea8408b')"
                    )
                    db.execSQL(
                        "INSERT INTO pending_scrobbles " +
                            "(artist, track, album, durationMs, listenedAtEpochSec, visibilityOverride, sourcePackage, attempts, lastError, createdAtMs) " +
                            "VALUES ('Kate Bush', 'Cloudbusting', 'Hounds of Love', 310000, 1700000100, NULL, 'com.spotify.music', 0, NULL, 1700000100000)"
                    )
                    db.execSQL(
                        "INSERT INTO pending_scrobbles " +
                            "(artist, track, album, durationMs, listenedAtEpochSec, visibilityOverride, sourcePackage, attempts, lastError, createdAtMs) " +
                            "VALUES ('Broken', 'Bad Track', '', NULL, 1700000050, NULL, 'com.spotify.music', 5, 'HTTP 400', 1700000050000)"
                    )
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()

        FrameworkSQLiteOpenHelperFactory().create(v1Config).use { helper ->
            helper.writableDatabase // triggers onCreate
        }

        // Upgrade via Room using full migration chain (without destructive fallback)
        val migratedDb = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addMigrations(
                AppDatabase.MIGRATION_1_2,
                AppDatabase.MIGRATION_2_3,
                AppDatabase.MIGRATION_3_4,
                AppDatabase.MIGRATION_4_5,
                AppDatabase.MIGRATION_5_6,
                AppDatabase.MIGRATION_6_7,
                AppDatabase.MIGRATION_7_8,
                AppDatabase.MIGRATION_8_9,
                AppDatabase.MIGRATION_9_10,
                AppDatabase.MIGRATION_10_11,
            )
            .allowMainThreadQueries()
            .build()
        db = migratedDb

        val dao = migratedDb.pendingScrobbleDao()
        val eligible = dao.listEligibleOldest(maxAttempts = 5, limit = 100)
        assertEquals(1, eligible.size)
        assertEquals("Cloudbusting", eligible.first().track)
        assertEquals(1, dao.observeFailedCount().first())
        assertEquals(2, dao.observeCount().first())

        val indexNames = mutableListOf<String>()
        migratedDb.openHelper.readableDatabase.query(
            "SELECT name FROM sqlite_master WHERE type = 'index' AND tbl_name = 'pending_scrobbles'"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                indexNames.add(cursor.getString(0))
            }
        }
        assertTrue(
            "Expected composite index in sqlite_master, found $indexNames",
            indexNames.contains(PendingScrobbleEntity.INDEX_ATTEMPTS_LISTENED_AT_ID),
        )

        migratedDb.close()
        db = null
        context.deleteDatabase(dbName)
    }

    @Test
    fun `explain query plan uses composite index for eligible fetch and failed count`() = runTest {
        val database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        db = database

        val dao = database.pendingScrobbleDao()
        repeat(60) { i ->
            dao.insert(
                PendingScrobbleEntity(
                    artist = "Artist $i",
                    track = "Track $i",
                    album = "Album",
                    durationMs = 180_000L,
                    listenedAtEpochSec = 1_700_000_000L + i,
                    visibilityOverride = null,
                    sourcePackage = "com.example.player",
                    attempts = if (i < 50) 5 else 0,
                )
            )
        }

        val sqliteDb = database.openHelper.readableDatabase

        val eligiblePlan = explainQueryPlan(
            sqliteDb,
            "SELECT * FROM pending_scrobbles WHERE attempts < 5 ORDER BY listenedAtEpochSec ASC, id ASC LIMIT 100",
        )
        assertTrue(
            "Expected eligible fetch plan to use composite index, got: $eligiblePlan",
            eligiblePlan.any { it.contains(PendingScrobbleEntity.INDEX_ATTEMPTS_LISTENED_AT_ID) },
        )
        assertFalse(
            "Expected eligible fetch plan to avoid full table scan, got: $eligiblePlan",
            eligiblePlan.any { it.contains("SCAN pending_scrobbles") },
        )

        val failedCountPlan = explainQueryPlan(
            sqliteDb,
            "SELECT COUNT(*) FROM pending_scrobbles WHERE attempts >= 5",
        )
        assertTrue(
            "Expected failed count plan to use covering composite index, got: $failedCountPlan",
            failedCountPlan.any {
                it.contains("COVERING INDEX ${PendingScrobbleEntity.INDEX_ATTEMPTS_LISTENED_AT_ID}")
            },
        )
        assertFalse(
            "Expected failed count plan to avoid full table scan, got: $failedCountPlan",
            failedCountPlan.any { it.contains("SCAN pending_scrobbles") },
        )
    }

    @Test
    fun `dao filters failed rows and supports batched delete and failure recording`() = runTest {
        val database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        db = database

        val dao = database.pendingScrobbleDao()
        repeat(50) { i ->
            dao.insert(
                PendingScrobbleEntity(
                    artist = "Failed Artist",
                    track = "Failed Track $i",
                    album = "",
                    durationMs = null,
                    listenedAtEpochSec = 1_700_000_000L + i,
                    visibilityOverride = null,
                    sourcePackage = "com.example.player",
                    attempts = 5,
                    lastError = "HTTP 400",
                )
            )
        }
        val validIds = (0 until 20).map { i ->
            dao.insert(
                PendingScrobbleEntity(
                    artist = "Valid Artist",
                    track = "Valid Track $i",
                    album = "Album",
                    durationMs = 200_000L,
                    listenedAtEpochSec = 1_700_001_000L + i,
                    visibilityOverride = null,
                    sourcePackage = "com.example.player",
                    attempts = 0,
                )
            )
        }

        val eligible = dao.listEligibleOldest(maxAttempts = 5, limit = 100)
        assertEquals(20, eligible.size)
        assertEquals(validIds, eligible.map { it.id })

        dao.recordFailureByIds(validIds.take(5), "HTTP 503")
        val afterFailure = dao.listEligibleOldest(maxAttempts = 5, limit = 100)
        assertEquals(5, afterFailure.count { it.attempts == 1 && it.lastError == "HTTP 503" })

        dao.deleteByIds(validIds)
        assertEquals(0, dao.listEligibleOldest(maxAttempts = 5, limit = 100).size)
        assertEquals(50, dao.observeFailedCount().first())
    }

    private fun explainQueryPlan(db: SupportSQLiteDatabase, sql: String): List<String> {
        val details = mutableListOf<String>()
        db.query("EXPLAIN QUERY PLAN $sql").use { cursor ->
            val detailIdx = cursor.getColumnIndex("detail").takeIf { it >= 0 } ?: (cursor.columnCount - 1)
            while (cursor.moveToNext()) {
                details.add(cursor.getString(detailIdx))
            }
        }
        return details
    }
}
