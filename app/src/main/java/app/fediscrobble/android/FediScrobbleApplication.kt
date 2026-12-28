package app.fediscrobble.android

import android.app.Application
import app.fediscrobble.android.scrobble.NotificationChannels

class FediScrobbleApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        NotificationChannels.ensureCreated(this)
        container = AppContainer(this)
    }
}
