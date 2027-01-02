package app.fediscrobble.android

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.fediscrobble.android.data.AppSettings
import app.fediscrobble.android.data.local.AlbumCacheEntity
import app.fediscrobble.android.data.local.AppDatabase
import app.fediscrobble.android.data.local.CachedSpinEntity
import app.fediscrobble.android.data.local.LocalScrobbleLogEntity
import app.fediscrobble.android.data.remote.ProxyClientFactory
import app.fediscrobble.android.data.remote.ProxyConfig
import app.fediscrobble.android.scrobble.AlbumLookupResult
import app.fediscrobble.android.scrobble.AlbumLookupService
import app.fediscrobble.android.scrobble.TagRuleEngine
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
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
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AlbumLookupServiceTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var server: MockWebServer
    private lateinit var client: OkHttpClient
    private var nowMs: Long = 1_700_000_000_000L
    private val sleepDelays = mutableListOf<Long>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        server = MockWebServer()
        server.start()
        client = ProxyClientFactory.buildOkHttpClient(ProxyConfig(type = AppSettings.PROXY_NONE))
            .newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .build()
    }

    @After
    fun tearDown() {
        server.shutdown()
        database.close()
    }

    private fun buildService(): AlbumLookupService = AlbumLookupService(
        albumCacheDao = database.albumCacheDao(),
        localScrobbleLogDao = database.localScrobbleLogDao(),
        cachedSpinDao = database.cachedSpinDao(),
        clientProvider = { client },
        musicBrainzBaseUrl = server.url("/ws/2/recording/").toString().trimEnd('/'),
        itunesBaseUrl = server.url("/search").toString(),
        clockMs = { nowMs },
        delayFn = { delayMs ->
            sleepDelays.add(delayMs)
            nowMs += delayMs
        },
    )

    @Test
    fun `local album_cache hit resolves immediately with zero network requests`() = runTest {
        val service = buildService()
        service.seedFromAlbum(
            artist = "Boards of Canada",
            track = "Roygbiv",
            album = "Music Has the Right to Children",
            albumArtist = "Boards of Canada",
            releaseMbid = "rel-mbid-1",
            source = AlbumCacheEntity.SOURCE_LOCAL_SESSION,
        )

        val result = service.resolveMissingAlbum(
            artist = "Boards of Canada",
            track = "Roygbiv",
            sourceMode = AppSettings.ALBUM_SOURCE_MUSICBRAINZ_ITUNES,
        )

        assertTrue(result is AlbumLookupResult.Found)
        val found = result as AlbumLookupResult.Found
        assertEquals("Music Has the Right to Children", found.album)
        assertEquals("Boards of Canada", found.albumArtist)
        assertEquals("rel-mbid-1", found.releaseMbid)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `local scrobble log fallback seeds album_cache with zero network requests`() = runTest {
        database.localScrobbleLogDao().insert(
            LocalScrobbleLogEntity(
                listenedAtEpochSec = 1_700_000_000L,
                artist = "Radiohead",
                track = "Let Down",
                album = "OK Computer",
                albumArtist = "Radiohead",
                normalizedArtist = TagRuleEngine.normalizeKeyPart("Radiohead"),
                normalizedTrack = TagRuleEngine.normalizeKeyPart("Let Down"),
                durationMs = 299_000L,
                sourcePackage = "com.spotify.music",
                mediaPlayer = "Spotify",
                visibility = "public",
                releaseMbid = "mbid-okc",
            )
        )

        val service = buildService()
        val result = service.resolveMissingAlbum(
            artist = "Radiohead",
            track = "Let Down",
            sourceMode = AppSettings.ALBUM_SOURCE_LOCAL_ONLY,
        )

        assertTrue(result is AlbumLookupResult.Found)
        val found = result as AlbumLookupResult.Found
        assertEquals("OK Computer", found.album)
        assertEquals("mbid-okc", found.releaseMbid)
        assertEquals(0, server.requestCount)

        val cached = database.albumCacheDao().get(
            TagRuleEngine.normalizeKeyPart("Radiohead"),
            TagRuleEngine.normalizeKeyPart("Let Down"),
        )
        assertNotNull(cached)
        assertEquals("OK Computer", cached!!.album)
        assertEquals(AlbumCacheEntity.SOURCE_LOCAL_LOG, cached.source)
    }

    @Test
    fun `cached spins fallback seeds album_cache with zero network requests`() = runTest {
        database.cachedSpinDao().replaceAll(
            listOf(
                CachedSpinEntity(
                    id = "spin-1",
                    track = "Lorelei",
                    artist = "Cocteau Twins",
                    album = "Treasure",
                    coverUrl = null,
                    durationMs = 223_000L,
                    visibility = "public",
                    listenedAtIso = "2026-01-01T00:00:00Z",
                    loved = false,
                    source = "mobile",
                    orderIndex = 0,
                    albumArtist = "Cocteau Twins",
                )
            )
        )

        val service = buildService()
        val result = service.resolveMissingAlbum(
            artist = "Cocteau Twins",
            track = "Lorelei",
            sourceMode = AppSettings.ALBUM_SOURCE_LOCAL_ONLY,
        )

        assertTrue(result is AlbumLookupResult.Found)
        assertEquals("Treasure", (result as AlbumLookupResult.Found).album)
        assertEquals(0, server.requestCount)
        assertEquals(1, database.albumCacheDao().count())
    }

    @Test
    fun `local_only mode returns NotFound without making network calls`() = runTest {
        val service = buildService()
        val result = service.resolveMissingAlbum(
            artist = "Unknown Artist",
            track = "Unknown Track",
            sourceMode = AppSettings.ALBUM_SOURCE_LOCAL_ONLY,
        )

        assertEquals(AlbumLookupResult.NotFound, result)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `MusicBrainz lookup parses album, albumArtist, releaseMbid, sends compliant User-Agent, caches hit, and rate-limits`() = runTest {
        val mbResponse1 = """
            {
              "recordings": [
                {
                  "title": "Teardrop",
                  "releases": [
                    {
                      "id": "rel-mezzanine-1",
                      "title": "Mezzanine",
                      "status": "Official",
                      "release-group": { "primary-type": "Album" },
                      "artist-credit": [ { "name": "Massive Attack" } ]
                    }
                  ]
                }
              ]
            }
        """.trimIndent()
        val mbResponse2 = """
            {
              "recordings": [
                {
                  "title": "Angel",
                  "releases": [
                    {
                      "id": "rel-mezzanine-2",
                      "title": "Mezzanine",
                      "status": "Official",
                      "release-group": { "primary-type": "Album" }
                    }
                  ]
                }
              ]
            }
        """.trimIndent()
        server.enqueue(MockResponse().setBody(mbResponse1))
        server.enqueue(MockResponse().setBody(mbResponse2))

        val service = buildService()
        val first = service.resolveMissingAlbum(
            artist = "Massive Attack",
            track = "Teardrop",
            sourceMode = AppSettings.ALBUM_SOURCE_MUSICBRAINZ,
        )
        assertTrue(first is AlbumLookupResult.Found)
        val found1 = first as AlbumLookupResult.Found
        assertEquals("Mezzanine", found1.album)
        assertEquals("Massive Attack", found1.albumArtist)
        assertEquals("rel-mezzanine-1", found1.releaseMbid)

        val req1 = server.takeRequest()
        val ua = req1.getHeader("User-Agent") ?: ""
        assertTrue("Expected compliant MusicBrainz User-Agent, got: $ua", ua.startsWith("FediScrobble-Android/"))
        assertTrue("Expected contact URL in User-Agent, got: $ua", ua.contains("fediscrobble"))

        // Second lookup on a different track at the exact same timestamp must wait >= 1000ms
        val second = service.resolveMissingAlbum(
            artist = "Massive Attack",
            track = "Angel",
            sourceMode = AppSettings.ALBUM_SOURCE_MUSICBRAINZ,
        )
        assertTrue(second is AlbumLookupResult.Found)
        assertEquals(1, sleepDelays.size)
        assertTrue(sleepDelays.first() >= AlbumLookupService.MUSICBRAINZ_MIN_INTERVAL_MS)

        // Third lookup for Teardrop hits Room cache with zero extra network calls
        val cached = service.resolveMissingAlbum(
            artist = "Massive Attack",
            track = "Teardrop",
            sourceMode = AppSettings.ALBUM_SOURCE_MUSICBRAINZ,
        )
        assertTrue(cached is AlbumLookupResult.Found)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `iTunes fallback resolves album when MusicBrainz returns empty and caches result`() = runTest {
        server.enqueue(MockResponse().setBody("""{"recordings":[]}"""))
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "resultCount": 1,
                  "results": [
                    {
                      "artistName": "Portishead",
                      "trackName": "Sour Times",
                      "collectionName": "Dummy"
                    }
                  ]
                }
                """.trimIndent()
            )
        )

        val service = buildService()
        val result = service.resolveMissingAlbum(
            artist = "Portishead",
            track = "Sour Times",
            sourceMode = AppSettings.ALBUM_SOURCE_MUSICBRAINZ_ITUNES,
        )

        assertTrue(result is AlbumLookupResult.Found)
        val found = result as AlbumLookupResult.Found
        assertEquals("Dummy", found.album)
        assertEquals("Portishead", found.albumArtist)
        assertEquals(2, server.requestCount)

        val cached = database.albumCacheDao().get(
            TagRuleEngine.normalizeKeyPart("Portishead"),
            TagRuleEngine.normalizeKeyPart("Sour Times"),
        )
        assertNotNull(cached)
        assertEquals(AlbumCacheEntity.SOURCE_ITUNES, cached!!.source)
    }

    @Test
    fun `HTTP 429 or 500 caches negative miss for 7 days and does not throw`() = runTest {
        server.enqueue(MockResponse().setResponseCode(429).setBody("Rate limited"))

        val service = buildService()
        val first = service.resolveMissingAlbum(
            artist = "Aphex Twin",
            track = "Xtal",
            sourceMode = AppSettings.ALBUM_SOURCE_MUSICBRAINZ,
        )
        assertEquals(AlbumLookupResult.NotFound, first)
        assertEquals(1, server.requestCount)

        val cachedMiss = database.albumCacheDao().get(
            TagRuleEngine.normalizeKeyPart("Aphex Twin"),
            TagRuleEngine.normalizeKeyPart("Xtal"),
        )
        assertNotNull(cachedMiss)
        assertFalse(cachedMiss!!.hit)
        assertEquals(AlbumCacheEntity.SOURCE_MISS_MUSICBRAINZ, cachedMiss.source)
        assertEquals(nowMs + AlbumLookupService.NEGATIVE_TTL_MS, cachedMiss.expiresAtMs)

        // Repeat within 7 days -> zero network calls
        nowMs += TimeUnit.DAYS.toMillis(3)
        val second = service.resolveMissingAlbum(
            artist = "Aphex Twin",
            track = "Xtal",
            sourceMode = AppSettings.ALBUM_SOURCE_MUSICBRAINZ,
        )
        assertEquals(AlbumLookupResult.NotFound, second)
        assertEquals(1, server.requestCount)

        // Switching to MusicBrainz + iTunes skips cached MusicBrainz miss and queries iTunes directly
        server.enqueue(
            MockResponse().setBody(
                """{"resultCount":1,"results":[{"artistName":"Aphex Twin","trackName":"Xtal","collectionName":"Selected Ambient Works 85-92"}]}"""
            )
        )
        val upgraded = service.resolveMissingAlbum(
            artist = "Aphex Twin",
            track = "Xtal",
            sourceMode = AppSettings.ALBUM_SOURCE_MUSICBRAINZ_ITUNES,
        )
        assertTrue(upgraded is AlbumLookupResult.Found)
        assertEquals("Selected Ambient Works 85-92", (upgraded as AlbumLookupResult.Found).album)
    }
}
