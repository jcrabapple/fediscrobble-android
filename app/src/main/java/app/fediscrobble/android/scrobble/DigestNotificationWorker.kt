package app.fediscrobble.android.scrobble

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.fediscrobble.android.FediScrobbleApplication
import app.fediscrobble.android.MainActivity
import app.fediscrobble.android.R
import app.fediscrobble.android.data.AppSettings
import app.fediscrobble.android.data.remote.ActorReportResponse
import java.time.DayOfWeek
import java.time.ZonedDateTime
import java.time.temporal.WeekFields
import java.util.TimeZone
import java.util.concurrent.TimeUnit

data class DigestPlanItem(
    val period: String, // "week" | "month" | "year"
    val ref: String,
    val notificationId: Int,
)

data class DigestNotificationContent(
    val title: String,
    val summaryLine: String,
    val detailLines: List<String>,
)

object DigestSchedulePlanner {
    const val WORK_NAME = "fediscrobble_digest_notifications"
    const val EXTRA_OPEN_CHARTS_REPORT = "extra_open_charts_report"

    const val NOTIF_ID_WEEKLY = 2001
    const val NOTIF_ID_MONTHLY = 2002
    const val NOTIF_ID_YEARLY = 2003

    private val DAY_NAMES = listOf("Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday")

    fun computeWeeklyRef(now: ZonedDateTime): String {
        val target = now.minusWeeks(1)
        val wf = WeekFields.ISO
        val week = target.get(wf.weekOfWeekBasedYear())
        val year = target.get(wf.weekBasedYear())
        return "%04d-W%02d".format(year, week)
    }

    fun computeMonthlyRef(now: ZonedDateTime): String {
        val target = now.minusMonths(1)
        return "%04d-%02d".format(target.year, target.monthValue)
    }

    fun computeYearlyRef(now: ZonedDateTime): String {
        val target = now.minusYears(1)
        return "%04d".format(target.year)
    }

    fun planDueDigests(
        settings: AppSettings,
        now: ZonedDateTime = ZonedDateTime.now(),
    ): List<DigestPlanItem> {
        val due = mutableListOf<DigestPlanItem>()
        if (settings.digestWeeklyEnabled && now.dayOfWeek == DayOfWeek.MONDAY) {
            val ref = computeWeeklyRef(now)
            if (settings.digestLastWeeklyRef != ref) {
                due += DigestPlanItem("week", ref, NOTIF_ID_WEEKLY)
            }
        }
        if (settings.digestMonthlyEnabled && now.dayOfMonth == 1) {
            val ref = computeMonthlyRef(now)
            if (settings.digestLastMonthlyRef != ref) {
                due += DigestPlanItem("month", ref, NOTIF_ID_MONTHLY)
            }
        }
        if (settings.digestYearlyEnabled && now.dayOfYear == 1) {
            val ref = computeYearlyRef(now)
            if (settings.digestLastYearlyRef != ref) {
                due += DigestPlanItem("year", ref, NOTIF_ID_YEARLY)
            }
        }
        return due
    }

    fun formatDigestContent(report: ActorReportResponse): DigestNotificationContent {
        val periodLabel = when (report.period) {
            "month" -> "Monthly digest (${report.ref})"
            "year" -> "Yearly digest (${report.ref})"
            else -> "Weekly digest (${report.ref})"
        }
        val delta = report.totalScrobbles - report.prevTotalScrobbles
        val deltaLabel = when {
            report.prevTotalScrobbles == 0 -> ""
            delta > 0 -> " (+$delta vs prior)"
            delta < 0 -> " ($delta vs prior)"
            else -> " (even with prior)"
        }
        val summary = "${report.totalScrobbles} scrobbles$deltaLabel · ${report.activeDays} active days"

        val lines = mutableListOf<String>()
        lines += summary
        val topArtist = report.topArtists.firstOrNull()
        if (topArtist != null) {
            lines += "Top artist: ${topArtist.artist} (${topArtist.plays} plays)"
        }
        val topAlbum = report.topAlbums.firstOrNull()
        if (topAlbum != null) {
            lines += "Top album: ${topAlbum.album} — ${topAlbum.artist} (${topAlbum.plays})"
        }
        val topTrack = report.topTracks.firstOrNull()
        if (topTrack != null) {
            lines += "Top track: ${topTrack.track} — ${topTrack.artist} (${topTrack.plays})"
        }
        val peakHour = report.peakHourLocal
        val peakDow = report.peakDayOfWeekLocal
        if (peakHour != null && peakDow != null && peakDow in DAY_NAMES.indices) {
            lines += "Peak listening: ${DAY_NAMES[peakDow]} at %02d:00 local".format(peakHour)
        }
        return DigestNotificationContent(
            title = periodLabel,
            summaryLine = summary,
            detailLines = lines,
        )
    }

    fun syncSchedule(context: Context, settings: AppSettings) {
        val wm = WorkManager.getInstance(context.applicationContext)
        val anyEnabled = settings.digestWeeklyEnabled || settings.digestMonthlyEnabled || settings.digestYearlyEnabled
        if (!anyEnabled) {
            wm.cancelUniqueWork(WORK_NAME)
            return
        }
        val req = PeriodicWorkRequestBuilder<DigestNotificationWorker>(1, TimeUnit.DAYS).build()
        wm.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, req)
    }
}

class DigestNotificationWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? FediScrobbleApplication ?: return Result.success()
        val container = app.container
        val settings = container.settingsRepository.current()
        if (!settings.isConnected) return Result.success()
        val token = container.tokenStore.getToken() ?: return Result.success()

        val due = DigestSchedulePlanner.planDueDigests(settings)
        if (due.isEmpty()) return Result.success()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return Result.success()
        }

        val tzOffsetMinutes = TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 60_000
        val handle = settings.handle.ifBlank { settings.username }

        for (item in due) {
            val report = runCatching {
                container.api.fetchActorReport(
                    origin = settings.serverOrigin,
                    token = token,
                    handle = handle,
                    period = item.period,
                    ref = item.ref,
                    tzOffsetMinutes = tzOffsetMinutes,
                )
            }.getOrNull() ?: continue

            if (report.totalScrobbles <= 0) {
                container.settingsRepository.markDigestSent(item.period, item.ref)
                continue
            }

            val content = DigestSchedulePlanner.formatDigestContent(report)
            postDigestNotification(item.notificationId, item.period, content)
            container.settingsRepository.markDigestSent(item.period, item.ref)
        }

        return Result.success()
    }

    private fun postDigestNotification(
        notificationId: Int,
        period: String,
        content: DigestNotificationContent,
    ) {
        NotificationChannels.ensureCreated(applicationContext)
        val tapIntent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(DigestSchedulePlanner.EXTRA_OPEN_CHARTS_REPORT, period)
        }
        val pendingIntent = PendingIntent.getActivity(
            applicationContext,
            notificationId,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val style = NotificationCompat.InboxStyle().setBigContentTitle(content.title)
        for (line in content.detailLines) {
            style.addLine(line)
        }
        val notification = NotificationCompat.Builder(applicationContext, NotificationChannels.CHANNEL_SCROBBLE_DIGESTS)
            .setSmallIcon(R.drawable.ic_tile_vinyl)
            .setContentTitle(content.title)
            .setContentText(content.summaryLine)
            .setStyle(style)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        runCatching {
            NotificationManagerCompat.from(applicationContext).notify(notificationId, notification)
        }
    }
}
