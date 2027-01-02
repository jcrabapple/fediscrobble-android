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

    @Test
    fun `tick skips BlocklistEngine findMatch on unchanged ticks and re-evaluates on blocklist change, editCurrent, and repeat restart`() {
        val clock = FakeClock()
        var findMatchCalls = 0
        val tracker = ScrobbleTracker(
            clockMs = { clock.nowMs },
            blocklistMatcher = { artist, track, album, albumArtist, packageName, entries, rawArtist, rawTrack, rawAlbum, rawAlbumArtist ->
                findMatchCalls++
                app.fediscrobble.android.scrobble.BlocklistEngine.findMatch(
                    artist = artist,
                    track = track,
                    album = album,
                    albumArtist = albumArtist,
                    packageName = packageName,
                    entries = entries,
                    rawArtist = rawArtist,
                    rawTrack = rawTrack,
                    rawAlbum = rawAlbum,
                    rawAlbumArtist = rawAlbumArtist,
                )
            },
        )

        val unrelatedRule = app.fediscrobble.android.scrobble.BlocklistEngine.createEntry(
            kind = app.fediscrobble.android.scrobble.BlocklistEngine.KIND_ARTIST,
            artist = "Other Artist",
        )
        val initialBlocklist = listOf(unrelatedRule)
        val config = TrackerConfig(blocklistEntries = initialBlocklist)
        val song = track(durationMs = 120_000L)

        // Initial playback evaluates once
        tracker.updatePlayback(song, isPlaying = true, positionMs = 0L, config = config)
        assertEquals(1, findMatchCalls)
        assertFalse(tracker.activeState.value!!.blockedByRule)

        // Repeated ticks with same blocklist reference and unchanged metadata skip findMatch
        repeat(5) {
            clock.advance(1_000L)
            tracker.tick(config)
        }
        assertEquals(1, findMatchCalls)

        // Changing blocklist list reference triggers immediate re-evaluation
        val blockingRule = app.fediscrobble.android.scrobble.BlocklistEngine.createEntry(
            kind = app.fediscrobble.android.scrobble.BlocklistEngine.KIND_TRACK,
            artist = "Kate Bush",
            track = "Edited Blocked Title",
        )
        val updatedBlocklist = listOf(unrelatedRule, blockingRule)
        val updatedConfig = config.copy(blocklistEntries = updatedBlocklist)
        clock.advance(1_000L)
        tracker.tick(updatedConfig)
        assertEquals(2, findMatchCalls)
        assertFalse(tracker.activeState.value!!.blockedByRule)

        // Subsequent unchanged tick with updatedBlocklist skips findMatch
        clock.advance(1_000L)
        tracker.tick(updatedConfig)
        assertEquals(2, findMatchCalls)

        // editCurrent increments metadata version and re-evaluates immediately
        tracker.editCurrent(
            artist = "Kate Bush",
            trackName = "Edited Blocked Title",
            album = "Hounds of Love",
        )
        assertEquals(3, findMatchCalls)
        assertTrue(tracker.activeState.value!!.blockedByRule)
        assertTrue(tracker.activeState.value!!.skipped)

        // Next tick with same blocklist reference skips redundant evaluation
        clock.advance(1_000L)
        tracker.tick(updatedConfig)
        assertEquals(3, findMatchCalls)

        // Removing the blocking rule (new list reference) immediately unblocks the track
        val clearedConfig = config.copy(blocklistEntries = listOf(unrelatedRule))
        clock.advance(1_000L)
        tracker.tick(clearedConfig)
        assertEquals(4, findMatchCalls)
        assertFalse(tracker.activeState.value!!.blockedByRule)
        assertFalse(tracker.activeState.value!!.skipped)

        // Complete scrobble and trigger same-track repeat restart -> metadataVersion increments and re-evaluates
        clock.advance(60_000L)
        tracker.tick(clearedConfig)
        assertTrue(tracker.activeState.value!!.scrobbled)
        assertEquals(4, findMatchCalls)

        clock.advance(55_000L)
        tracker.updatePlayback(song, isPlaying = true, positionMs = 115_000L, config = clearedConfig)
        assertEquals(4, findMatchCalls)

        clock.advance(2_000L)
        tracker.updatePlayback(song, isPlaying = true, positionMs = 1_000L, config = clearedConfig)
        assertFalse(tracker.activeState.value!!.scrobbled)
        assertEquals(5, findMatchCalls)
    }

    @Test
    fun `custom minDurationSeconds allows short punk tracks and blocks tracks below raised minimum`() {
        val clock = FakeClock()
        val tracker = ScrobbleTracker { clock.nowMs }

        // Lower minDurationSeconds to 15s -> 20s track is eligible and scrobbles at 15s floor
        val shortConfig = TrackerConfig(thresholdPercent = 50, minDurationSeconds = 15, maxDelaySeconds = 240)
        tracker.updatePlayback(track(track = "Short Punk Track", durationMs = 20_000L), isPlaying = true, positionMs = 0L, config = shortConfig)
        assertFalse(tracker.activeState.value!!.tooShort)
        assertEquals(15_000L, tracker.activeState.value!!.targetScrobbleMs)

        clock.advance(14_000L)
        assertTrue(tracker.tick(shortConfig).none { it is TrackerEffect.CommitScrobble })

        clock.advance(2_000L)
        val commits = tracker.tick(shortConfig).filterIsInstance<TrackerEffect.CommitScrobble>()
        assertEquals(1, commits.size)
        assertEquals("Short Punk Track", commits.first().track)

        // Raise minDurationSeconds to 60s -> 45s track is marked tooShort and never scrobbles
        val strictConfig = TrackerConfig(thresholdPercent = 50, minDurationSeconds = 60, maxDelaySeconds = 240)
        tracker.updatePlayback(track(track = "Interlude", durationMs = 45_000L), isPlaying = true, positionMs = 0L, config = strictConfig)
        assertTrue(tracker.activeState.value!!.tooShort)
        assertEquals(0L, tracker.activeState.value!!.targetScrobbleMs)

        clock.advance(50_000L)
        val effects = tracker.tick(strictConfig)
        assertTrue(effects.none { it is TrackerEffect.SendNowPlaying })
        assertTrue(effects.none { it is TrackerEffect.CommitScrobble })
    }

    @Test
    fun `custom maxDelaySeconds governs long tracks and unknown-duration streams`() {
        val clock = FakeClock()
        val tracker = ScrobbleTracker { clock.nowMs }

        // 20-minute DJ mix with 6-minute (360s) max delay
        val longMixConfig = TrackerConfig(thresholdPercent = 50, minDurationSeconds = 30, maxDelaySeconds = 360)
        tracker.updatePlayback(track(track = "DJ Mix", durationMs = 1_200_000L), isPlaying = true, positionMs = 0L, config = longMixConfig)
        assertEquals(360_000L, tracker.activeState.value!!.targetScrobbleMs)

        clock.advance(359_000L)
        assertTrue(tracker.tick(longMixConfig).none { it is TrackerEffect.CommitScrobble })

        clock.advance(2_000L)
        assertEquals(1, tracker.tick(longMixConfig).filterIsInstance<TrackerEffect.CommitScrobble>().size)

        // Unknown-duration stream with 60s max delay caps target at 60s instead of hardcoded 120s
        val quickStreamConfig = TrackerConfig(thresholdPercent = 50, minDurationSeconds = 30, maxDelaySeconds = 60)
        tracker.updatePlayback(track(track = "Live Radio", durationMs = 0L), isPlaying = true, positionMs = 0L, config = quickStreamConfig)
        assertEquals(60_000L, tracker.activeState.value!!.targetScrobbleMs)

        clock.advance(59_000L)
        assertTrue(tracker.tick(quickStreamConfig).none { it is TrackerEffect.CommitScrobble })

        clock.advance(2_000L)
        assertEquals(1, tracker.tick(quickStreamConfig).filterIsInstance<TrackerEffect.CommitScrobble>().size)

        // Normal track with minDurationSeconds > maxDelaySeconds still honors maxDelaySeconds cap
        val cappedConfig = TrackerConfig(thresholdPercent = 50, minDurationSeconds = 120, maxDelaySeconds = 45)
        tracker.updatePlayback(track(track = "Normal Song", durationMs = 200_000L), isPlaying = true, positionMs = 0L, config = cappedConfig)
        assertEquals(45_000L, tracker.activeState.value!!.targetScrobbleMs)

        // Raising minDurationSeconds above 30s must not distort normal-length threshold percentages
        val raisedMinConfig = TrackerConfig(thresholdPercent = 50, minDurationSeconds = 120, maxDelaySeconds = 240)
        tracker.updatePlayback(track(track = "Two Ten Song", durationMs = 130_000L), isPlaying = true, positionMs = 0L, config = raisedMinConfig)
        assertEquals(65_000L, tracker.activeState.value!!.targetScrobbleMs)
    }

    @Test
    fun `smart shuffle suffix stripping only runs for Spotify packages`() {
        val clock = FakeClock()
        val tracker = ScrobbleTracker { clock.nowMs }
        val config = TrackerConfig(cleanSpotifySmartShuffle = true)

        tracker.updatePlayback(
            track(artist = "Beach House • Recommended", packageName = "com.spotify.music", appName = "Spotify"),
            isPlaying = true,
            positionMs = 0L,
            config = config,
        )
        assertEquals("Beach House", tracker.activeState.value!!.artist)

        tracker.updatePlayback(
            track(artist = "Artist A • Artist B", packageName = "com.bandcamp.android", appName = "Bandcamp"),
            isPlaying = true,
            positionMs = 0L,
            config = config,
        )
        assertEquals("Artist A • Artist B", tracker.activeState.value!!.artist)
    }

    @Test
    fun `regex blocking rules mark track blockedByRule with action and suppress SendNowPlaying and CommitScrobble`() {
        val clock = FakeClock()
        val tracker = ScrobbleTracker { clock.nowMs }
        val muteRule = app.fediscrobble.android.data.local.RegexTagRuleEntity(
            id = 1,
            name = "Mute sleep & karaoke",
            pattern = """(?i)\b(karaoke|white noise|rain sounds)\b""",
            replacement = "",
            applyToTrack = true,
            orderIndex = 0,
            enabled = true,
            blockAction = app.fediscrobble.android.scrobble.BlocklistEngine.ACTION_MUTE_PLAYBACK,
        )
        val skipRule = app.fediscrobble.android.data.local.RegexTagRuleEntity(
            id = 2,
            name = "Skip podcasts",
            pattern = """(?i)\bepisode\s+\d+\b""",
            replacement = "",
            applyToTrack = true,
            orderIndex = 1,
            enabled = true,
            blockAction = app.fediscrobble.android.scrobble.BlocklistEngine.ACTION_SKIP_TRACK,
        )
        val config = TrackerConfig(regexRules = listOf(muteRule, skipRule))

        // Mute playback rule suppresses SendNowPlaying and CommitScrobble
        val initialEffects = tracker.updatePlayback(
            track(artist = "Nature Sounds", track = "Rain Sounds for Deep Sleep", durationMs = 120_000L),
            isPlaying = true,
            positionMs = 0L,
            config = config,
        )
        assertTrue(initialEffects.isEmpty())
        val muteState = tracker.activeState.value!!
        assertTrue(muteState.blockedByRule)
        assertTrue(muteState.skipped)
        assertEquals(app.fediscrobble.android.scrobble.BlocklistEngine.ACTION_MUTE_PLAYBACK, muteState.blockAction)

        clock.advance(5_000L)
        assertTrue(tracker.tick(config).none { it is TrackerEffect.SendNowPlaying })
        clock.advance(70_000L)
        assertTrue(tracker.tick(config).none { it is TrackerEffect.CommitScrobble })

        // Skip playback rule emits blockAction = "skip_track"
        tracker.updatePlayback(
            track(artist = "Tech Talk", track = "Episode 42: Android", durationMs = 120_000L),
            isPlaying = true,
            positionMs = 0L,
            config = config,
        )
        val skipState = tracker.activeState.value!!
        assertTrue(skipState.blockedByRule)
        assertTrue(skipState.skipped)
        assertEquals(app.fediscrobble.android.scrobble.BlocklistEngine.ACTION_SKIP_TRACK, skipState.blockAction)

        // Removing the blocking regex rule on tick unblocks the track
        val unblockedConfig = config.copy(regexRules = emptyList())
        clock.advance(3_000L)
        val unblockedEffects = tracker.tick(unblockedConfig)
        assertFalse(tracker.activeState.value!!.blockedByRule)
        assertFalse(tracker.activeState.value!!.skipped)
        assertEquals(null, tracker.activeState.value!!.blockAction)
        assertTrue(unblockedEffects.any { it is TrackerEffect.SendNowPlaying })
    }

    @Test
    fun `repeat-one restart detects activePlayMs even when stale positionMs never reached end`() {
        val clock = FakeClock()
        val tracker = ScrobbleTracker { clock.nowMs }
        val config = TrackerConfig()
        val song = track(durationMs = 120_000L) // threshold = 60s

        tracker.updatePlayback(song, isPlaying = true, positionMs = 0L, config = config)
        clock.advance(65_000L)
        assertEquals(1, tracker.tick(config).filterIsInstance<TrackerEffect.CommitScrobble>().size)

        // Player jumped back to 1s without emitting an intermediate near-end position update
        tracker.updatePlayback(song, isPlaying = true, positionMs = 1_000L, config = config)
        assertFalse(tracker.activeState.value!!.scrobbled)

        clock.advance(62_000L)
        assertEquals(1, tracker.tick(config).filterIsInstance<TrackerEffect.CommitScrobble>().size)
    }

    @Test
    fun `onListenerDisconnected freezes play accumulation and checkpoint restores within 15 minutes`() {
        val clock = FakeClock()
        val tracker = ScrobbleTracker { clock.nowMs }
        val config = TrackerConfig()

        tracker.updatePlayback(track(durationMs = 200_000L), isPlaying = true, positionMs = 0L, config = config)
        clock.advance(40_000L)
        tracker.onListenerDisconnected()
        assertFalse(tracker.activeState.value!!.isPlaying)

        // Wait 5 minutes disconnected — must not accumulate phantom play time
        clock.advance(300_000L)
        tracker.tick(config)
        assertEquals(40_000L, tracker.activeState.value!!.activePlayMs)

        val checkpoint = tracker.exportCheckpoint()!!
        val restored = ScrobbleTracker { clock.nowMs }
        assertTrue(restored.restoreCheckpoint(checkpoint, clock.nowMs))
        assertEquals(40_000L, restored.activeState.value!!.activePlayMs)

        // Expired checkpoint (>15 minutes old) is ignored
        val expired = ScrobbleTracker { clock.nowMs + ScrobbleTracker.CHECKPOINT_MAX_AGE_MS + 1_000L }
        assertFalse(expired.restoreCheckpoint(checkpoint, clock.nowMs + ScrobbleTracker.CHECKPOINT_MAX_AGE_MS + 1_000L))
    }

    @Test
    fun `resuming after more than 4 minutes paused re-announces now playing`() {
        val clock = FakeClock()
        val tracker = ScrobbleTracker { clock.nowMs }
        val config = TrackerConfig()
        val song = track(durationMs = 200_000L)

        tracker.updatePlayback(song, isPlaying = true, positionMs = 0L, config = config)
        clock.advance(3_000L)
        assertEquals(1, tracker.tick(config).filterIsInstance<TrackerEffect.SendNowPlaying>().size)

        tracker.updatePlayback(song, isPlaying = false, positionMs = 3_000L, config = config)
        clock.advance(250_000L)
        val resumed = tracker.updatePlayback(song, isPlaying = true, positionMs = 3_000L, config = config)
        assertEquals(1, resumed.filterIsInstance<TrackerEffect.SendNowPlaying>().size)
    }
}
