package app.fediscrobble.android

import androidx.compose.ui.graphics.Color
import app.fediscrobble.android.data.remote.ChartEntryDto
import app.fediscrobble.android.data.remote.MobileListenDto
import app.fediscrobble.android.ui.ChartDeltaFormatter
import app.fediscrobble.android.ui.ChartDeltaKind
import app.fediscrobble.android.ui.HistoryFilterHelper
import app.fediscrobble.android.ui.theme.FediColorPalette
import app.fediscrobble.android.ui.theme.LightPalette
import app.fediscrobble.android.ui.theme.NocturnalPalette
import app.fediscrobble.android.ui.theme.OledDarkPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.pow

class Wave2DomainLogicTest {

    @Test
    fun `ChartDeltaFormatter produces accessible non-color-only rank and play delta labels`() {
        val up = ChartDeltaFormatter.format(
            ChartEntryDto(rank = 5, artistName = "A", playCount = 20, prevRank = 8, rankDelta = 3, prevPlays = 12, playDelta = 8),
            "7d",
        )
        assertEquals(ChartDeltaKind.UP, up.kind)
        assertEquals("↑ 3", up.badgeText)
        assertEquals("+8 plays", up.playDeltaText)
        assertTrue(up.accessibilityDescription.contains("Up 3 places, from 8 to 5"))

        val down = ChartDeltaFormatter.format(
            ChartEntryDto(rank = 6, artistName = "B", playCount = 10, prevRank = 3, rankDelta = -3, prevPlays = 14, playDelta = -4),
            "30d",
        )
        assertEquals(ChartDeltaKind.DOWN, down.kind)
        assertEquals("↓ 3", down.badgeText)
        assertEquals("-4 plays", down.playDeltaText)

        val newlyRanked = ChartDeltaFormatter.format(
            ChartEntryDto(rank = 2, artistName = "C", playCount = 7, prevRank = null, rankDelta = null, isNew = true),
            "7d",
        )
        assertEquals(ChartDeltaKind.NEW, newlyRanked.kind)
        assertEquals("NEW", newlyRanked.badgeText)

        val unchanged = ChartDeltaFormatter.format(
            ChartEntryDto(rank = 1, artistName = "D", playCount = 30, prevRank = 1, rankDelta = 0, prevPlays = 30, playDelta = 0),
            "7d",
        )
        assertEquals(ChartDeltaKind.UNCHANGED, unchanged.kind)
        assertEquals("0 No change", unchanged.badgeText)
        assertEquals("No play-count change", unchanged.playDeltaText)
    }

    @Test
    fun `HistoryFilterHelper filters by local date bounds and query accurately`() {
        val dec27 = LocalDate.of(2026, 12, 27)
        val (start, endExcl) = HistoryFilterHelper.dayBoundsEpochSec(dec27, ZoneOffset.UTC)
        val items = listOf(
            MobileListenDto(id = "1", track = "Roygbiv", artist = "Boards of Canada", album = "MHTRTC", listenedAt = "2026-12-27T12:00:00Z"),
            MobileListenDto(id = "2", track = "Clipper", artist = "Autechre", album = "Tri Repetae", listenedAt = "2026-12-28T00:00:00Z"),
            MobileListenDto(id = "3", track = "Olson", artist = "Boards of Canada", album = "MHTRTC", listenedAt = "2026-12-26T23:59:59Z"),
        )

        val dayFiltered = HistoryFilterHelper.filterListens(items, "", start, endExcl)
        assertEquals(listOf("1"), dayFiltered.map { it.id })

        val queryFiltered = HistoryFilterHelper.filterListens(items, "boards")
        assertEquals(listOf("1", "3"), queryFiltered.map { it.id })
    }

    @Test
    fun `WCAG 2_2 contrast floors pass on Nocturnal, OLED Dark, and Light palettes`() {
        fun checkPalette(name: String, p: FediColorPalette) {
            assertTrue("$name ink on canvas", contrastRatio(p.ink, p.bg) >= 4.5)
            assertTrue("$name ink on surface", contrastRatio(p.ink, p.surface) >= 4.5)
            assertTrue("$name muted on raised", contrastRatio(p.muted, p.surfaceRaised) >= 4.5)
            assertTrue("$name accent on surface", contrastRatio(p.accent, p.surface) >= 4.5)
            assertTrue("$name accentInk on accent", contrastRatio(p.accentInk, p.accent) >= 4.5)
            assertTrue("$name danger on surface", contrastRatio(p.danger, p.surface) >= 4.5)
            assertTrue("$name controlBorder on raised", contrastRatio(p.controlBorder, p.surfaceRaised) >= 3.0)
        }
        checkPalette("Nocturnal", NocturnalPalette)
        checkPalette("OLED", OledDarkPalette)
        checkPalette("Light", LightPalette)
    }

    private fun contrastRatio(fg: Color, bg: Color): Double {
        val l1 = relativeLuminance(fg)
        val l2 = relativeLuminance(bg)
        val lighter = maxOf(l1, l2)
        val darker = minOf(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun relativeLuminance(c: Color): Double {
        fun linearize(channel: Float): Double {
            val v = channel.toDouble()
            return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * linearize(c.red) + 0.7152 * linearize(c.green) + 0.0722 * linearize(c.blue)
    }
}
