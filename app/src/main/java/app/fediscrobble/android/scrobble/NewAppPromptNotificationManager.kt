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
import app.fediscrobble.android.ui.widget.WidgetRenderer

class NewAppPromptNotificationManager(
    private val context: Context,
) {
    fun hasPostNotificationsPermission(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun showPrompt(packageName: String, appName: String): Boolean {
        if (packageName.isBlank()) return false
        if (!hasPostNotificationsPermission()) return false
        val notification = buildNotification(packageName, appName)
        return runCatching {
            NotificationManagerCompat.from(context).notify(
                notificationIdForPackage(packageName),
                notification,
            )
        }.isSuccess
    }

    fun cancel(packageName: String) {
        if (packageName.isBlank()) return
        runCatching {
            NotificationManagerCompat.from(context).cancel(notificationIdForPackage(packageName))
        }
    }

    internal fun buildNotification(packageName: String, appName: String): Notification {
        NotificationChannels.ensureCreated(context)
        val displayName = appName.ifBlank { packageName }
        val notifId = notificationIdForPackage(packageName)
        val baseReq = notifId * 4

        val contentIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(WidgetRenderer.EXTRA_OPEN_TAB, "players")
        }
        val contentPending = PendingIntent.getActivity(
            context,
            baseReq,
            contentIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val scrobbleIntent = Intent(context, NewAppPromptActionReceiver::class.java).apply {
            action = NewAppPromptActionReceiver.ACTION_SCROBBLE
            putExtra(EXTRA_PACKAGE_NAME, packageName)
            putExtra(EXTRA_APP_NAME, displayName)
        }
        val scrobblePending = PendingIntent.getBroadcast(
            context,
            baseReq + 1,
            scrobbleIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val ignoreIntent = Intent(context, NewAppPromptActionReceiver::class.java).apply {
            action = NewAppPromptActionReceiver.ACTION_IGNORE
            putExtra(EXTRA_PACKAGE_NAME, packageName)
            putExtra(EXTRA_APP_NAME, displayName)
        }
        val ignorePending = PendingIntent.getBroadcast(
            context,
            baseReq + 2,
            ignoreIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val deleteIntent = Intent(context, NewAppPromptActionReceiver::class.java).apply {
            action = NewAppPromptActionReceiver.ACTION_IGNORE
            putExtra(EXTRA_PACKAGE_NAME, packageName)
            putExtra(EXTRA_APP_NAME, displayName)
        }
        val deletePending = PendingIntent.getBroadcast(
            context,
            baseReq + 3,
            deleteIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(context, NotificationChannels.CHANNEL_NEW_APP)
            .setSmallIcon(R.drawable.ic_tile_vinyl)
            .setContentTitle("New media app detected")
            .setContentText("$displayName is playing. Scrobble tracks from this app?")
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText("$displayName is playing. Scrobble tracks from this app?")
            )
            .setContentIntent(contentPending)
            .setDeleteIntent(deletePending)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .addAction(0, "Scrobble", scrobblePending)
            .addAction(0, "Ignore", ignorePending)
            .build()
    }

    companion object {
        const val EXTRA_PACKAGE_NAME = "extra_new_app_package_name"
        const val EXTRA_APP_NAME = "extra_new_app_name"

        fun notificationIdForPackage(packageName: String): Int =
            NotificationChannels.NEW_APP_NOTIFICATION_ID_BASE + (packageName.hashCode() and 0x7FFF)
    }
}
