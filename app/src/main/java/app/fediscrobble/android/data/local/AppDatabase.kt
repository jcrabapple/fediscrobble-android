package app.fediscrobble.android.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        PendingScrobbleEntity::class,
        CachedSpinEntity::class,
        PlayerRuleEntity::class,
        SimpleTagRuleEntity::class,
        RegexTagRuleEntity::class,
        BlocklistEntryEntity::class,
        LocalScrobbleLogEntity::class,
        WidgetConfigEntity::class,
        PendingLoveEntity::class,
        FirstArtistExceptionEntity::class,
        AlbumCacheEntity::class,
    ],
    version = 11,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun pendingScrobbleDao(): PendingScrobbleDao
    abstract fun pendingLoveDao(): PendingLoveDao
    abstract fun cachedSpinDao(): CachedSpinDao
    abstract fun playerRuleDao(): PlayerRuleDao
    abstract fun simpleTagRuleDao(): SimpleTagRuleDao
    abstract fun regexTagRuleDao(): RegexTagRuleDao
    abstract fun blocklistDao(): BlocklistDao
    abstract fun localScrobbleLogDao(): LocalScrobbleLogDao
    abstract fun widgetConfigDao(): WidgetConfigDao
    abstract fun firstArtistExceptionDao(): FirstArtistExceptionDao
    abstract fun albumCacheDao(): AlbumCacheDao

    companion object {
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS " +
                        "`${PendingScrobbleEntity.INDEX_ATTEMPTS_LISTENED_AT_ID}` " +
                        "ON `pending_scrobbles` (`attempts`, `listenedAtEpochSec`, `id`)"
                )
            }
        }

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `simple_tag_rules` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `origArtistNormalized` TEXT NOT NULL,
                        `origTrackNormalized` TEXT NOT NULL,
                        `origAlbumNormalized` TEXT NOT NULL,
                        `origArtist` TEXT NOT NULL,
                        `origTrack` TEXT NOT NULL,
                        `origAlbum` TEXT NOT NULL,
                        `newArtist` TEXT NOT NULL,
                        `newTrack` TEXT NOT NULL,
                        `newAlbum` TEXT NOT NULL,
                        `enabled` INTEGER NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE UNIQUE INDEX IF NOT EXISTS `index_simple_tag_rules_origArtistNormalized_origTrackNormalized_origAlbumNormalized`
                    ON `simple_tag_rules` (`origArtistNormalized`, `origTrackNormalized`, `origAlbumNormalized`)
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `regex_tag_rules` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `pattern` TEXT NOT NULL,
                        `replacement` TEXT NOT NULL,
                        `applyToTrack` INTEGER NOT NULL,
                        `applyToArtist` INTEGER NOT NULL,
                        `applyToAlbum` INTEGER NOT NULL,
                        `caseSensitive` INTEGER NOT NULL,
                        `packageFilter` TEXT,
                        `enabled` INTEGER NOT NULL,
                        `orderIndex` INTEGER NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE INDEX IF NOT EXISTS `index_regex_tag_rules_orderIndex`
                    ON `regex_tag_rules` (`orderIndex`)
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `pending_scrobbles` ADD COLUMN `albumArtist` TEXT")
                db.execSQL("ALTER TABLE `pending_scrobbles` ADD COLUMN `mediaPlayer` TEXT")
                db.execSQL("ALTER TABLE `pending_scrobbles` ADD COLUMN `recordingMbid` TEXT")
                db.execSQL("ALTER TABLE `pending_scrobbles` ADD COLUMN `releaseMbid` TEXT")
                db.execSQL("ALTER TABLE `pending_scrobbles` ADD COLUMN `trackMbid` TEXT")
                db.execSQL("ALTER TABLE `pending_scrobbles` ADD COLUMN `artistMbidsJson` TEXT")
                db.execSQL("ALTER TABLE `pending_scrobbles` ADD COLUMN `isrc` TEXT")
                db.execSQL("ALTER TABLE `pending_scrobbles` ADD COLUMN `originUrl` TEXT")

                db.execSQL("ALTER TABLE `cached_spins` ADD COLUMN `albumArtist` TEXT")
                db.execSQL("ALTER TABLE `cached_spins` ADD COLUMN `mediaPlayer` TEXT")
                db.execSQL("ALTER TABLE `cached_spins` ADD COLUMN `sourcePackage` TEXT")

                db.execSQL("ALTER TABLE `regex_tag_rules` ADD COLUMN `applyToAlbumArtist` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `regex_tag_rules` ADD COLUMN `extractMode` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `regex_tag_rules` ADD COLUMN `extractSourceField` TEXT NOT NULL DEFAULT 'track'")
                db.execSQL("ALTER TABLE `regex_tag_rules` ADD COLUMN `remoteRuleId` TEXT")

                db.execSQL("ALTER TABLE `simple_tag_rules` ADD COLUMN `remoteRuleId` TEXT")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `blocklist_entries` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `kind` TEXT NOT NULL,
                        `artist` TEXT NOT NULL,
                        `track` TEXT NOT NULL,
                        `album` TEXT NOT NULL,
                        `packageName` TEXT NOT NULL,
                        `normalizedArtist` TEXT NOT NULL,
                        `normalizedTrack` TEXT NOT NULL,
                        `normalizedAlbum` TEXT NOT NULL,
                        `action` TEXT NOT NULL,
                        `enabled` INTEGER NOT NULL,
                        `createdAtMs` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE UNIQUE INDEX IF NOT EXISTS `index_blocklist_entries_kind_normalizedArtist_normalizedTrack_normalizedAlbum`
                    ON `blocklist_entries` (`kind`, `normalizedArtist`, `normalizedTrack`, `normalizedAlbum`)
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE INDEX IF NOT EXISTS `index_blocklist_entries_enabled`
                    ON `blocklist_entries` (`enabled`)
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `local_scrobble_log` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `listenedAtEpochSec` INTEGER NOT NULL,
                        `artist` TEXT NOT NULL,
                        `track` TEXT NOT NULL,
                        `album` TEXT NOT NULL,
                        `albumArtist` TEXT NOT NULL,
                        `normalizedArtist` TEXT NOT NULL,
                        `normalizedTrack` TEXT NOT NULL,
                        `durationMs` INTEGER,
                        `sourcePackage` TEXT NOT NULL,
                        `mediaPlayer` TEXT NOT NULL,
                        `visibility` TEXT NOT NULL,
                        `recordingMbid` TEXT,
                        `releaseMbid` TEXT,
                        `trackMbid` TEXT,
                        `artistMbidsJson` TEXT,
                        `isrc` TEXT,
                        `originUrl` TEXT,
                        `createdAtMs` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE INDEX IF NOT EXISTS `index_local_scrobble_log_listenedAtEpochSec`
                    ON `local_scrobble_log` (`listenedAtEpochSec`)
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE INDEX IF NOT EXISTS `index_local_scrobble_log_normalizedArtist_normalizedTrack`
                    ON `local_scrobble_log` (`normalizedArtist`, `normalizedTrack`)
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_4_5: Migration = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `widget_configs` (
                        `appWidgetId` INTEGER NOT NULL,
                        `mode` TEXT NOT NULL,
                        `period` TEXT NOT NULL,
                        `showAlbumArt` INTEGER NOT NULL,
                        `showPlayCounts` INTEGER NOT NULL,
                        `bgOpacityPercent` INTEGER NOT NULL,
                        `themeOverride` TEXT NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`appWidgetId`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_5_6: Migration = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `player_rules` ADD COLUMN `reviewed` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `player_rules` ADD COLUMN `prompted` INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_6_7: Migration = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `pending_loves` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `normalizedArtist` TEXT NOT NULL,
                        `normalizedTrack` TEXT NOT NULL,
                        `artist` TEXT NOT NULL,
                        `track` TEXT NOT NULL,
                        `album` TEXT,
                        `recordingMsid` TEXT,
                        `loved` INTEGER NOT NULL,
                        `attempts` INTEGER NOT NULL,
                        `lastError` TEXT,
                        `updatedAtMs` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE UNIQUE INDEX IF NOT EXISTS `${PendingLoveEntity.INDEX_UNIQUE_TRACK}`
                    ON `pending_loves` (`normalizedArtist`, `normalizedTrack`)
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE INDEX IF NOT EXISTS `${PendingLoveEntity.INDEX_ATTEMPTS_UPDATED_AT_ID}`
                    ON `pending_loves` (`attempts`, `updatedAtMs`, `id`)
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_7_8: Migration = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `pending_loves` ADD COLUMN `visibilityOverride` TEXT")
            }
        }

        val MIGRATION_8_9: Migration = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `first_artist_exceptions` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `artist` TEXT NOT NULL,
                        `normalizedArtist` TEXT NOT NULL,
                        `createdAtMs` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE UNIQUE INDEX IF NOT EXISTS `${FirstArtistExceptionEntity.INDEX_UNIQUE_NORMALIZED_ARTIST}`
                    ON `first_artist_exceptions` (`normalizedArtist`)
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_9_10: Migration = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `regex_tag_rules` ADD COLUMN `blockAction` TEXT")
            }
        }

        val MIGRATION_10_11: Migration = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `regex_tag_rules` ADD COLUMN `fetchAlbum` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `pending_scrobbles` ADD COLUMN `fetchAlbum` INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `album_cache` (
                        `normalizedArtist` TEXT NOT NULL,
                        `normalizedTrack` TEXT NOT NULL,
                        `album` TEXT NOT NULL,
                        `albumArtist` TEXT NOT NULL,
                        `releaseMbid` TEXT,
                        `hit` INTEGER NOT NULL,
                        `source` TEXT NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        `expiresAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`normalizedArtist`, `normalizedTrack`)
                    )
                    """.trimIndent()
                )
            }
        }

        fun build(context: Context): AppDatabase = Room.databaseBuilder(
            context.applicationContext,
            AppDatabase::class.java,
            "fediscrobble.db"
        )
            .addMigrations(
                MIGRATION_1_2,
                MIGRATION_2_3,
                MIGRATION_3_4,
                MIGRATION_4_5,
                MIGRATION_5_6,
                MIGRATION_6_7,
                MIGRATION_7_8,
                MIGRATION_8_9,
                MIGRATION_9_10,
                MIGRATION_10_11,
            )
            .build()
    }
}
