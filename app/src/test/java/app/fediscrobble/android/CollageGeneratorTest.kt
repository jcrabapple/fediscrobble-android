package app.fediscrobble.android

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import app.fediscrobble.android.ui.collage.CollageGenerator
import app.fediscrobble.android.ui.collage.CollageSpec
import app.fediscrobble.android.ui.collage.CollageTileData
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CollageGeneratorTest {

    @Test
    fun `renderCollageBitmap generates exact grid dimensions with vinyl fallback and saves FileProvider PNG`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val items = (1..10).map { idx ->
            CollageTileData(
                title = "Album $idx",
                subtitle = "Artist $idx",
                playCount = 50 - idx,
                coverUrl = if (idx == 1) "https://example.invalid/cover1.png" else null,
                seed = "Artist $idx:Album $idx",
            )
        }
        val fakeCover = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        val spec3 = CollageSpec(gridSize = 3, category = "albums", period = "7d", tileSizePx = 150)
        val bmp3 = CollageGenerator.renderCollageBitmap(
            spec = spec3,
            items = items,
            bitmapsByUrl = mapOf("https://example.invalid/cover1.png" to fakeCover),
        )
        assertEquals(450, bmp3.width)
        assertEquals(450, bmp3.height)

        val spec5 = CollageSpec(gridSize = 5, category = "artists", period = "30d", showLabels = true, showCounts = false, tileSizePx = 120)
        val bmp5 = CollageGenerator.renderCollageBitmap(spec5, items)
        assertEquals(600, bmp5.width)
        assertEquals(600, bmp5.height)

        val (file, uri) = CollageGenerator.saveCollagePng(context, bmp3, nowMs = 1700000000000L)
        assertTrue(file.exists())
        assertTrue(file.length() > 0L)
        assertTrue(uri.toString().contains(".fileprovider"))

        val alt = CollageGenerator.buildShareAltText(spec3, items)
        assertTrue(alt.contains("3×3"))
        assertTrue(alt.contains("Artist 1 — Album 1"))
    }
}
