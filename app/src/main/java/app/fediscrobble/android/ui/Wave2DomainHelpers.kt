package app.fediscrobble.android.ui

import app.fediscrobble.android.data.remote.ChartEntryDto
import app.fediscrobble.android.data.remote.MobileListenDto
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

enum class ChartDeltaKind {
    UP,
    DOWN,
    UNCHANGED,
    NEW,
    UNAVAILABLE,
}

data class FormattedChartDelta(
    val badgeText: String,
    val playDeltaText: String,
    val accessibilityDescription: String,
    val kind: ChartDeltaKind,
)

object ChartDeltaFormatter {
    fun formatPeriodLabel(period: String): String = when (period) {
        "7d" -> "7 days"
        "30d" -> "30 days"
        "90d" -> "90 days"
        "180d" -> "6 months"
        "1y" -> "This year"
        else -> "All time"
    }

    fun format(entry: ChartEntryDto, period: String): FormattedChartDelta {
        val periodLabel = formatPeriodLabel(period)
        if (period == "all") {
            return FormattedChartDelta(
                badgeText = "—",
                playDeltaText = "",
                accessibilityDescription = "All-time chart rank ${entry.rank}, ${entry.playCount} plays.",
                kind = ChartDeltaKind.UNAVAILABLE,
            )
        }

        val playDelta = entry.playDelta
        val playDeltaText = when {
            entry.isNew && entry.playCount > 0 -> "+${entry.playCount} plays"
            playDelta > 0 -> "+$playDelta plays"
            playDelta < 0 -> "$playDelta plays"
            else -> "No play-count change"
        }

        val prevRank = entry.prevRank
        val delta = entry.rankDelta
        return when {
            entry.isNew -> FormattedChartDelta(
                badgeText = "NEW",
                playDeltaText = playDeltaText,
                accessibilityDescription = "New in this chart. Not ranked in the previous $periodLabel. $playDeltaText.",
                kind = ChartDeltaKind.NEW,
            )
            prevRank == null || delta == null -> FormattedChartDelta(
                badgeText = "N/A",
                playDeltaText = playDeltaText,
                accessibilityDescription = "No previous-period rank available.",
                kind = ChartDeltaKind.UNAVAILABLE,
            )
            delta > 0 -> FormattedChartDelta(
                badgeText = "↑ $delta",
                playDeltaText = playDeltaText,
                accessibilityDescription = "Up $delta places, from $prevRank to ${entry.rank}, compared with the previous $periodLabel. $playDeltaText.",
                kind = ChartDeltaKind.UP,
            )
            delta < 0 -> {
                val places = -delta
                FormattedChartDelta(
                    badgeText = "↓ $places",
                    playDeltaText = playDeltaText,
                    accessibilityDescription = "Down $places places, from $prevRank to ${entry.rank}, compared with the previous $periodLabel. $playDeltaText.",
                    kind = ChartDeltaKind.DOWN,
                )
            }
            else -> FormattedChartDelta(
                badgeText = "0 No change",
                playDeltaText = playDeltaText,
                accessibilityDescription = "No rank change from the previous $periodLabel. $playDeltaText.",
                kind = ChartDeltaKind.UNCHANGED,
            )
        }
    }
}

object HistoryFilterHelper {
    /**
     * Returns inclusive [startEpochSec, endExclusiveEpochSec] for a local calendar day.
     */
    fun dayBoundsEpochSec(
        date: LocalDate,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Pair<Long, Long> {
        val start = date.atStartOfDay(zoneId).toEpochSecond()
        val endExclusive = date.plusDays(1).atStartOfDay(zoneId).toEpochSecond()
        return start to endExclusive
    }

    /**
     * Returns inclusive [startEpochSec, endExclusiveEpochSec] for a local calendar month.
     */
    fun monthBoundsEpochSec(
        year: Int,
        month: Int,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Pair<Long, Long> {
        val first = LocalDate.of(year, month.coerceIn(1, 12), 1)
        val start = first.atStartOfDay(zoneId).toEpochSecond()
        val endExclusive = first.plusMonths(1).atStartOfDay(zoneId).toEpochSecond()
        return start to endExclusive
    }

    fun filterListens(
        items: List<MobileListenDto>,
        query: String,
        minEpochSec: Long? = null,
        maxExclusiveEpochSec: Long? = null,
    ): List<MobileListenDto> {
        val cleanQ = query.trim().lowercase()
        return items.filter { item ->
            val matchesQuery = if (cleanQ.isEmpty()) {
                true
            } else {
                item.track.lowercase().contains(cleanQ) ||
                    item.artist.lowercase().contains(cleanQ) ||
                    (item.album?.lowercase()?.contains(cleanQ) == true)
            }
            if (!matchesQuery) return@filter false
            if (minEpochSec != null || maxExclusiveEpochSec != null) {
                val sec = runCatching { Instant.parse(item.listenedAt).epochSecond }.getOrNull()
                    ?: return@filter false
                if (minEpochSec != null && sec < minEpochSec) return@filter false
                if (maxExclusiveEpochSec != null && sec >= maxExclusiveEpochSec) return@filter false
            }
            true
        }
    }
}
