package app.fediscrobble.android.ui.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.VisibleForTesting
import app.fediscrobble.android.MainActivity
import app.fediscrobble.android.R
import app.fediscrobble.android.data.AppSettings
import app.fediscrobble.android.data.local.WidgetConfigEntity
import app.fediscrobble.android.ui.collage.CollageGenerator
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class WidgetChartRowData(
    val rank: Int,
    val title: String,
    val playCount: Int,
)

data class WidgetDisplayState(
    val headerLabel: String,
    val title: String,
    val subtitle: String,
    val status: String,
    val coverUrl: String?,
    val coverSeed: String,
    val loved: Boolean = false,
    val showLoveButton: Boolean = false,
    val chartRows: List<WidgetChartRowData> = emptyList(),
)

data class WidgetThemeColors(
    val backdropArgb: Int,
    val surfaceArgb: Int,
    val inkArgb: Int,
    val mutedArgb: Int,
    val accentArgb: Int,
    val warmArgb: Int,
)

object WidgetRenderer {
    const val MAX_BITMAP_PX = 256
    const val ACTION_REFRESH = "app.fediscrobble.android.internal.WIDGET_REFRESH"
    const val ACTION_LOVE = "app.fediscrobble.android.internal.WIDGET_LOVE"
    const val EXTRA_APP_WIDGET_ID = "extra_app_widget_id"
    const val EXTRA_OPEN_TAB = "extra_open_tab"

