package app.fediscrobble.android

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.fediscrobble.android.data.local.AppDatabase
import app.fediscrobble.android.data.local.PlayerRuleEntity
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class Migration5To6Test {

    @Test
    fun `MIGRATION_5_6 preserves existing player_rules with reviewed=true and prompted=false`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_5_6_${System.nanoTime()}.db"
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
            "CREATE TABLE IF NOT EXISTS `player_rules` (`packageName` TEXT NOT NULL, `appName` TEXT NOT NULL, `enabled` INTEGER NOT NULL, `autoDetected` INTEGER NOT NULL, `lastSeenAtMs` INTEGER NOT NULL, PRIMARY KEY(`packageName`))"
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
            "INSERT INTO player_rules (packageName, appName, enabled, autoDetected, lastSeenAtMs) VALUES ('com.google.android.youtube', 'YouTube', 0, 1, 1700000000000)"
        )
        sqlite.version = 5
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
            val yt = migratedDb.playerRuleDao().getByPackage("com.google.android.youtube")
            assertEquals("YouTube", yt?.appName)
            assertFalse(yt!!.enabled)
            assertTrue("Existing v5 rows must default to reviewed=true", yt.reviewed)
            assertFalse("Existing v5 rows must default to prompted=false", yt.prompted)

            migratedDb.playerRuleDao().upsert(
                PlayerRuleEntity(
                    packageName = "org.oxycblt.auxio",
                    appName = "Auxio",
                    enabled = false,
                    autoDetected = true,
                    lastSeenAtMs = 1700000001000L,
                    reviewed = false,
                    prompted = true,
                )
            )
            val auxio = migratedDb.playerRuleDao().getByPackage("org.oxycblt.auxio")
            assertEquals("Auxio", auxio?.appName)
            assertFalse(auxio!!.enabled)
            assertFalse(auxio.reviewed)
            assertTrue(auxio.prompted)
        } finally {
            migratedDb.close()
            context.deleteDatabase(dbName)
        }
    }
}
