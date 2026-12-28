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
    ],
    version = 2,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun pendingScrobbleDao(): PendingScrobbleDao
    abstract fun cachedSpinDao(): CachedSpinDao
    abstract fun playerRuleDao(): PlayerRuleDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS " +
                        "`${PendingScrobbleEntity.INDEX_ATTEMPTS_LISTENED_AT_ID}` " +
                        "ON `pending_scrobbles` (`attempts`, `listenedAtEpochSec`, `id`)"
                )
            }
        }

        fun build(context: Context): AppDatabase = Room.databaseBuilder(
            context.applicationContext,
            AppDatabase::class.java,
            "fediscrobble.db"
        )
            .addMigrations(MIGRATION_1_2)
            .build()
    }
}
