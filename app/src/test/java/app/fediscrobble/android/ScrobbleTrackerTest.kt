package app.fediscrobble.android

import app.fediscrobble.android.scrobble.MediaSnapshot
import app.fediscrobble.android.scrobble.ScrobbleTracker
import app.fediscrobble.android.scrobble.TrackerConfig
import app.fediscrobble.android.scrobble.TrackerEffect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScrobbleTrackerTest {

    private class FakeClock(var nowMs: Long = 1_700_000_000_000L) {
        fun advance(ms: Long) {
            nowMs += ms
        }
    }

    private fun track(
        artist: String = "Kate Bush",
        track: String = "Running Up That Hill",
        album: String = "Hounds of Love",
        durationMs: Long = 200_000L,
        packageName: String = "com.spotify.music",
        appName: String = "Spotify",
    ) = MediaSnapshot(
        packageName = packageName,
        appName = appName,
        artist = artist,
        track = track,
        album = album,
        durationMs = durationMs,
    )

    @Test
    fun `fifty percent threshold commits scrobble and does not double commit`() {
        val clock = FakeClock()
        val tracker = ScrobbleTracker { clock.nowMs }
        val config = TrackerConfig(thresholdPercent = 50)

        tracker.updatePlayback(track(durationMs = 200_000L), isPlaying = true, positionMs = 0L, config = config)
        val active = tracker.activeState.value
        assertNotNull(active)
        assertEquals(100_000L, active?.targetScrobbleMs)

        clock.advance(99_000L)
        val beforeThreshold = tracker.tick(config)
        assertTrue(beforeThreshold.none { it is TrackerEffect.CommitScrobble })
        assertFalse(tracker.activeState.value!!.scrobbled)

        clock.advance(1_500L)
        val atThreshold = tracker.tick(config)
        val commits = atThreshold.filterIsInstance<TrackerEffect.CommitScrobble>()
        assertEquals(1, commits.size)
        assertEquals("Kate Bush", commits.first().artist)
        assertEquals("Running Up That Hill", commits.first().track)
        assertTrue(tracker.activeState.value!!.scrobbled)

        clock.advance(50_000L)
        val afterCommit = tracker.tick(config)
        assertTrue(afterCommit.none { it is TrackerEffect.CommitScrobble })
    }

    @Test
    fun `long track caps scrobble threshold at four minutes`() {
        val clock = FakeClock()
        val tracker = ScrobbleTracker { clock.nowMs }
        val config = TrackerConfig(thresholdPercent = 50)

        tracker.updatePlayback(track(durationMs = 600_000L), isPlaying = true, positionMs = 0L, config = config)
        assertEquals(ScrobbleTracker.MAX_THRESHOLD_MS, tracker.activeState.value?.targetScrobbleMs)

        clock.advance(239_000L)
        assertTrue(tracker.tick(config).none { it is TrackerEffect.CommitScrobble })

        clock.advance(2_000L)
        val commits = tracker.tick(config).filterIsInstance<TrackerEffect.CommitScrobble>()
        assertEquals(1, commits.size)
    }

    @Test
    fun `tracks shorter than 30 seconds are ignored`() {
        val clock = FakeClock()
        val tracker = ScrobbleTracker { clock.nowMs }
        val config = TrackerConfig()

        tracker.updatePlayback(track(durationMs = 29_000L), isPlaying = true, positionMs = 0L, config = config)
        assertTrue(tracker.activeState.value!!.tooShort)

        clock.advance(40_000L)
        val effects = tracker.tick(config)
        assertTrue(effects.none { it is TrackerEffect.CommitScrobble })
    }

    @Test
    fun `unknown duration falls back to two minute threshold`() {
        val clock = FakeClock()
        val tracker = ScrobbleTracker { clock.nowMs }
        val config = TrackerConfig()

        tracker.updatePlayback(track(durationMs = 0L), isPlaying = true, positionMs = 0L, config = config)
        assertEquals(ScrobbleTracker.UNKNOWN_DURATION_THRESHOLD_MS, tracker.activeState.value?.targetScrobbleMs)

        clock.advance(119_000L)
        assertTrue(tracker.tick(config).none { it is TrackerEffect.CommitScrobble })

        clock.advance(2_000L)
        assertEquals(1, tracker.tick(config).filterIsInstance<TrackerEffect.CommitScrobble>().size)
    }

    @Test
    fun `pause freezes elapsed clock and forward seek cannot cheat threshold`() {
        val clock = FakeClock()
        val tracker = ScrobbleTracker { clock.nowMs }
        val config = TrackerConfig()

        tracker.updatePlayback(track(durationMs = 200_000L), isPlaying = true, positionMs = 0L, config = config)
        clock.advance(30_000L)
        tracker.updatePlayback(track(durationMs = 200_000L), isPlaying = false, positionMs = 30_000L, config = config)

        // Pause for 5 minutes
        clock.advance(300_000L)
        val pausedEffects = tracker.tick(config)
        assertTrue(pausedEffects.isEmpty())
        assertEquals(30_000L, tracker.activeState.value?.activePlayMs)

        // Resume and seek far forward in 1 second of real time
        tracker.updatePlayback(track(durationMs = 200_000L), isPlaying = true, positionMs = 30_000L, config = config)
        clock.advance(1_000L)
        val seekEffects = tracker.updatePlayback(
            track(durationMs = 200_000L),
            isPlaying = true,
            positionMs = 190_000L,
            config = config,
        )
        assertTrue(seekEffects.none { it is TrackerEffect.CommitScrobble })
        assertTrue((tracker.activeState.value?.activePlayMs ?: 0L) < 100_000L)

        // Real playback reaches 100s total
        clock.advance(70_000L)
        val commits = tracker.tick(config).filterIsInstance<TrackerEffect.CommitScrobble>()
        assertEquals(1, commits.size)
    }

    @Test
    fun `SendNowPlaying is debounced for 2 seconds and emitted once`() {
        val clock = FakeClock()
        val tracker = ScrobbleTracker { clock.nowMs }
        val config = TrackerConfig()

        val initial = tracker.updatePlayback(track(), isPlaying = true, positionMs = 0L, config = config)
        assertTrue(initial.none { it is TrackerEffect.SendNowPlaying })

        clock.advance(1_500L)
        val beforeDebounce = tracker.tick(config)
        assertTrue(beforeDebounce.none { it is TrackerEffect.SendNowPlaying })

        clock.advance(600L)
        val atDebounce = tracker.tick(config)
        val np = atDebounce.filterIsInstance<TrackerEffect.SendNowPlaying>()
        assertEquals(1, np.size)
        assertEquals("Running Up That Hill", np.first().track)

        clock.advance(5_000L)
        assertTrue(tracker.tick(config).none { it is TrackerEffect.SendNowPlaying })
    }

    @Test
    fun `switching tracks commits prior track if real elapsed play met threshold`() {
        val clock = FakeClock()
        val tracker = ScrobbleTracker { clock.nowMs }
        val config = TrackerConfig()

        val first = track(track = "Cloudbusting", durationMs = 200_000L)
        val second = track(track = "Hounds of Love", durationMs = 180_000L)

        tracker.updatePlayback(first, isPlaying = true, positionMs = 0L, config = config)
        clock.advance(105_000L)

        val switchEffects = tracker.updatePlayback(second, isPlaying = true, positionMs = 0L, config = config)
        val commits = switchEffects.filterIsInstance<TrackerEffect.CommitScrobble>()
        assertEquals(1, commits.size)
        assertEquals("Cloudbusting", commits.first().track)
        assertEquals("Hounds of Love", tracker.activeState.value?.track)
    }

    @Test
    fun `same track repeated from near start scrobbles again`() {
        val clock = FakeClock()
        val tracker = ScrobbleTracker { clock.nowMs }
        val config = TrackerConfig()
        val song = track(durationMs = 120_000L) // threshold = 60s

        tracker.updatePlayback(song, isPlaying = true, positionMs = 0L, config = config)
        clock.advance(65_000L)
        assertEquals(1, tracker.tick(config).filterIsInstance<TrackerEffect.CommitScrobble>().size)

        // Player advances to near end of track, then repeats from position ~0
        clock.advance(55_000L)
        tracker.updatePlayback(song, isPlaying = true, positionMs = 118_000L, config = config)
        clock.advance(2_000L)
        tracker.updatePlayback(song, isPlaying = true, positionMs = 1_000L, config = config)
        assertFalse(tracker.activeState.value!!.scrobbled)

        clock.advance(62_000L)
        assertEquals(1, tracker.tick(config).filterIsInstance<TrackerEffect.CommitScrobble>().size)
    }

    @Test
    fun `skipCurrent, editCurrent, and privateSession affect emitted effects`() {
        val clock = FakeClock()
        val tracker = ScrobbleTracker { clock.nowMs }
        val privateConfig = TrackerConfig(privateSession = true)

        // Test skipCurrent blocks now-playing and scrobble
        tracker.updatePlayback(track(track = "Intro", durationMs = 120_000L), isPlaying = true, positionMs = 0L, config = privateConfig)
        tracker.skipCurrent()
        assertTrue(tracker.activeState.value!!.skipped)
        clock.advance(70_000L)
        assertTrue(tracker.tick(privateConfig).isEmpty())

        // Switch to another track with privateSession=true, edit tags before threshold
        tracker.updatePlayback(
            track(artist = "Artist Raw", track = "Track Raw", album = "Album Raw", durationMs = 120_000L),
            isPlaying = true,
            positionMs = 0L,
            config = privateConfig,
        )
        assertTrue(tracker.activeState.value!!.privateOverride)

        tracker.editCurrent(artist = "Artist Clean", trackName = "Track Clean", album = "Album Clean")
        assertEquals("Artist Clean", tracker.activeState.value?.artist)
        assertEquals("Track Clean", tracker.activeState.value?.track)
        assertEquals("Album Clean", tracker.activeState.value?.album)

        clock.advance(3_000L)
        val np = tracker.tick(privateConfig).filterIsInstance<TrackerEffect.SendNowPlaying>()
        assertEquals(1, np.size)
        assertEquals("Track Clean", np.first().track)
        assertEquals("followers", np.first().visibilityOverride)

        clock.advance(60_000L)
        val commits = tracker.tick(privateConfig).filterIsInstance<TrackerEffect.CommitScrobble>()
        assertEquals(1, commits.size)
        assertEquals("Artist Clean", commits.first().artist)
        assertEquals("Track Clean", commits.first().track)
        assertEquals("Album Clean", commits.first().album)
        assertEquals("followers", commits.first().visibilityOverride)
    }

    @Test
    fun `saved simple and regex rules apply automatically while preserving raw tags and committed scrobble id`() {
        val clock = FakeClock()
        val tracker = ScrobbleTracker { clock.nowMs }
        val simpleRule = app.fediscrobble.android.data.local.SimpleTagRuleEntity(
            id = 1,
            origArtistNormalized = "radiohead",
            origTrackNormalized = "karma police (2017 remastered)",
            origAlbumNormalized = "ok computer oknotok",
            origArtist = "Radiohead",
            origTrack = "Karma Police (2017 Remastered)",
            origAlbum = "OK Computer OKNOTOK",
            newArtist = "Radiohead",
            newTrack = "Karma Police",
            newAlbum = "OK Computer",
        )
        val config = TrackerConfig(simpleRules = listOf(simpleRule))

        val rawSong = track(
            artist = "Radiohead",
            track = "Karma Police (2017 Remastered)",
            album = "OK Computer OKNOTOK",
            durationMs = 120_000L,
        )
        tracker.updatePlayback(rawSong, isPlaying = true, positionMs = 0L, config = config)

        val active = tracker.activeState.value!!
        assertEquals("Karma Police", active.track)
        assertEquals("OK Computer", active.album)
        assertEquals("Karma Police (2017 Remastered)", active.rawTrack)
        assertEquals("OK Computer OKNOTOK", active.rawAlbum)

        clock.advance(65_000L)
        val commits = tracker.tick(config).filterIsInstance<TrackerEffect.CommitScrobble>()
        assertEquals(1, commits.size)
        assertEquals("Karma Police", commits.first().track)

        tracker.markCommittedScrobbleId(
            listenedAtEpochSec = commits.first().listenedAtEpochSec,
            sourcePackage = commits.first().sourcePackage,
            scrobbleId = "scrobble-server-42",
        )
        assertEquals("scrobble-server-42", tracker.activeState.value?.committedScrobbleId)
    }
}
