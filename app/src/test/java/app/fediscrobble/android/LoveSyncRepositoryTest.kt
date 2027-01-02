package app.fediscrobble.android

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.fediscrobble.android.data.SecureTokenStore
import app.fediscrobble.android.data.SettingsRepository
import app.fediscrobble.android.data.local.AppDatabase
import app.fediscrobble.android.data.remote.FediScrobbleApi
import app.fediscrobble.android.scrobble.LoveSyncRepository
import app.fediscrobble.android.scrobble.LoveSyncResult
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LoveSyncRepositoryTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var tokenStore: SecureTokenStore
    private lateinit var server: MockWebServer
    private lateinit var api: FediScrobbleApi
    private var enqueueSyncCount = 0
    private var fakeClockMs = 1_700_000_000_000L

    @Before
    fun setUp() = runTest {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        settingsRepository = SettingsRepository(context)
        tokenStore = object : SecureTokenStore(context) {
            override suspend fun getToken(): String = "test-token"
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

    private fun buildRepo(): LoveSyncRepository = LoveSyncRepository(
        pendingLoveDao = database.pendingLoveDao(),
        api = api,
        settingsRepository = settingsRepository,
        tokenStore = tokenStore,
        enqueueSync = { enqueueSyncCount += 1 },
        clockMs = { fakeClockMs },
    )

    @Test
    fun `online submitLove succeeds and clears any stale pending row`() = runTest {
        val repo = buildRepo()
        server.enqueue(MockResponse().setResponseCode(503).setBody("""{"error":"unavailable"}"""))
        val queued = repo.submitLove("Neon Harbor", "Midnight Drive", "After Hours", "msid-1", true)
        assertEquals(LoveSyncResult.Queued, queued)
        assertEquals(1, database.pendingLoveDao().observeCount().first())

        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"status":"ok"}"""))
        val synced = repo.submitLove("Neon Harbor", "Midnight Drive", "After Hours", "msid-1", true)
        assertEquals(LoveSyncResult.Synced, synced)
        assertEquals(0, database.pendingLoveDao().observeCount().first())
    }

    @Test
    fun `rapid offline love then unlove toggles coalesce into one row with loved false and preserve recordingMsid`() = runTest {
        val repo = buildRepo()
        server.enqueue(MockResponse().setResponseCode(503).setBody("""{"error":"down"}"""))
        server.enqueue(MockResponse().setResponseCode(429).setBody("""{"error":"rate limited"}"""))

        fakeClockMs = 10_000L
        val first = repo.submitLove("Velvet Static", "Glass Coastline", "Tides", "spin-42", true)
        assertEquals(LoveSyncResult.Queued, first)

        fakeClockMs = 20_000L
        val second = repo.submitLove("  velvet  static ", "GLASS COASTLINE", null, null, false)
        assertEquals(LoveSyncResult.Queued, second)

        val rows = database.pendingLoveDao().listAll()
        assertEquals(1, rows.size)
        assertFalse(rows.first().loved)
        assertEquals("spin-42", rows.first().recordingMsid)
        assertEquals("Tides", rows.first().album)
        assertEquals(20_000L, rows.first().updatedAtMs)
        assertEquals(2, enqueueSyncCount)
    }

    @Test
    fun `network IOException queues love and calls enqueueSync`() = runTest {
        val repo = buildRepo()
        server.shutdown()

        val result = repo.submitLove("Solaris", "Static Bloom", null, null, true)
        assertEquals(LoveSyncResult.Queued, result)
        assertEquals(1, database.pendingLoveDao().observeCount().first())
        assertEquals(1, enqueueSyncCount)
    }

    @Test
    fun `HTTP 401 marks authExpired while HTTP 403 returns PermanentError without queueing`() = runTest {
        val repo = buildRepo()
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":"expired"}"""))

        val res401 = repo.submitLove("Solaris", "Static Bloom", null, null, true)
        assertEquals(LoveSyncResult.AuthExpired, res401)
        assertTrue(settingsRepository.current().authExpired)
        assertEquals(1, database.pendingLoveDao().observeCount().first())
        assertEquals(0, enqueueSyncCount)

        settingsRepository.setAuthExpired(false)
        server.enqueue(MockResponse().setResponseCode(403).setBody("""{"error":"forbidden"}"""))
        val res403 = repo.submitLove("Solaris", "Static Bloom", null, null, false)
        assertTrue(res403 is LoveSyncResult.PermanentError)
        assertFalse(settingsRepository.current().authExpired)
        assertEquals(1, database.pendingLoveDao().observeCount().first())
    }

    @Test
    fun `permanent HTTP 400 returns PermanentError without queueing`() = runTest {
        val repo = buildRepo()
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":"bad request"}"""))

        val res = repo.submitLove("Solaris", "Static Bloom", null, null, true)
        assertTrue(res is LoveSyncResult.PermanentError)
        assertEquals(0, database.pendingLoveDao().observeCount().first())
        assertEquals(0, enqueueSyncCount)
    }

    @Test
    fun `visibilityOverride is forwarded on immediate feedback and preserved when queued offline`() = runTest {
        val repo = buildRepo()
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"status":"ok"}"""))

        val synced = repo.submitLove(
            artist = "Burial",
            track = "Archangel",
            album = "Untrue",
            recordingMsid = "np-burial-1",
            loved = true,
            visibilityOverride = "followers",
        )
        assertEquals(LoveSyncResult.Synced, synced)
        val recorded = server.takeRequest()
        val body = recorded.body.readUtf8()
        assertTrue(body.contains("\"fediscrobble_visibility\":\"followers\""))
        assertTrue(body.contains("\"recording_msid\":\"np-burial-1\""))

        server.shutdown()
        val queued = repo.submitLove(
            artist = "Burial",
            track = "Etched Headplate",
            album = "Untrue",
            recordingMsid = "np-burial-2",
            loved = true,
            visibilityOverride = "followers",
        )
        assertEquals(LoveSyncResult.Queued, queued)
        val stored = database.pendingLoveDao().getByNormalizedKey("burial", "etched headplate")
        assertEquals("followers", stored?.visibilityOverride)
    }
}
