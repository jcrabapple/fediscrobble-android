package app.fediscrobble.android

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.fediscrobble.android.data.local.AppDatabase
import coil.Coil
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertSame
import org.junit.Assert.assertNotSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AppContainerProxyTest {

    @Test
    fun `refreshProxyClientFromSettings updates global Coil ImageLoader singleton`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        (context.applicationContext as? FediScrobbleApplication)?.container?.awaitProxyReady()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val container = AppContainer(
            context = context,
            database = db,
        )
        try {
            val beforeLoader = container.imageLoader
            container.refreshProxyClientFromSettings()
            val afterLoader = container.imageLoader
            assertNotSame(beforeLoader, afterLoader)
            assertSame(afterLoader, Coil.imageLoader(context))
        } finally {
            db.close()
        }
    }
}
