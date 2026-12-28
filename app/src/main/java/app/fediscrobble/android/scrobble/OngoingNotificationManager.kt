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
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal interface OngoingNotificationBackend {
    fun notify(id: Int, notification: Notification)
    fun cancel(id: Int)
}

private class SystemOngoingNotificationBackend(
    private val context: Context,
) : OngoingNotificationBackend {
    override fun notify(id: Int, notification: Notification) {
        NotificationManagerCompat.from(context).notify(id, notification)
    }

    override fun cancel(id: Int) {
        NotificationManagerCompat.from(context).cancel(id)
    }
}

internal interface PendingIntentProvider {
    fun getActivity(context: Context, requestCode: Int, intent: Intent, flags: Int): PendingIntent
    fun getBroadcast(context: Context, requestCode: Int, intent: Intent, flags: Int): PendingIntent
}

private object SystemPendingIntentProvider : PendingIntentProvider {
    override fun getActivity(context: Context, requestCode: Int, intent: Intent, flags: Int): PendingIntent =
        PendingIntent.getActivity(context, requestCode, intent, flags)

    override fun getBroadcast(context: Context, requestCode: Int, intent: Intent, flags: Int): PendingIntent =
        PendingIntent.getBroadcast(context, requestCode, intent, flags)
}

class OngoingNotificationManager internal constructor(
    private val context: Context,
    internal val dispatcher: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(1),
    private val backend: OngoingNotificationBackend = SystemOngoingNotificationBackend(context),
    private val pendingIntentProvider: PendingIntentProvider = SystemPendingIntentProvider,
) {
    constructor(context: Context) : this(
        context = context,
        dispatcher = Dispatchers.IO.limitedParallelism(1),
        backend = SystemOngoingNotificationBackend(context),
        pendingIntentProvider = SystemPendingIntentProvider,
    )

    private val lock = Any()
    private val backgroundScope = CoroutineScope(SupervisorJob() + dispatcher)

    private var isShowing: Boolean = false
    private var lastRenderedState: RenderedState? = null

    private var cachedContentPending: PendingIntent? = null
    private var cachedEditKey: EditIntentKey? = null
    private var cachedEditPending: PendingIntent? = null
    private var cachedLoveKey: LoveIntentKey? = null
    private var cachedLovePending: PendingIntent? = null
    private var cachedBlockKey: BlockIntentKey? = null
    private var cachedBlockPending: PendingIntent? = null
    private var cachedCancelKey: CancelIntentKey? = null
    private var cachedCancelPending: PendingIntent? = null

    private data class RenderedState(
        val packageName: String,
        val appName: String,
        val artist: String,
        val track: String,
        val album: String,
        val statusText: String,
        val ongoing: Boolean,
        val progressMax: Int,
        val progressCur: Int,
        val loved: Boolean,
        val scrobbled: Boolean,
        val skipped: Boolean,
        val committedScrobbleId: String?,
        val showBlockAction: Boolean,
    )

    private data class EditIntentKey(
        val artist: String,
        val track: String,
        val album: String,
        val packageName: String,
        val scrobbled: Boolean,
        val committedScrobbleId: String?,
    )

    private data class LoveIntentKey(
        val loved: Boolean,
        val artist: String,
        val track: String,
        val album: String,
        val packageName: String,
        val committedScrobbleId: String?,
    )

    private data class BlockIntentKey(
        val artist: String,
        val track: String,
        val album: String,
        val packageName: String,
    )

    private data class CancelIntentKey(
        val artist: String,
        val track: String,
        val packageName: String,
    )

    suspend fun updateOnBackground(
        active: ActiveTrackUiState?,
        enabled: Boolean,
        paused: Boolean,
        loved: Boolean,
        showBlockAction: Boolean,
        pendingCount: Int = 0,
    ) = withContext(dispatcher) {
        update(
            active = active,
            enabled = enabled,
            paused = paused,
            loved = loved,
            showBlockAction = showBlockAction,
            pendingCount = pendingCount,
        )
    }

    suspend fun cancelOnBackground() = withContext(dispatcher) {
        cancel()
    }

    fun cancelAsync() {
        backgroundScope.launch {
            cancel()
        }
    }

    fun update(
        active: ActiveTrackUiState?,
        enabled: Boolean,
        paused: Boolean,
        loved: Boolean,
        showBlockAction: Boolean,
        pendingCount: Int = 0,
    ) {
        synchronized(lock) {
            if (!enabled || active == null || !hasPostNotificationsPermission()) {
                cancelLocked()
                return
            }
            val renderedState = computeRenderedState(
                active = active,
                paused = paused,
                loved = loved,
                showBlockAction = showBlockAction,
                pendingCount = pendingCount,
            )
            if (isShowing && lastRenderedState == renderedState) {
                return
            }
            val notification = buildNotificationLocked(
                active = active,
                paused = paused,
                loved = loved,
                showBlockAction = showBlockAction,
                statusText = renderedState.statusText,
            )
            val posted = runCatching {
                backend.notify(
                    NotificationChannels.ONGOING_NOTIFICATION_ID,
                    notification,
                )
            }.isSuccess
            if (posted) {
                isShowing = true
                lastRenderedState = renderedState
            }
        }
    }

    fun cancel() {
        synchronized(lock) {
            cancelLocked()
        }
    }

    private fun cancelLocked() {
        if (!isShowing) return
        isShowing = false
        lastRenderedState = null
        runCatching {
            backend.cancel(NotificationChannels.ONGOING_NOTIFICATION_ID)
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
    ): Notification = synchronized(lock) {
        buildNotificationLocked(
            active = active,
            paused = paused,
            loved = loved,
            showBlockAction = showBlockAction,
            statusText = formatStatusText(active, paused, pendingCount),
        )
    }

    private fun computeRenderedState(
        active: ActiveTrackUiState,
        paused: Boolean,
        loved: Boolean,
        showBlockAction: Boolean,
        pendingCount: Int,
    ): RenderedState {
        val statusText = formatStatusText(active, paused, pendingCount)
        val showProgress = !active.scrobbled && !active.skipped && !active.tooShort && active.targetScrobbleMs > 0L
        val progressMax = if (showProgress) active.targetScrobbleMs.coerceAtMost(Int.MAX_VALUE.toLong()).toInt() else 0
        val progressCur = if (showProgress) active.activePlayMs.coerceIn(0L, progressMax.toLong()).toInt() else 0
        return RenderedState(
            packageName = active.packageName,
            appName = active.appName,
            artist = active.artist,
            track = active.track,
            album = active.album,
            statusText = statusText,
            ongoing = active.isPlaying && !paused && !active.skipped,
            progressMax = progressMax,
            progressCur = progressCur,
            loved = loved,
            scrobbled = active.scrobbled,
            skipped = active.skipped,
            committedScrobbleId = active.committedScrobbleId,
            showBlockAction = showBlockAction,
        )
    }

    private fun buildNotificationLocked(
        active: ActiveTrackUiState,
        paused: Boolean,
        loved: Boolean,
        showBlockAction: Boolean,
        statusText: String,
    ): Notification {
        NotificationChannels.ensureCreated(context)

        val contentPending = getOrCreateContentPending()
        val editPending = getOrCreateEditPending(active)
        val lovePending = getOrCreateLovePending(active, loved)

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
            val blockPending = getOrCreateBlockPending(active)
            builder.addAction(0, formatActionLabel("Block", active.track), blockPending)
        } else if (!active.scrobbled && !active.skipped) {
            val cancelPending = getOrCreateCancelPending(active)
            builder.addAction(0, formatActionLabel("Cancel", active.track), cancelPending)
        }

        return builder.build()
    }

    private fun getOrCreateContentPending(): PendingIntent {
        cachedContentPending?.let { return it }
        val contentIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return pendingIntentProvider.getActivity(
            context,
            REQ_CONTENT,
            contentIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        ).also { cachedContentPending = it }
    }

    private fun getOrCreateEditPending(active: ActiveTrackUiState): PendingIntent {
        val key = EditIntentKey(
            artist = active.artist,
            track = active.track,
            album = active.album,
            packageName = active.packageName,
            scrobbled = active.scrobbled,
            committedScrobbleId = active.committedScrobbleId,
        )
        if (cachedEditKey == key) {
            cachedEditPending?.let { return it }
        }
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
        return pendingIntentProvider.getActivity(
            context,
            REQ_EDIT,
            editIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        ).also {
            cachedEditKey = key
            cachedEditPending = it
        }
    }

    private fun getOrCreateLovePending(active: ActiveTrackUiState, loved: Boolean): PendingIntent {
        val key = LoveIntentKey(
            loved = loved,
            artist = active.artist,
            track = active.track,
            album = active.album,
            packageName = active.packageName,
            committedScrobbleId = active.committedScrobbleId,
        )
        if (cachedLoveKey == key) {
            cachedLovePending?.let { return it }
        }
        val loveIntent = Intent(context, OngoingNotificationActionReceiver::class.java).apply {
            action = OngoingNotificationActionReceiver.ACTION_LOVE
            putExtra(EXTRA_LOVED, !loved)
            putExtra(EXTRA_TARGET_ARTIST, active.artist)
            putExtra(EXTRA_TARGET_TRACK, active.track)
            putExtra(EXTRA_TARGET_ALBUM, active.album)
            putExtra(EXTRA_TARGET_PACKAGE, active.packageName)
            putExtra(EXTRA_TARGET_COMMITTED_ID, active.committedScrobbleId)
        }
        return pendingIntentProvider.getBroadcast(
            context,
            REQ_LOVE,
            loveIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        ).also {
            cachedLoveKey = key
            cachedLovePending = it
        }
    }

    private fun getOrCreateBlockPending(active: ActiveTrackUiState): PendingIntent {
        val key = BlockIntentKey(
            artist = active.artist,
            track = active.track,
            album = active.album,
            packageName = active.packageName,
        )
        if (cachedBlockKey == key) {
            cachedBlockPending?.let { return it }
        }
        val blockIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_BLOCK_CONFIRM, true)
            putExtra(EXTRA_TARGET_ARTIST, active.artist)
            putExtra(EXTRA_TARGET_TRACK, active.track)
            putExtra(EXTRA_TARGET_ALBUM, active.album)
            putExtra(EXTRA_TARGET_PACKAGE, active.packageName)
        }
        return pendingIntentProvider.getActivity(
            context,
            REQ_BLOCK,
            blockIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        ).also {
            cachedBlockKey = key
            cachedBlockPending = it
        }
    }

    private fun getOrCreateCancelPending(active: ActiveTrackUiState): PendingIntent {
        val key = CancelIntentKey(
            artist = active.artist,
            track = active.track,
            packageName = active.packageName,
        )
        if (cachedCancelKey == key) {
            cachedCancelPending?.let { return it }
        }
        val cancelIntent = Intent(context, OngoingNotificationActionReceiver::class.java).apply {
            action = OngoingNotificationActionReceiver.ACTION_CANCEL
            putExtra(EXTRA_TARGET_ARTIST, active.artist)
            putExtra(EXTRA_TARGET_TRACK, active.track)
            putExtra(EXTRA_TARGET_PACKAGE, active.packageName)
        }
        return pendingIntentProvider.getBroadcast(
            context,
            REQ_CANCEL,
            cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        ).also {
            cachedCancelKey = key
            cachedCancelPending = it
        }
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
