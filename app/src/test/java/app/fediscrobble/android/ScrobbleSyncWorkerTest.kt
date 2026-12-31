package app.fediscrobble.android

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import app.fediscrobble.android.data.SecureTokenStore
import app.fediscrobble.android.data.SettingsRepository
import app.fediscrobble.android.data.local.AppDatabase
import app.fediscrobble.android.data.local.PendingScrobbleDao
import app.fediscrobble.android.data.local.PendingScrobbleEntity
import app.fediscrobble.android.data.remote.FediScrobbleApi
import app.fediscrobble.android.scrobble.ScrobbleSyncWorker
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ScrobbleSyncWorkerTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var tokenStore: SecureTokenStore
    private lateinit var server: MockWebServer
    private lateinit var api: FediScrobbleApi
    private val json = Json { ignoreUnknownKeys = true }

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

        val origin = serverOrigin()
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
        server.shutdown()
        database.close()
    }

    private fun buildWorker(): ScrobbleSyncWorker {
        val container = AppContainer(
            context = context,
            database = database,
            settingsRepository = settingsRepository,
            tokenStore = tokenStore,
            api = api,
            enqueueSyncOverride = {},
        )
        return TestListenableWorkerBuilder<ScrobbleSyncWorker>(context).build().also {
            it.containerOverride = container
        }
    }

    @Test
    fun `50 failed rows followed by 20 valid rows syncs in one import POST and one batch delete`() = runTest {
        val rawDao = database.pendingScrobbleDao()
        repeat(50) { i ->
            rawDao.insert(
                makeEntity(
                    track = "Failed $i",
                    listenedAtEpochSec = 1_700_000_000L + i,
                    attempts = ScrobbleSyncWorker.MAX_ATTEMPTS,
                    lastError = "HTTP 400",
                )
            )
        }
        repeat(20) { i ->
            rawDao.insert(
                makeEntity(
                    track = "Valid $i",
                    listenedAtEpochSec = 1_700_001_000L + i,
                    attempts = 0,
                )
            )
        }

        server.enqueue(MockResponse().setBody("""{"status":"ok","accepted":20,"skipped":0}"""))

        val countingDao = CountingPendingScrobbleDao(rawDao)
        var refreshCount = 0
        val result = ScrobbleSyncWorker.syncPendingQueue(
            dao = countingDao,
            api = api,
            origin = serverOrigin(),
            token = "tok-test",
            onAuthExpired = { error("Unexpected auth expiry") },
            onRefreshHome = { refreshCount += 1 },
        )

        assertEquals(ListenableWorker.Result.success(), result)
        assertEquals(1, server.requestCount)
        assertEquals(1, countingDao.deleteByIdsCalls)
        assertEquals(0, countingDao.deleteByIdCalls)
        assertEquals(1, refreshCount)

        val req = server.takeRequest()
        val payloadJson = json.parseToJsonElement(req.body.readUtf8()).jsonObject
        assertEquals("import", payloadJson["listen_type"]!!.jsonPrimitive.content)
        assertEquals(20, payloadJson["payload"]!!.jsonArray.size)

        assertEquals(0, rawDao.listEligibleOldest().size)
        assertEquals(50, rawDao.observeFailedCount().first())
    }

    @Test
    fun `150 valid rows drains completely across two import chunks and refreshes home once`() = runTest {
        val dao = database.pendingScrobbleDao()
        repeat(150) { i ->
            dao.insert(
                makeEntity(
                    track = "Track $i",
                    listenedAtEpochSec = 1_700_000_000L + i,
                )
            )
        }

        server.enqueue(MockResponse().setBody("""{"status":"ok","accepted":100,"skipped":0}"""))
        server.enqueue(MockResponse().setBody("""{"status":"ok","accepted":50,"skipped":0}"""))

        var refreshCount = 0
        val result = ScrobbleSyncWorker.syncPendingQueue(
            dao = dao,
            api = api,
            origin = serverOrigin(),
            token = "tok-test",
            onAuthExpired = { error("Unexpected auth expiry") },
            onRefreshHome = { refreshCount += 1 },
        )

        assertEquals(ListenableWorker.Result.success(), result)
        assertEquals(2, server.requestCount)
        assertEquals(1, refreshCount)
        assertEquals(0, dao.observeCount().first())

        val req1 = json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        assertEquals("import", req1["listen_type"]!!.jsonPrimitive.content)
        assertEquals(100, req1["payload"]!!.jsonArray.size)

        val req2 = json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        assertEquals("import", req2["listen_type"]!!.jsonPrimitive.content)
        assertEquals(50, req2["payload"]!!.jsonArray.size)
    }

    @Test
    fun `single valid row submits via listen_type single and deletes row`() = runTest {
        val dao = database.pendingScrobbleDao()
        dao.insert(makeEntity(track = "Solo Track", listenedAtEpochSec = 1_700_000_500L))

        server.enqueue(MockResponse().setBody("""{"status":"ok","accepted":1,"skipped":0}"""))

        var refreshCount = 0
        val result = ScrobbleSyncWorker.syncPendingQueue(
            dao = dao,
            api = api,
            origin = serverOrigin(),
            token = "tok-test",
            onAuthExpired = { error("Unexpected auth expiry") },
            onRefreshHome = { refreshCount += 1 },
        )

        assertEquals(ListenableWorker.Result.success(), result)
        assertEquals(1, server.requestCount)
        assertEquals(1, refreshCount)
        assertEquals(0, dao.observeCount().first())

        val req = json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        assertEquals("single", req["listen_type"]!!.jsonPrimitive.content)
        assertEquals(1, req["payload"]!!.jsonArray.size)
    }

    @Test
    fun `HTTP 400 on import batch isolates malformed item and syncs 9 valid siblings`() = runTest {
        val dao = database.pendingScrobbleDao()
        repeat(10) { i ->
            dao.insert(
                makeEntity(
                    artist = if (i == 4) "" else "Valid Artist",
                    track = if (i == 4) "" else "Valid Track $i",
                    listenedAtEpochSec = 1_700_000_000L + i,
                )
            )
        }

        val receivedTypes = mutableListOf<String>()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val body = json.parseToJsonElement(request.body.readUtf8()).jsonObject
                val listenType = body["listen_type"]!!.jsonPrimitive.content
                receivedTypes.add(listenType)
                val items = body["payload"]!!.jsonArray
                val hasInvalid = items.any { item ->
                    val meta = item.jsonObject["track_metadata"]!!.jsonObject
                    meta["artist_name"]!!.jsonPrimitive.content.isBlank() ||
                        meta["track_name"]!!.jsonPrimitive.content.isBlank()
                }
                return if (hasInvalid) {
                    MockResponse().setResponseCode(400).setBody("""{"error":"Missing artist_name"}""")
                } else {
                    MockResponse().setBody("""{"status":"ok","accepted":${items.size},"skipped":0}""")
                }
            }
        }

        var refreshCount = 0
        val result = ScrobbleSyncWorker.syncPendingQueue(
            dao = dao,
            api = api,
            origin = serverOrigin(),
            token = "tok-test",
            onAuthExpired = { error("Unexpected auth expiry") },
            onRefreshHome = { refreshCount += 1 },
        )

        assertEquals(ListenableWorker.Result.success(), result)
        assertEquals(1, refreshCount)
        assertEquals(11, receivedTypes.size)
        assertEquals("import", receivedTypes.first())
        assertTrue(receivedTypes.drop(1).all { it == "single" })

        val remaining = dao.listEligibleOldest(maxAttempts = 5, limit = 100)
        assertEquals(1, remaining.size)
        assertEquals("", remaining.first().artist)
        assertEquals(1, remaining.first().attempts)
    }

    @Test
    fun `HTTP 401 marks auth expired and returns failure without refreshing home`() = runTest {
        val dao = database.pendingScrobbleDao()
        repeat(3) { i ->
            dao.insert(makeEntity(track = "Track $i", listenedAtEpochSec = 1_700_000_000L + i))
        }

        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":"Unauthorized"}"""))

        var authExpired = false
        var refreshCount = 0
        val result = ScrobbleSyncWorker.syncPendingQueue(
            dao = dao,
            api = api,
            origin = serverOrigin(),
            token = "expired-token",
            onAuthExpired = { authExpired = true },
            onRefreshHome = { refreshCount += 1 },
        )

        assertEquals(ListenableWorker.Result.failure(), result)
        assertTrue(authExpired)
        assertEquals(0, refreshCount)
        assertEquals(3, dao.observeCount().first())
    }

    @Test
    fun `HTTP 503 and 429 record transient error without burning attempts and return retry`() = runTest {
        val dao = database.pendingScrobbleDao()
        repeat(3) { i ->
            dao.insert(makeEntity(track = "Track $i", listenedAtEpochSec = 1_700_000_000L + i))
        }

        server.enqueue(MockResponse().setResponseCode(503).setBody("""{"error":"Service Unavailable"}"""))
        server.enqueue(MockResponse().setResponseCode(429).setBody("""{"error":"Rate Limited"}"""))

        var authExpired = false
        var refreshCount = 0

        val res503 = ScrobbleSyncWorker.syncPendingQueue(
            dao = dao,
            api = api,
            origin = serverOrigin(),
            token = "tok-test",
            onAuthExpired = { authExpired = true },
            onRefreshHome = { refreshCount += 1 },
        )
        assertEquals(ListenableWorker.Result.retry(), res503)
        assertFalse(authExpired)
        assertEquals(0, refreshCount)
        assertTrue(dao.listEligibleOldest().all { it.attempts == 0 && it.lastError?.contains("Service Unavailable") == true })

        val res429 = ScrobbleSyncWorker.syncPendingQueue(
            dao = dao,
            api = api,
            origin = serverOrigin(),
            token = "tok-test",
            onAuthExpired = { authExpired = true },
            onRefreshHome = { refreshCount += 1 },
        )
        assertEquals(ListenableWorker.Result.retry(), res429)
        assertTrue(dao.listEligibleOldest().all { it.attempts == 0 && it.lastError?.contains("Rate Limited") == true })
    }

    @Test
    fun `5xx error via worker records lastError and returns retry without incrementing attempts`() = runTest {
        val dao = database.pendingScrobbleDao()
        val id = dao.insert(
            makeEntity(
                artist = "Radiohead",
                track = "Everything In Its Right Place",
                album = "Kid A",
                durationMs = 251_000L,
            )
        )

        repeat(6) {
            server.enqueue(MockResponse().setResponseCode(503).setBody("""{"error":"Service Unavailable"}"""))
            val result = buildWorker().doWork()
            assertEquals(ListenableWorker.Result.retry(), result)
        }

        val row = dao.observeAll().first().first { it.id == id }
        assertEquals(0, row.attempts)
        assertNotNull(row.lastError)
        assertTrue(row.lastError!!.contains("Service Unavailable") || row.lastError!!.contains("503"))
    }

    @Test
    fun `network exception records lastError and returns retry without incrementing attempts`() = runTest {
        val dao = database.pendingScrobbleDao()
        val id = dao.insert(
            makeEntity(
                artist = "Massive Attack",
                track = "Teardrop",
                album = "Mezzanine",
                durationMs = 329_000L,
            )
        )

        server.shutdown()
        val result = buildWorker().doWork()
        assertEquals(ListenableWorker.Result.retry(), result)

        val row = dao.observeAll().first().first { it.id == id }
        assertEquals(0, row.attempts)
        assertNotNull(row.lastError)
        assertTrue(row.lastError!!.isNotBlank())
    }

    @Test
    fun `50 failed rows do not starve newer queued scrobbles via worker`() = runTest {
        val dao = database.pendingScrobbleDao()
        val baseEpoch = 1_700_000_000L

        repeat(50) { idx ->
            dao.insert(
                makeEntity(
                    artist = "Old Failed $idx",
                    track = "Old Track $idx",
                    album = "",
                    durationMs = null,
                    listenedAtEpochSec = baseEpoch + idx,
                    attempts = ScrobbleSyncWorker.MAX_ATTEMPTS,
                    lastError = "HTTP 422 Invalid artist tag",
                )
            )
        }
        val freshId = dao.insert(
            makeEntity(
                artist = "Boards of Canada",
                track = "Roygbiv",
                album = "Music Has the Right to Children",
                durationMs = 151_000L,
                listenedAtEpochSec = baseEpoch + 500,
                attempts = 0,
            )
        )

        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"status":"ok"}"""))
        server.enqueue(MockResponse().setResponseCode(500).setBody("""{}"""))

        val result = buildWorker().doWork()
        assertEquals(ListenableWorker.Result.success(), result)

        val remainingIds = dao.observeAll().first().map { it.id }
        assertEquals(50, remainingIds.size)
        assertTrue(freshId !in remainingIds)
    }

    @Test
    fun `single scrobble enriches blank album when autoFetchMissingAlbum is enabled and preserves non-blank album`() = runTest {
        val dao = database.pendingScrobbleDao()
        val service = app.fediscrobble.android.scrobble.AlbumLookupService(
            albumCacheDao = database.albumCacheDao(),
            localScrobbleLogDao = database.localScrobbleLogDao(),
            cachedSpinDao = database.cachedSpinDao(),
            clientProvider = { okhttp3.OkHttpClient() },
        )
        service.seedFromAlbum(
            artist = "Radiohead",
            track = "Let Down",
            album = "OK Computer",
            albumArtist = "Radiohead",
            releaseMbid = "rel-okc",
        )
        dao.insert(
            makeEntity(
                artist = "Radiohead",
                track = "Let Down",
                album = "",
                listenedAtEpochSec = 1_700_000_600L,
            )
        )

        server.enqueue(MockResponse().setBody("""{"status":"ok","accepted":1,"skipped":0}"""))

        val result = ScrobbleSyncWorker.syncPendingQueue(
            dao = dao,
            api = api,
            origin = serverOrigin(),
            token = "tok-test",
            onAuthExpired = { error("Unexpected auth expiry") },
            onRefreshHome = {},
            enrichPendingItem = { item ->
                ScrobbleSyncWorker.enrichPendingScrobbleAlbum(
                    item = item,
                    autoFetchMissingAlbum = true,
                    lookupSource = app.fediscrobble.android.data.AppSettings.ALBUM_SOURCE_LOCAL_ONLY,
                    albumLookupService = service,
                )
            },
        )

        assertEquals(ListenableWorker.Result.success(), result)
        val req = json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        val meta = req["payload"]!!.jsonArray[0].jsonObject["track_metadata"]!!.jsonObject
        assertEquals("OK Computer", meta["release_name"]!!.jsonPrimitive.content)
        val additional = meta["additional_info"]!!.jsonObject
        assertEquals("rel-okc", additional["release_mbid"]!!.jsonPrimitive.content)
    }

    @Test
    fun `batch scrobble enriches only rule-triggered blank album when global autoFetch is off and never drops on lookup error`() = runTest {
        val dao = database.pendingScrobbleDao()
        val service = app.fediscrobble.android.scrobble.AlbumLookupService(
            albumCacheDao = database.albumCacheDao(),
            localScrobbleLogDao = database.localScrobbleLogDao(),
            cachedSpinDao = database.cachedSpinDao(),
            clientProvider = { okhttp3.OkHttpClient() },
        )
        service.seedFromAlbum(
            artist = "Boards of Canada",
            track = "Roygbiv",
            album = "Music Has the Right to Children",
        )
        // Item 1: blank album with per-rule fetchAlbum=true -> should be enriched
        dao.insert(
            makeEntity(
                artist = "Boards of Canada",
                track = "Roygbiv",
                album = "",
                listenedAtEpochSec = 1_700_000_700L,
            ).copy(fetchAlbum = true)
        )
        // Item 2: blank album with fetchAlbum=false -> should stay blank when global toggle is off
        dao.insert(
            makeEntity(
                artist = "Boards of Canada",
                track = "Roygbiv",
                album = "",
                listenedAtEpochSec = 1_700_000_701L,
            ).copy(fetchAlbum = false)
        )
        // Item 3: non-blank album -> must never be overwritten
        dao.insert(
            makeEntity(
                artist = "Boards of Canada",
                track = "Roygbiv",
                album = "Custom Bootleg",
                listenedAtEpochSec = 1_700_000_702L,
            ).copy(fetchAlbum = true)
        )

        server.enqueue(MockResponse().setBody("""{"status":"ok","accepted":3,"skipped":0}"""))

        val result = ScrobbleSyncWorker.syncPendingQueue(
            dao = dao,
            api = api,
            origin = serverOrigin(),
            token = "tok-test",
            onAuthExpired = { error("Unexpected auth expiry") },
            onRefreshHome = {},
            enrichPendingItem = { item ->
                if (item.listenedAtEpochSec == 1_700_000_701L) {
                    throw RuntimeException("Simulated lookup outage")
                }
                ScrobbleSyncWorker.enrichPendingScrobbleAlbum(
                    item = item,
                    autoFetchMissingAlbum = false,
                    lookupSource = app.fediscrobble.android.data.AppSettings.ALBUM_SOURCE_LOCAL_ONLY,
                    albumLookupService = service,
                )
            },
        )

        assertEquals(ListenableWorker.Result.success(), result)
        val req = json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        val items = req["payload"]!!.jsonArray
        assertEquals(3, items.size)
        val meta0 = items[0].jsonObject["track_metadata"]!!.jsonObject
        val meta1 = items[1].jsonObject["track_metadata"]!!.jsonObject
        val meta2 = items[2].jsonObject["track_metadata"]!!.jsonObject
        assertEquals("Music Has the Right to Children", meta0["release_name"]!!.jsonPrimitive.content)
        assertFalse(meta1.containsKey("release_name"))
        assertEquals("Custom Bootleg", meta2["release_name"]!!.jsonPrimitive.content)
    }

    private fun serverOrigin(): String = server.url("/").toString().trimEnd('/')

    private fun makeEntity(
        artist: String = "Cocteau Twins",
        track: String = "Lorelei",
        album: String = "Treasure",
        durationMs: Long? = 223_000L,
        listenedAtEpochSec: Long = 1_700_000_000L,
        attempts: Int = 0,
        lastError: String? = null,
    ): PendingScrobbleEntity = PendingScrobbleEntity(
        artist = artist,
        track = track,
        album = album,
        durationMs = durationMs,
        listenedAtEpochSec = listenedAtEpochSec,
        visibilityOverride = null,
        sourcePackage = "com.example.player",
        attempts = attempts,
        lastError = lastError,
    )

    private class CountingPendingScrobbleDao(
        private val delegate: PendingScrobbleDao,
    ) : PendingScrobbleDao by delegate {
        var deleteByIdCalls: Int = 0
            private set
        var deleteByIdsCalls: Int = 0
            private set

        override suspend fun deleteById(id: Long) {
            deleteByIdCalls += 1
            delegate.deleteById(id)
        }

        override suspend fun deleteByIds(ids: List<Long>) {
            deleteByIdsCalls += 1
            delegate.deleteByIds(ids)
        }
    }
}
