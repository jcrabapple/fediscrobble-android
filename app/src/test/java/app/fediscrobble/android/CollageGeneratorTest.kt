package app.fediscrobble.android

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import app.fediscrobble.android.ui.collage.CollageGenerator
import app.fediscrobble.android.ui.collage.CollageSpec
import app.fediscrobble.android.ui.collage.CollageTileData
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import okhttp3.Cache
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
class CollageGeneratorTest {

    private fun samplePngBytes(sizePx: Int = 32): ByteArray {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(0xFF2EE5B5.toInt())
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        bmp.recycle()
        return out.toByteArray()
    }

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

    @Test
    fun `fetchCoverBitmaps downloads 25 distinct URLs with at most 6 concurrent requests`() = runBlocking {
        val pngBytes = samplePngBytes()
        val inFlight = AtomicInteger(0)
        val maxInFlight = AtomicInteger(0)
        val totalServed = AtomicInteger(0)

        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val active = inFlight.incrementAndGet()
                maxInFlight.accumulateAndGet(active, ::maxOf)
                totalServed.incrementAndGet()
                return try {
                    Thread.sleep(60)
                    MockResponse()
                        .setResponseCode(200)
                        .addHeader("Content-Type", "image/png")
                        .setBody(Buffer().write(pngBytes))
                } finally {
                    inFlight.decrementAndGet()
                }
            }
        }
        server.start()

        try {
            val client = OkHttpClient.Builder().build()
            val urls = buildList {
                add("file:///local/ignored.png")
                add("ftp://example.invalid/ignored.png")
                for (i in 1..28) {
                    val url = server.url("/cover/$i.png").toString()
                    add(url)
                    if (i <= 3) add(url) // duplicates should be deduped
                }
            }

            val bitmaps = CollageGenerator.fetchCoverBitmaps(client, urls, maxEdgePx = 120)

            assertEquals(CollageGenerator.MAX_COVER_URLS, bitmaps.size)
            assertEquals(CollageGenerator.MAX_COVER_URLS, totalServed.get())
            assertTrue(
                "Expected max in-flight <= ${CollageGenerator.MAX_CONCURRENT_COVER_FETCHES}, was ${maxInFlight.get()}",
                maxInFlight.get() <= CollageGenerator.MAX_CONCURRENT_COVER_FETCHES,
            )
            assertTrue(
                "Expected parallel downloads (maxInFlight >= 2), was ${maxInFlight.get()}",
                maxInFlight.get() >= 2,
            )
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `fetchCoverBitmaps achieves parallel speedup over sequential wall-clock time and preserves partial success`() = runBlocking {
        val pngBytes = samplePngBytes()
        val perRequestDelayMs = 100L
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return when (request.path) {
                    "/cover/fail.png" -> {
                        Thread.sleep(perRequestDelayMs)
                        MockResponse().setResponseCode(500).setBody("server error")
                    }
                    "/cover/malformed.png" -> {
                        Thread.sleep(perRequestDelayMs)
                        MockResponse()
                            .setResponseCode(200)
                            .addHeader("Content-Type", "image/png")
                            .setBody("")
                    }
                    else -> {
                        Thread.sleep(perRequestDelayMs)
                        MockResponse()
                            .setResponseCode(200)
                            .addHeader("Content-Type", "image/png")
                            .setBody(Buffer().write(pngBytes))
                    }
                }
            }
        }
        server.start()

        try {
            val client = OkHttpClient.Builder().build()
            val urls = buildList {
                for (i in 1..23) add(server.url("/cover/$i.png").toString())
                add(server.url("/cover/fail.png").toString())
                add(server.url("/cover/malformed.png").toString())
            }

            val startNs = System.nanoTime()
            val bitmaps = CollageGenerator.fetchCoverBitmaps(client, urls, maxEdgePx = 120)
            val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs)

            // 23 healthy covers succeed; failed & malformed return null for vinyl fallback
            assertEquals(23, bitmaps.size)
            assertFalse(bitmaps.containsKey(server.url("/cover/fail.png").toString()))
            assertFalse(bitmaps.containsKey(server.url("/cover/malformed.png").toString()))

            // Sequential wall-clock for 25 * 100ms would be >= 2500ms.
            // With K=6 parallelism (5 waves * 100ms = ~500ms), expect well under half of sequential time.
            val sequentialFloorMs = 25 * perRequestDelayMs
            assertTrue(
                "Expected parallel fetch (${elapsedMs}ms) to be significantly faster than sequential (${sequentialFloorMs}ms)",
                elapsedMs < sequentialFloorMs / 2,
            )
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `fetchCoverBitmaps cancels in-flight HTTP calls and rethrows CancellationException when cancelled`() = runBlocking {
        val startedLatch = CountDownLatch(1)
        val releaseServerLatch = CountDownLatch(1)
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                startedLatch.countDown()
                releaseServerLatch.await(10, TimeUnit.SECONDS)
                return MockResponse().setResponseCode(200).setBody("late")
            }
        }
        server.start()

        try {
            val client = OkHttpClient.Builder()
                .readTimeout(15, TimeUnit.SECONDS)
                .build()
            val urls = (1..12).map { server.url("/slow/$it.png").toString() }

            val deferred = async(Dispatchers.Default) {
                CollageGenerator.fetchCoverBitmaps(client, urls, maxEdgePx = 120)
            }

            assertTrue("Expected at least one HTTP request to start", startedLatch.await(5, TimeUnit.SECONDS))

            val cancelStartNs = System.nanoTime()
            deferred.cancel()

            var caughtCancellation = false
            try {
                deferred.await()
            } catch (_: CancellationException) {
                caughtCancellation = true
            }
            val cancelElapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - cancelStartNs)

            assertTrue("Expected CancellationException to be rethrown", caughtCancellation)
            assertTrue(
                "Expected prompt cancellation of in-flight OkHttp calls, took ${cancelElapsedMs}ms",
                cancelElapsedMs < 3_000L,
            )
        } finally {
            releaseServerLatch.countDown()
            server.shutdown()
        }
    }

    @Test
    fun `fetchCoverBitmaps serves overlapping covers from OkHttp disk cache without redundant network downloads`() = runBlocking {
        val pngBytes = samplePngBytes()
        val networkHitsByPath = ConcurrentHashMap<String, AtomicInteger>()
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                networkHitsByPath.computeIfAbsent(path) { AtomicInteger(0) }.incrementAndGet()
                return MockResponse()
                    .setResponseCode(200)
                    .addHeader("Content-Type", "image/png")
                    .addHeader("Cache-Control", "public, max-age=3600")
                    .setBody(Buffer().write(pngBytes))
            }
        }
        server.start()

        val cacheDir = File.createTempFile("collage_http_cache_test", "").apply {
            delete()
            mkdirs()
        }
        val cache = Cache(cacheDir, 5L * 1024L * 1024L)

        try {
            val client = OkHttpClient.Builder()
                .cache(cache)
                .build()

            val urls3x3 = (1..9).map { server.url("/cover/$it.png").toString() }
            val firstResult = CollageGenerator.fetchCoverBitmaps(client, urls3x3, maxEdgePx = 120)
            assertEquals(9, firstResult.size)
            assertEquals(9, networkHitsByPath.values.sumOf { it.get() })

            val urls5x5 = (1..25).map { server.url("/cover/$it.png").toString() }
            val secondResult = CollageGenerator.fetchCoverBitmaps(client, urls5x5, maxEdgePx = 120)
            assertEquals(25, secondResult.size)

            // Only the 16 new covers should hit the network; the 9 overlapping covers come from disk cache.
            assertEquals(25, networkHitsByPath.values.sumOf { it.get() })
            for (i in 1..9) {
                assertEquals(1, networkHitsByPath["/cover/$i.png"]?.get())
            }
        } finally {
            cache.close()
            cacheDir.deleteRecursively()
            server.shutdown()
        }
    }
}
