package app.fediscrobble.android.ui.collage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

data class CollageTileData(
    val title: String,
    val subtitle: String,
    val playCount: Int,
    val coverUrl: String?,
    val seed: String,
)

data class CollageSpec(
    val gridSize: Int = 3, // 3, 4, 5
    val category: String = "albums", // "albums" | "artists"
    val period: String = "7d",
    val showLabels: Boolean = true,
    val showCounts: Boolean = true,
    val tileSizePx: Int = 260,
) {
    val clampedGridSize: Int get() = gridSize.coerceIn(3, 5)
    val totalCells: Int get() = clampedGridSize * clampedGridSize
    val outputDimensionPx: Int get() = clampedGridSize * tileSizePx.coerceIn(120, 400)
}

object CollageGenerator {
    const val MAX_CONCURRENT_COVER_FETCHES = 6
    const val MAX_COVER_URLS = 25

    private val VINYL_LABEL_COLORS = listOf(
        0xFF2EE5B5.toInt() to 0xFF0E7C61.toInt(),
        0xFFFF8A5B.toInt() to 0xFFB8421B.toInt(),
        0xFFF7C95C.toInt() to 0xFFA87510.toInt(),
        0xFF6AA9FF.toInt() to 0xFF2656A8.toInt(),
        0xFFF274A6.toInt() to 0xFF9B2C5B.toInt(),
    )

    fun renderCollageBitmap(
        spec: CollageSpec,
        items: List<CollageTileData>,
        bitmapsByUrl: Map<String, Bitmap> = emptyMap(),
    ): Bitmap {
        val grid = spec.clampedGridSize
        val tile = spec.tileSizePx.coerceIn(120, 400)
        val totalPx = grid * tile
        val out = Bitmap.createBitmap(totalPx, totalPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(0xFF0B0E13.toInt())

        val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF232D3F.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = tile * 0.082f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFD5DCE8.toInt()
            textSize = tile * 0.066f
            typeface = Typeface.DEFAULT
        }
        val countPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF2EE5B5.toInt()
            textSize = tile * 0.064f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        val count = grid * grid
        for (idx in 0 until count) {
            val row = idx / grid
            val col = idx % grid
            val left = col * tile
            val top = row * tile
            val rect = Rect(left, top, left + tile, top + tile)
            val item = items.getOrNull(idx)

            if (item == null) {
                drawEmptyTile(canvas, rect)
            } else {
                val art = item.coverUrl?.let { bitmapsByUrl[it] }
                if (art != null) {
                    drawCenterCropBitmap(canvas, art, rect, bitmapPaint)
                } else {
                    drawVinylTile(canvas, rect, item.seed)
                }

                if (spec.showLabels || spec.showCounts) {
                    val scrimTop = top + tile * 0.56f
                    val scrimPaint = Paint().apply {
                        shader = LinearGradient(
                            0f,
                            scrimTop,
                            0f,
                            (top + tile).toFloat(),
                            Color.TRANSPARENT,
                            0xE00B0E13.toInt(),
                            Shader.TileMode.CLAMP,
                        )
                    }
                    canvas.drawRect(left.toFloat(), scrimTop, (left + tile).toFloat(), (top + tile).toFloat(), scrimPaint)

                    val pad = tile * 0.055f
                    var baselineY = top + tile - pad
                    if (spec.showCounts) {
                        val countLabel = "${item.playCount} plays"
                        canvas.drawText(countLabel, left + pad, baselineY, countPaint)
                        baselineY -= subPaint.textSize * 1.25f
                    }
                    if (spec.showLabels) {
                        if (item.subtitle.isNotBlank()) {
                            val subText = ellipsizeToWidth(item.subtitle, subPaint, tile - pad * 2)
                            canvas.drawText(subText, left + pad, baselineY, subPaint)
                            baselineY -= titlePaint.textSize * 1.2f
                        }
                        val titleText = ellipsizeToWidth(item.title, titlePaint, tile - pad * 2)
                        canvas.drawText(titleText, left + pad, baselineY, titlePaint)
                    }
                }
            }

            canvas.drawRect(
                left.toFloat(),
                top.toFloat(),
                (left + tile).toFloat(),
                (top + tile).toFloat(),
                borderPaint,
            )
        }

        return out
    }

    private fun drawEmptyTile(canvas: Canvas, rect: Rect) {
        val bgPaint = Paint().apply { color = 0xFF121721.toInt() }
        canvas.drawRect(rect, bgPaint)
    }

    private fun drawCenterCropBitmap(canvas: Canvas, src: Bitmap, dst: Rect, paint: Paint) {
        val srcRatio = src.width.toFloat() / src.height.coerceAtLeast(1).toFloat()
        val dstRatio = dst.width().toFloat() / dst.height().coerceAtLeast(1).toFloat()
        val srcRect = if (srcRatio > dstRatio) {
            val cropW = (src.height * dstRatio).toInt().coerceAtLeast(1)
            val xOff = (src.width - cropW) / 2
            Rect(xOff, 0, xOff + cropW, src.height)
        } else {
            val cropH = (src.width / dstRatio).toInt().coerceAtLeast(1)
            val yOff = (src.height - cropH) / 2
            Rect(0, yOff, src.width, yOff + cropH)
        }
        canvas.drawBitmap(src, srcRect, dst, paint)
    }

    fun drawVinylTile(canvas: Canvas, rect: Rect, seed: String) {
        val bg = Paint().apply { color = 0xFF10151F.toInt() }
        canvas.drawRect(rect, bg)

        var hash = 0
        for (ch in seed) hash = hash * 31 + ch.code
        val (primary, secondary) = VINYL_LABEL_COLORS[abs(hash) % VINYL_LABEL_COLORS.size]

        val cx = rect.exactCenterX()
        val cy = rect.exactCenterY()
        val radius = rect.width().coerceAtMost(rect.height()) * 0.42f

        val discPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF0B0E13.toInt() }
        canvas.drawCircle(cx, cy, radius, discPaint)

