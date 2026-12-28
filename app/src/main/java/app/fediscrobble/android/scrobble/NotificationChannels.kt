package app.fediscrobble.android.scrobble

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import app.fediscrobble.android.R

object NotificationChannels {
    const val CHANNEL_SCROBBLE_ONGOING = "scrobble_ongoing"
    const val CHANNEL_SCROBBLE_DIGESTS = "scrobble_digests"

    const val ONGOING_NOTIFICATION_ID = 1001

    fun ensureCreated(context: Context) {
        val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        val ongoing = NotificationChannel(
            CHANNEL_SCROBBLE_ONGOING,
            context.getString(R.string.channel_scrobble_ongoing_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = context.getString(R.string.channel_scrobble_ongoing_description)
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
        }

        val digests = NotificationChannel(
            CHANNEL_SCROBBLE_DIGESTS,
            context.getString(R.string.channel_scrobble_digests_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.getString(R.string.channel_scrobble_digests_description)
            setShowBadge(true)
        }

        mgr.createNotificationChannels(listOf(ongoing, digests))
    }
}
