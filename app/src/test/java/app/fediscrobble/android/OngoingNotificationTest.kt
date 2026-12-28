package app.fediscrobble.android

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.fediscrobble.android.data.SecureTokenStore
import app.fediscrobble.android.data.SettingsRepository
import app.fediscrobble.android.data.local.AppDatabase
import app.fediscrobble.android.data.remote.FediScrobbleApi
import app.fediscrobble.android.scrobble.ActiveTrackUiState
import app.fediscrobble.android.scrobble.MediaSnapshot
import app.fediscrobble.android.scrobble.NotificationChannels
import app.fediscrobble.android.scrobble.OngoingNotificationActionReceiver
import app.fediscrobble.android.scrobble.OngoingNotificationManager
import app.fediscrobble.android.scrobble.ScrobbleTracker
import app.fediscrobble.android.scrobble.TrackerConfig
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows

@RunWith(RobolectricTestRunner::class)
class OngoingNotificationTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var manager: OngoingNotificationManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        manager = OngoingNotificationManager(context)
    }

    @After
    fun tearDown() {
        database.close()
    }

    private fun sampleTrack(scrobbled: Boolean = false, skipped: Boolean = false) = ActiveTrackUiState(
        packageName = "com.spotify.music",
        appName = "Spotify",
        artist = "Boards of Canada",
        track = "Roygbiv",
        album = "Music Has the Right to Children",
        isPlaying = true,
        activePlayMs = if (scrobbled) 90_000L else 45_000L,
        targetScrobbleMs = 75_000L,
        durationMs = 150_000L,
        tooShort = false,
        scrobbled = scrobbled,
        committedScrobbleId = if (scrobbled) "scrobble-1" else null,
        skipped = skipped,
        privateOverride = false,
    )

    @Test
    fun `pending notification has Edit, Love, Cancel with track name and committed notification removes Cancel`() {
        val pendingNotif = manager.buildNotification(
            active = sampleTrack(scrobbled = false),
            paused = false,
            loved = false,
            showBlockAction = false,
        )
        assertEquals(
            listOf("Edit Roygbiv", "Love Roygbiv", "Cancel Roygbiv"),
            pendingNotif.actions.map { it.title.toString() },
        )

        val committedNotif = manager.buildNotification(
            active = sampleTrack(scrobbled = true),
            paused = false,
            loved = true,
            showBlockAction = false,
        )
        assertEquals(
            listOf("Edit Roygbiv", "Unlove Roygbiv"),
            committedNotif.actions.map { it.title.toString() },
        )

        val blockNotif = manager.buildNotification(
            active = sampleTrack(scrobbled = true),
            paused = false,
            loved = false,
            showBlockAction = true,
        )
        assertEquals(
            listOf("Edit Roygbiv", "Love Roygbiv", "Block Roygbiv"),
            blockNotif.actions.map { it.title.toString() },
        )
    }

    @Test
    fun `F6 OngoingNotificationActionReceiver is non-exported and drops dead block actions`() {
        val pm = context.packageManager
        val info = pm.getReceiverInfo(
            ComponentName(context, OngoingNotificationActionReceiver::class.java),
            0,
        )
        assertFalse(info.exported)

        assertTrue(
            pm.queryBroadcastReceivers(
                Intent("app.fediscrobble.android.internal.NOTIF_BLOCK_ARTIST"),
                PackageManager.MATCH_ALL,
            ).isEmpty()
        )
        assertTrue(
            pm.queryBroadcastReceivers(
                Intent("app.fediscrobble.android.internal.NOTIF_BLOCK_TRACK"),
                PackageManager.MATCH_ALL,
            ).isEmpty()
        )
    }

    @Test
    fun `disabling notification cancels ID 1001 immediately`() {
        val notifMgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val shadowNotif = Shadows.shadowOf(notifMgr)

        // Without POST_NOTIFICATIONS permission on API 33+, notification is not posted
        manager.update(
            active = sampleTrack(),
            enabled = true,
            paused = false,
            loved = false,
            showBlockAction = false,
        )
        assertEquals(0, shadowNotif.allNotifications.size)

        // Grant POST_NOTIFICATIONS, post, then disable and verify immediate cancellation
        Shadows.shadowOf(context as android.app.Application)
            .grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        manager.update(
            active = sampleTrack(),
            enabled = true,
            paused = false,
            loved = false,
            showBlockAction = false,
        )
        assertEquals(1, shadowNotif.allNotifications.size)

        manager.update(
            active = sampleTrack(),
            enabled = false,
            paused = false,
            loved = false,
            showBlockAction = false,
        )
        assertEquals(0, shadowNotif.allNotifications.size)
        assertEquals(1001, NotificationChannels.ONGOING_NOTIFICATION_ID)
    }

    @Test
    fun `NOTIF_CANCEL cancels matching pending scrobble and ignores stale track intents`() = runTest {
        val tracker = ScrobbleTracker { 1_700_000_000_000L }
        val container = AppContainer(
            context = context,
            database = database,
            settingsRepository = SettingsRepository(context),
            tokenStore = object : SecureTokenStore(context) {
                override suspend fun getToken(): String = "tok"
            },
            api = FediScrobbleApi(allowCleartextLocalhost = true),
            tracker = tracker,
            enqueueSyncOverride = {},
            ongoingNotificationManager = manager,
        )

        tracker.updatePlayback(
            snapshot = MediaSnapshot(
                packageName = "com.spotify.music",
                appName = "Spotify",
                artist = "Kate Bush",
                track = "Cloudbusting",
                album = "Hounds of Love",
                durationMs = 300_000L,
            ),
            isPlaying = true,
            positionMs = 0L,
            config = TrackerConfig(),
        )

        val receiver = OngoingNotificationActionReceiver()

        // Stale intent from a previous track must NOT skip current track
        val staleIntent = Intent(OngoingNotificationActionReceiver.ACTION_CANCEL).apply {
            putExtra(OngoingNotificationManager.EXTRA_TARGET_ARTIST, "Old Artist")
            putExtra(OngoingNotificationManager.EXTRA_TARGET_TRACK, "Old Track")
            putExtra(OngoingNotificationManager.EXTRA_TARGET_PACKAGE, "com.spotify.music")
        }
        receiver.handleIntent(container, staleIntent, OngoingNotificationActionReceiver.ACTION_CANCEL)
        assertFalse(tracker.activeState.value!!.skipped)

        // Matching intent cancels the pending scrobble
        val matchingIntent = Intent(OngoingNotificationActionReceiver.ACTION_CANCEL).apply {
            putExtra(OngoingNotificationManager.EXTRA_TARGET_ARTIST, "Kate Bush")
            putExtra(OngoingNotificationManager.EXTRA_TARGET_TRACK, "Cloudbusting")
            putExtra(OngoingNotificationManager.EXTRA_TARGET_PACKAGE, "com.spotify.music")
        }
        receiver.handleIntent(container, matchingIntent, OngoingNotificationActionReceiver.ACTION_CANCEL)
        assertTrue(tracker.activeState.value!!.skipped)
    }
}