    private val TIME_FMT = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault())

    fun resolveColors(themeOverride: String, appThemeMode: String, systemDark: Boolean): WidgetThemeColors {
        val effective = when (themeOverride) {
            WidgetConfigEntity.THEME_NOCTURNAL -> AppSettings.THEME_NOCTURNAL
            WidgetConfigEntity.THEME_DARK -> AppSettings.THEME_DARK
            WidgetConfigEntity.THEME_LIGHT -> AppSettings.THEME_LIGHT
            WidgetConfigEntity.THEME_DYNAMIC -> if (systemDark) AppSettings.THEME_NOCTURNAL else AppSettings.THEME_LIGHT
            else -> if (appThemeMode == AppSettings.THEME_SYSTEM) {
                if (systemDark) AppSettings.THEME_NOCTURNAL else AppSettings.THEME_LIGHT
            } else {
                appThemeMode
            }
        }
        return when (effective) {
            AppSettings.THEME_LIGHT -> WidgetThemeColors(
                backdropArgb = 0xFFF4F1EA.toInt(),
                surfaceArgb = 0xFFFFFFFF.toInt(),
                inkArgb = 0xFF151A23.toInt(),
                mutedArgb = 0xFF525D6D.toInt(),
                accentArgb = 0xFF00745C.toInt(),
                warmArgb = 0xFFA33D17.toInt(),
            )
            AppSettings.THEME_DARK -> WidgetThemeColors(
                backdropArgb = 0xFF000000.toInt(),
                surfaceArgb = 0xFF0B0E13.toInt(),
                inkArgb = 0xFFF4F7FB.toInt(),
                mutedArgb = 0xFF9AA7BD.toInt(),
                accentArgb = 0xFF2EE5B5.toInt(),
                warmArgb = 0xFFFF8A5B.toInt(),
            )
            else -> WidgetThemeColors(
                backdropArgb = 0xFF0B0E13.toInt(),
                surfaceArgb = 0xFF121721.toInt(),
                inkArgb = 0xFFF4F7FB.toInt(),
                mutedArgb = 0xFF9AA7BD.toInt(),
                accentArgb = 0xFF2EE5B5.toInt(),
                warmArgb = 0xFFFF8A5B.toInt(),
            )
        }
    }

    fun scaleBitmapBounded(bitmap: Bitmap, maxEdgePx: Int = MAX_BITMAP_PX): Bitmap {
        val cap = maxEdgePx.coerceIn(32, MAX_BITMAP_PX)
        val maxDim = maxOf(bitmap.width, bitmap.height)
        if (maxDim <= cap) return bitmap
        val scale = cap.toFloat() / maxDim.toFloat()
        val w = (bitmap.width * scale).toInt().coerceAtLeast(1)
        val h = (bitmap.height * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, w, h, true)
    }

    fun renderProceduralVinylBitmap(seed: String, sizePx: Int = 192): Bitmap {
        val clamped = sizePx.coerceIn(64, MAX_BITMAP_PX)
        val out = Bitmap.createBitmap(clamped, clamped, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        CollageGenerator.drawVinylTile(canvas, Rect(0, 0, clamped, clamped), seed)
        return out
    }

    @VisibleForTesting
    internal fun renderBackdropBitmap(backdropArgb: Int, sizePx: Int = 128): Bitmap {
        val clamped = sizePx.coerceIn(32, MAX_BITMAP_PX)
        val out = Bitmap.createBitmap(clamped, clamped, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = backdropArgb }
        canvas.drawRoundRect(RectF(0f, 0f, clamped.toFloat(), clamped.toFloat()), 20f, 20f, paint)
        return out
    }

    fun formatModeLabel(config: WidgetConfigEntity): String = when (config.mode) {
        WidgetConfigEntity.MODE_TOP_ARTISTS -> "TOP ARTISTS · ${formatPeriodShort(config.period)}"
        WidgetConfigEntity.MODE_TOP_ALBUMS -> "TOP ALBUMS · ${formatPeriodShort(config.period)}"
        WidgetConfigEntity.MODE_TOP_TRACKS -> "TOP TRACKS · ${formatPeriodShort(config.period)}"
        else -> "NOW PLAYING"
    }

    fun formatPeriodShort(period: String): String = when (period) {
        "7d" -> "7 days"
        "30d" -> "30 days"
        "90d" -> "90 days"
        "180d" -> "6 months"
        "1y" -> "This year"
        else -> "All time"
    }

    fun formatOfflineStatus(updatedAtMs: Long, isError: Boolean = false): String {
        val time = TIME_FMT.format(Instant.ofEpochMilli(updatedAtMs.coerceAtLeast(0L)))
        return if (isError) {
            "Could not refresh. Last updated $time"
        } else {
            "Offline - updated $time"
        }
    }

    fun buildSignedOutState(config: WidgetConfigEntity): WidgetDisplayState = WidgetDisplayState(
        headerLabel = formatModeLabel(config),
        title = "FediScrobble",
        subtitle = "Sign in to see your spins.",
        status = "Tap to connect account",
        coverUrl = null,
        coverSeed = "signed_out",
    )

    fun buildEmptyState(config: WidgetConfigEntity): WidgetDisplayState = WidgetDisplayState(
        headerLabel = formatModeLabel(config),
        title = "No spins yet",
        subtitle = "Play music in an enabled app.",
        status = formatPeriodShort(config.period),
        coverUrl = null,
        coverSeed = "empty_${config.mode}",
    )

    fun buildRemoteViews(
        context: Context,
        appWidgetId: Int,
        config: WidgetConfigEntity,
        state: WidgetDisplayState,
        colors: WidgetThemeColors,
        coverBitmap: Bitmap?,
        options: Bundle? = null,
    ): RemoteViews {
        val minHeightDp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 64) ?: 64
        val isExpanded = minHeightDp >= 110

        val views = RemoteViews(context.packageName, R.layout.widget_fediscrobble)

        // PC-4: Decorative backdrop tracks bgOpacityPercent; text/actions stay on opaque surface plate.
        val backdropBmp = renderBackdropBitmap(colors.backdropArgb)
        views.setImageViewBitmap(R.id.widget_backdrop, backdropBmp)
        val alpha255 = (config.bgOpacityPercent.coerceIn(0, 100) * 255) / 100
        views.setInt(R.id.widget_backdrop, "setImageAlpha", alpha255)
        views.setInt(R.id.widget_plate, "setBackgroundColor", colors.surfaceArgb)

        views.setTextColor(R.id.widget_header_title, colors.warmArgb)
        views.setTextColor(R.id.widget_view_all, colors.accentArgb)
        views.setTextColor(R.id.widget_title, colors.inkArgb)
        views.setTextColor(R.id.widget_subtitle, colors.mutedArgb)
        views.setTextColor(R.id.widget_status, colors.mutedArgb)

        views.setTextViewText(R.id.widget_header_title, state.headerLabel)
        views.setTextViewText(R.id.widget_title, state.title)
        views.setTextViewText(R.id.widget_subtitle, state.subtitle)
        views.setTextViewText(R.id.widget_status, state.status)

        views.setViewVisibility(R.id.widget_header_row, if (isExpanded) View.VISIBLE else View.GONE)
        views.setViewVisibility(
            R.id.widget_love_button,
            if (isExpanded && state.showLoveButton) View.VISIBLE else View.GONE,
        )
        views.setInt(
            R.id.widget_love_button,
            "setColorFilter",
            if (state.loved) colors.accentArgb else colors.mutedArgb,
        )
        views.setContentDescription(
            R.id.widget_love_button,
            if (state.loved) "Unlove current track" else "Love current track",
        )
        views.setInt(R.id.widget_refresh_button, "setColorFilter", colors.mutedArgb)

        if (config.showAlbumArt) {
            views.setViewVisibility(R.id.widget_cover, View.VISIBLE)
            val safeBmp = coverBitmap?.let { scaleBitmapBounded(it, MAX_BITMAP_PX) }
                ?: renderProceduralVinylBitmap(state.coverSeed)
            views.setImageViewBitmap(R.id.widget_cover, safeBmp)
        } else {
            views.setViewVisibility(R.id.widget_cover, View.GONE)
        }

        val showChartRows = isExpanded && state.chartRows.isNotEmpty()
        views.setViewVisibility(R.id.widget_chart_rows, if (showChartRows) View.VISIBLE else View.GONE)
        if (showChartRows) {
            val r1 = state.chartRows.getOrNull(0)
            if (r1 != null) {
                views.setViewVisibility(R.id.widget_chart_row_1, View.VISIBLE)
                views.setTextViewText(R.id.widget_row_1_title, "${r1.rank}. ${r1.title}")
                views.setTextColor(R.id.widget_row_1_title, colors.inkArgb)
                views.setTextViewText(
                    R.id.widget_row_1_count,
                    if (config.showPlayCounts) "${r1.playCount}" else "",
                )
                views.setTextColor(R.id.widget_row_1_count, colors.mutedArgb)
            } else {
                views.setViewVisibility(R.id.widget_chart_row_1, View.GONE)
            }

            val r2 = state.chartRows.getOrNull(1)
            if (r2 != null && minHeightDp >= 150) {
                views.setViewVisibility(R.id.widget_chart_row_2, View.VISIBLE)
                views.setTextViewText(R.id.widget_row_2_title, "${r2.rank}. ${r2.title}")
                views.setTextColor(R.id.widget_row_2_title, colors.inkArgb)
                views.setTextViewText(
                    R.id.widget_row_2_count,
                    if (config.showPlayCounts) "${r2.playCount}" else "",
                )
                views.setTextColor(R.id.widget_row_2_count, colors.mutedArgb)
            } else {
                views.setViewVisibility(R.id.widget_chart_row_2, View.GONE)
            }
        }

        val targetTab = if (config.mode == WidgetConfigEntity.MODE_NOW_PLAYING_RECENT) "turntable" else "charts"
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_TAB, targetTab)
        }
        val openPending = PendingIntent.getActivity(
            context,
            appWidgetId * 10 + 1,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        views.setOnClickPendingIntent(R.id.widget_primary_row, openPending)
        views.setOnClickPendingIntent(R.id.widget_view_all, openPending)
        if (!isExpanded) {
            views.setOnClickPendingIntent(R.id.widget_root, openPending)
        }

        val refreshIntent = Intent(context, FediScrobbleWidgetActionReceiver::class.java).apply {
            action = ACTION_REFRESH
            putExtra(EXTRA_APP_WIDGET_ID, appWidgetId)
        }
        val refreshPending = PendingIntent.getBroadcast(
            context,
            appWidgetId * 10 + 2,
            refreshIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        views.setOnClickPendingIntent(R.id.widget_refresh_button, refreshPending)

        val loveIntent = Intent(context, FediScrobbleWidgetActionReceiver::class.java).apply {
            action = ACTION_LOVE
            putExtra(EXTRA_APP_WIDGET_ID, appWidgetId)
        }
        val lovePending = PendingIntent.getBroadcast(
            context,
            appWidgetId * 10 + 3,
            loveIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        views.setOnClickPendingIntent(R.id.widget_love_button, lovePending)

        return views
    }
}
