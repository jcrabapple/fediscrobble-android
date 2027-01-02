package app.fediscrobble.android.ui.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.security.MessageDigest
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.fediscrobble.android.FediScrobbleApplication
import app.fediscrobble.android.data.AppSettings
import app.fediscrobble.android.data.local.WidgetConfigEntity
import app.fediscrobble.android.ui.collage.CollageGenerator
import java.util.concurrent.TimeUnit

class WidgetRefreshWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? FediScrobbleApplication ?: return Result.success()
        val container = app.container
        val mgr = AppWidgetManager.getInstance(applicationContext)
        val widgetIds = FediScrobbleWidgetProvider.getAllWidgetIds(applicationContext)
        if (widgetIds.isEmpty()) return Result.success()

        val settings = container.settingsRepository.current()
        val token = container.tokenStore.getToken()
        val systemDark = (applicationContext.resources.configuration.uiMode and
            Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

        val active = container.tracker.activeState.value
        val activeLoved = container.nowPlayingLoved.value
        val cachedSpins = container.database.cachedSpinDao().listAllOnce()

        val homeResult = if (settings.isConnected && !token.isNullOrBlank()) {
            runCatching {
                container.api.fetchHome(settings.serverOrigin, token, settings.username)
            }
        } else {
            null
        }

        for (id in widgetIds) {
            val config = container.database.widgetConfigDao().getById(id) ?: WidgetConfigEntity(appWidgetId = id)
            val colors = WidgetRenderer.resolveColors(config.themeOverride, settings.themeMode, systemDark)
            val options = mgr.getAppWidgetOptions(id)

            val state: WidgetDisplayState = if (!settings.isConnected || token.isNullOrBlank()) {
                WidgetRenderer.buildSignedOutState(config)
            } else if (config.mode == WidgetConfigEntity.MODE_NOW_PLAYING_RECENT) {
                buildNowPlayingState(config, active, activeLoved, homeResult, cachedSpins)
            } else {
                buildChartWidgetState(config, settings, token, container)
            }

            val artBitmap: Bitmap? = if (config.showAlbumArt && !state.coverUrl.isNullOrBlank()) {
                loadOrCacheCoverBitmap(container.okHttpClient, state.coverUrl)
            } else {
                null
            }

            val views = WidgetRenderer.buildRemoteViews(
                context = applicationContext,
                appWidgetId = id,
                config = config,
                state = state,
                colors = colors,
                coverBitmap = artBitmap,
                options = options,
            )
            mgr.updateAppWidget(id, views)
        }

        return Result.success()
    }

    private suspend fun loadOrCacheCoverBitmap(
        client: okhttp3.OkHttpClient,
        coverUrl: String,
    ): Bitmap? {
        val cacheDir = File(applicationContext.cacheDir, "widget_covers").apply { mkdirs() }
        val key = MessageDigest.getInstance("SHA-256")
            .digest(coverUrl.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
            .take(24)
        val cachedFile = File(cacheDir, "$key.png")
        if (cachedFile.exists() && cachedFile.length() > 0L) {
            cachedFile.setLastModified(System.currentTimeMillis())
            BitmapFactory.decodeFile(cachedFile.absolutePath)?.let { return it }
        }
        val fetched = CollageGenerator.fetchCoverBitmaps(
            client,
            listOf(coverUrl),
            WidgetRenderer.MAX_BITMAP_PX,
        )[coverUrl] ?: return null
        runCatching {
            cachedFile.outputStream().use { out ->
                fetched.compress(Bitmap.CompressFormat.PNG, 90, out)
            }
            val files = cacheDir.listFiles()?.sortedByDescending { it.lastModified() }.orEmpty()
            if (files.size > 20) {
                files.drop(20).forEach { it.delete() }
            }
        }
        return fetched
    }

    private fun buildNowPlayingState(
        config: WidgetConfigEntity,
        active: app.fediscrobble.android.scrobble.ActiveTrackUiState?,
        activeLoved: Boolean,
        homeResult: kotlin.Result<app.fediscrobble.android.data.remote.MobileHomeResponse>?,
        cachedSpins: List<app.fediscrobble.android.data.local.CachedSpinEntity>,
    ): WidgetDisplayState {
        val home = homeResult?.getOrNull()
        val offline = homeResult?.isFailure == true
        if (active != null) {
            return WidgetDisplayState(
                headerLabel = if (active.isPlaying) "NOW PLAYING · ${active.appName.uppercase()}" else "PAUSED · ${active.appName.uppercase()}",
                title = active.track,
                subtitle = active.artist,
                status = if (active.scrobbled) "Scrobbled" else if (active.isPlaying) "Playing now" else "Paused",
                coverUrl = home?.nowPlaying?.coverUrl,
                coverSeed = "${active.artist}:${active.album.ifBlank { active.track }}",
                loved = activeLoved,
                showLoveButton = true,
            )
        }
        val np = home?.nowPlaying
        if (np != null) {
            return WidgetDisplayState(
                headerLabel = "NOW PLAYING",
                title = np.track,
                subtitle = np.artist,
                status = "Now playing",
                coverUrl = np.coverUrl,
                coverSeed = "${np.artist}:${np.album ?: np.track}",
                loved = np.loved,
                showLoveButton = true,
            )
        }
        val latestRemote = home?.recentSpins?.firstOrNull()
        if (latestRemote != null) {
            return WidgetDisplayState(
                headerLabel = "LAST PLAYED",
                title = latestRemote.track,
                subtitle = latestRemote.artist,
                status = "Last played",
                coverUrl = latestRemote.coverUrl,
                coverSeed = "${latestRemote.artist}:${latestRemote.album ?: latestRemote.track}",
                loved = latestRemote.loved,
                showLoveButton = false,
            )
        }
        val latestCached = cachedSpins.firstOrNull()
        if (latestCached != null) {
            return WidgetDisplayState(
                headerLabel = "LAST PLAYED",
                title = latestCached.track,
                subtitle = latestCached.artist,
                status = if (offline) WidgetRenderer.formatOfflineStatus(config.updatedAtMs) else "Last played",
                coverUrl = latestCached.coverUrl,
                coverSeed = "${latestCached.artist}:${latestCached.album ?: latestCached.track}",
                loved = latestCached.loved,
                showLoveButton = false,
            )
        }
        return WidgetRenderer.buildEmptyState(config)
    }

    private suspend fun buildChartWidgetState(
        config: WidgetConfigEntity,
        settings: AppSettings,
        token: String,
        container: app.fediscrobble.android.AppContainer,
    ): WidgetDisplayState {
        val category = when (config.mode) {
            WidgetConfigEntity.MODE_TOP_ALBUMS -> "albums"
            WidgetConfigEntity.MODE_TOP_TRACKS -> "tracks"
            else -> "artists"
        }
        val handle = settings.handle.ifBlank { settings.username }
        val chart = runCatching {
            container.api.fetchActorCharts(
                origin = settings.serverOrigin,
                token = token,
                handle = handle,
                category = category,
                period = config.period,
                page = 1,
                limit = 5,
                includeDeltas = false,
            )
        }.getOrNull() ?: return WidgetRenderer.buildEmptyState(config).copy(
            status = WidgetRenderer.formatOfflineStatus(config.updatedAtMs, isError = true)
        )

        val top = chart.items.firstOrNull() ?: return WidgetRenderer.buildEmptyState(config)
        val topTitle = when (category) {
            "albums" -> top.albumName ?: top.artistName
            "tracks" -> top.trackName ?: top.artistName
            else -> top.artistName
        }
        val topSub = when (category) {
            "albums", "tracks" -> top.artistName
            else -> "${top.playCount} plays"
        }
        val extraRows = chart.items.drop(1).take(2).map { item ->
            val label = when (category) {
                "albums" -> "${item.albumName ?: item.artistName} — ${item.artistName}"
                "tracks" -> "${item.trackName ?: item.artistName} — ${item.artistName}"
                else -> item.artistName
            }
            WidgetChartRowData(rank = item.rank, title = label, playCount = item.playCount)
        }
        return WidgetDisplayState(
            headerLabel = WidgetRenderer.formatModeLabel(config),
            title = "#1 $topTitle",
            subtitle = topSub,
            status = if (config.showPlayCounts) "${top.playCount} plays · ${WidgetRenderer.formatPeriodShort(config.period)}" else WidgetRenderer.formatPeriodShort(config.period),
            coverUrl = top.coverUrl,
            coverSeed = "${top.artistName}:${top.albumName ?: top.trackName ?: top.artistName}",
            chartRows = extraRows,
        )
    }

    companion object {
        private const val UNIQUE_PERIODIC_WORK = "fediscrobble_widget_periodic"
        private const val UNIQUE_ONE_TIME_WORK = "fediscrobble_widget_refresh_now"

        fun enqueueImmediate(context: Context) {
            val req = OneTimeWorkRequestBuilder<WidgetRefreshWorker>().build()
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                UNIQUE_ONE_TIME_WORK,
                ExistingWorkPolicy.REPLACE,
                req,
            )
        }

        fun ensurePeriodicScheduled(context: Context) {
            if (FediScrobbleWidgetProvider.getAllWidgetIds(context).isEmpty()) {
                WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_PERIODIC_WORK)
                return
            }
            val req = PeriodicWorkRequestBuilder<WidgetRefreshWorker>(30, TimeUnit.MINUTES).build()
            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                UNIQUE_PERIODIC_WORK,
                ExistingPeriodicWorkPolicy.KEEP,
                req,
            )
        }
    }
}
