package app.fediscrobble.android

import app.fediscrobble.android.scrobble.AudioMuteController
import app.fediscrobble.android.scrobble.BlocklistEngine
import app.fediscrobble.android.scrobble.MediaSnapshot
import app.fediscrobble.android.scrobble.PlaybackMuteGuard
import app.fediscrobble.android.scrobble.ScrobbleTracker
import app.fediscrobble.android.scrobble.TrackerConfig
import app.fediscrobble.android.scrobble.TrackerEffect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BlocklistEngineTest {

    private class FakeAudioMuteController(
        var systemMuted: Boolean = false,
    ) : AudioMuteController {
        var setCalls = mutableListOf<Boolean>()

        override fun isMusicMuted(): Boolean = systemMuted

        override fun setMusicMuted(muted: Boolean): Boolean {
            systemMuted = muted
            setCalls.add(muted)
            return true
        }
    }

    @Test
    fun `matches artist, track, album, album_artist, and app entries with precedence`() {
        val entries = listOf(
            BlocklistEngine.createEntry(
                kind = BlocklistEngine.KIND_ARTIST,
                artist = "Bad   Artist",
                action = BlocklistEngine.ACTION_SKIP_SCROBBLE,
            ),
            BlocklistEngine.createEntry(
                kind = BlocklistEngine.KIND_TRACK,
                artist = "Bad Artist",
                track = "Worst Song",
                action = BlocklistEngine.ACTION_SKIP_TRACK,
            ),
            BlocklistEngine.createEntry(
                kind = BlocklistEngine.KIND_ALBUM,
                artist = "Some Band",
                album = "Live Bootleg",
                action = BlocklistEngine.ACTION_MUTE_PLAYBACK,
            ),
            BlocklistEngine.createEntry(
                kind = BlocklistEngine.KIND_ALBUM_ARTIST,
                artist = "Various Podcast Hosts",
                action = BlocklistEngine.ACTION_SKIP_SCROBBLE,
            ),
            BlocklistEngine.createEntry(
                kind = BlocklistEngine.KIND_APP,
                packageName = "com.example.noisy",
                action = BlocklistEngine.ACTION_SKIP_SCROBBLE,
            ),
        )

        // Track match takes precedence over artist match
        val trackMatch = BlocklistEngine.findMatch(
            artist = "bad artist",
            track = "WORST SONG",
            album = "Any",
            packageName = "com.spotify.music",
            entries = entries,
        )
        assertNotNull(trackMatch)
        assertEquals(BlocklistEngine.ACTION_SKIP_TRACK, trackMatch?.action)

        // Artist match
        val artistMatch = BlocklistEngine.findMatch(
            artist = "bad artist",
            track = "Other Song",
            album = "",
            packageName = "com.spotify.music",
            entries = entries,
        )
        assertEquals(BlocklistEngine.ACTION_SKIP_SCROBBLE, artistMatch?.action)

        // Album match
        val albumMatch = BlocklistEngine.findMatch(
            artist = "Some Band",
            track = "Track 1",
            album = "live bootleg",
            packageName = "com.spotify.music",
            entries = entries,
        )
        assertEquals(BlocklistEngine.ACTION_MUTE_PLAYBACK, albumMatch?.action)

        // Album artist match
        val albumArtistMatch = BlocklistEngine.findMatch(
            artist = "Guest Speaker",
            track = "Episode 1",
            album = "Show",
            albumArtist = "Various Podcast Hosts",
            packageName = "com.spotify.music",
            entries = entries,
        )
        assertEquals(BlocklistEngine.KIND_ALBUM_ARTIST, albumArtistMatch?.entry?.kind)

        // App match
        val appMatch = BlocklistEngine.findMatch(
            artist = "Clean Artist",
            track = "Clean Track",
            album = "Clean Album",
            packageName = "COM.EXAMPLE.NOISY",
            entries = entries,
        )
        assertEquals(BlocklistEngine.KIND_APP, appMatch?.entry?.kind)

        // Unmatched
        assertNull(
            BlocklistEngine.findMatch(
                artist = "Kate Bush",
                track = "Cloudbusting",
                album = "Hounds of Love",
                packageName = "com.spotify.music",
                entries = entries,
            )
        )
    }

    @Test
    fun `disabled entries are ignored`() {
        val entries = listOf(
            BlocklistEngine.createEntry(
                kind = BlocklistEngine.KIND_ARTIST,
                artist = "Kate Bush",
                enabled = false,
            )
        )
        assertNull(
            BlocklistEngine.findMatch(
                artist = "Kate Bush",
                track = "Cloudbusting",
                album = "Hounds of Love",
                packageName = "com.spotify.music",
                entries = entries,
            )
        )
    }

    @Test
    fun `REDCHECK-3 PlaybackMuteGuard unmutes on track change, null session, stop, and listener disconnect`() {
        val controller = FakeAudioMuteController(systemMuted = false)
        val guard = PlaybackMuteGuard(controller)

        // Blocked track starts playing -> muted
        guard.onPlaybackEvaluated("pkg::bad::track", isPlaying = true, shouldMute = true)
        assertTrue(guard.isMutedByGuard)
        assertTrue(controller.systemMuted)

        // Repeated evaluation on same track does not double-mute
        guard.onPlaybackEvaluated("pkg::bad::track", isPlaying = true, shouldMute = true)
        assertEquals(listOf(true), controller.setCalls)

        // Track changes to unblocked track -> automatically unmuted
        guard.onPlaybackEvaluated("pkg::good::track", isPlaying = true, shouldMute = false)
        assertFalse(guard.isMutedByGuard)
        assertFalse(controller.systemMuted)

        // Re-mute then test null session
        guard.onPlaybackEvaluated("pkg::bad::track", isPlaying = true, shouldMute = true)
        assertTrue(guard.isMutedByGuard)
        guard.onPlaybackEvaluated(null, isPlaying = false, shouldMute = false)
        assertFalse(guard.isMutedByGuard)
        assertFalse(controller.systemMuted)

        // Re-mute then test listener disconnect
        guard.onPlaybackEvaluated("pkg::bad::track", isPlaying = true, shouldMute = true)
        assertTrue(guard.isMutedByGuard)
        guard.onListenerDisconnectedOrDestroyed()
        assertFalse(guard.isMutedByGuard)
        assertFalse(controller.systemMuted)

        // Does not touch audio when user already muted system volume before guard triggered
        val preMuted = FakeAudioMuteController(systemMuted = true)
        val preGuard = PlaybackMuteGuard(preMuted)
        preGuard.onPlaybackEvaluated("pkg::bad::track", isPlaying = true, shouldMute = true)
        assertFalse(preGuard.isMutedByGuard)
        preGuard.onListenerDisconnectedOrDestroyed()
        assertTrue(preMuted.systemMuted)
        assertTrue(preMuted.setCalls.isEmpty())
    }

    @Test
    fun `ScrobbleTracker suppresses NowPlaying and CommitScrobble for blocked tracks`() {
        var nowMs = 1_700_000_000_000L
        val tracker = ScrobbleTracker { nowMs }
        val entry = BlocklistEngine.createEntry(
            kind = BlocklistEngine.KIND_ARTIST,
            artist = "Blocked Band",
            action = BlocklistEngine.ACTION_MUTE_PLAYBACK,
        )
        val config = TrackerConfig(blocklistEntries = listOf(entry))

        tracker.updatePlayback(
            snapshot = MediaSnapshot(
                packageName = "com.spotify.music",
                appName = "Spotify",
                artist = "Blocked Band",
                track = "Noise",
                album = "Test",
                durationMs = 120_000L,
            ),
            isPlaying = true,
            positionMs = 0L,
            config = config,
        )
        assertTrue(tracker.activeState.value!!.blockedByRule)
        assertTrue(tracker.activeState.value!!.skipped)
        assertEquals(BlocklistEngine.ACTION_MUTE_PLAYBACK, tracker.activeState.value!!.blockAction)

        nowMs += 90_000L
        val effects = tracker.tick(config)
        assertTrue(effects.none { it is TrackerEffect.SendNowPlaying })
        assertTrue(effects.none { it is TrackerEffect.CommitScrobble })
    }
}
