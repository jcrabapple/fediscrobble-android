package app.fediscrobble.android

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.fediscrobble.android.data.local.AppDatabase
import app.fediscrobble.android.data.local.FirstArtistExceptionEntity
import app.fediscrobble.android.data.local.PendingLoveEntity
import app.fediscrobble.android.data.local.RegexTagRuleEntity
import app.fediscrobble.android.scrobble.BlocklistEngine
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class Migration9To10Test {

    @Test
    fun `MIGRATION_9_10 preserves v9 rows and adds nullable blockAction column to regex_tag_rules`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_9_10_${System.nanoTime()}.db"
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
            "CREATE TABLE IF NOT EXISTS `pending_loves` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `normalizedArtist` TEXT NOT NULL, `normalizedTrack` TEXT NOT NULL, `artist` TEXT NOT NULL, `track` TEXT NOT NULL, `album` TEXT, `recordingMsid` TEXT, `loved` INTEGER NOT NULL, `attempts` INTEGER NOT NULL, `lastError` TEXT, `updatedAtMs` INTEGER NOT NULL, `visibilityOverride` TEXT)"
        )
        sqlite.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `${PendingLoveEntity.INDEX_UNIQUE_TRACK}` ON `pending_loves` (`normalizedArtist`, `normalizedTrack`)"
        )
        sqlite.execSQL(
            "CREATE INDEX IF NOT EXISTS `${PendingLoveEntity.INDEX_ATTEMPTS_UPDATED_AT_ID}` ON `pending_loves` (`attempts`, `updatedAtMs`, `id`)"
        )
        sqlite.execSQL(
            "CREATE TABLE IF NOT EXISTS `first_artist_exceptions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `artist` TEXT NOT NULL, `normalizedArtist` TEXT NOT NULL, `createdAtMs` INTEGER NOT NULL)"
        )
        sqlite.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `${FirstArtistExceptionEntity.INDEX_UNIQUE_NORMALIZED_ARTIST}` ON `first_artist_exceptions` (`normalizedArtist`)"
        )
        sqlite.execSQL(
            "INSERT INTO first_artist_exceptions (artist, normalizedArtist, createdAtMs) VALUES ('Earth, Wind & Fire', 'earth, wind and fire', 1700000000000)"
        )
        sqlite.execSQL(
            "INSERT INTO regex_tag_rules (name, pattern, replacement, applyToTrack, applyToArtist, applyToAlbum, caseSensitive, packageFilter, enabled, orderIndex, updatedAtMs, applyToAlbumArtist, extractMode, extractSourceField, remoteRuleId) VALUES ('Strip Remaster', '\\(Remastered\\)', '', 1, 0, 0, 0, NULL, 1, 0, 1700000000000, 0, 0, 'track', NULL)"
        )
        sqlite.version = 9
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
            val exceptions = migratedDb.firstArtistExceptionDao().listAll()
            assertEquals(1, exceptions.size)
            assertEquals("Earth, Wind & Fire", exceptions.first().artist)

            val rules = migratedDb.regexTagRuleDao().listAll()
            assertEquals(1, rules.size)
            assertEquals("Strip Remaster", rules.first().name)
            assertNull(rules.first().blockAction)

            migratedDb.regexTagRuleDao().upsert(
                RegexTagRuleEntity(
                    name = "Mute sleep noise",
                    pattern = """(?i)\brain sounds\b""",
                    replacement = "",
                    applyToTrack = true,
                    orderIndex = 1,
                    blockAction = BlocklistEngine.ACTION_MUTE_PLAYBACK,
                )
            )
            val updatedRules = migratedDb.regexTagRuleDao().listAll()
            assertEquals(2, updatedRules.size)
            assertEquals(BlocklistEngine.ACTION_MUTE_PLAYBACK, updatedRules[1].blockAction)
        } finally {
            migratedDb.close()
            context.deleteDatabase(dbName)
        }
    }
}
