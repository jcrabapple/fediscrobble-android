package app.fediscrobble.android.scrobble

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.fediscrobble.android.MainActivity
import app.fediscrobble.android.R

class OngoingNotificationManager(private val context: Context) {

    fun update(
        active: ActiveTrackUiState?,
        enabled: Boolean,
        paused: Boolean,
        loved: Boolean,
        showBlockAction: Boolean,
        pendingCount: Int = 0,
    ) {
        if (!enabled || active == null) {
            cancel()
            return
        }
        if (!hasPostNotificationsPermission()) {
            cancel()
            return
        }
        val notification = buildNotification(
            active = active,
            paused = paused,
            loved = loved,
            showBlockAction = showBlockAction,
            pendingCount = pendingCount,
        )
        runCatching {
            NotificationManagerCompat.from(context).notify(
                NotificationChannels.ONGOING_NOTIFICATION_ID,
                notification,
            )
        }
    }

    fun cancel() {
        runCatching {
            NotificationManagerCompat.from(context).cancel(NotificationChannels.ONGOING_NOTIFICATION_ID)
        }
    }

    fun hasPostNotificationsPermission(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    }

    internal fun buildNotification(
        active: ActiveTrackUiState,
        paused: Boolean,
        loved: Boolean,
        showBlockAction: Boolean,
        pendingCount: Int = 0,
    ): Notification {
        NotificationChannels.ensureCreated(context)

        val statusText = formatStatusText(active, paused, pendingCount)
        val contentIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPending = PendingIntent.getActivity(
            context,
            REQ_CONTENT,
            contentIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val editIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_ACTIVE_EDIT, true)
            putExtra(EXTRA_TARGET_ARTIST, active.artist)
            putExtra(EXTRA_TARGET_TRACK, active.track)
            putExtra(EXTRA_TARGET_ALBUM, active.album)
            putExtra(EXTRA_TARGET_PACKAGE, active.packageName)
            putExtra(EXTRA_TARGET_SCROBBLED, active.scrobbled)
            putExtra(EXTRA_TARGET_COMMITTED_ID, active.committedScrobbleId)
        }
        val editPending = PendingIntent.getActivity(
            context,
            REQ_EDIT,
            editIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val loveIntent = Intent(context, OngoingNotificationActionReceiver::class.java).apply {
            action = OngoingNotificationActionReceiver.ACTION_LOVE
            putExtra(EXTRA_LOVED, !loved)
            putExtra(EXTRA_TARGET_ARTIST, active.artist)
            putExtra(EXTRA_TARGET_TRACK, active.track)
            putExtra(EXTRA_TARGET_ALBUM, active.album)
            putExtra(EXTRA_TARGET_PACKAGE, active.packageName)
            putExtra(EXTRA_TARGET_COMMITTED_ID, active.committedScrobbleId)
        }
        val lovePending = PendingIntent.getBroadcast(
            context,
            REQ_LOVE,
            loveIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = NotificationCompat.Builder(context, NotificationChannels.CHANNEL_SCROBBLE_ONGOING)
            .setSmallIcon(R.drawable.ic_tile_vinyl)
            .setContentTitle(active.track)
            .setContentText("${active.artist} · ${active.appName}")
            .setSubText(statusText)
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText("${active.artist}${if (active.album.isNotBlank()) " · ${active.album}" else ""}\n$statusText")
            )
            .setContentIntent(contentPending)
            .setOngoing(active.isPlaying && !paused && !active.skipped)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .addAction(0, formatActionLabel("Edit", active.track), editPending)
            .addAction(0, formatActionLabel(if (loved) "Unlove" else "Love", active.track), lovePending)

        if (!active.scrobbled && !active.skipped && !active.tooShort && active.targetScrobbleMs > 0L) {
            val max = active.targetScrobbleMs.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            val cur = active.activePlayMs.coerceIn(0L, max.toLong()).toInt()
            builder.setProgress(max, cur, false)
        } else {
            builder.setProgress(0, 0, false)
        }

        // 3rd action slot: Block (when enabled) OR Cancel (only while pending)
        if (showBlockAction) {
            val blockIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_OPEN_BLOCK_CONFIRM, true)
                putExtra(EXTRA_TARGET_ARTIST, active.artist)
                putExtra(EXTRA_TARGET_TRACK, active.track)
                putExtra(EXTRA_TARGET_ALBUM, active.album)
                putExtra(EXTRA_TARGET_PACKAGE, active.packageName)
            }
            val blockPending = PendingIntent.getActivity(
                context,
                REQ_BLOCK,
                blockIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(0, formatActionLabel("Block", active.track), blockPending)
        } else if (!active.scrobbled && !active.skipped) {
            val cancelIntent = Intent(context, OngoingNotificationActionReceiver::class.java).apply {
                action = OngoingNotificationActionReceiver.ACTION_CANCEL
                putExtra(EXTRA_TARGET_ARTIST, active.artist)
                putExtra(EXTRA_TARGET_TRACK, active.track)
                putExtra(EXTRA_TARGET_PACKAGE, active.packageName)
            }
            val cancelPending = PendingIntent.getBroadcast(
                context,
                REQ_CANCEL,
                cancelIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(0, formatActionLabel("Cancel", active.track), cancelPending)
        }

        return builder.build()
    }

    companion object {
        const val EXTRA_OPEN_ACTIVE_EDIT = "extra_open_active_edit"
        const val EXTRA_OPEN_BLOCK_CONFIRM = "extra_open_block_confirm"
        const val EXTRA_TARGET_ARTIST = "extra_target_artist"
        const val EXTRA_TARGET_TRACK = "extra_target_track"
        const val EXTRA_TARGET_ALBUM = "extra_target_album"
        const val EXTRA_TARGET_PACKAGE = "extra_target_package"
        const val EXTRA_TARGET_SCROBBLED = "extra_target_scrobbled"
        const val EXTRA_TARGET_COMMITTED_ID = "extra_target_committed_id"
        const val EXTRA_LOVED = "extra_loved"

        private const val REQ_CONTENT = 100
        private const val REQ_EDIT = 101
        private const val REQ_LOVE = 102
        private const val REQ_BLOCK = 103
        private const val REQ_CANCEL = 104

        fun formatStatusText(
            active: ActiveTrackUiState,
            paused: Boolean,
            pendingCount: Int,
        ): String = when {
            active.skipped -> "Scrobble cancelled"
            paused -> "Paused · ${active.appName}"
            active.scrobbled && pendingCount > 0 -> "Offline · queued"
            active.scrobbled -> "Scrobbled"
            active.tooShort -> "Under 30s · won't scrobble"
            else -> "${formatDurationMs(active.activePlayMs)} / ${formatDurationMs(active.targetScrobbleMs)} until scrobble"
        }

        private fun formatDurationMs(ms: Long): String {
            val totalSec = (ms / 1000L).coerceAtLeast(0L)
            val mins = totalSec / 60L
            val secs = totalSec % 60L
            return "%d:%02d".format(mins, secs)
        }

        internal fun formatActionLabel(verb: String, track: String): String {
            val clean = track.trim()
            return if (clean.isNotEmpty()) "$verb $clean" else verb
        }
    }
}
