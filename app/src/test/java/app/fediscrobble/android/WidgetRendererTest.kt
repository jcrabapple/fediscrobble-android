package app.fediscrobble.android

import android.appwidget.AppWidgetManager
import android.content.Context
import android.graphics.Bitmap
import android.os.Bundle
import androidx.test.core.app.ApplicationProvider
import app.fediscrobble.android.data.AppSettings
import app.fediscrobble.android.data.local.WidgetConfigEntity
import app.fediscrobble.android.ui.widget.WidgetChartRowData
import app.fediscrobble.android.ui.widget.WidgetDisplayState
import app.fediscrobble.android.ui.widget.WidgetRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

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
}
