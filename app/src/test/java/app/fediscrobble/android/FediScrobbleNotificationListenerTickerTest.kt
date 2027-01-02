package app.fediscrobble.android

import android.app.Notification
import android.content.Context
import androidx.core.app.NotificationManagerCompat
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.fediscrobble.android.data.SecureTokenStore
import app.fediscrobble.android.data.SettingsRepository
import app.fediscrobble.android.data.local.AppDatabase
import app.fediscrobble.android.data.local.PendingScrobbleEntity
import app.fediscrobble.android.data.remote.FediScrobbleApi
import app.fediscrobble.android.scrobble.BlocklistEngine
import app.fediscrobble.android.scrobble.FediScrobbleNotificationListener
import app.fediscrobble.android.scrobble.MediaSnapshot
import app.fediscrobble.android.scrobble.NotificationChannels
import app.fediscrobble.android.scrobble.OngoingNotificationBackend
import app.fediscrobble.android.scrobble.OngoingNotificationManager
import app.fediscrobble.android.scrobble.ScrobbleTracker
import app.fediscrobble.android.scrobble.TrackerConfig
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class FediScrobbleNotificationListenerTickerTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .setTransactionExecutor { it.run() }
            .build()
        Shadows.shadowOf(context as android.app.Application)
            .grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun awaitCondition(
        pump: () -> Unit,
        timeoutMs: Long = 2_000L,
        predicate: () -> Boolean,
    ) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            pump()
            if (predicate()) return
            Thread.sleep(10L)
        }
        pump()
    }

    @After
    fun tearDown() {
        kotlinx.coroutines.runBlocking {
            SettingsRepository(context).saveActiveTrackCheckpointJson(null)
            SettingsRepository(context).setShowOngoingNotification(false)
        }
        NotificationChannels.resetForTest()
        database.close()
    }

    private fun song(
        track: String = "Roygbiv",
        artist: String = "Boards of Canada",
        durationMs: Long = 60_000L, // threshold = 30s at 50%
    ) = MediaSnapshot(
        packageName = "com.spotify.music",
        appName = "Spotify",
        artist = artist,
        track = track,
        album = "Music Has the Right to Children",
        durationMs = durationMs,
    )

    @Test
    fun `ticker suspends when track is scrobbled, skipped, or tooShort and resumes on track change, repeat restart, or blocklist removal`() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        var nowMs = 1_700_000_000_000L
        val tracker = ScrobbleTracker { nowMs }
        val settingsRepo = SettingsRepository(context)
        settingsRepo.setShowOngoingNotification(false)

        val notificationManager = OngoingNotificationManager(
            context = context,
            dispatcher = testDispatcher,
        )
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
            ongoingNotificationManager = notificationManager,
        )

        val controller = Robolectric.buildService(FediScrobbleNotificationListener::class.java)
        val listener = controller.get()
        listener.containerOverride = container
        listener.workerDispatcherOverride = testDispatcher
        val tickCount = AtomicInteger(0)
        listener.onTickCompleted = {
            tickCount.incrementAndGet()
            nowMs += 1_000L
        }
        controller.create()
        // Allow DataStore settingsFlow and Room initial Flow emissions to settle before starting playback
        Thread.sleep(50L)
        runCurrent()

        try {
            // 1. Start playing a 60s track (threshold 30s) -> ticker arms
            val config = TrackerConfig(thresholdPercent = 50)
            tracker.updatePlayback(song(durationMs = 60_000L), isPlaying = true, positionMs = 0L, config = config)
            runCurrent()
            assertTrue("Ticker should arm for active unsettled track", listener.isTickerActive)

            // Advance 31 seconds so the track commits its scrobble; settled repeat-watch continues at 5s interval
            advanceTimeBy(31_000L)
            runCurrent()
            assertTrue(tracker.activeState.value!!.scrobbled)
            assertTrue("Ticker should stay active at 5s settled repeat-watch interval", listener.isTickerActive)
            val ticksAtScrobble = tickCount.get()
            assertTrue(ticksAtScrobble in 30..31)

            // Advancing 60s on a settled playing track ticks roughly every 5s (~12 ticks, far below 60)
            advanceTimeBy(60_000L)
            runCurrent()
            val settledTicks = tickCount.get() - ticksAtScrobble
            assertTrue("Expected ~12 settled repeat-watch ticks in 60s, got $settledTicks", settledTicks in 10..13)
            val ticksAfterSettled = tickCount.get()

            // 2. Same-track repeat restart re-arms the 1s ticker
            nowMs += 25_000L
            tracker.updatePlayback(song(durationMs = 60_000L), isPlaying = true, positionMs = 58_000L, config = config)
            runCurrent()
            assertTrue(listener.isTickerActive)

            nowMs += 2_000L
            tracker.updatePlayback(song(durationMs = 60_000L), isPlaying = true, positionMs = 1_000L, config = config)
            runCurrent()
            assertFalse(tracker.activeState.value!!.scrobbled)
            assertTrue("Ticker must resume on same-track repeat restart", listener.isTickerActive)

            advanceTimeBy(2_000L)
            runCurrent()
            assertTrue(tickCount.get() > ticksAfterSettled)

            // 3. Skipping the current track suspends the ticker
            tracker.skipCurrent()
            runCurrent()
            assertTrue(tracker.activeState.value!!.skipped)
            assertFalse("Ticker must suspend when track is skipped", listener.isTickerActive)
            val ticksAtSkip = tickCount.get()
            advanceTimeBy(30_000L)
            runCurrent()
            assertEquals(ticksAtSkip, tickCount.get())

            // 4. Track change to a tooShort track (< 30s) keeps ticker suspended
            tracker.updatePlayback(song(track = "Interlude", durationMs = 20_000L), isPlaying = true, positionMs = 0L, config = config)
            runCurrent()
            assertTrue(tracker.activeState.value!!.tooShort)
            assertFalse("Ticker must stay suspended for tooShort tracks", listener.isTickerActive)
            advanceTimeBy(30_000L)
            runCurrent()
            assertEquals(ticksAtSkip, tickCount.get())

            // 5. Track change to a normal track resumes ticking
            val nextSong = song(track = "Aquarius", durationMs = 120_000L)
            tracker.updatePlayback(nextSong, isPlaying = true, positionMs = 0L, config = config)
            runCurrent()
            assertTrue("Ticker must resume on track change", listener.isTickerActive)
            advanceTimeBy(2_000L)
            runCurrent()
            assertTrue(tickCount.get() > ticksAtSkip)

            // 6. Blocklist rule blocks the track -> ticker suspends; removing rule -> ticker resumes
            val blockRule = BlocklistEngine.createEntry(
                kind = BlocklistEngine.KIND_TRACK,
                artist = "Boards of Canada",
                track = "Aquarius",
            )
            tracker.updatePlayback(
                nextSong,
                isPlaying = true,
                positionMs = 5_000L,
                config = config.copy(blocklistEntries = listOf(blockRule)),
            )
            runCurrent()
            assertTrue(tracker.activeState.value!!.blockedByRule)
            assertTrue(tracker.activeState.value!!.skipped)
            assertFalse("Ticker must suspend when blocked by rule", listener.isTickerActive)

            val ticksWhileBlocked = tickCount.get()
            advanceTimeBy(15_000L)
            runCurrent()
            assertEquals(ticksWhileBlocked, tickCount.get())

            // Remove blocklist rule -> tracker unblocks and ticker resumes
            tracker.updatePlayback(
                nextSong,
                isPlaying = true,
                positionMs = 20_000L,
                config = config.copy(blocklistEntries = emptyList()),
            )
            runCurrent()
            assertFalse(tracker.activeState.value!!.blockedByRule)
            assertFalse(tracker.activeState.value!!.skipped)
            assertTrue("Ticker must resume when blocklist rule is removed", listener.isTickerActive)
            advanceTimeBy(2_000L)
            runCurrent()
            assertTrue(tickCount.get() > ticksWhileBlocked)
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun `settled track updates ongoing notification reactively on pendingCount, editCurrent, and markCommittedScrobbleId`() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        var nowMs = 1_700_000_000_000L
        val tracker = ScrobbleTracker { nowMs }
        val settingsRepo = SettingsRepository(context)
        settingsRepo.setShowOngoingNotification(true)

        val posted = mutableListOf<Notification>()
        val backend = object : OngoingNotificationBackend {
            override fun notify(id: Int, notification: Notification) {
                posted += notification
                NotificationManagerCompat.from(context).notify(id, notification)
            }

            override fun cancel(id: Int) {
                NotificationManagerCompat.from(context).cancel(id)
            }
        }
        val notificationManager = OngoingNotificationManager(
            context = context,
            dispatcher = testDispatcher,
            backend = backend,
        )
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
            ongoingNotificationManager = notificationManager,
        )

        val controller = Robolectric.buildService(FediScrobbleNotificationListener::class.java)
        val listener = controller.get()
        listener.containerOverride = container
        listener.workerDispatcherOverride = testDispatcher
        controller.create()
        // Allow DataStore settingsFlow and Room initial Flow emissions to settle before starting playback
        Thread.sleep(50L)
        runCurrent()

        try {
            // Start track and advance to scrobble
            val config = TrackerConfig(thresholdPercent = 50)
            tracker.updatePlayback(song(durationMs = 60_000L), isPlaying = true, positionMs = 0L, config = config)
            nowMs += 35_000L
            val effects = tracker.tick(config)
            val commit = effects.filterIsInstance<app.fediscrobble.android.scrobble.TrackerEffect.CommitScrobble>().single()
            awaitCondition(pump = { runCurrent() }) { posted.isNotEmpty() }
            assertTrue("Ticker should stay active at 5s settled repeat-watch interval", listener.isTickerActive)

            // Insert a pending scrobble so pendingCount becomes 1 -> notification updates to "Offline · queued"
            val rowId = database.pendingScrobbleDao().insert(
                PendingScrobbleEntity(
                    artist = commit.artist,
                    track = commit.track,
                    album = commit.album,
                    durationMs = commit.durationMs,
                    listenedAtEpochSec = commit.listenedAtEpochSec,
                    visibilityOverride = commit.visibilityOverride,
                    sourcePackage = commit.sourcePackage,
                )
            )
            awaitCondition(pump = { runCurrent() }) {
                posted.lastOrNull()?.extras?.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString() == "Offline · queued"
            }
            assertEquals("Offline · queued", posted.last().extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString())

            // Delete pending scrobble so pendingCount drops to 0 -> notification updates to "Scrobbled"
            database.pendingScrobbleDao().deleteByIds(listOf(rowId))
            awaitCondition(pump = { runCurrent() }) {
                posted.lastOrNull()?.extras?.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString() == "Scrobbled"
            }
            assertEquals("Scrobbled", posted.last().extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString())

            // editCurrent on settled track updates notification title
            val countBeforeEdit = posted.size
            tracker.editCurrent(artist = "Boards of Canada", trackName = "Roygbiv (Edited)", album = "MHTRTC")
            runCurrent()
            assertTrue(posted.size > countBeforeEdit)
            assertEquals("Roygbiv (Edited)", posted.last().extras.getCharSequence(Notification.EXTRA_TITLE)?.toString())

            // markCommittedScrobbleId on settled track updates notification (rebuilds Edit/Love PendingIntents)
            val countBeforeMark = posted.size
            tracker.markCommittedScrobbleId(commit.listenedAtEpochSec, commit.sourcePackage, "srv-scrobble-99")
            runCurrent()
            assertTrue(posted.size > countBeforeMark)
        } finally {
            controller.destroy()
        }
    }
}
