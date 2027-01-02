package app.fediscrobble.android

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.fediscrobble.android.data.local.AppDatabase
import app.fediscrobble.android.data.local.PendingLoveEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class Migration6To7Test {

    @Test
    fun `MIGRATION_6_7 preserves v6 rows including player_rules reviewed and prompted, creates pending_loves table with unique track index, and coalesces upserts`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_6_7_${System.nanoTime()}.db"
        val dbFile: File = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()

        val sqlite = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        sqlite.execSQL(
            "CREATE TABLE IF NOT EXISTS `pending_scrobbles` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `artist` TEXT NOT NULL, `track` TEXT NOT NULL, `album` TEXT NOT NULL, `durationMs` INTEGER, `listenedAtEpochSec` INTEGER NOT NULL, `visibilityOverride` TEXT, `sourcePackage` TEXT NOT NULL, `attempts` INTEGER NOT NULL, `lastError` TEXT, `createdAtMs` INTEGER NOT NULL, `albumArtist` TEXT, `mediaPlayer` TEXT, `recordingMbid` TEXT, `releaseMbid` TEXT, `trackMbid` TEXT, `artistMbidsJson` TEXT, `isrc` TEXT, `originUrl` TEXT)"
        )
        sqlite.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_pending_scrobbles_attempts_listenedAtEpochSec_id` ON `pending_scrobbles` (`attempts`, `listenedAtEpochSec`, `id`)"
        )
        sqlite.execSQL(
            "CREATE TABLE IF NOT EXISTS `cached_spins` (`id` TEXT NOT NULL, `track` TEXT NOT NULL, `artist` TEXT NOT NULL, `album` TEXT, `coverUrl` TEXT, `durationMs` INTEGER, `visibility` TEXT NOT NULL, `listenedAtIso` TEXT NOT NULL, `loved` INTEGER NOT NULL, `source` TEXT NOT NULL, `orderIndex` INTEGER NOT NULL, `albumArtist` TEXT, `mediaPlayer` TEXT, `sourcePackage` TEXT, PRIMARY KEY(`id`))"
        )
        sqlite.execSQL(
            "CREATE TABLE IF NOT EXISTS `player_rules` (`packageName` TEXT NOT NULL, `appName` TEXT NOT NULL, `enabled` INTEGER NOT NULL, `autoDetected` INTEGER NOT NULL, `lastSeenAtMs` INTEGER NOT NULL, `reviewed` INTEGER NOT NULL DEFAULT 1, `prompted` INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(`packageName`))"
        )
        sqlite.execSQL(
            "CREATE TABLE IF NOT EXISTS `simple_tag_rules` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `origArtistNormalized` TEXT NOT NULL, `origTrackNormalized` TEXT NOT NULL, `origAlbumNormalized` TEXT NOT NULL, `origArtist` TEXT NOT NULL, `origTrack` TEXT NOT NULL, `origAlbum` TEXT NOT NULL, `newArtist` TEXT NOT NULL, `newTrack` TEXT NOT NULL, `newAlbum` TEXT NOT NULL, `enabled` INTEGER NOT NULL, `updatedAtMs` INTEGER NOT NULL, `remoteRuleId` TEXT)"
        )
        sqlite.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_simple_tag_rules_origArtistNormalized_origTrackNormalized_origAlbumNormalized` ON `simple_tag_rules` (`origArtistNormalized`, `origTrackNormalized`, `origAlbumNormalized`)"
        )
        sqlite.execSQL(
            "CREATE TABLE IF NOT EXISTS `regex_tag_rules` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `pattern` TEXT NOT NULL, `replacement` TEXT NOT NULL, `applyToTrack` INTEGER NOT NULL, `applyToArtist` INTEGER NOT NULL, `applyToAlbum` INTEGER NOT NULL, `caseSensitive` INTEGER NOT NULL, `packageFilter` TEXT, `enabled` INTEGER NOT NULL, `orderIndex` INTEGER NOT NULL, `updatedAtMs` INTEGER NOT NULL, `applyToAlbumArtist` INTEGER NOT NULL DEFAULT 0, `extractMode` INTEGER NOT NULL DEFAULT 0, `extractSourceField` TEXT NOT NULL DEFAULT 'track', `remoteRuleId` TEXT)"
        )
        sqlite.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_regex_tag_rules_orderIndex` ON `regex_tag_rules` (`orderIndex`)"
        )
        sqlite.execSQL(
            "CREATE TABLE IF NOT EXISTS `blocklist_entries` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `kind` TEXT NOT NULL, `artist` TEXT NOT NULL, `track` TEXT NOT NULL, `album` TEXT NOT NULL, `packageName` TEXT NOT NULL, `normalizedArtist` TEXT NOT NULL, `normalizedTrack` TEXT NOT NULL, `normalizedAlbum` TEXT NOT NULL, `action` TEXT NOT NULL, `enabled` INTEGER NOT NULL, `createdAtMs` INTEGER NOT NULL)"
        )
        sqlite.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_blocklist_entries_kind_normalizedArtist_normalizedTrack_normalizedAlbum` ON `blocklist_entries` (`kind`, `normalizedArtist`, `normalizedTrack`, `normalizedAlbum`)"
        )
        sqlite.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_blocklist_entries_enabled` ON `blocklist_entries` (`enabled`)"
        )
        sqlite.execSQL(
            "CREATE TABLE IF NOT EXISTS `local_scrobble_log` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `listenedAtEpochSec` INTEGER NOT NULL, `artist` TEXT NOT NULL, `track` TEXT NOT NULL, `album` TEXT NOT NULL, `albumArtist` TEXT NOT NULL, `normalizedArtist` TEXT NOT NULL, `normalizedTrack` TEXT NOT NULL, `durationMs` INTEGER, `sourcePackage` TEXT NOT NULL, `mediaPlayer` TEXT NOT NULL, `visibility` TEXT NOT NULL, `recordingMbid` TEXT, `releaseMbid` TEXT, `trackMbid` TEXT, `artistMbidsJson` TEXT, `isrc` TEXT, `originUrl` TEXT, `createdAtMs` INTEGER NOT NULL)"
        )
        sqlite.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_local_scrobble_log_listenedAtEpochSec` ON `local_scrobble_log` (`listenedAtEpochSec`)"
        )
        sqlite.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_local_scrobble_log_normalizedArtist_normalizedTrack` ON `local_scrobble_log` (`normalizedArtist`, `normalizedTrack`)"
        )
        sqlite.execSQL(
            "CREATE TABLE IF NOT EXISTS `widget_configs` (`appWidgetId` INTEGER NOT NULL, `mode` TEXT NOT NULL, `period` TEXT NOT NULL, `showAlbumArt` INTEGER NOT NULL, `showPlayCounts` INTEGER NOT NULL, `bgOpacityPercent` INTEGER NOT NULL, `themeOverride` TEXT NOT NULL, `updatedAtMs` INTEGER NOT NULL, PRIMARY KEY(`appWidgetId`))"
        )

        sqlite.execSQL(
            "INSERT INTO pending_scrobbles (artist, track, album, durationMs, listenedAtEpochSec, visibilityOverride, sourcePackage, attempts, lastError, createdAtMs) VALUES ('Neon Harbor', 'Midnight Drive', 'After Hours', 260000, 1700000000, NULL, 'com.bandcamp.android', 0, NULL, 1700000000000)"
        )
        sqlite.execSQL(
            "INSERT INTO player_rules (packageName, appName, enabled, autoDetected, lastSeenAtMs, reviewed, prompted) VALUES ('org.oxycblt.auxio', 'Auxio', 0, 1, 1700000000000, 0, 1)"
        )
        sqlite.execSQL(
            "INSERT INTO widget_configs (appWidgetId, mode, period, showAlbumArt, showPlayCounts, bgOpacityPercent, themeOverride, updatedAtMs) VALUES (7, 'now_playing_recent', '7d', 1, 1, 92, 'follow_app', 1700000000000)"
        )
        sqlite.version = 6
        sqlite.close()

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
            val scrobbles = migratedDb.pendingScrobbleDao().listEligibleOldest(limit = 10)
            assertEquals(1, scrobbles.size)
            assertEquals("Midnight Drive", scrobbles.first().track)
            val rule = migratedDb.playerRuleDao().getByPackage("org.oxycblt.auxio")!!
            assertFalse(rule.reviewed)
            assertTrue(rule.prompted)
            assertEquals(7, migratedDb.widgetConfigDao().getById(7)?.appWidgetId)

            val loveDao = migratedDb.pendingLoveDao()
            loveDao.upsert(
                PendingLoveEntity(
                    normalizedArtist = "neon harbor",
                    normalizedTrack = "midnight drive",
                    artist = "Neon Harbor",
                    track = "Midnight Drive",
                    album = "After Hours",
                    recordingMsid = "msid-1",
                    loved = true,
                    updatedAtMs = 1_000L,
                )
            )
            loveDao.upsert(
                PendingLoveEntity(
                    normalizedArtist = "neon harbor",
                    normalizedTrack = "midnight drive",
                    artist = "Neon Harbor",
                    track = "Midnight Drive",
                    album = "After Hours",
                    recordingMsid = "msid-1",
                    loved = false,
                    updatedAtMs = 2_000L,
                )
            )

            assertEquals(1, loveDao.observeCount().first())
            val coalesced = loveDao.getByNormalizedKey("neon harbor", "midnight drive")
            assertFalse(coalesced!!.loved)
            assertEquals(2_000L, coalesced.updatedAtMs)

            val indexNames = mutableListOf<String>()
            migratedDb.openHelper.readableDatabase.query(
                "SELECT name FROM sqlite_master WHERE type = 'index' AND tbl_name = 'pending_loves'"
            ).use { cursor ->
                while (cursor.moveToNext()) indexNames.add(cursor.getString(0))
            }
            assertTrue(indexNames.contains(PendingLoveEntity.INDEX_UNIQUE_TRACK))
            assertTrue(indexNames.contains(PendingLoveEntity.INDEX_ATTEMPTS_UPDATED_AT_ID))
        } finally {
            migratedDb.close()
            context.deleteDatabase(dbName)
        }
    }
}
