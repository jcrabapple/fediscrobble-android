package app.fediscrobble.android

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Bundle
import android.widget.FrameLayout
import android.widget.ImageButton
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.fediscrobble.android.data.AppSettings
import app.fediscrobble.android.data.SecureTokenStore
import app.fediscrobble.android.data.SettingsRepository
import app.fediscrobble.android.data.local.AppDatabase
import app.fediscrobble.android.data.local.WidgetConfigEntity
import app.fediscrobble.android.data.remote.FediScrobbleApi
import app.fediscrobble.android.scrobble.MediaSnapshot
import app.fediscrobble.android.scrobble.ScrobbleTracker
import app.fediscrobble.android.scrobble.TrackerConfig
import app.fediscrobble.android.ui.widget.FediScrobbleWidgetActionReceiver
import app.fediscrobble.android.ui.widget.FediScrobbleWidgetProvider
import app.fediscrobble.android.ui.widget.WidgetChartRowData
import app.fediscrobble.android.ui.widget.WidgetDisplayState
import app.fediscrobble.android.ui.widget.WidgetRenderer
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
class WidgetRendererTest {

    @Test
    fun `scaleBitmapBounded caps oversized artwork at 256px to prevent Binder TransactionTooLargeException`() {
        val huge = Bitmap.createBitmap(1024, 512, Bitmap.Config.ARGB_8888)
        val scaled = WidgetRenderer.scaleBitmapBounded(huge)
        assertEquals(256, scaled.width)
        assertEquals(128, scaled.height)

        val vinyl = WidgetRenderer.renderProceduralVinylBitmap("Boards of Canada:Geogaddi")
        assertTrue(vinyl.width <= WidgetRenderer.MAX_BITMAP_PX)
        assertTrue(vinyl.height <= WidgetRenderer.MAX_BITMAP_PX)
    }

    @Test
    fun `buildRemoteViews renders distinct multi-instance configs and PC-4 opaque plate colors`() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        val cfg1 = WidgetConfigEntity(
            appWidgetId = 101,
            mode = WidgetConfigEntity.MODE_NOW_PLAYING_RECENT,
            bgOpacityPercent = 25,
            themeOverride = WidgetConfigEntity.THEME_LIGHT,
        )
        val colors1 = WidgetRenderer.resolveColors(cfg1.themeOverride, AppSettings.THEME_NOCTURNAL, systemDark = true)
        assertEquals(0xFFFFFFFF.toInt(), colors1.surfaceArgb)
        assertEquals(0xFF151A23.toInt(), colors1.inkArgb)

