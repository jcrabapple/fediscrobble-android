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
    ],
    version = 3,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun pendingScrobbleDao(): PendingScrobbleDao
    abstract fun cachedSpinDao(): CachedSpinDao
    abstract fun playerRuleDao(): PlayerRuleDao
    abstract fun simpleTagRuleDao(): SimpleTagRuleDao
    abstract fun regexTagRuleDao(): RegexTagRuleDao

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

        fun build(context: Context): AppDatabase = Room.databaseBuilder(
            context.applicationContext,
            AppDatabase::class.java,
            "fediscrobble.db"
        )
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
            .build()
    }
}
