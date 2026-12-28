package app.fediscrobble.android

import app.fediscrobble.android.data.AppSettings
import app.fediscrobble.android.data.remote.ActorReportResponse
import app.fediscrobble.android.data.remote.ReportTopAlbumDto
import app.fediscrobble.android.data.remote.ReportTopArtistDto
import app.fediscrobble.android.data.remote.ReportTopTrackDto
import app.fediscrobble.android.scrobble.DigestSchedulePlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset
import java.time.ZonedDateTime

class DigestNotificationWorkerTest {

    @Test
    fun `planDueDigests triggers only on matching cadence day and deduplicates via last ref`() {
        // Monday 2026-12-28 (also NOT 1st of month or Jan 1)
        val monday = ZonedDateTime.of(2026, 12, 28, 9, 0, 0, 0, ZoneOffset.UTC)
        val settingsAllOn = AppSettings(
            digestWeeklyEnabled = true,
            digestMonthlyEnabled = true,
            digestYearlyEnabled = true,
        )
        val dueMonday = DigestSchedulePlanner.planDueDigests(settingsAllOn, monday)
        assertEquals(1, dueMonday.size)
        assertEquals("week", dueMonday.first().period)
        assertEquals("2026-W52", dueMonday.first().ref)

        // Deduplicated when already sent for 2026-W52
        val deduped = DigestSchedulePlanner.planDueDigests(
            settingsAllOn.copy(digestLastWeeklyRef = "2026-W52"),
            monday,
        )
        assertTrue(deduped.isEmpty())

        // Jan 1, 2027 (Friday) -> monthly (2026-12) and yearly (2026) due, weekly NOT due
        val jan1 = ZonedDateTime.of(2027, 1, 1, 9, 0, 0, 0, ZoneOffset.UTC)
        val dueJan1 = DigestSchedulePlanner.planDueDigests(settingsAllOn, jan1)
        assertEquals(setOf("month" to "2026-12", "year" to "2026"), dueJan1.map { it.period to it.ref }.toSet())

        // Disabled toggles produce zero digests
        val disabled = DigestSchedulePlanner.planDueDigests(AppSettings(), jan1)
        assertTrue(disabled.isEmpty())
    }

    @Test
    fun `formatDigestContent formats totals, top entities, and PC-5 local peak hour`() {
        val report = ActorReportResponse(
            period = "week",
            ref = "2026-W52",
            tzOffsetMinutes = -300,
            totalScrobbles = 142,
            prevTotalScrobbles = 110,
            activeDays = 7,
            peakHourLocal = 21,
            peakDayOfWeekLocal = 5, // Friday
            topArtists = listOf(ReportTopArtistDto(artist = "Boards of Canada", plays = 28)),
            topAlbums = listOf(ReportTopAlbumDto(artist = "Boards of Canada", album = "Geogaddi", plays = 18)),
            topTracks = listOf(ReportTopTrackDto(artist = "Boards of Canada", track = "Music Is Math", plays = 9)),
        )

        val content = DigestSchedulePlanner.formatDigestContent(report)
        assertEquals("Weekly digest (2026-W52)", content.title)
        assertTrue(content.summaryLine.contains("142 scrobbles"))
        assertTrue(content.summaryLine.contains("+32 vs prior"))
        assertTrue(content.detailLines.any { it.contains("Top artist: Boards of Canada (28 plays)") })
        assertTrue(content.detailLines.any { it.contains("Friday at 21:00 local") })
    }
}
