package app.fediscrobble.android.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        PendingScrobbleEntity::class,
        CachedSpinEntity::class,
        PlayerRuleEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun pendingScrobbleDao(): PendingScrobbleDao
    abstract fun cachedSpinDao(): CachedSpinDao
    abstract fun playerRuleDao(): PlayerRuleDao

    companion object {
        fun build(context: Context): AppDatabase = Room.databaseBuilder(
            context.applicationContext,
            AppDatabase::class.java,
            "fediscrobble.db"
        ).build()
    }
}
