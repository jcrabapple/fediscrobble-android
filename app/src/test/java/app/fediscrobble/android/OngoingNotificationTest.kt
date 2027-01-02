package app.fediscrobble.android

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Looper
import androidx.core.app.NotificationManagerCompat
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.fediscrobble.android.data.AppSettings
import app.fediscrobble.android.data.SecureTokenStore
import app.fediscrobble.android.data.SettingsRepository
import app.fediscrobble.android.data.local.AppDatabase
import app.fediscrobble.android.data.remote.FediScrobbleApi
import app.fediscrobble.android.scrobble.ActiveTrackUiState
import app.fediscrobble.android.scrobble.MediaSnapshot
import app.fediscrobble.android.scrobble.NotificationChannels
import app.fediscrobble.android.scrobble.OngoingNotificationActionReceiver
import app.fediscrobble.android.scrobble.OngoingNotificationBackend
import app.fediscrobble.android.scrobble.OngoingNotificationManager
import app.fediscrobble.android.scrobble.PendingIntentProvider
import app.fediscrobble.android.scrobble.ScrobbleTracker
import app.fediscrobble.android.scrobble.TrackerConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger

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
        NotificationChannels.resetForTest()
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
    fun `third notification action supports cancel_or_share, share, and block across playback states`() {
        // Default cancel_or_share: pending -> Cancel, scrobbled -> Share, skipped -> no 3rd action
        val pendingDefault = manager.buildNotification(
            active = sampleTrack(scrobbled = false),
            paused = false,
            loved = false,
            thirdAction = AppSettings.NOTIF_THIRD_ACTION_CANCEL_OR_SHARE,
        )
        assertEquals(
            listOf("Edit", "Love", "Cancel"),
            pendingDefault.actions.map { it.title.toString() },
        )

        val committedDefault = manager.buildNotification(
            active = sampleTrack(scrobbled = true),
            paused = false,
            loved = true,
            thirdAction = AppSettings.NOTIF_THIRD_ACTION_CANCEL_OR_SHARE,
        )
        assertEquals(
            listOf("Edit", "Unlove", "Share"),
            committedDefault.actions.map { it.title.toString() },
        )
        val shareIntent = Shadows.shadowOf(committedDefault.actions[2].actionIntent).savedIntent
        assertEquals(MainActivity::class.java.name, shareIntent.component?.className)
        assertTrue(shareIntent.getBooleanExtra(OngoingNotificationManager.EXTRA_OPEN_ACTIVE_SHARE, false))
        assertEquals("Boards of Canada", shareIntent.getStringExtra(OngoingNotificationManager.EXTRA_TARGET_ARTIST))
        assertEquals("Roygbiv", shareIntent.getStringExtra(OngoingNotificationManager.EXTRA_TARGET_TRACK))
        assertEquals("scrobble-1", shareIntent.getStringExtra(OngoingNotificationManager.EXTRA_TARGET_COMMITTED_ID))
        assertTrue(shareIntent.getBooleanExtra(OngoingNotificationManager.EXTRA_TARGET_SCROBBLED, false))

        val skippedDefault = manager.buildNotification(
            active = sampleTrack(scrobbled = false, skipped = true),
            paused = false,
            loved = false,
            thirdAction = AppSettings.NOTIF_THIRD_ACTION_CANCEL_OR_SHARE,
        )
        assertEquals(
            listOf("Edit", "Love"),
            skippedDefault.actions.map { it.title.toString() },
        )

        // Always Share: pending -> Share, scrobbled -> Share, skipped -> no 3rd action
        val pendingShare = manager.buildNotification(
            active = sampleTrack(scrobbled = false),
            paused = false,
            loved = false,
            thirdAction = AppSettings.NOTIF_THIRD_ACTION_SHARE,
        )
        assertEquals(
            listOf("Edit", "Love", "Share"),
            pendingShare.actions.map { it.title.toString() },
        )
        val pendingShareIntent = Shadows.shadowOf(pendingShare.actions[2].actionIntent).savedIntent
        assertFalse(pendingShareIntent.getBooleanExtra(OngoingNotificationManager.EXTRA_TARGET_SCROBBLED, true))

        val committedShare = manager.buildNotification(
            active = sampleTrack(scrobbled = true),
            paused = false,
            loved = false,
            thirdAction = AppSettings.NOTIF_THIRD_ACTION_SHARE,
        )
        assertEquals(
            listOf("Edit", "Love", "Share"),
            committedShare.actions.map { it.title.toString() },
        )

        val skippedShare = manager.buildNotification(
            active = sampleTrack(scrobbled = false, skipped = true),
            paused = false,
            loved = false,
            thirdAction = AppSettings.NOTIF_THIRD_ACTION_SHARE,
        )
        assertEquals(
            listOf("Edit", "Love"),
            skippedShare.actions.map { it.title.toString() },
        )

        // Block: always shows Block
        val blockNotif = manager.buildNotification(
            active = sampleTrack(scrobbled = true),
            paused = false,
            loved = false,
            thirdAction = AppSettings.NOTIF_THIRD_ACTION_BLOCK,
        )
        assertEquals(
            listOf("Edit", "Love", "Block"),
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
            thirdAction = AppSettings.NOTIF_THIRD_ACTION_CANCEL_OR_SHARE,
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
            thirdAction = AppSettings.NOTIF_THIRD_ACTION_CANCEL_OR_SHARE,
        )
        assertEquals(1, shadowNotif.allNotifications.size)

        manager.update(
            active = sampleTrack(),
            enabled = false,
            paused = false,
            loved = false,
            thirdAction = AppSettings.NOTIF_THIRD_ACTION_CANCEL_OR_SHARE,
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

    @Test
    fun `update skips cancel when hidden, skips notify when fingerprint unchanged, and reuses PendingIntents across countdown ticks`() {
        Shadows.shadowOf(context as android.app.Application)
            .grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)

        val notifyCount = AtomicInteger(0)
        val cancelCount = AtomicInteger(0)
        val postedNotifications = mutableListOf<Notification>()
        val backend = object : OngoingNotificationBackend {
            override fun notify(id: Int, notification: Notification) {
                notifyCount.incrementAndGet()
                postedNotifications += notification
                NotificationManagerCompat.from(context).notify(id, notification)
            }

            override fun cancel(id: Int) {
                cancelCount.incrementAndGet()
                NotificationManagerCompat.from(context).cancel(id)
            }
        }
        val createdPendingRequests = mutableListOf<Int>()
        val pendingIntentProvider = object : PendingIntentProvider {
            override fun getActivity(context: Context, requestCode: Int, intent: Intent, flags: Int): PendingIntent {
                createdPendingRequests += requestCode
                return PendingIntent.getActivity(context, requestCode, intent, flags)
            }

            override fun getBroadcast(context: Context, requestCode: Int, intent: Intent, flags: Int): PendingIntent {
                createdPendingRequests += requestCode
                return PendingIntent.getBroadcast(context, requestCode, intent, flags)
            }
        }
        val recordedManager = OngoingNotificationManager(
            context = context,
            backend = backend,
            pendingIntentProvider = pendingIntentProvider,
        )

        // Disabled / hidden: zero cancel() IPCs even across repeated calls
        repeat(5) {
            recordedManager.update(
                active = sampleTrack(),
                enabled = false,
                paused = false,
                loved = false,
                thirdAction = AppSettings.NOTIF_THIRD_ACTION_CANCEL_OR_SHARE,
            )
        }
        recordedManager.cancel()
        assertEquals(0, cancelCount.get())
        assertEquals(0, notifyCount.get())
        assertTrue(createdPendingRequests.isEmpty())

        // Initial post while counting down builds content, edit, love, cancel PendingIntents once
        val tick1 = sampleTrack(scrobbled = false).copy(activePlayMs = 10_000L)
        recordedManager.update(
            active = tick1,
            enabled = true,
            paused = false,
            loved = false,
            thirdAction = AppSettings.NOTIF_THIRD_ACTION_CANCEL_OR_SHARE,
        )
        assertEquals(1, notifyCount.get())
        assertEquals(4, createdPendingRequests.size)
        createdPendingRequests.clear()

        // Identical rendered state skips buildNotification() and notify()
        recordedManager.update(
            active = tick1,
            enabled = true,
            paused = false,
            loved = false,
            thirdAction = AppSettings.NOTIF_THIRD_ACTION_CANCEL_OR_SHARE,
        )
        assertEquals(1, notifyCount.get())
        assertTrue(createdPendingRequests.isEmpty())

        // Countdown tick updates progress/statusText, reuses all cached PendingIntents (0 new PendingIntent IPCs)
        val tick2 = tick1.copy(activePlayMs = 11_000L)
        recordedManager.update(
            active = tick2,
            enabled = true,
            paused = false,
            loved = false,
            thirdAction = AppSettings.NOTIF_THIRD_ACTION_CANCEL_OR_SHARE,
        )
        assertEquals(2, notifyCount.get())
        assertTrue("Countdown tick must reuse all cached PendingIntents", createdPendingRequests.isEmpty())
        val n1 = postedNotifications[0]
        val n2 = postedNotifications[1]
        assertSame(n1.contentIntent, n2.contentIntent)
        assertSame(n1.actions[0].actionIntent, n2.actions[0].actionIntent) // Edit
        assertSame(n1.actions[1].actionIntent, n2.actions[1].actionIntent) // Love
        assertSame(n1.actions[2].actionIntent, n2.actions[2].actionIntent) // Cancel

        // Toggling loved rebuilds ONLY the Love PendingIntent (1 IPC), preserving Edit and Cancel
        recordedManager.update(
            active = tick2,
            enabled = true,
            paused = false,
            loved = true,
            thirdAction = AppSettings.NOTIF_THIRD_ACTION_CANCEL_OR_SHARE,
        )
        assertEquals(3, notifyCount.get())
        assertEquals(1, createdPendingRequests.size)
        val n3 = postedNotifications[2]
        assertSame(n2.contentIntent, n3.contentIntent)
        assertSame(n2.actions[0].actionIntent, n3.actions[0].actionIntent) // Edit reused
        assertSame(n2.actions[2].actionIntent, n3.actions[2].actionIntent) // Cancel reused
        assertEquals("Unlove", n3.actions[1].title.toString())
        createdPendingRequests.clear()

        // Settled track with unchanged rendered state (even if activePlayMs advances) skips notify()
        val settled = sampleTrack(scrobbled = true).copy(activePlayMs = 80_000L)
        recordedManager.update(
            active = settled,
            enabled = true,
            paused = false,
            loved = true,
            thirdAction = AppSettings.NOTIF_THIRD_ACTION_CANCEL_OR_SHARE,
            pendingCount = 1,
        )
        assertEquals(4, notifyCount.get())
        // scrobbled + committedScrobbleId changed -> Edit, Love, and Share (replacing Cancel) built (3 IPCs)
        assertEquals(3, createdPendingRequests.size)
        val n4 = postedNotifications[3]
        assertEquals("Share", n4.actions[2].title.toString())
        createdPendingRequests.clear()

        recordedManager.update(
            active = settled.copy(activePlayMs = 95_000L),
            enabled = true,
            paused = false,
            loved = true,
            thirdAction = AppSettings.NOTIF_THIRD_ACTION_CANCEL_OR_SHARE,
            pendingCount = 2, // still "Offline · queued"
        )
        assertEquals(4, notifyCount.get())
        assertTrue(createdPendingRequests.isEmpty())

        // Offline queue draining to 0 changes statusText -> triggers notify() with 0 PendingIntent rebuilds
        recordedManager.update(
            active = settled.copy(activePlayMs = 95_000L),
            enabled = true,
            paused = false,
            loved = true,
            thirdAction = AppSettings.NOTIF_THIRD_ACTION_CANCEL_OR_SHARE,
            pendingCount = 0,
        )
        assertEquals(5, notifyCount.get())
        assertTrue(createdPendingRequests.isEmpty())
        assertSame(n4.actions[2].actionIntent, postedNotifications[4].actions[2].actionIntent) // Share reused

        // Disabling cancels exactly once; repeated disables do not emit extra cancel() IPCs
        recordedManager.update(
            active = settled,
            enabled = false,
            paused = false,
            loved = true,
            thirdAction = AppSettings.NOTIF_THIRD_ACTION_CANCEL_OR_SHARE,
        )
        recordedManager.update(
            active = settled,
            enabled = false,
            paused = false,
            loved = true,
            thirdAction = AppSettings.NOTIF_THIRD_ACTION_CANCEL_OR_SHARE,
        )
        assertEquals(1, cancelCount.get())
    }

    @Test
    fun `NotificationChannels ensureCreated calls createNotificationChannels only once across repeated updates`() {
        Shadows.shadowOf(context as android.app.Application)
            .grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)

        NotificationChannels.resetForTest()
        val createCalls = AtomicInteger(0)
        NotificationChannels.createChannelsInvoker = { mgr, channels ->
            createCalls.incrementAndGet()
            mgr.createNotificationChannels(channels)
        }

        NotificationChannels.ensureCreated(context)
        repeat(5) { sec ->
            manager.update(
                active = sampleTrack(scrobbled = false).copy(activePlayMs = (sec + 1) * 1_000L),
                enabled = true,
                paused = false,
                loved = false,
                thirdAction = AppSettings.NOTIF_THIRD_ACTION_CANCEL_OR_SHARE,
            )
        }
        NotificationChannels.ensureCreated(context)

        assertEquals(1, createCalls.get())
        val notifMgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val ids = notifMgr.notificationChannels.map { it.id }.toSet()
        assertTrue(NotificationChannels.CHANNEL_SCROBBLE_ONGOING in ids)
        assertTrue(NotificationChannels.CHANNEL_SCROBBLE_DIGESTS in ids)
    }

    @Test
    fun `concurrent updates and cancellations execute off main thread in order without leaving stale notification after cancel`() = runBlocking {
        Shadows.shadowOf(context as android.app.Application)
            .grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)

        val mainThread = Looper.getMainLooper().thread
        val recordedEvents = Collections.synchronizedList(mutableListOf<Pair<String, Boolean>>())
        val backend = object : OngoingNotificationBackend {
            override fun notify(id: Int, notification: Notification) {
                recordedEvents += ("notify" to (Thread.currentThread() === mainThread))
                NotificationManagerCompat.from(context).notify(id, notification)
            }

            override fun cancel(id: Int) {
                recordedEvents += ("cancel" to (Thread.currentThread() === mainThread))
                NotificationManagerCompat.from(context).cancel(id)
            }
        }
        val serializedDispatcher = Dispatchers.IO.limitedParallelism(1)
        val concurrentManager = OngoingNotificationManager(
            context = context,
            dispatcher = serializedDispatcher,
            backend = backend,
        )

        val tracker = ScrobbleTracker { 1_700_000_000_000L }
        val settingsRepo = SettingsRepository(context)
        settingsRepo.setShowOngoingNotification(true)
        val container = AppContainer(
            context = context,
            database = database,
            settingsRepository = settingsRepo,
            tokenStore = object : SecureTokenStore(context) {
                override suspend fun getToken(): String = "tok"
            },
            api = FediScrobbleApi(allowCleartextLocalhost = true),
            tracker = tracker,
            enqueueSyncOverride = {},
            ongoingNotificationManager = concurrentManager,
        )

        tracker.updatePlayback(
            snapshot = MediaSnapshot(
                packageName = "com.spotify.music",
                appName = "Spotify",
                artist = "Boards of Canada",
                track = "Roygbiv",
                album = "Music Has the Right to Children",
                durationMs = 150_000L,
            ),
            isPlaying = true,
            positionMs = 0L,
            config = TrackerConfig(),
        )

        val receiver = OngoingNotificationActionReceiver()
        val cancelActionIntent = Intent(OngoingNotificationActionReceiver.ACTION_CANCEL).apply {
            putExtra(OngoingNotificationManager.EXTRA_TARGET_ARTIST, "Boards of Canada")
            putExtra(OngoingNotificationManager.EXTRA_TARGET_TRACK, "Roygbiv")
            putExtra(OngoingNotificationManager.EXTRA_TARGET_PACKAGE, "com.spotify.music")
        }

        // Launch concurrent updates from listener-like caller, receiver, and ViewModel-like caller
        val jobs = listOf(
            async(Dispatchers.Default) {
                repeat(10) { i ->
                    concurrentManager.updateOnBackground(
                        active = sampleTrack(scrobbled = false).copy(activePlayMs = (i + 1) * 1_000L),
                        enabled = true,
                        paused = false,
                        loved = false,
                        thirdAction = AppSettings.NOTIF_THIRD_ACTION_CANCEL_OR_SHARE,
                    )
                }
            },
            async(Dispatchers.IO) {
                receiver.handleIntent(container, cancelActionIntent, OngoingNotificationActionReceiver.ACTION_CANCEL)
            },
            async(Dispatchers.Default) {
                concurrentManager.updateOnBackground(
                    active = sampleTrack(scrobbled = false).copy(activePlayMs = 20_000L),
                    enabled = true,
                    paused = false,
                    loved = true,
                    thirdAction = AppSettings.NOTIF_THIRD_ACTION_CANCEL_OR_SHARE,
                )
            },
        )
        jobs.awaitAll()

        // Final cancellation must execute off the main thread and leave zero notifications visible
        concurrentManager.cancelOnBackground()

        assertTrue(recordedEvents.isNotEmpty())
        assertTrue(
            "All notification IPCs must execute off the main thread",
            recordedEvents.none { (_, wasMainThread) -> wasMainThread },
        )
        assertEquals("cancel", recordedEvents.last().first)
        val notifMgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        assertEquals(0, Shadows.shadowOf(notifMgr).allNotifications.size)
    }
}
