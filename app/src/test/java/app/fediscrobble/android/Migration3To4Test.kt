package app.fediscrobble.android

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.fediscrobble.android.data.local.AppDatabase
import app.fediscrobble.android.data.local.LocalScrobbleLogEntity
import app.fediscrobble.android.scrobble.BlocklistEngine
import app.fediscrobble.android.scrobble.TagRuleEngine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class Migration3To4Test {

    @Test
    fun `MIGRATION_3_4 preserves v3 rows, adds Wave 1 columns with defaults, and creates blocklist and local log tables`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_3_4_${System.nanoTime()}.db"
        val dbFile: File = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()

        val sqlite = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        sqlite.execSQL(
            "CREATE TABLE IF NOT EXISTS `pending_scrobbles` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `artist` TEXT NOT NULL, `track` TEXT NOT NULL, `album` TEXT NOT NULL, `durationMs` INTEGER, `listenedAtEpochSec` INTEGER NOT NULL, `visibilityOverride` TEXT, `sourcePackage` TEXT NOT NULL, `attempts` INTEGER NOT NULL, `lastError` TEXT, `createdAtMs` INTEGER NOT NULL)"
        )
        sqlite.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_pending_scrobbles_attempts_listenedAtEpochSec_id` ON `pending_scrobbles` (`attempts`, `listenedAtEpochSec`, `id`)"
        )
        sqlite.execSQL(
            "CREATE TABLE IF NOT EXISTS `cached_spins` (`id` TEXT NOT NULL, `track` TEXT NOT NULL, `artist` TEXT NOT NULL, `album` TEXT, `coverUrl` TEXT, `durationMs` INTEGER, `visibility` TEXT NOT NULL, `listenedAtIso` TEXT NOT NULL, `loved` INTEGER NOT NULL, `source` TEXT NOT NULL, `orderIndex` INTEGER NOT NULL, PRIMARY KEY(`id`))"
        )
        sqlite.execSQL(
            "CREATE TABLE IF NOT EXISTS `player_rules` (`packageName` TEXT NOT NULL, `appName` TEXT NOT NULL, `enabled` INTEGER NOT NULL, `autoDetected` INTEGER NOT NULL, `lastSeenAtMs` INTEGER NOT NULL, PRIMARY KEY(`packageName`))"
        )
        sqlite.execSQL(
            "CREATE TABLE IF NOT EXISTS `simple_tag_rules` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `origArtistNormalized` TEXT NOT NULL, `origTrackNormalized` TEXT NOT NULL, `origAlbumNormalized` TEXT NOT NULL, `origArtist` TEXT NOT NULL, `origTrack` TEXT NOT NULL, `origAlbum` TEXT NOT NULL, `newArtist` TEXT NOT NULL, `newTrack` TEXT NOT NULL, `newAlbum` TEXT NOT NULL, `enabled` INTEGER NOT NULL, `updatedAtMs` INTEGER NOT NULL)"
        )
        sqlite.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_simple_tag_rules_origArtistNormalized_origTrackNormalized_origAlbumNormalized` ON `simple_tag_rules` (`origArtistNormalized`, `origTrackNormalized`, `origAlbumNormalized`)"
        )
        sqlite.execSQL(
            "CREATE TABLE IF NOT EXISTS `regex_tag_rules` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `pattern` TEXT NOT NULL, `replacement` TEXT NOT NULL, `applyToTrack` INTEGER NOT NULL, `applyToArtist` INTEGER NOT NULL, `applyToAlbum` INTEGER NOT NULL, `caseSensitive` INTEGER NOT NULL, `packageFilter` TEXT, `enabled` INTEGER NOT NULL, `orderIndex` INTEGER NOT NULL, `updatedAtMs` INTEGER NOT NULL)"
        )
        sqlite.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_regex_tag_rules_orderIndex` ON `regex_tag_rules` (`orderIndex`)"
        )

        sqlite.execSQL(
            "INSERT INTO pending_scrobbles (artist, track, album, durationMs, listenedAtEpochSec, visibilityOverride, sourcePackage, attempts, lastError, createdAtMs) VALUES ('Boards of Canada', 'Roygbiv', 'Music Has the Right to Children', 151000, 1700000000, NULL, 'com.spotify.music', 0, NULL, 1700000000000)"
        )
        sqlite.execSQL(
            "INSERT INTO cached_spins (id, track, artist, album, coverUrl, durationMs, visibility, listenedAtIso, loved, source, orderIndex) VALUES ('spin-v3', 'Olson', 'Boards of Canada', 'Music Has the Right to Children', NULL, 91000, 'public', '2026-12-14T10:00:00Z', 1, 'FediScrobble Android', 0)"
        )
        sqlite.execSQL(
            "INSERT INTO regex_tag_rules (name, pattern, replacement, applyToTrack, applyToArtist, applyToAlbum, caseSensitive, packageFilter, enabled, orderIndex, updatedAtMs) VALUES ('Strip Remaster', '\\\\(Remastered\\\\)', '', 1, 0, 0, 0, NULL, 1, 0, 1700000000000)"
        )
        sqlite.version = 3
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
            val pending = migratedDb.pendingScrobbleDao().listEligibleOldest(limit = 10)
            assertEquals(1, pending.size)
            assertEquals("Roygbiv", pending.first().track)
            assertNull(pending.first().recordingMbid)
            assertNull(pending.first().mediaPlayer)

            val spins = migratedDb.cachedSpinDao().observeAll().first()
            assertEquals(1, spins.size)
            assertEquals("Olson", spins.first().track)
            assertNull(spins.first().albumArtist)

            val regexRules = migratedDb.regexTagRuleDao().listAll()
            assertEquals(1, regexRules.size)
            assertFalse(regexRules.first().applyToAlbumArtist)
            assertFalse(regexRules.first().extractMode)
            assertEquals(TagRuleEngine.SOURCE_TRACK, regexRules.first().extractSourceField)
            assertNull(regexRules.first().remoteRuleId)

            migratedDb.blocklistDao().upsert(
                BlocklistEngine.createEntry(
                    kind = BlocklistEngine.KIND_ARTIST,
                    artist = "Blocked Artist",
                    action = BlocklistEngine.ACTION_MUTE_PLAYBACK,
                )
            )
            val blocked = migratedDb.blocklistDao().listAll()
            assertEquals(1, blocked.size)
            assertEquals("blocked artist", blocked.first().normalizedArtist)

            migratedDb.localScrobbleLogDao().insert(
                LocalScrobbleLogEntity(
                    listenedAtEpochSec = 1700000500L,
                    artist = "Autechre",
                    track = "Clipper",
                    album = "Tri Repetae",
                    normalizedArtist = "autechre",
                    normalizedTrack = "clipper",
                    sourcePackage = "com.spotify.music",
                    mediaPlayer = "Spotify",
                    visibility = "public",
                )
            )
            assertEquals(1, migratedDb.localScrobbleLogDao().observeCount().first())

            val tables = mutableListOf<String>()
            migratedDb.openHelper.readableDatabase.query(
                "SELECT name FROM sqlite_master WHERE type = 'table'"
            ).use { cursor ->
                while (cursor.moveToNext()) tables.add(cursor.getString(0))
            }
            assertTrue(tables.contains("blocklist_entries"))
            assertTrue(tables.contains("local_scrobble_log"))
        } finally {
            migratedDb.close()
            context.deleteDatabase(dbName)
        }
    }
}
