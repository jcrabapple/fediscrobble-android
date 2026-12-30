package app.fediscrobble.android.scrobble

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import app.fediscrobble.android.R
import java.util.concurrent.atomic.AtomicBoolean

object NotificationChannels {
    const val CHANNEL_SCROBBLE_ONGOING = "scrobble_ongoing"
    const val CHANNEL_SCROBBLE_DIGESTS = "scrobble_digests"
    const val CHANNEL_NEW_APP = "scrobble_new_app"

    const val ONGOING_NOTIFICATION_ID = 1001
    const val NEW_APP_NOTIFICATION_ID_BASE = 3000

    private val created = AtomicBoolean(false)

    internal var createChannelsInvoker: (NotificationManager, List<NotificationChannel>) -> Unit =
        { mgr, channels -> mgr.createNotificationChannels(channels) }

    internal fun resetForTest() {
        created.set(false)
        createChannelsInvoker = { mgr, channels -> mgr.createNotificationChannels(channels) }
    }

    fun ensureCreated(context: Context) {
        if (created.get()) return
        val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (!created.compareAndSet(false, true)) return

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

        val newApp = NotificationChannel(
            CHANNEL_NEW_APP,
            context.getString(R.string.channel_new_app_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.getString(R.string.channel_new_app_description)
            setShowBadge(true)
        }

        createChannelsInvoker(mgr, listOf(ongoing, digests, newApp))
    }
}
