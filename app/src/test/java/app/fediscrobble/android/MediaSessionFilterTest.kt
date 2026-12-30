package app.fediscrobble.android

import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.os.Bundle
import androidx.test.core.app.ApplicationProvider
import app.fediscrobble.android.data.AppSettings
import app.fediscrobble.android.data.SettingsRepository
import app.fediscrobble.android.scrobble.FediScrobbleNotificationListener
import app.fediscrobble.android.scrobble.MediaSessionFilter
import app.fediscrobble.android.scrobble.ScrobbleTracker
import app.fediscrobble.android.scrobble.TrackerConfig
import app.fediscrobble.android.scrobble.TrackerEffect
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MediaSessionFilterTest {

    private fun buildMetadata(
        artist: String = "Boards of Canada",
        title: String = "Roygbiv",
        album: String = "Music Has the Right to Children",
        durationMs: Long = 120_000L,
        mediaId: String? = null,
        advertisement: Long? = null,
    ): MediaMetadata = MediaMetadata.Builder().apply {
        putString(MediaMetadata.METADATA_KEY_ARTIST, artist)
        putString(MediaMetadata.METADATA_KEY_TITLE, title)
        putString(MediaMetadata.METADATA_KEY_ALBUM, album)
        putLong(MediaMetadata.METADATA_KEY_DURATION, durationMs)
        if (mediaId != null) {
            putString(MediaMetadata.METADATA_KEY_MEDIA_ID, mediaId)
        }
        if (advertisement != null) {
            putLong(MediaSessionFilter.METADATA_KEY_ADVERTISEMENT, advertisement)
        }
    }.build()

    @Test
    fun `advertisement metadata produces no snapshot, no Now Playing, and no scrobble even with all toggles enabled`() {
        val adMetadata = buildMetadata(
            artist = "Spotify",
            title = "Advertisement",
            durationMs = 30_000L,
            advertisement = 1L,
        )
        assertTrue(MediaSessionFilter.isAdvertisement(adMetadata))
        assertTrue(
            MediaSessionFilter.shouldSkipSession(
                packageName = "com.spotify.music",
                metadata = adMetadata,
                scrobbleSpotifyNonMusic = true,
                scrobbleRemotePlayback = true,
            )
        )

        val settings = AppSettings(
            scrobbleSpotifyNonMusic = true,
            scrobbleRemotePlayback = true,
        )
        val snapshot = FediScrobbleNotificationListener.buildSnapshotIfAllowed(
            packageName = "com.spotify.music",
            appName = "Spotify",
            metadata = adMetadata,
            settings = settings,
        )
        assertNull(snapshot)

        var nowMs = 1_700_000_000_000L
        val tracker = ScrobbleTracker { nowMs }
        val config = TrackerConfig()
        val initialEffects = tracker.updatePlayback(snapshot, isPlaying = true, positionMs = 0L, config = config)
        nowMs += 40_000L
        val tickEffects = tracker.tick(config)
        val allEffects = initialEffects + tickEffects
        assertTrue(allEffects.none { it is TrackerEffect.SendNowPlaying })
        assertTrue(allEffects.none { it is TrackerEffect.CommitScrobble })
        assertNull(tracker.activeState.value)
    }

    @Test
    fun `Spotify episodes and audiobook chapters are skipped by default and allowed when toggle is enabled`() {
        val episodeMeta = buildMetadata(
            artist = "Podcast Host",
            title = "Episode 42",
            durationMs = 1_800_000L,
            mediaId = "spotify:episode:12345abcde",
        )
        val chapterMeta = buildMetadata(
            artist = "Author Name",
            title = "Chapter 1",
            durationMs = 900_000L,
            mediaId = "spotify:chapter:67890fghij",
        )
        val musicMeta = buildMetadata(
            mediaId = "spotify:track:abcdef12345",
        )

        for (pkg in listOf("com.spotify.music", "com.spotify.lite")) {
            // Default settings block episodes & chapters
            val defaultSettings = AppSettings()
            assertFalse(defaultSettings.scrobbleSpotifyNonMusic)
            assertNull(
                FediScrobbleNotificationListener.buildSnapshotIfAllowed(
                    packageName = pkg,
                    appName = "Spotify",
                    metadata = episodeMeta,
                    settings = defaultSettings,
                )
            )
            assertNull(
                FediScrobbleNotificationListener.buildSnapshotIfAllowed(
                    packageName = pkg,
                    appName = "Spotify",
                    metadata = chapterMeta,
                    settings = defaultSettings,
                )
            )
            // Normal Spotify tracks still pass under default settings
            assertNotNull(
                FediScrobbleNotificationListener.buildSnapshotIfAllowed(
                    packageName = pkg,
                    appName = "Spotify",
                    metadata = musicMeta,
                    settings = defaultSettings,
                )
            )

            // Enabling scrobbleSpotifyNonMusic allows episodes & chapters to scrobble
            val enabledSettings = AppSettings(scrobbleSpotifyNonMusic = true)
            val episodeSnapshot = FediScrobbleNotificationListener.buildSnapshotIfAllowed(
                packageName = pkg,
                appName = "Spotify",
                metadata = episodeMeta,
                settings = enabledSettings,
            )
            val chapterSnapshot = FediScrobbleNotificationListener.buildSnapshotIfAllowed(
                packageName = pkg,
                appName = "Spotify",
                metadata = chapterMeta,
                settings = enabledSettings,
            )
            assertNotNull(episodeSnapshot)
            assertNotNull(chapterSnapshot)

            var nowMs = 1_700_000_000_000L
            val tracker = ScrobbleTracker { nowMs }
            val config = TrackerConfig()
            tracker.updatePlayback(episodeSnapshot, isPlaying = true, positionMs = 0L, config = config)
            nowMs += 245_000L
            val commits = tracker.tick(config).filterIsInstance<TrackerEffect.CommitScrobble>()
            assertEquals(1, commits.size)
            assertEquals("Episode 42", commits.first().track)
        }
    }

    @Test
    fun `remote Spotify Connect and Cast sessions are skipped by default and allowed when remote playback is enabled`() {
        val trackMeta = buildMetadata(durationMs = 120_000L)
        val remoteSpotifyExtras = Bundle().apply {
            putBoolean(MediaSessionFilter.SPOTIFY_ACTIVE_PLAYBACK_LOCAL_KEY, false)
        }
        val localSpotifyExtras = Bundle().apply {
            putBoolean(MediaSessionFilter.SPOTIFY_ACTIVE_PLAYBACK_LOCAL_KEY, true)
        }

        val defaultSettings = AppSettings()
        assertFalse(defaultSettings.scrobbleRemotePlayback)

        // Spotify Connect remote session skipped by default
        assertNull(
            FediScrobbleNotificationListener.buildSnapshotIfAllowed(
                packageName = "com.spotify.music",
                appName = "Spotify",
                metadata = trackMeta,
                controllerExtras = remoteSpotifyExtras,
                settings = defaultSettings,
            )
        )
        // Local Spotify session allowed by default
        assertNotNull(
            FediScrobbleNotificationListener.buildSnapshotIfAllowed(
                packageName = "com.spotify.music",
                appName = "Spotify",
                metadata = trackMeta,
                controllerExtras = localSpotifyExtras,
                settings = defaultSettings,
            )
        )
        // CastMediaSession tag skipped by default
        assertNull(
            FediScrobbleNotificationListener.buildSnapshotIfAllowed(
                packageName = "com.google.android.apps.youtube.music",
                appName = "YouTube Music",
                metadata = trackMeta,
                controllerTag = "com.google.android.gms.cast|CastMediaSession",
                settings = defaultSettings,
            )
        )
        // PLAYBACK_TYPE_REMOTE skipped by default
        assertNull(
            FediScrobbleNotificationListener.buildSnapshotIfAllowed(
                packageName = "com.spotify.music",
                appName = "Spotify",
                metadata = trackMeta,
                playbackType = MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE,
                settings = defaultSettings,
            )
        )

        // Enabling scrobbleRemotePlayback allows all three remote cases to scrobble
        val remoteEnabled = AppSettings(scrobbleRemotePlayback = true)
        val connectSnapshot = FediScrobbleNotificationListener.buildSnapshotIfAllowed(
            packageName = "com.spotify.music",
            appName = "Spotify",
            metadata = trackMeta,
            controllerExtras = remoteSpotifyExtras,
            settings = remoteEnabled,
        )
        val castSnapshot = FediScrobbleNotificationListener.buildSnapshotIfAllowed(
            packageName = "com.google.android.apps.youtube.music",
            appName = "YouTube Music",
            metadata = trackMeta,
            controllerTag = "com.google.android.gms.cast|CastMediaSession",
            settings = remoteEnabled,
        )
        assertNotNull(connectSnapshot)
        assertNotNull(castSnapshot)

        var nowMs = 1_700_000_000_000L
        val tracker = ScrobbleTracker { nowMs }
        val config = TrackerConfig()
        tracker.updatePlayback(connectSnapshot, isPlaying = true, positionMs = 0L, config = config)
        nowMs += 65_000L
        assertEquals(1, tracker.tick(config).filterIsInstance<TrackerEffect.CommitScrobble>().size)
    }

    @Test
    fun `SettingsRepository defaults and persists new timing and filter preferences with clamping`() = runTest {
        val context: Context = ApplicationProvider.getApplicationContext()
        val repo = SettingsRepository(context)

        val initial = repo.current()
        assertEquals(30, initial.minDurationSeconds)
        assertEquals(240, initial.maxDelaySeconds)
        assertTrue(initial.cleanSpotifySmartShuffle)
        assertFalse(initial.scrobbleSpotifyNonMusic)
        assertFalse(initial.scrobbleRemotePlayback)

        repo.setMinDurationSeconds(5) // clamped to 10
        repo.setMaxDelaySeconds(999) // clamped to 480
        repo.setCleanSpotifySmartShuffle(false)
        repo.setScrobbleSpotifyNonMusic(true)
        repo.setScrobbleRemotePlayback(true)

        val updated = repo.current()
        assertEquals(10, updated.minDurationSeconds)
        assertEquals(480, updated.maxDelaySeconds)
        assertFalse(updated.cleanSpotifySmartShuffle)
        assertTrue(updated.scrobbleSpotifyNonMusic)
        assertTrue(updated.scrobbleRemotePlayback)
    }
}
