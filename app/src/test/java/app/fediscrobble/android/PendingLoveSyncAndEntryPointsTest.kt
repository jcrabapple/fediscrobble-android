package app.fediscrobble.android

import android.content.Context
import android.content.Intent
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import app.fediscrobble.android.data.SecureTokenStore
import app.fediscrobble.android.data.SettingsRepository
import app.fediscrobble.android.data.local.AppDatabase
import app.fediscrobble.android.data.local.CachedSpinEntity
import app.fediscrobble.android.data.local.PendingLoveEntity
import app.fediscrobble.android.data.local.PendingScrobbleEntity
import app.fediscrobble.android.data.remote.FediScrobbleApi
import app.fediscrobble.android.scrobble.FediScrobbleNotificationListener
import app.fediscrobble.android.scrobble.MediaSnapshot
import app.fediscrobble.android.scrobble.OngoingNotificationActionReceiver
import app.fediscrobble.android.scrobble.OngoingNotificationManager
import app.fediscrobble.android.scrobble.ScrobbleSyncWorker
import app.fediscrobble.android.scrobble.TrackLoveKey
import app.fediscrobble.android.scrobble.TrackerConfig
import app.fediscrobble.android.ui.MainViewModel
import app.fediscrobble.android.ui.widget.FediScrobbleWidgetActionReceiver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PendingLoveSyncAndEntryPointsTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var tokenStore: SecureTokenStore
    private lateinit var server: MockWebServer
    private lateinit var api: FediScrobbleApi
    private val json = Json { ignoreUnknownKeys = true }
    private var enqueueSyncCount = 0

    @Before
    fun setUp() = runTest {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        settingsRepository = SettingsRepository(context)
        tokenStore = object : SecureTokenStore(context) {
            override suspend fun getToken(): String = "test-token-123"
        }
        server = MockWebServer()
        server.start()
        api = FediScrobbleApi(allowCleartextLocalhost = true)
        enqueueSyncCount = 0

        val origin = server.url("/").toString().trimEnd('/')
        settingsRepository.saveConnectedAccount(
            origin = origin,
            username = "alice",
            handle = "@alice@example.social",
            displayName = "Alice",
            avatarUrl = null,
            profileUrl = "$origin/@alice",
            instanceDomain = "example.social",
            defaultVisibility = "public",
            requireFollowApproval = false,
        )
    }

    @After
    fun tearDown() {
        runCatching { server.shutdown() }
        database.close()
    }

    private fun buildContainer(): AppContainer = AppContainer(
        context = context,
        database = database,
        settingsRepository = settingsRepository,
        tokenStore = tokenStore,
        api = api,
        enqueueSyncOverride = { enqueueSyncCount += 1 },
    )

    private fun buildWorker(container: AppContainer): ScrobbleSyncWorker =
        TestListenableWorkerBuilder<ScrobbleSyncWorker>(context).build().also {
            it.containerOverride = container
        }

    private fun sampleHomeJson(loved: Boolean = true): String = """
        {
          "account": {
            "username": "alice",
            "handle": "@alice@example.social",
            "display_name": "Alice",
            "profile_url": "http://localhost/@alice",
            "instance_domain": "example.social",
            "default_visibility": "public",
            "require_follow_approval": false,
            "total_scrobbles": 42
          },
          "now_playing": null,
          "recent_spins": [
            {
              "id": "spin-1",
              "track": "Midnight Drive",
              "artist": "Neon Harbor",
              "album": "After Hours",
              "visibility": "public",
              "listened_at": "2026-12-30T10:00:00Z",
              "loved": $loved,
              "source": "FediScrobble Android"
            }
          ]
        }
    """.trimIndent()

    @Test
    fun `ScrobbleSyncWorker drains pending_scrobbles before pending_loves, deletes synced loves, and refreshes cached spins`() = runTest {
        val container = buildContainer()
        database.pendingScrobbleDao().insert(
            PendingScrobbleEntity(
                artist = "Neon Harbor",
                track = "Midnight Drive",
                album = "After Hours",
                durationMs = 260_000L,
                listenedAtEpochSec = 1_700_000_100L,
                visibilityOverride = null,
                sourcePackage = "com.bandcamp.android",
            )
        )
        database.pendingLoveDao().upsert(
            PendingLoveEntity(
                normalizedArtist = "neon harbor",
                normalizedTrack = "midnight drive",
                artist = "Neon Harbor",
                track = "Midnight Drive",
                album = "After Hours",
                recordingMsid = "spin-1",
                loved = true,
                updatedAtMs = 1_700_000_200_000L,
            )
        )

        // 1) single scrobble submit, 2) home refresh after scrobble, 3) love feedback, 4) home refresh after love
        server.enqueue(MockResponse().setBody("""{"status":"ok","recording_msid":"spin-1"}"""))
        server.enqueue(MockResponse().setBody(sampleHomeJson(loved = false)))
        server.enqueue(MockResponse().setBody("""{"status":"ok"}"""))
        server.enqueue(MockResponse().setBody(sampleHomeJson(loved = true)))

        val result = buildWorker(container).doWork()
        assertEquals(ListenableWorker.Result.success(), result)
        assertEquals(0, database.pendingScrobbleDao().observeCount().first())
        assertEquals(0, database.pendingLoveDao().observeCount().first())

        val req1 = server.takeRequest()
        val req2 = server.takeRequest()
        val req3 = server.takeRequest()
        val req4 = server.takeRequest()
        assertTrue("Expected scrobble submit first, got ${req1.path}", req1.path!!.contains("/1/submit-listens"))
        assertTrue("Expected home refresh second, got ${req2.path}", req2.path!!.contains("/api/v1/mobile/home"))
        assertTrue("Expected love feedback third, got ${req3.path}", req3.path!!.contains("/1/feedback/recording-feedback"))
        val feedbackJson = json.parseToJsonElement(req3.body.readUtf8()).jsonObject
        assertEquals(1, feedbackJson["score"]!!.jsonPrimitive.int)
        assertTrue("Expected home refresh fourth, got ${req4.path}", req4.path!!.contains("/api/v1/mobile/home"))

        val spins = database.cachedSpinDao().listAllOnce()
        assertEquals(1, spins.size)
        assertTrue(spins.first().loved)
    }

    @Test
    fun `ScrobbleSyncWorker marks authExpired on 401 during love sync without deleting queued love`() = runTest {
        val container = buildContainer()
        database.pendingLoveDao().upsert(
            PendingLoveEntity(
                normalizedArtist = "neon harbor",
                normalizedTrack = "midnight drive",
                artist = "Neon Harbor",
                track = "Midnight Drive",
                loved = true,
            )
        )
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":"unauthorized"}"""))

        val result = buildWorker(container).doWork()
        assertEquals(ListenableWorker.Result.failure(), result)
        assertTrue(settingsRepository.current().authExpired)
        assertEquals(1, database.pendingLoveDao().observeCount().first())
    }

    @Test
    fun `ScrobbleSyncWorker caps permanent 4xx love failures at MAX_ATTEMPTS`() = runTest {
        val container = buildContainer()
        database.pendingLoveDao().upsert(
            PendingLoveEntity(
                normalizedArtist = "neon harbor",
                normalizedTrack = "midnight drive",
                artist = "Neon Harbor",
                track = "Midnight Drive",
                loved = true,
                attempts = ScrobbleSyncWorker.MAX_ATTEMPTS - 1,
            )
        )
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":"invalid"}"""))

        val firstRun = buildWorker(container).doWork()
        assertEquals(ListenableWorker.Result.success(), firstRun)
        val row = database.pendingLoveDao().listAll().first()
        assertEquals(ScrobbleSyncWorker.MAX_ATTEMPTS, row.attempts)

        // Second run should not attempt any network calls since attempts >= MAX_ATTEMPTS
        val secondRun = buildWorker(container).doWork()
        assertEquals(ListenableWorker.Result.success(), secondRun)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `OngoingNotificationActionReceiver and WidgetActionReceiver queue offline loves and keep optimistic state`() = runTest {
        val container = buildContainer()
        container.tracker.updatePlayback(
            snapshot = MediaSnapshot(
                packageName = "com.bandcamp.android",
                appName = "Bandcamp",
                artist = "Neon Harbor",
                track = "Midnight Drive",
                album = "After Hours",
                durationMs = 260_000L,
            ),
            isPlaying = true,
            positionMs = 10_000L,
            config = TrackerConfig(cleanYouTubeTags = false),
        )

        // Offline notification love tap
        server.enqueue(MockResponse().setResponseCode(503).setBody("""{"error":"offline"}"""))
        val notifReceiver = OngoingNotificationActionReceiver()
        val intent = Intent(OngoingNotificationActionReceiver.ACTION_LOVE).apply {
            putExtra(OngoingNotificationManager.EXTRA_TARGET_ARTIST, "Neon Harbor")
            putExtra(OngoingNotificationManager.EXTRA_TARGET_TRACK, "Midnight Drive")
            putExtra(OngoingNotificationManager.EXTRA_TARGET_ALBUM, "After Hours")
            putExtra(OngoingNotificationManager.EXTRA_LOVED, true)
        }
        notifReceiver.handleIntent(container, intent, OngoingNotificationActionReceiver.ACTION_LOVE)
        assertTrue(container.nowPlayingLoved.value)
        assertEquals(1, database.pendingLoveDao().observeCount().first())
        assertTrue(database.pendingLoveDao().listAll().first().loved)

        // Offline widget toggle (flips back to unlove, coalescing into single row with loved = false)
        server.enqueue(MockResponse().setResponseCode(503).setBody("""{"error":"offline"}"""))
        val widgetReceiver = FediScrobbleWidgetActionReceiver()
        widgetReceiver.handleLove(container)
        assertFalse(container.nowPlayingLoved.value)
        val rows = database.pendingLoveDao().listAll()
        assertEquals(1, rows.size)
        assertFalse(rows.first().loved)
    }

    @Test
    fun `FediScrobbleNotificationListener syncPlayerRating updates lastSyncedRating only on Synced or Queued`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val container = buildContainer()
        val controller = Robolectric.buildService(FediScrobbleNotificationListener::class.java)
        val service = controller.get()
        service.containerOverride = container
        service.workerDispatcherOverride = dispatcher
        controller.create()
        advanceUntilIdle()
        withContext(Dispatchers.Default) {
            withTimeout(5_000L) {
                while (!service.latestSettings.isConnected) {
                    delay(10)
                    advanceUntilIdle()
                }
            }
        }

        try {
            // Auth failure -> must NOT record lastSyncedRating
            server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":"expired"}"""))
            service.syncPlayerRating(
                trackIdentity = "neon harbor|midnight drive",
                artist = "Neon Harbor",
                track = "Midnight Drive",
                album = "After Hours",
                loved = true,
            )
            advanceUntilIdle()
            withContext(Dispatchers.Default) {
                withTimeout(5_000L) {
                    while (!settingsRepository.current().authExpired ||
                        !service.latestSettings.authExpired ||
                        container.nowPlayingLoved.value
                    ) {
                        delay(10)
                        advanceUntilIdle()
                    }
                }
            }
            assertNull(service.lastSyncedRating)
            assertFalse(container.nowPlayingLoved.value)

            // Transient failure -> queues in pending_loves and DOES record lastSyncedRating
            settingsRepository.setAuthExpired(false)
            advanceUntilIdle()
            withContext(Dispatchers.Default) {
                withTimeout(5_000L) {
                    while (service.latestSettings.authExpired) {
                        delay(10)
                        advanceUntilIdle()
                    }
                }
            }
            server.enqueue(MockResponse().setResponseCode(503).setBody("""{"error":"offline"}"""))
            service.syncPlayerRating(
                trackIdentity = "neon harbor|midnight drive",
                artist = "Neon Harbor",
                track = "Midnight Drive",
                album = "After Hours",
                loved = true,
            )
            advanceUntilIdle()
            withContext(Dispatchers.Default) {
                withTimeout(5_000L) {
                    while (service.lastSyncedRating == null) {
                        delay(10)
                        advanceUntilIdle()
                    }
                }
            }
            assertEquals("neon harbor|midnight drive" to true, service.lastSyncedRating)
            assertTrue(container.nowPlayingLoved.value)
            assertEquals(1, database.pendingLoveDao().observeCount().first())
        } finally {
            controller.destroy()
            advanceUntilIdle()
        }
    }

    @Test
    fun `MainViewModel toggleNowPlayingLove and toggleSpinLove keep optimistic state offline and expose pendingLoveKeys`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        var vm: MainViewModel? = null
        try {
            val container = buildContainer()
            // Enqueue error for initial refreshHome launched in MainViewModel init
            server.enqueue(MockResponse().setResponseCode(503).setBody("""{"error":"offline"}"""))
            val createdVm = MainViewModel(
                container = container,
                isNotificationAccessGranted = { true },
                isBatteryUnrestrictedProvider = { true },
            )
            vm = createdVm
            advanceUntilIdle()

            // Set active track & cached spin
            container.tracker.updatePlayback(
                snapshot = MediaSnapshot(
                    packageName = "com.bandcamp.android",
                    appName = "Bandcamp",
                    artist = "Neon Harbor",
                    track = "Midnight Drive",
                    album = "After Hours",
                    durationMs = 260_000L,
                ),
                isPlaying = true,
                positionMs = 10_000L,
                config = TrackerConfig(cleanYouTubeTags = false),
            )
            val spin = CachedSpinEntity(
                id = "spin-99",
                track = "Glass Coastline",
                artist = "Velvet Static",
                album = "Tides",
                coverUrl = null,
                durationMs = 200_000L,
                visibility = "public",
                listenedAtIso = "2026-12-30T10:00:00Z",
                loved = false,
                source = "FediScrobble Android",
                orderIndex = 0,
            )
            database.cachedSpinDao().replaceAll(listOf(spin))

            server.enqueue(MockResponse().setResponseCode(503).setBody("""{"error":"offline"}"""))
            createdVm.toggleNowPlayingLove()
            advanceUntilIdle()
            withContext(Dispatchers.Default) {
                withTimeout(5_000L) {
                    while (TrackLoveKey.of("Neon Harbor", "Midnight Drive") !in createdVm.pendingLoveKeys.value) {
                        delay(10)
                        advanceUntilIdle()
                    }
                }
            }
            assertTrue(createdVm.uiState.value.nowPlayingLoved)
            assertTrue(TrackLoveKey.of("Neon Harbor", "Midnight Drive") in createdVm.pendingLoveKeys.value)

            server.enqueue(MockResponse().setResponseCode(503).setBody("""{"error":"offline"}"""))
            createdVm.toggleSpinLove(spin)
            advanceUntilIdle()
            withContext(Dispatchers.Default) {
                withTimeout(5_000L) {
                    while (createdVm.pendingLoveCount.value < 2 ||
                        TrackLoveKey.of("Velvet Static", "Glass Coastline") !in createdVm.pendingLoveKeys.value
                    ) {
                        delay(10)
                        advanceUntilIdle()
                    }
                }
            }
            assertTrue(database.cachedSpinDao().listAllOnce().first().loved)
            assertEquals(2, createdVm.pendingLoveCount.value)
            assertTrue(TrackLoveKey.of("Velvet Static", "Glass Coastline") in createdVm.pendingLoveKeys.value)
        } finally {
            val vmJob = vm?.viewModelScope?.coroutineContext?.get(Job)
            vm?.viewModelScope?.cancel()
            advanceUntilIdle()
            if (vmJob != null) {
                withContext(Dispatchers.Default) {
                    withTimeout(5_000L) {
                        while (!vmJob.isCompleted) {
                            delay(10)
                            advanceUntilIdle()
                        }
                    }
                }
            }
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `LoveSyncRepository queuePendingLove persists offline intent for automation timeout fallback`() = runTest {
        val container = buildContainer()
        container.loveSyncRepository.queuePendingLove(
            artist = "Neon Harbor",
            track = "Midnight Drive",
            album = "After Hours",
            recordingMsid = "msid-timeout",
            loved = true,
            lastError = "Timed out",
        )
        val rows = database.pendingLoveDao().listAll()
        assertEquals(1, rows.size)
        assertTrue(rows.first().loved)
        assertEquals("Timed out", rows.first().lastError)
        assertEquals("msid-timeout", rows.first().recordingMsid)
    }

    @Test
    fun `MainViewModel retryPendingLove and deletePendingLove act only on the targeted love`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val container = buildContainer()
            val dao = database.pendingLoveDao()
            // Enqueue response for initial refreshHome launched in MainViewModel init
            server.enqueue(MockResponse().setResponseCode(200).setBody(sampleHomeJson()))
            val vm = MainViewModel(
                container = container,
                isNotificationAccessGranted = { true },
                isBatteryUnrestrictedProvider = { true },
            )
            advanceUntilIdle()
            withContext(Dispatchers.Default) {
                withTimeout(5_000L) {
                    while (enqueueSyncCount < 2 || vm.uiState.value.refreshing) {
                        delay(10)
                        advanceUntilIdle()
                    }
                }
            }

            val firstId = dao.upsert(
                PendingLoveEntity(
                    normalizedArtist = "m83",
                    normalizedTrack = "midnight city",
                    artist = "M83",
                    track = "Midnight City",
                    loved = true,
                    attempts = 5,
                    lastError = "HTTP 500 Server Error",
                    updatedAtMs = 1_000L,
                ),
            )
            val secondId = dao.upsert(
                PendingLoveEntity(
                    normalizedArtist = "daft punk",
                    normalizedTrack = "digital love",
                    artist = "Daft Punk",
                    track = "Digital Love",
                    loved = false,
                    attempts = 5,
                    lastError = "HTTP 503 Service Unavailable",
                    updatedAtMs = 2_000L,
                ),
            )

            val syncCountBeforeRetry = enqueueSyncCount

            vm.retryPendingLove(firstId)
            advanceUntilIdle()
            withContext(Dispatchers.Default) {
                withTimeout(5_000L) {
                    while (vm.activeFeedback.value?.message != "Retrying queued love") {
                        delay(10)
                        advanceUntilIdle()
                    }
                }
            }

            val afterRetry = dao.listAll().associateBy { it.id }
            assertEquals(0, afterRetry.getValue(firstId).attempts)
            assertNull(afterRetry.getValue(firstId).lastError)
            assertEquals(5, afterRetry.getValue(secondId).attempts)
            assertEquals("HTTP 503 Service Unavailable", afterRetry.getValue(secondId).lastError)
            assertEquals(syncCountBeforeRetry + 1, enqueueSyncCount)
            assertEquals("Retrying queued love", vm.activeFeedback.value?.message)

            vm.deletePendingLove(secondId)
            advanceUntilIdle()
            withContext(Dispatchers.Default) {
                withTimeout(5_000L) {
                    while (vm.activeFeedback.value?.message != "Removed queued love") {
                        delay(10)
                        advanceUntilIdle()
                    }
                }
            }

            val afterDelete = dao.listAll()
            assertEquals(1, afterDelete.size)
            assertEquals(firstId, afterDelete.first().id)
            assertEquals("Removed queued love", vm.activeFeedback.value?.message)
        } finally {
            Dispatchers.resetMain()
        }
    }
}