        val groovePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF273245.toInt()
            style = Paint.Style.STROKE
            strokeWidth = (radius * 0.04f).coerceAtLeast(1.5f)
        }
        canvas.drawCircle(cx, cy, radius * 0.96f, groovePaint)
        groovePaint.color = 0xFF1B2332.toInt()
        canvas.drawCircle(cx, cy, radius * 0.76f, groovePaint)
        canvas.drawCircle(cx, cy, radius * 0.58f, groovePaint)

        val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = primary
            alpha = 102
            style = Paint.Style.STROKE
            strokeWidth = (radius * 0.05f).coerceAtLeast(2f)
            strokeCap = Paint.Cap.ROUND
        }
        val arcR = radius * 0.62f
        canvas.drawArc(RectF(cx - arcR, cy - arcR, cx + arcR, cy + arcR), 200f, 55f, false, sheenPaint)

        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = primary }
        canvas.drawCircle(cx, cy, radius * 0.36f, labelPaint)
        labelPaint.color = secondary
        labelPaint.alpha = 90
        canvas.drawCircle(cx, cy, radius * 0.24f, labelPaint)

        val holePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF0B0E13.toInt() }
        canvas.drawCircle(cx, cy, radius * 0.10f, holePaint)
    }

    private fun ellipsizeToWidth(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        var end = text.length
        while (end > 1 && paint.measureText(text.substring(0, end) + "…") > maxWidth) {
            end--
        }
        return text.substring(0, end).trimEnd() + "…"
    }

    suspend fun fetchCoverBitmaps(
        client: OkHttpClient,
        urls: List<String>,
        maxEdgePx: Int = 300,
    ): Map<String, Bitmap> = withContext(Dispatchers.IO) {
        val validUrls = urls
            .asSequence()
            .filter { it.startsWith("https://") || it.startsWith("http://") }
            .distinct()
            .take(MAX_COVER_URLS)
            .toList()
        if (validUrls.isEmpty()) return@withContext emptyMap()

        val semaphore = Semaphore(MAX_CONCURRENT_COVER_FETCHES)
        val entries = coroutineScope {
            validUrls.map { url ->
                async {
                    semaphore.withPermit {
                        fetchSingleCoverBitmap(client, url, maxEdgePx)?.let { url to it }
                    }
                }
            }.awaitAll()
        }
        val result = LinkedHashMap<String, Bitmap>(entries.size)
        for (entry in entries) {
            if (entry != null) {
                result[entry.first] = entry.second
            }
        }
        result
    }

    private suspend fun fetchSingleCoverBitmap(
        client: OkHttpClient,
        url: String,
        maxEdgePx: Int,
    ): Bitmap? = coroutineScope {
        val req = Request.Builder().url(url).get().build()
        val call = client.newCall(req)
        val completed = AtomicBoolean(false)
        val cancelWatcher = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                if (!completed.get()) {
                    call.cancel()
                }
            }
        }
        try {
            currentCoroutineContext().ensureActive()
            call.execute().use { resp ->
                currentCoroutineContext().ensureActive()
                if (!resp.isSuccessful) return@coroutineScope null
                val bytes = resp.body?.bytes() ?: return@coroutineScope null
                if (bytes.isEmpty()) return@coroutineScope null
                currentCoroutineContext().ensureActive()
                val decoded = decodeSampledBitmap(bytes, maxEdgePx)
                if (decoded != null && !currentCoroutineContext().isActive) {
                    decoded.recycle()
                    currentCoroutineContext().ensureActive()
                }
                decoded
            }
        } catch (ce: CancellationException) {
            call.cancel()
            throw ce
        } catch (_: Throwable) {
            currentCoroutineContext().ensureActive()
            null
        } finally {
            completed.set(true)
            cancelWatcher.cancel()
        }
    }

    fun decodeSampledBitmap(bytes: ByteArray, maxEdgePx: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sampleSize = 1
        while (bounds.outWidth / sampleSize > maxEdgePx * 2 || bounds.outHeight / sampleSize > maxEdgePx * 2) {
            sampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
        val maxDim = maxOf(bmp.width, bmp.height)
        if (maxDim <= maxEdgePx) return bmp
        val scale = maxEdgePx.toFloat() / maxDim.toFloat()
        val w = (bmp.width * scale).toInt().coerceAtLeast(1)
        val h = (bmp.height * scale).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(bmp, w, h, true)
        if (scaled !== bmp) bmp.recycle()
        return scaled
    }

    suspend fun saveCollagePng(
        context: Context,
        bitmap: Bitmap,
        nowMs: Long = System.currentTimeMillis(),
    ): Pair<File, Uri> = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "collages").apply { mkdirs() }
        // Prune older cached collages to keep cache tidy
        dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(5)?.forEach { it.delete() }
        val file = File(dir, "fediscrobble-collage-$nowMs.png")
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        file to uri
    }

    fun buildShareAltText(
        spec: CollageSpec,
        items: List<CollageTileData>,
    ): String {
        val gridLabel = "${spec.clampedGridSize}×${spec.clampedGridSize}"
        val kindLabel = if (spec.category == "artists") "artists" else "albums"
        val topNames = items.take(5).joinToString(", ") {
            if (it.subtitle.isNotBlank() && spec.category == "albums") "${it.subtitle} — ${it.title}" else it.title
        }
        return if (topNames.isBlank()) {
            "FediScrobble $gridLabel top $kindLabel collage (${spec.period})"
        } else {
            "FediScrobble $gridLabel top $kindLabel (${spec.period}): $topNames"
        }
    }
}
