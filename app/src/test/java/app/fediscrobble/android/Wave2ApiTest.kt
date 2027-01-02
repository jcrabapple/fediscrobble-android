package app.fediscrobble.android

import app.fediscrobble.android.data.remote.FediScrobbleApi
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Wave2ApiTest {

    @Test
    fun `fetchEntityInfo and personal tags CRUD serialize exact server contracts`() = runTest {
        val server = MockWebServer()
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "entity_type": "track",
                  "artist": "Boards of Canada",
                  "album": "Music Has the Right to Children",
                  "track": "Roygbiv",
                  "stats": { "total_plays": 42, "total_listeners": 7, "love_count": 5, "viewer_plays": 12, "viewer_loved": true },
                  "tags": [{ "tag": "idm", "count": 3, "source": "personal" }],
                  "viewer_tags": ["idm"],
                  "bio": { "summary": "Scottish electronic duo.", "source": "wikipedia", "url": "https://en.wikipedia.org/wiki/Boards_of_Canada" }
                }
                """.trimIndent()
            )
        )
        server.enqueue(MockResponse().setBody("""{"tags":["idm","late-night"]}"""))
        server.enqueue(MockResponse().setBody("""{"tags":["idm"]}"""))
        server.start()

        try {
            val api = FediScrobbleApi(allowCleartextLocalhost = true)
            val origin = server.url("/").toString().trimEnd('/')

            val info = api.fetchTrackInfo(origin, "tok_123", "Boards of Canada", "Roygbiv")
            assertEquals("Roygbiv", info.track)
            assertEquals(12, info.stats.viewerPlays)
            assertEquals(true, info.stats.viewerLoved)
            assertEquals("Scottish electronic duo.", info.bio?.summary)

            val added = api.addEntityPersonalTags(
                origin = origin,
                token = "tok_123",
                entityType = "track",
                artist = "Boards of Canada",
                track = "Roygbiv",
                tags = listOf("late-night"),
                visibility = "public",
            )
            assertEquals(listOf("idm", "late-night"), added)

            val removed = api.removeEntityPersonalTag(
                origin = origin,
                token = "tok_123",
                entityType = "track",
                artist = "Boards of Canada",
                track = "Roygbiv",
                tag = "late-night",
            )
            assertEquals(listOf("idm"), removed)

            val r1 = server.takeRequest()
            assertEquals("/api/v1/entities/track/Boards%20of%20Canada/Roygbiv?period=all", r1.path)
            val r2 = server.takeRequest()
            assertEquals("POST", r2.method)
            assertEquals("/api/v1/mobile/tags", r2.path)
            val r3 = server.takeRequest()
            assertEquals("DELETE", r3.method)
            assertEquals("/api/v1/mobile/tags", r3.path)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `fetchListensPage falls back to ListenBrainz listens endpoint when mobile listens returns 404`() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(404).setBody("""{"error":"Not found"}"""))
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "payload": {
                    "listens": [
                      {
                        "listened_at": 1700000500,
                        "recording_msid": "scr-1",
                        "track_metadata": {
                          "artist_name": "Autechre",
                          "track_name": "Clipper",
                          "release_name": "Tri Repetae",
                          "additional_info": { "duration_ms": 490000, "media_player": "Symfonium" }
                        }
                      }
                    ]
                  }
                }
                """.trimIndent()
            )
        )
        server.start()

        try {
            val api = FediScrobbleApi(allowCleartextLocalhost = true)
            val origin = server.url("/").toString().trimEnd('/')
            val page = api.fetchListensPage(origin, "tok_123", "alice", limit = 50, offset = 0)
            assertEquals(1, page.items.size)
            assertEquals("Clipper", page.items.first().track)
            assertEquals("Symfonium", page.items.first().mediaPlayer)
            assertNull(page.total)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `charts with deltas, activity with tz_offset, report peak_hour_local, friends, search & random parse cleanly`() = runTest {
        val server = MockWebServer()
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "actor": { "handle": "@alice@example.org", "username": "alice", "display_name": "Alice Cooper" },
                  "category": "artists",
                  "period": "7d",
                  "page": 1,
                  "pageSize": 25,
                  "totalCount": 2,
                  "cappedTotalCount": 2,
                  "totalPages": 1,
                  "maxPlayCount": 14,
                  "items": [
                    { "rank": 1, "artistName": "Boards of Canada", "playCount": 14, "prev_rank": 3, "rank_delta": 2, "prev_plays": 9, "play_delta": 5, "is_new": false },
                    { "rank": 2, "artistName": "Burial", "playCount": 8, "prev_rank": null, "rank_delta": null, "prev_plays": 0, "play_delta": 8, "is_new": true }
                  ]
                }
                """.trimIndent()
            )
        )
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "period": "30d",
                  "tz_offset_minutes": -300,
                  "total_scrobbles": 50,
                  "timeline": [{ "key": "2026-12-27", "label": "Dec 27", "from": "2026-12-27", "to": "2026-12-27", "count": 5 }],
                  "hour_of_day": [0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,10,20,15,5],
                  "day_of_week": [5,8,7,6,9,10,5],
                  "discovery": { "new_artists": 4, "total_artists": 12, "new_albums": 5, "total_albums": 15, "new_tracks": 20, "total_tracks": 40, "artist_discovery_pct": 33 },
                  "calendar_months": [{ "year": 2026, "month": 12, "count": 50 }]
                }
                """.trimIndent()
            )
        )
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "listening_room": [{ "actorId": "a2", "handle": "@bob@example.org", "displayName": "Bob", "trackName": "Archangel", "artistName": "Burial", "expiresAt": "2026-12-28T01:00:00Z" }],
                  "following": [{ "followId": "f1", "state": "accepted", "actorId": "a2", "handle": "@bob@example.org", "displayName": "Bob" }],
                  "recent_plays": [],
                  "pending_requests_count": 2
                }
                """.trimIndent()
            )
        )
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "type": "track",
                  "artist": "Burial",
                  "track": "Archangel",
                  "album": "Untrue",
                  "plays": 19
                }
                """.trimIndent()
            )
        )
        server.start()

        try {
            val api = FediScrobbleApi(allowCleartextLocalhost = true)
            val origin = server.url("/").toString().trimEnd('/')

            val charts = api.fetchActorCharts(origin, "tok_123", "@alice@example.org", includeDeltas = true)
            assertEquals("Alice Cooper", charts.actor?.displayName)
            assertEquals("@alice@example.org", charts.actor?.handle)
            assertEquals(2, charts.items.size)
            assertEquals(2, charts.items[0].rankDelta)
            assertTrue(charts.items[1].isNew)

            val activity = api.fetchActorActivity(origin, "tok_123", "@alice@example.org", tzOffsetMinutes = -300)
            assertEquals(-300, activity.tzOffsetMinutes)
            assertEquals(24, activity.hourOfDay.size)
            assertEquals(1, activity.calendarMonths.size)

            val friends = api.fetchFriends(origin, "tok_123")
            assertEquals(2, friends.pendingRequestsCount)
            assertEquals("Archangel", friends.listeningRoom.first().trackName)

            val pick = api.pickRandom(origin, "tok_123", type = "track", period = "30d")
            assertNotNull(pick)
            assertEquals("Burial", pick.artist)

            val req1 = server.takeRequest()
            assertTrue(req1.path!!.contains("include_deltas=1"))
            val req2 = server.takeRequest()
            assertTrue(req2.path!!.contains("tz_offset=-300"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `fetchActorReport and fetchNeighbors deserialize actor header display_name and neighbor entries`() = runTest {
        val server = MockWebServer()
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "actor": { "handle": "@alice@example.org", "username": "alice", "display_name": "Alice Cooper" },
                  "period": "week",
                  "ref": "2026-W52",
                  "from_iso": "2026-12-21T00:00:00Z",
                  "to_iso": "2026-12-28T00:00:00Z",
                  "tz_offset_minutes": -300,
                  "total_scrobbles": 34,
                  "prev_total_scrobbles": 20,
                  "peak_hour_local": 21,
                  "peak_day_of_week_local": 5
                }
                """.trimIndent()
            )
        )
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "actor": { "handle": "@alice@example.org", "username": "alice", "display_name": "Alice Cooper" },
                  "period": "30d",
                  "neighbors": [
                    {
                      "handle": "@bob@example.org",
                      "username": "bob",
                      "display_name": "Bob Dylan",
                      "avatar_url": "https://example.org/bob.png",
                      "score": 84,
                      "label": "Super compatible",
                      "shared_artists": ["Boards of Canada", "Autechre"]
                    }
                  ],
                  "recommendations": [
                    {
                      "artist": "Aphex Twin",
                      "sample_album": "Selected Ambient Works 85-92",
                      "cover_url": "https://example.org/saw.png",
                      "neighbor_count": 3,
                      "neighbor_handles": ["@bob@example.org"]
                    }
                  ]
                }
                """.trimIndent()
            )
        )
        server.start()

        try {
            val api = FediScrobbleApi(allowCleartextLocalhost = true)
            val origin = server.url("/").toString().trimEnd('/')

            val report = api.fetchActorReport(origin, "tok_123", "@alice@example.org", tzOffsetMinutes = -300)
            assertEquals("Alice Cooper", report.actor?.displayName)
            assertEquals(21, report.peakHourLocal)

            val neighbors = api.fetchNeighbors(origin, "tok_123", "@alice@example.org")
            assertEquals("Alice Cooper", neighbors.actor?.displayName)
            assertEquals(1, neighbors.neighbors.size)
            assertEquals("Bob Dylan", neighbors.neighbors.first().displayName)
            assertEquals("https://example.org/bob.png", neighbors.neighbors.first().avatarUrl)
            assertEquals(listOf("Boards of Canada", "Autechre"), neighbors.neighbors.first().sharedArtists)
            assertEquals("Selected Ambient Works 85-92", neighbors.recommendations.first().sampleAlbum)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `fetchListensPage sends max_ts min_ts and q to mobile listens and falls back on 404`() = runTest {
        val server = MockWebServer()
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "total": 1,
                  "limit": 50,
                  "offset": 0,
                  "listens": [
                    {
                      "id": "scrob-1",
                      "track": "Teardrop",
                      "artist": "Massive Attack",
                      "album": "Mezzanine",
                      "cover_url": "https://img.example/mezz.jpg",
                      "visibility": "followers",
                      "media_player": "Symfonium",
                      "listened_at": "2026-12-01T12:00:00Z",
                      "loved": true
                    }
                  ]
                }
                """.trimIndent()
            )
        )
        server.enqueue(MockResponse().setResponseCode(404).setBody("""{"error":"not found"}"""))
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "payload": {
                    "listens": [
                      {
                        "listened_at": 1764590400,
                        "recording_msid": "lb-1",
                        "track_metadata": { "artist_name": "Portishead", "track_name": "Roads" }
                      }
                    ]
                  }
                }
                """.trimIndent()
            )
        )
        server.start()
        try {
            val api = FediScrobbleApi(allowCleartextLocalhost = true)
            val origin = server.url("/").toString().trimEnd('/')

            val page = api.fetchListensPage(
                origin = origin,
                token = "tok_123",
                username = "alice",
                limit = 50,
                offset = 0,
                maxTs = 1764633600L,
                minTs = 1764547200L,
                query = "Teardrop",
            )
            val req = server.takeRequest()
            assertTrue(req.path!!.startsWith("/api/v1/mobile/listens?"))
            assertTrue(req.path!!.contains("max_ts=1764633600"))
            assertTrue(req.path!!.contains("min_ts=1764547200"))
            assertTrue(req.path!!.contains("q=Teardrop"))
            assertEquals("https://img.example/mezz.jpg", page.items.first().coverUrl)
            assertTrue(page.items.first().loved)
            assertEquals("followers", page.items.first().visibility)
            assertEquals("Symfonium", page.items.first().mediaPlayer)

            val fallback = api.fetchListensPage(
                origin = origin,
                token = "tok_123",
                username = "alice",
                maxTs = 1764633600L,
            )
            assertEquals("Roads", fallback.items.first().track)
            val req404 = server.takeRequest()
            assertTrue(req404.path!!.startsWith("/api/v1/mobile/listens?"))
            val reqLb = server.takeRequest()
            assertTrue(reqLb.path!!.startsWith("/1/user/alice/listens?"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `shareSpin postCollage followActor and approveFollowRequest send expected payloads`() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("""{"noteUri":"https://fs.example/notes/1","mastodonUrl":null,"mastodonWarning":"Search scope missing"}"""))
        server.enqueue(MockResponse().setBody("""{"noteUri":"https://fs.example/notes/2","snapshotUrl":"https://fs.example/c.png","mastodonUrl":"https://m.example/1","alt_text":"3x3","album_count":9}"""))
        server.enqueue(MockResponse().setBody("""{"targetHandle":"@bob@example.org","state":"pending"}"""))
        server.enqueue(MockResponse().setBody("""{"status":"accepted"}"""))
        server.start()
        try {
            val api = FediScrobbleApi(allowCleartextLocalhost = true)
            val origin = server.url("/").toString().trimEnd('/')

            val share = api.shareSpin(
                origin = origin,
                token = "tok_123",
                scrobbleId = "s-1",
                comment = "Great!",
                postToMastodon = true,
                mastodonMode = "boost",
            )
            assertEquals("Search scope missing", share.mastodonWarning)
            val shareBody = server.takeRequest().body.readUtf8()
            assertTrue(shareBody.contains("\"mastodon_mode\":\"boost\""))

            val collage = api.postCollage(
                origin = origin,
                token = "tok_123",
                size = 3,
                period = "7d",
                showLabels = true,
                caption = "Weekly spin",
                postToMastodon = true,
                mastodonMode = "native",
            )
            assertEquals(9, collage.albumCount)
            val collageReq = server.takeRequest()
            assertEquals("/api/v1/mobile/collage/post", collageReq.path)
            assertTrue(collageReq.body.readUtf8().contains("\"mastodon_mode\":\"native\""))

            val fol = api.followActor(origin, "tok_123", "@bob@example.org")
            assertEquals("pending", fol.state)
            val folReq = server.takeRequest()
            assertEquals("/api/v1/mobile/follows", folReq.path)
            assertTrue(folReq.body.readUtf8().contains("@bob@example.org"))

            api.approveFollowRequest(origin, "tok_123", "follow-99")
            val appReq = server.takeRequest()
            assertEquals("/api/v1/mobile/follows/requests", appReq.path)
            assertTrue(appReq.body.readUtf8().contains("follow-99"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `resolveServerUrl resolves root-relative paths and preserves absolute URLs`() {
        assertEquals(
            "https://fediscrobble.app/users/alice",
            resolveServerUrl("https://fediscrobble.app/", "/users/alice"),
        )
        assertEquals(
            "https://other.example/@bob",
            resolveServerUrl("https://fediscrobble.app", "https://other.example/@bob"),
        )
        assertEquals(null, resolveServerUrl("https://fediscrobble.app", "javascript:alert(1)"))
    }
}