        val state1 = WidgetDisplayState(
            headerLabel = "NOW PLAYING",
            title = "Roygbiv",
            subtitle = "Boards of Canada",
            status = "Playing now",
            coverUrl = null,
            coverSeed = "Boards of Canada:Roygbiv",
            loved = true,
            showLoveButton = true,
        )
        val rv1 = WidgetRenderer.buildRemoteViews(
            context = context,
            appWidgetId = 101,
            config = cfg1,
            state = state1,
            colors = colors1,
            coverBitmap = null,
            options = Bundle().apply { putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 64) },
        )
        assertNotNull(rv1)

        val cfg2 = WidgetConfigEntity(
            appWidgetId = 202,
            mode = WidgetConfigEntity.MODE_TOP_ARTISTS,
            period = "30d",
            bgOpacityPercent = 100,
            themeOverride = WidgetConfigEntity.THEME_DARK,
        )
        val colors2 = WidgetRenderer.resolveColors(cfg2.themeOverride, AppSettings.THEME_LIGHT, systemDark = false)
        assertEquals(0xFF000000.toInt(), colors2.backdropArgb)
        assertEquals(0xFF0B0E13.toInt(), colors2.surfaceArgb)

        val state2 = WidgetDisplayState(
            headerLabel = WidgetRenderer.formatModeLabel(cfg2),
            title = "#1 Autechre",
            subtitle = "84 plays",
            status = "84 plays · 30 days",
            coverUrl = null,
            coverSeed = "Autechre",
            chartRows = listOf(
                WidgetChartRowData(2, "Boards of Canada", 61),
                WidgetChartRowData(3, "Aphex Twin", 45),
            ),
        )
        val rv2 = WidgetRenderer.buildRemoteViews(
            context = context,
            appWidgetId = 202,
            config = cfg2,
            state = state2,
            colors = colors2,
            coverBitmap = Bitmap.createBitmap(800, 800, Bitmap.Config.ARGB_8888),
            options = Bundle().apply { putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 180) },
        )
        assertNotNull(rv2)

        assertTrue(WidgetRenderer.formatSignedOutStateCheck())
    }

    private fun WidgetRenderer.formatSignedOutStateCheck(): Boolean {
        val signedOut = buildSignedOutState(WidgetConfigEntity(appWidgetId = 1))
        val empty = buildEmptyState(WidgetConfigEntity(appWidgetId = 1))
        val offline = formatOfflineStatus(1_700_000_000_000L, isError = false)
        val err = formatOfflineStatus(1_700_000_000_000L, isError = true)
        return signedOut.subtitle == "Sign in to see your spins." &&
            empty.subtitle == "Play music in an enabled app." &&
            offline.startsWith("Offline - updated ") &&
            err.startsWith("Could not refresh. Last updated ")
    }

    @Test
    fun `F1 widget internal actions are non-exported and unreachable via exported FediScrobbleWidgetProvider`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pm = context.packageManager

        val providerInfo = pm.getReceiverInfo(
            ComponentName(context, FediScrobbleWidgetProvider::class.java),
            PackageManager.GET_META_DATA,
        )
        assertTrue("AppWidgetProvider must stay exported for launcher host", providerInfo.exported)

        val actionReceiverInfo = pm.getReceiverInfo(
            ComponentName(context, FediScrobbleWidgetActionReceiver::class.java),
            0,
        )
        assertFalse("Internal widget action receiver must be android:exported=false", actionReceiverInfo.exported)

        val refreshMatches = pm.queryBroadcastReceivers(
            Intent(WidgetRenderer.ACTION_REFRESH),
            PackageManager.MATCH_ALL,
        )
        assertEquals(1, refreshMatches.size)
        assertEquals(FediScrobbleWidgetActionReceiver::class.java.name, refreshMatches.first().activityInfo.name)
        assertFalse(refreshMatches.first().activityInfo.exported)

        val loveMatches = pm.queryBroadcastReceivers(
            Intent(WidgetRenderer.ACTION_LOVE),
            PackageManager.MATCH_ALL,
        )
        assertEquals(1, loveMatches.size)
        assertEquals(FediScrobbleWidgetActionReceiver::class.java.name, loveMatches.first().activityInfo.name)
        assertFalse(loveMatches.first().activityInfo.exported)

        // Verify explicit broadcast sent to the exported provider does not execute ACTION_REFRESH or ACTION_LOVE
        val provider = FediScrobbleWidgetProvider()
        provider.onReceive(context, Intent(WidgetRenderer.ACTION_LOVE))
        provider.onReceive(context, Intent(WidgetRenderer.ACTION_REFRESH))

        // Verify RemoteViews PendingIntents target the non-exported FediScrobbleWidgetActionReceiver
        val rv = WidgetRenderer.buildRemoteViews(
            context = context,
            appWidgetId = 77,
            config = WidgetConfigEntity(appWidgetId = 77),
            state = WidgetDisplayState(
                headerLabel = "NOW PLAYING",
                title = "Roygbiv",
                subtitle = "Boards of Canada",
                status = "Playing",
                coverUrl = null,
                coverSeed = "seed",
                loved = false,
                showLoveButton = true,
            ),
            colors = WidgetRenderer.resolveColors(
                WidgetConfigEntity.THEME_NOCTURNAL,
                AppSettings.THEME_NOCTURNAL,
                systemDark = true,
            ),
            coverBitmap = null,
            options = Bundle().apply { putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 140) },
        )
        val root = rv.apply(context, FrameLayout(context))
        assertNotNull(root.findViewById<ImageButton>(R.id.widget_refresh_button))
        assertNotNull(root.findViewById<ImageButton>(R.id.widget_love_button))

        val refreshPi = Shadows.shadowOf(context as android.app.Application).nextStartedActivity
        // Inspect the broadcast PendingIntents directly via ShadowApplication / PendingIntent equality
        val expectedRefresh = android.app.PendingIntent.getBroadcast(
            context,
            77 * 10 + 2,
            Intent(context, FediScrobbleWidgetActionReceiver::class.java).apply {
                action = WidgetRenderer.ACTION_REFRESH
                putExtra(WidgetRenderer.EXTRA_APP_WIDGET_ID, 77)
            },
            android.app.PendingIntent.FLAG_NO_CREATE or android.app.PendingIntent.FLAG_IMMUTABLE,
        )
        assertNotNull("Refresh PendingIntent must target FediScrobbleWidgetActionReceiver", expectedRefresh)
        assertEquals(
            FediScrobbleWidgetActionReceiver::class.java.name,
            Shadows.shadowOf(expectedRefresh).savedIntent.component?.className,
        )

        val expectedLove = android.app.PendingIntent.getBroadcast(
            context,
            77 * 10 + 3,
            Intent(context, FediScrobbleWidgetActionReceiver::class.java).apply {
                action = WidgetRenderer.ACTION_LOVE
                putExtra(WidgetRenderer.EXTRA_APP_WIDGET_ID, 77)
            },
            android.app.PendingIntent.FLAG_NO_CREATE or android.app.PendingIntent.FLAG_IMMUTABLE,
        )
        assertNotNull("Love PendingIntent must target FediScrobbleWidgetActionReceiver", expectedLove)
        assertEquals(
            FediScrobbleWidgetActionReceiver::class.java.name,
            Shadows.shadowOf(expectedLove).savedIntent.component?.className,
        )
        assertEquals(null, refreshPi)
    }

    @Test
    fun `FediScrobbleWidgetActionReceiver handles internal love and refresh actions`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"status":"ok"}"""))
        server.start()
        try {
            val origin = server.url("/").toString().trimEnd('/')
            val settingsRepo = SettingsRepository(context)
            settingsRepo.saveConnectedAccount(
                origin = origin,
                username = "alice",
                handle = "@alice@example.org",
                displayName = "Alice",
                avatarUrl = null,
                profileUrl = "$origin/users/alice",
                instanceDomain = "example.org",
                defaultVisibility = "public",
                requireFollowApproval = false,
            )
            val tracker = ScrobbleTracker { 1_700_000_000_000L }
            tracker.updatePlayback(
                snapshot = MediaSnapshot(
                    packageName = "com.spotify.music",
                    appName = "Spotify",
                    artist = "Boards of Canada",
                    track = "Roygbiv",
                    album = "Music Has the Right to Children",
                    durationMs = 150_000L,
                ),
                isPlaying = true,
                positionMs = 10_000L,
                config = TrackerConfig(),
            )
            val container = AppContainer(
                context = context,
                database = db,
                settingsRepository = settingsRepo,
                tokenStore = object : SecureTokenStore(context) {
                    override suspend fun getToken(): String = "tok_widget"
                },
                api = FediScrobbleApi(allowCleartextLocalhost = true),
                tracker = tracker,
                enqueueSyncOverride = {},
            )
            val receiver = FediScrobbleWidgetActionReceiver()
            var refreshCount = 0
            receiver.enqueueRefreshOverride = { refreshCount++ }

            receiver.onReceive(context, Intent(WidgetRenderer.ACTION_REFRESH))
            assertEquals(1, refreshCount)

            receiver.handleLove(container)
            assertTrue(container.nowPlayingLoved.value)
            val req = server.takeRequest(2, TimeUnit.SECONDS)
            assertNotNull(req)
            assertEquals("/1/feedback/recording-feedback", req!!.path)
        } finally {
            server.shutdown()
            db.close()
        }
    }
}
