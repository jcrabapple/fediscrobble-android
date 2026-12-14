package app.fediscrobble.android

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import app.fediscrobble.android.data.SecureTokenStore
import app.fediscrobble.android.data.SettingsRepository
import app.fediscrobble.android.data.local.AppDatabase
import app.fediscrobble.android.data.remote.FediScrobbleApi
import app.fediscrobble.android.scrobble.ScrobbleSyncWorker
import app.fediscrobble.android.scrobble.ScrobbleTracker
import java.util.concurrent.TimeUnit

class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext
    val database: AppDatabase = AppDatabase.build(appContext)
    val settingsRepository: SettingsRepository = SettingsRepository(appContext)
    val tokenStore: SecureTokenStore = SecureTokenStore(appContext)
    val api: FediScrobbleApi = FediScrobbleApi(
        allowCleartextLocalhost = BuildConfig.DEBUG
    )
    val tracker: ScrobbleTracker = ScrobbleTracker()

    fun enqueueSync() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = OneTimeWorkRequestBuilder<ScrobbleSyncWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(appContext).enqueueUniqueWork(
            ScrobbleSyncWorker.WORK_NAME,
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            request
        )
    }
}
