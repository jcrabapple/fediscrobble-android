package app.fediscrobble.android

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.fediscrobble.android.data.local.AppDatabase
import app.fediscrobble.android.data.local.PendingScrobbleEntity
import app.fediscrobble.android.data.local.RegexTagRuleEntity
import app.fediscrobble.android.data.local.SimpleTagRuleEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class AppDatabaseMigrationTest {

    @Test
    fun `migration from version 1 through 2 to 3 preserves all rows, creates composite index, and creates tag rule tables`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_test_${System.nanoTime()}.db"
        val dbFile: File = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()

        // Create a version 1 database using exact v1 schema from app/schemas/.../1.json
        val sqlite = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        sqlite.execSQL(
            "CREATE TABLE IF NOT EXISTS `pending_scrobbles` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `artist` TEXT NOT NULL, `track` TEXT NOT NULL, `album` TEXT NOT NULL, `durationMs` INTEGER, `listenedAtEpochSec` INTEGER NOT NULL, `visibilityOverride` TEXT, `sourcePackage` TEXT NOT NULL, `attempts` INTEGER NOT NULL, `lastError` TEXT, `createdAtMs` INTEGER NOT NULL)"
        )
        sqlite.execSQL(
            "CREATE TABLE IF NOT EXISTS `cached_spins` (`id` TEXT NOT NULL, `track` TEXT NOT NULL, `artist` TEXT NOT NULL, `album` TEXT, `coverUrl` TEXT, `durationMs` INTEGER, `visibility` TEXT NOT NULL, `listenedAtIso` TEXT NOT NULL, `loved` INTEGER NOT NULL, `source` TEXT NOT NULL, `orderIndex` INTEGER NOT NULL, PRIMARY KEY(`id`))"
        )
        sqlite.execSQL(
            "CREATE TABLE IF NOT EXISTS `player_rules` (`packageName` TEXT NOT NULL, `appName` TEXT NOT NULL, `enabled` INTEGER NOT NULL, `autoDetected` INTEGER NOT NULL, `lastSeenAtMs` INTEGER NOT NULL, PRIMARY KEY(`packageName`))"
        )
        sqlite.execSQL(
            "INSERT INTO pending_scrobbles (artist, track, album, durationMs, listenedAtEpochSec, visibilityOverride, sourcePackage, attempts, lastError, createdAtMs) VALUES ('Kate Bush', 'Cloudbusting', 'Hounds of Love', 310000, 1700000000, NULL, 'com.spotify.music', 0, NULL, 1700000000000)"
        )
        sqlite.execSQL(
            "INSERT INTO cached_spins (id, track, artist, album, coverUrl, durationMs, visibility, listenedAtIso, loved, source, orderIndex) VALUES ('spin-1', 'Running Up That Hill', 'Kate Bush', 'Hounds of Love', NULL, 298000, 'public', '2026-12-14T09:50:00Z', 1, 'FediScrobble Android', 0)"
        )
        sqlite.execSQL(
            "INSERT INTO player_rules (packageName, appName, enabled, autoDetected, lastSeenAtMs) VALUES ('com.spotify.music', 'Spotify', 1, 1, 1700000000000)"
        )
        sqlite.version = 1
        sqlite.close()

        // Open via Room at version 6 with full migration chain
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

        try {
            // Verify all v1 rows survived intact
            val pending = migratedDb.pendingScrobbleDao().listEligibleOldest(limit = 10)
            assertEquals(1, pending.size)
            assertEquals("Cloudbusting", pending.first().track)

            val spins = migratedDb.cachedSpinDao().observeAll().first()
            assertEquals(1, spins.size)
            assertEquals("Running Up That Hill", spins.first().track)
            assertEquals(true, spins.first().loved)

            val player = migratedDb.playerRuleDao().getByPackage("com.spotify.music")
            assertEquals("Spotify", player?.appName)
            assertEquals(true, player?.enabled)

            // Verify PR #1 composite index exists from MIGRATION_1_2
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

            // Verify new v3 tag rule tables accept inserts and queries cleanly
            migratedDb.simpleTagRuleDao().upsert(
                SimpleTagRuleEntity(
                    origArtistNormalized = "radiohead",
                    origTrackNormalized = "karma police (2017 remastered)",
                    origAlbumNormalized = "",
                    origArtist = "Radiohead",
                    origTrack = "Karma Police (2017 Remastered)",
                    origAlbum = "",
                    newArtist = "Radiohead",
                    newTrack = "Karma Police",
                    newAlbum = "OK Computer",
                )
            )
            migratedDb.regexTagRuleDao().upsert(
                RegexTagRuleEntity(
                    name = "Strip Remastered",
                    pattern = """\((?:[0-9]{4}\s*)?Remaster(?:ed)?\)""",
                    replacement = "",
                    orderIndex = 0,
                )
            )

            assertEquals(1, migratedDb.simpleTagRuleDao().listAll().size)
            assertEquals(1, migratedDb.regexTagRuleDao().listAll().size)
        } finally {
            migratedDb.close()
            context.deleteDatabase(dbName)
        }
    }
}
