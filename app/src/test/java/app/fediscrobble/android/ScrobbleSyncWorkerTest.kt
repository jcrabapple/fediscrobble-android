package app.fediscrobble.android

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ScrobbleSyncWorkerTest {

    private lateinit var database: AppDatabase
    private lateinit var server: MockWebServer
    private lateinit var api: FediScrobbleApi
    private val json = Json { ignoreUnknownKeys = true }

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        server = MockWebServer()
        server.start()
        api = FediScrobbleApi(allowCleartextLocalhost = true)
    }

    @After
    fun tearDown() {
        database.close()
        server.shutdown()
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
        // 1 failed import + 10 individual fallback submissions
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
    fun `HTTP 503 and 429 record batch failure and return retry`() = runTest {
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
        assertTrue(dao.listEligibleOldest().all { it.attempts == 1 })

        val res429 = ScrobbleSyncWorker.syncPendingQueue(
            dao = dao,
            api = api,
            origin = serverOrigin(),
            token = "tok-test",
            onAuthExpired = { authExpired = true },
            onRefreshHome = { refreshCount += 1 },
        )
        assertEquals(ListenableWorker.Result.retry(), res429)
        assertTrue(dao.listEligibleOldest().all { it.attempts == 2 })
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
