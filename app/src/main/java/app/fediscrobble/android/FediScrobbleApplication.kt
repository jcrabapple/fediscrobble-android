package app.fediscrobble.android

import android.app.Application

class FediScrobbleApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
