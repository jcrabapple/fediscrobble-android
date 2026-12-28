package app.fediscrobble.android

import app.fediscrobble.android.data.remote.ApiException
import app.fediscrobble.android.data.remote.FediScrobbleApi
import app.fediscrobble.android.data.remote.ScrobbleSubmission
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class FediScrobbleApiTest {

    private lateinit var server: MockWebServer
    private lateinit var api: FediScrobbleApi

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        api = FediScrobbleApi(allowCleartextLocalhost = true)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `cleartext HTTP is rejected when allowCleartextLocalhost is false`() {
        val strictApi = FediScrobbleApi(allowCleartextLocalhost = false)

        try {
            strictApi.normalizeServerOrigin("http://localhost:5173")
            fail("Expected cleartext localhost rejection in release configuration")
        } catch (_: ApiException) {
            // Expected
        }

        try {
            strictApi.normalizeServerOrigin("http://example.com")
            fail("Expected cleartext remote host rejection")
        } catch (_: ApiException) {
            // Expected
        }

        assertEquals("https://fediscrobble.app", strictApi.normalizeServerOrigin("fediscrobble.app/"))
    }

    @Test
    fun `discoverServer fetches well-known manifest`() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "version": "1.0",
                  "software": "fediscrobble",
                  "endpoint": "${server.url("/1/submit-listens")}",
                  "mobile_auth": "${server.url("/auth/mobile")}",
                  "mobile_api": "${server.url("/api/v1/mobile")}"
                }
                """.trimIndent()
            )
        )

        val origin = server.url("/").toString().trimEnd('/')
        val manifest = api.discoverServer(origin)

        assertEquals("fediscrobble", manifest.software)
        val req = server.takeRequest()
        assertEquals("GET", req.method)
        assertEquals("/.well-known/fediscrobble", req.path)
    }

    @Test
    fun `exchangeMobileToken posts verifier and parses actor`() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "token": "fstok_device_123",
                  "actor": {
                    "username": "alice",
                    "handle": "@alice@mastodon.social",
                    "display_name": "Alice",
                    "avatar_url": null,
                    "profile_url": "https://fediscrobble.app/@alice",
                    "instance_domain": "mastodon.social",
                    "default_visibility": "followers",
                    "require_follow_approval": true
                  }
                }
                """.trimIndent()
            )
        )

        val origin = server.url("/").toString().trimEnd('/')
        val response = api.exchangeMobileToken(
            origin = origin,
            code = "code-abc",
            codeVerifier = "verifier-xyz",
            deviceName = "Pixel 9",
        )

        assertEquals("fstok_device_123", response.token)
        assertEquals("alice", response.actor.username)
        assertTrue(response.actor.requireFollowApproval)

        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("/api/v1/mobile/token", req.path)
        val body = req.body.readUtf8()
        assertTrue(body.contains("\"code\":\"code-abc\""))
        assertTrue(body.contains("\"code_verifier\":\"verifier-xyz\""))
        assertTrue(body.contains("\"device_name\":\"Pixel 9\""))
    }

    @Test
    fun `fetchHome reads mobile home endpoint and falls back to listens on 404`() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "account": {
                    "username": "alice",
                    "handle": "@alice@mastodon.social",
                    "display_name": "Alice",
                    "profile_url": "https://fediscrobble.app/@alice",
                    "instance_domain": "mastodon.social",
                    "default_visibility": "public",
                    "require_follow_approval": false,
                    "total_scrobbles": 42
                  },
                  "now_playing": {
                    "track": "Running Up That Hill",
                    "artist": "Kate Bush",
                    "album": "Hounds of Love",
                    "visibility": "public",
                    "expires_at": "2026-12-14T10:00:00Z",
                    "loved": true
                  },
                  "recent_spins": [
                    {
                      "id": "spin-1",
                      "track": "Cloudbusting",
                      "artist": "Kate Bush",
                      "album": "Hounds of Love",
                      "duration_ms": 310000,
                      "visibility": "public",
                      "listened_at": "2026-12-14T09:50:00Z",
                      "loved": false,
                      "source": "listenbrainz"
                    }
                  ]
                }
                """.trimIndent()
            )
        )

        val origin = server.url("/").toString().trimEnd('/')
        val home = api.fetchHome(origin, token = "tok-1", fallbackUsername = "alice")
        assertEquals(42, home.account.totalScrobbles)
        assertEquals("Running Up That Hill", home.nowPlaying?.track)
        assertEquals(1, home.recentSpins.size)

        val req1 = server.takeRequest()
        assertEquals("/api/v1/mobile/home?limit=30", req1.path)
        assertEquals("Token tok-1", req1.getHeader("Authorization"))

        // 404 fallback to ListenBrainz listens endpoint
        server.enqueue(MockResponse().setResponseCode(404))
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "payload": {
                    "listens": [
                      {
                        "listened_at": 1700000000,
                        "recording_msid": "msid-fallback",
                        "track_metadata": {
                          "artist_name": "Cocteau Twins",
                          "release_name": "Heaven or Las Vegas",
                          "track_name": "Cherry-coloured Funk",
                          "additional_info": {
                            "duration_ms": 192000,
                            "submission_client": "FediScrobble Android"
                          }
                        }
                      }
                    ]
                  }
                }
                """.trimIndent()
            )
        )

        val fallback = api.fetchHome(origin, token = "tok-1", fallbackUsername = "alice")
        assertEquals(1, fallback.recentSpins.size)
        assertEquals("Cherry-coloured Funk", fallback.recentSpins.first().track)

        server.takeRequest() // 404 /api/v1/mobile/home
        val fallbackReq = server.takeRequest()
        assertTrue(fallbackReq.path!!.startsWith("/1/user/alice/listens"))
    }

    @Test
    fun `submitSingleScrobble includes fediscrobble_visibility and Token header`() = runTest {
        server.enqueue(
            MockResponse().setBody("""{"status":"ok","accepted":1,"skipped":0,"recording_msid":"msid-1"}""")
        )

        val origin = server.url("/").toString().trimEnd('/')
        val res = api.submitSingleScrobble(
            origin = origin,
            token = "tok-scrobble",
            artist = "Portishead",
            track = "Glory Box",
            album = "Dummy",
            durationMs = 306_000L,
            listenedAtEpochSec = 1_700_000_123L,
            visibilityOverride = "followers",
        )

        assertEquals("msid-1", res.recordingMsid)
        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("/1/submit-listens", req.path)
        assertEquals("Token tok-scrobble", req.getHeader("Authorization"))
        val body = req.body.readUtf8()
        assertTrue(body.contains("\"listen_type\":\"single\""))
        assertTrue(body.contains("\"fediscrobble_visibility\":\"followers\""))
    }

    @Test
    fun `submitImportBatch sends listen_type import with all items and enforces 100-item cap`() = runTest {
        server.enqueue(
            MockResponse().setBody("""{"status":"ok","accepted":2,"skipped":0,"recording_msid":"msid-2"}""")
        )

        val origin = server.url("/").toString().trimEnd('/')
        val res = api.submitImportBatch(
            origin = origin,
            token = "tok-batch",
            items = listOf(
                ScrobbleSubmission(
                    artist = "Portishead",
                    track = "Glory Box",
                    album = "Dummy",
                    durationMs = 306_000L,
                    listenedAtEpochSec = 1_700_000_100L,
                    visibilityOverride = "followers",
                ),
                ScrobbleSubmission(
                    artist = "Massive Attack",
                    track = "Teardrop",
                    album = "Mezzanine",
                    durationMs = 329_000L,
                    listenedAtEpochSec = 1_700_000_500L,
                    visibilityOverride = null,
                ),
            ),
        )

        assertEquals(2, res.accepted)
        assertEquals("msid-2", res.recordingMsid)
        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("/1/submit-listens", req.path)
        assertEquals("Token tok-batch", req.getHeader("Authorization"))
        val body = req.body.readUtf8()
        assertTrue(body.contains("\"listen_type\":\"import\""))
        assertTrue(body.contains("\"track_name\":\"Glory Box\""))
        assertTrue(body.contains("\"track_name\":\"Teardrop\""))
        assertTrue(body.contains("\"fediscrobble_visibility\":\"followers\""))

        try {
            api.submitImportBatch(origin, "tok-batch", emptyList())
            fail("Expected IllegalArgumentException for empty batch")
        } catch (_: IllegalArgumentException) {
            // Expected
        }

        val oversized = (1..101).map { idx ->
            ScrobbleSubmission(
                artist = "Artist",
                track = "Track $idx",
                album = "",
                durationMs = null,
                listenedAtEpochSec = 1_700_000_000L + idx,
                visibilityOverride = null,
            )
        }
        try {
            api.submitImportBatch(origin, "tok-batch", oversized)
            fail("Expected IllegalArgumentException for >100 items")
        } catch (_: IllegalArgumentException) {
            // Expected
        }
    }

    @Test
    fun `feedback, delete, visibility patch, and shareSpin send expected payloads`() = runTest {
        server.enqueue(MockResponse().setBody("""{"status":"ok"}"""))
        server.enqueue(MockResponse().setBody("""{"status":"ok"}"""))
        server.enqueue(MockResponse().setBody("""{"default_visibility":"followers","require_follow_approval":true}"""))
        server.enqueue(MockResponse().setBody("""{"noteUri":"https://fediscrobble.app/notes/1","mastodonUrl":"https://mastodon.social/@alice/99"}"""))

        val origin = server.url("/").toString().trimEnd('/')

        api.setFeedback(
            origin = origin,
            token = "tok-1",
            recordingMsid = "msid-1",
            loved = true,
            artist = "Bjork",
            track = "Hyperballad",
            album = "Post",
        )
        val fbReq = server.takeRequest()
        assertEquals("/1/feedback/recording-feedback", fbReq.path)
        assertTrue(fbReq.body.readUtf8().contains("\"score\":1"))

        api.deleteListen(
            origin = origin,
            token = "tok-1",
            recordingMsid = "msid-1",
            listenedAtEpochSec = 1_700_000_000L,
        )
        val delReq = server.takeRequest()
        assertEquals("/1/delete-listen", delReq.path)
        assertTrue(delReq.body.readUtf8().contains("\"recording_msid\":\"msid-1\""))

        val visRes = api.updateVisibility(origin = origin, token = "tok-1", visibility = "followers")
        assertEquals("followers", visRes.defaultVisibility)
        assertTrue(visRes.requireFollowApproval)
        val visReq = server.takeRequest()
        assertEquals("PATCH", visReq.method)
        assertEquals("/api/v1/mobile/visibility", visReq.path)
        assertEquals("Token tok-1", visReq.getHeader("Authorization"))

        val shareRes = api.shareSpin(
            origin = origin,
            token = "tok-1",
            scrobbleId = "spin-1",
            comment = "Late night vinyl spin",
            postToMastodon = true,
        )
        assertEquals("https://mastodon.social/@alice/99", shareRes.mastodonUrl)
        val shareReq = server.takeRequest()
        assertEquals("POST", shareReq.method)
        assertEquals("/api/v1/mobile/share-spin", shareReq.path)
        val shareBody = shareReq.body.readUtf8()
        assertTrue(shareBody.contains("\"scrobble_id\":\"spin-1\""))
        assertTrue(shareBody.contains("\"post_to_mastodon\":true"))
    }

    @Test
    fun `401 unauthorized raises ApiException with isAuthError`() = runTest {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":"Unauthorized"}"""))
        val origin = server.url("/").toString().trimEnd('/')

        try {
            api.fetchHome(origin, token = "bad-token", fallbackUsername = "alice")
            fail("Expected ApiException for HTTP 401")
        } catch (err: ApiException) {
            assertEquals(401, err.statusCode)
            assertTrue(err.isAuthError)
        }
    }

    @Test
    fun `updateScrobble sends PATCH request and surfaces 400 and 404 errors cleanly`() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "id": "spin-42",
                  "track": "Karma Police",
                  "artist": "Radiohead",
                  "album": "OK Computer",
                  "cover_url": "https://coverartarchive.org/release/1/front.jpg"
                }
                """.trimIndent()
            )
        )
        val origin = server.url("/").toString().trimEnd('/')
        val updated = api.updateScrobble(
            origin = origin,
            token = "tok-edit",
            scrobbleId = "spin-42",
            artist = "Radiohead",
            track = "Karma Police",
            album = "OK Computer",
        )
        assertEquals("spin-42", updated.id)
        assertEquals("Karma Police", updated.track)
        assertEquals("OK Computer", updated.album)
        assertEquals("https://coverartarchive.org/release/1/front.jpg", updated.coverUrl)

        val req = server.takeRequest()
        assertEquals("PATCH", req.method)
        assertEquals("/api/v1/mobile/scrobbles/spin-42", req.path)
        assertEquals("Token tok-edit", req.getHeader("Authorization"))
        val reqBody = req.body.readUtf8()
        assertTrue(reqBody.contains("\"track\":\"Karma Police\""))
        assertTrue(reqBody.contains("\"artist\":\"Radiohead\""))

        // 400 validation error parses JSON error field
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":"Track name is required."}"""))
        try {
            api.updateScrobble(origin, "tok-edit", "spin-42", "Radiohead", "", "")
            fail("Expected ApiException for 400")
        } catch (err: ApiException) {
            assertEquals(400, err.statusCode)
            assertEquals("Track name is required.", err.message)
        }

        // 404 from older server
        server.enqueue(MockResponse().setResponseCode(404).setBody("""{"message":"Not found"}"""))
        try {
            api.updateScrobble(origin, "tok-edit", "spin-42", "Radiohead", "Karma Police", "")
            fail("Expected ApiException for 404")
        } catch (err: ApiException) {
            assertEquals(404, err.statusCode)
        }
    }

    @Test
    fun `submitSingleScrobble forwards media_player, album_artist, MBIDs, ISRC, and origin_url`() = runTest {
        server.enqueue(MockResponse().setBody("""{"status":"ok","accepted":1,"skipped":0,"recording_msid":"msid-rich"}"""))

        val origin = server.url("/").toString().trimEnd('/')
        api.submitSingleScrobble(
            origin = origin,
            token = "tok-rich",
            artist = "Boards of Canada",
            track = "Roygbiv",
            album = "Music Has the Right to Children",
            durationMs = 151_000L,
            listenedAtEpochSec = 1_700_000_000L,
            visibilityOverride = null,
            albumArtist = "Boards of Canada",
            mediaPlayer = "Symfonium",
            recordingMbid = "11111111-2222-3333-4444-555555555555",
            releaseMbid = "22222222-3333-4444-5555-666666666666",
            trackMbid = "33333333-4444-5555-6666-777777777777",
            artistMbids = listOf("44444444-5555-6666-7777-888888888888"),
            isrc = "GBBKS9800012",
            originUrl = "https://warp.net/roygbiv",
        )

        val body = server.takeRequest().body.readUtf8()
        assertTrue(body.contains("\"media_player\":\"Symfonium\""))
        assertTrue(body.contains("\"album_artist\":\"Boards of Canada\""))
        assertTrue(body.contains("\"recording_mbid\":\"11111111-2222-3333-4444-555555555555\""))
        assertTrue(body.contains("\"release_mbid\":\"22222222-3333-4444-5555-666666666666\""))
        assertTrue(body.contains("\"track_mbid\":\"33333333-4444-5555-6666-777777777777\""))
        assertTrue(body.contains("\"artist_mbids\":[\"44444444-5555-6666-7777-888888888888\"]"))
        assertTrue(body.contains("\"isrc\":\"GBBKS9800012\""))
        assertTrue(body.contains("\"origin_url\":\"https://warp.net/roygbiv\""))
    }
}
