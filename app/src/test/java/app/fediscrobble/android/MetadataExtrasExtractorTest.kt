package app.fediscrobble.android

import android.media.MediaDescription
import android.media.MediaMetadata
import android.media.Rating
import android.os.Bundle
import app.fediscrobble.android.scrobble.MetadataExtrasExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MetadataExtrasExtractorTest {

    @Test
    fun `REDCHECK-4 drops malformed MBIDs, invalid ISRCs, and non-https origin URLs`() {
        val extras = Bundle().apply {
            putString("recording_mbid", "not-a-uuid")
            putString("release_mbid", "11111111-2222-3333-4444-555555555555")
            putString("track_mbid", "javascript:alert(1)")
            putStringArrayList(
                "artist_mbids",
                arrayListOf(
                    "AAAAAAAA-BBBB-CCCC-DDDD-EEEEEEEEEEEE",
                    "invalid-artist-mbid",
                ),
            )
            putString("isrc", "BAD_ISRC")
            putString("origin_url", "http://insecure.example.com/track/1")
        }

        val parsed = MetadataExtrasExtractor.extractFromBundle(extras)
        assertNull(parsed.recordingMbid)
        assertEquals("11111111-2222-3333-4444-555555555555", parsed.releaseMbid)
        assertNull(parsed.trackMbid)
        assertEquals(listOf("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"), parsed.artistMbids)
        assertNull(parsed.isrc)
        assertNull(parsed.originUrl)

        assertNull(MetadataExtrasExtractor.sanitizeOriginUrl("javascript:alert(1)"))
        assertNull(MetadataExtrasExtractor.sanitizeOriginUrl("file:///etc/passwd"))
        assertNull(MetadataExtrasExtractor.sanitizeOriginUrl("content://media/external/audio/1"))
        assertEquals(
            "https://bandcamp.com/track/roygbiv",
            MetadataExtrasExtractor.sanitizeOriginUrl("https://bandcamp.com/track/roygbiv"),
        )
        assertEquals("GBAYE0601498", MetadataExtrasExtractor.sanitizeIsrc("gb-aye-06-01498"))
    }

    @Test
    fun `extracts albumArtist, valid MBIDs, ISRC, and userRating heart or thumb or star`() {
        val descBundle = Bundle().apply {
            putString("musicbrainz_recording_id", "8f3471b5-7e6a-48da-9bf6-5f0c5f2b3c10")
            putString("musicbrainz_track_id", "99999999-8888-7777-6666-555555555555")
            putString("isrc", "USRC17607839")
            putString("origin_url", "https://music.example.org/album/1")
        }
        val metadata = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_ARTIST, "Guest Artist")
            .putString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST, "Main Album Artist")
            .putString(MediaMetadata.METADATA_KEY_TITLE, "Track Title")
            .putRating(MediaMetadata.METADATA_KEY_USER_RATING, Rating.newHeartRating(true))
            .build()

        // Also test direct MediaDescription extras extraction
        val fromDesc = MetadataExtrasExtractor.extractFromBundle(
            MediaDescription.Builder().setExtras(descBundle).build().extras
        )
        assertEquals("8f3471b5-7e6a-48da-9bf6-5f0c5f2b3c10", fromDesc.recordingMbid)
        assertEquals("99999999-8888-7777-6666-555555555555", fromDesc.trackMbid)
        assertEquals("USRC17607839", fromDesc.isrc)
        assertEquals("https://music.example.org/album/1", fromDesc.originUrl)

        val extractedMeta = MetadataExtrasExtractor.extract(metadata, descBundle)
        assertEquals("Main Album Artist", extractedMeta.albumArtist)
        assertEquals(true, extractedMeta.userRatingLoved)
        assertEquals("8f3471b5-7e6a-48da-9bf6-5f0c5f2b3c10", extractedMeta.recordingMbid)

        assertTrue(MetadataExtrasExtractor.interpretRating(Rating.newThumbRating(true)) == true)
        assertFalse(MetadataExtrasExtractor.interpretRating(Rating.newThumbRating(false)) == true)
        assertTrue(MetadataExtrasExtractor.interpretRating(Rating.newStarRating(Rating.RATING_5_STARS, 4.5f)) == true)
        assertFalse(MetadataExtrasExtractor.interpretRating(Rating.newStarRating(Rating.RATING_5_STARS, 2.0f)) == true)
        assertTrue(MetadataExtrasExtractor.interpretRating(Rating.newPercentageRating(85f)) == true)
        assertNull(MetadataExtrasExtractor.interpretRating(Rating.newUnratedRating(Rating.RATING_HEART)))

        assertEquals(
            "8f3471b5-7e6a-48da-9bf6-5f0c5f2b3c10",
            MetadataExtrasExtractor.sanitizeUuid("https://musicbrainz.org/recording/8f3471b5-7e6a-48da-9bf6-5f0c5f2b3c10"),
        )
        assertEquals(
            "11111111-2222-3333-4444-555555555555",
            MetadataExtrasExtractor.sanitizeUuid("https://musicbrainz.org/release-group/11111111-2222-3333-4444-555555555555"),
        )
        assertEquals(
            "99999999-8888-7777-6666-555555555555",
            MetadataExtrasExtractor.sanitizeUuid("https://musicbrainz.org/artist/99999999-8888-7777-6666-555555555555"),
        )
    }
}
