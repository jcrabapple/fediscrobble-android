package app.fediscrobble.android.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.fediscrobble.android.data.remote.ActorActivityResponse
import app.fediscrobble.android.data.remote.ActorChartsResponse
import app.fediscrobble.android.data.remote.ActorReportResponse
import app.fediscrobble.android.data.remote.ActorTagCloudResponse
import app.fediscrobble.android.data.remote.TagDetailResponse
import app.fediscrobble.android.ui.ChartDeltaFormatter
import app.fediscrobble.android.ui.ChartDeltaKind
import app.fediscrobble.android.ui.components.VinylSleeveArt
import app.fediscrobble.android.ui.theme.FediColors

data class ChartsUiState(
    val secondaryTab: Int = 0, // 0=Rankings, 1=Activity, 2=Tags
    val period: String = "7d",
    val category: String = "artists",
    val chartsLoading: Boolean = false,
    val charts: ActorChartsResponse? = null,
    val chartsError: String? = null,
    val activityLoading: Boolean = false,
    val activity: ActorActivityResponse? = null,
    val activityError: String? = null,
    val reportPeriod: String = "week", // "week" | "month" | "year"
    val reportLoading: Boolean = false,
    val report: ActorReportResponse? = null,
    val reportError: String? = null,
    val tagCloudLoading: Boolean = false,
    val tagCloud: ActorTagCloudResponse? = null,
    val selectedTag: String? = null,
    val tagDetailLoading: Boolean = false,
    val tagDetail: TagDetailResponse? = null,
    val tagError: String? = null,
)

private val PERIOD_OPTIONS = listOf(
    "7d" to "7 days",
    "30d" to "30 days",
    "90d" to "90 days",
    "180d" to "6 months",
    "1y" to "This year",
    "all" to "All time",
)

private val DAY_NAMES = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChartsScreen(
    state: ChartsUiState,
    onSelectSecondaryTab: (Int) -> Unit,
    onSelectPeriod: (String) -> Unit,
    onSelectCategory: (String) -> Unit,
    onLoadPage: (Int) -> Unit,
    onSelectReportPeriod: (String) -> Unit,
    onOpenCollage: () -> Unit,
    onOpenEntity: (EntityLookupTarget) -> Unit,
    onSelectTag: (String) -> Unit,
    onClearSelectedTag: () -> Unit,
    onRefreshCurrent: () -> Unit,
    listState: LazyListState = rememberLazyListState(),
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(Unit) {
        if (state.charts == null && !state.chartsLoading) {
            onRefreshCurrent()
        }
    }

    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TabRow(
            selectedTabIndex = state.secondaryTab,
            containerColor = FediColors.Surface,
            contentColor = FediColors.Accent,
            indicator = { tabPositions ->
                if (state.secondaryTab in tabPositions.indices) {
                    TabRowDefaults.SecondaryIndicator(
                        modifier = Modifier.tabIndicatorOffset(tabPositions[state.secondaryTab]),
                        color = FediColors.Accent,
                    )
                }
            },
            divider = { HorizontalDivider(color = FediColors.Line) },
            modifier = Modifier.widthIn(max = 720.dp),
        ) {
            listOf("Rankings", "Activity", "Tags").forEachIndexed { idx, label ->
                Tab(
                    selected = state.secondaryTab == idx,
                    onClick = { onSelectSecondaryTab(idx) },
                    text = { Text(label) },
                    selectedContentColor = FediColors.Accent,
                    unselectedContentColor = FediColors.Muted,
                    modifier = Modifier.heightIn(min = 48.dp),
                )
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (state.secondaryTab != 2) {
                item("period_selector") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for ((key, label) in PERIOD_OPTIONS) {
                            FilterChip(
                                selected = state.period == key,
                                onClick = { onSelectPeriod(key) },
                                label = { Text(label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = FediColors.AccentContainer,
                                    selectedLabelColor = FediColors.Accent,
                                ),
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                        }
                    }
                }
            }

            when (state.secondaryTab) {
                0 -> {
                    item("rankings_header") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                listOf("artists" to "Artists", "albums" to "Albums", "tracks" to "Tracks").forEach { (cat, label) ->
                                    FilterChip(
                                        selected = state.category == cat,
                                        onClick = { onSelectCategory(cat) },
                                        label = { Text(label) },
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = onOpenCollage,
                                shape = FediColors.ControlShape,
                                border = BorderStroke(1.dp, FediColors.ControlBorder),
                                modifier = Modifier
                                    .padding(start = 8.dp)
                                    .heightIn(min = 48.dp),
                            ) {
                                Icon(Icons.Rounded.GridView, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text("Collage", modifier = Modifier.padding(start = 6.dp))
                            }
                        }
                    }

                    if (!state.chartsError.isNullOrBlank()) {
                        item("charts_err") {
                            ChartErrorBanner(state.chartsError, onRetry = onRefreshCurrent)
                        }
                    } else if (state.chartsLoading && state.charts == null) {
                        item("charts_loading") {
                            Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = FediColors.Accent)
                            }
                        }
                    } else {
                        val isReloadingCharts = state.chartsLoading && state.charts != null
                        val contentAlpha = if (isReloadingCharts) 0.5f else 1f
                        val response = state.charts
                        val responseCategory = response?.category ?: state.category
                        val responsePeriod = response?.period ?: state.period
                        val items = response?.items.orEmpty()

                        if (isReloadingCharts) {
                            item("charts_refresh_progress") {
                                LinearProgressIndicator(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(4.dp)
                                        .semantics { contentDescription = "Loading charts" },
                                    color = FediColors.Accent,
                                    trackColor = FediColors.SurfaceRaised,
                                )
                            }
                        }

                        if (items.isEmpty()) {
                            item("charts_empty") {
                                Surface(
                                    shape = FediColors.PanelShape,
                                    color = FediColors.Surface,
                                    border = FediColors.PanelBorder,
                                    modifier = Modifier.alpha(contentAlpha),
                                ) {
                                    Text(
                                        text = "No chart entries for ${ChartDeltaFormatter.formatPeriodLabel(responsePeriod)} yet.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = FediColors.Muted,
                                        modifier = Modifier.padding(18.dp),
                                    )
                                }
                            }
                        } else {
                            items(items, key = { "${responseCategory}_${it.rank}_${it.artistName}_${it.albumName}_${it.trackName}" }) { item ->
                                val delta = ChartDeltaFormatter.format(item, responsePeriod)
                                val displayName = when (responseCategory) {
                                    "albums" -> item.albumName ?: item.artistName
                                    "tracks" -> item.trackName ?: item.artistName
                                    else -> item.artistName
                                }
                                val subLine = when (responseCategory) {
                                    "albums", "tracks" -> item.artistName
                                    else -> ""
                                }
                                Surface(
                                    shape = FediColors.PanelShape,
                                    color = FediColors.Surface,
                                    border = FediColors.PanelBorder,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .alpha(contentAlpha)
                                        .clickable(enabled = !state.chartsLoading) {
                                            val eType = when (responseCategory) {
                                                "albums" -> "album"
                                                "tracks" -> "track"
                                                else -> "artist"
                                            }
                                            onOpenEntity(
                                                EntityLookupTarget(
                                                    entityType = eType,
                                                    artist = item.artistName,
                                                    album = item.albumName,
                                                    track = item.trackName,
                                                )
                                            )
                                        },
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 60.dp)
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Text(
                                            text = "#${item.rank}",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = FediColors.Muted,
                                            modifier = Modifier.widthIn(min = 34.dp),
                                        )
                                        VinylSleeveArt(
                                            coverUrl = item.coverUrl,
                                            seed = "${item.artistName}:$displayName",
                                            size = 44.dp,
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = displayName,
                                                style = MaterialTheme.typography.bodyLarge,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            if (subLine.isNotBlank()) {
                                                Text(
                                                    text = subLine,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = FediColors.Muted,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                modifier = Modifier.padding(top = 2.dp),
                                            ) {
                                                Text(
                                                    text = "${item.playCount} plays",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = FediColors.Accent,
                                                )
                                                if (delta.playDeltaText.isNotBlank()) {
                                                    Text(
                                                        text = delta.playDeltaText,
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = FediColors.Muted,
                                                    )
                                                }
                                            }
                                        }
                                        if (responsePeriod != "all") {
                                            val deltaColor = when (delta.kind) {
                                                ChartDeltaKind.UP -> FediColors.Accent
                                                ChartDeltaKind.DOWN -> FediColors.Warm
                                                ChartDeltaKind.NEW -> FediColors.Gold
                                                else -> FediColors.Muted
                                            }
                                            Surface(
                                                shape = RoundedCornerShape(999.dp),
                                                color = FediColors.SurfaceRaised,
                                                border = FediColors.PanelBorder,
                                                modifier = Modifier.semantics {
                                                    contentDescription = delta.accessibilityDescription
                                                },
                                            ) {
                                                Text(
                                                    text = delta.badgeText,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = deltaColor,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            response?.let { ch ->
                                if (ch.totalPages > 1) {
                                    item("charts_pagination") {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            OutlinedButton(
                                                onClick = { onLoadPage(ch.page - 1) },
                                                enabled = !state.chartsLoading && ch.page > 1,
                                                modifier = Modifier.heightIn(min = 48.dp),
                                            ) { Text("Previous") }
                                            Text("Page ${ch.page} of ${ch.totalPages}", style = MaterialTheme.typography.bodySmall, color = FediColors.Muted)
                                            OutlinedButton(
                                                onClick = { onLoadPage(ch.page + 1) },
                                                enabled = !state.chartsLoading && ch.page < ch.totalPages,
                                                modifier = Modifier.heightIn(min = 48.dp),
                                            ) { Text("Next") }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> {
                    if (!state.activityError.isNullOrBlank()) {
                        item("act_err") { ChartErrorBanner(state.activityError, onRetry = onRefreshCurrent) }
                    } else if (state.activityLoading && state.activity == null) {
                        item("act_loading") {
                            Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = FediColors.Accent)
                            }
                        }
                    } else {
                        val isReloadingActivity = state.activityLoading && state.activity != null
                        val activityAlpha = if (isReloadingActivity) 0.5f else 1f
                        if (isReloadingActivity) {
                            item("act_refresh_progress") {
                                LinearProgressIndicator(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(4.dp)
                                        .semantics { contentDescription = "Loading activity" },
                                    color = FediColors.Accent,
                                    trackColor = FediColors.SurfaceRaised,
                                )
                            }
                        }
                        state.activity?.let { act ->
                            item("act_discovery") {
                                Surface(
                                    shape = FediColors.PanelShape,
                                    color = FediColors.Surface,
                                    border = FediColors.PanelBorder,
                                    modifier = Modifier.alpha(activityAlpha),
                                ) {
                                    Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text("Discovery & volume", style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            text = "${act.totalScrobbles} scrobbles · ${act.discovery.newArtists} new artists (${act.discovery.artistDiscoveryPct}% discovery) · ${act.discovery.newAlbums} new albums · ${act.discovery.newTracks} new tracks",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = FediColors.Muted,
                                        )
                                    }
                                }
                            }

                            if (act.timeline.isNotEmpty()) {
                                item("act_timeline") {
                                    var showTimelineValues by remember { mutableStateOf(false) }
                                    val accentColor = FediColors.Accent
                                    val maxCount = act.timeline.maxOfOrNull { it.count }?.coerceAtLeast(1) ?: 1
                                    val bars = act.timeline.takeLast(31)
                                    val timelineDescription = "Listening timeline from ${act.timeline.first().label} to ${act.timeline.last().label}, peak $maxCount plays, ${act.totalScrobbles} total scrobbles"
                                    Surface(
                                        shape = FediColors.PanelShape,
                                        color = FediColors.Surface,
                                        border = FediColors.PanelBorder,
                                        modifier = Modifier.alpha(activityAlpha),
                                    ) {
                                        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text("Listening timeline", style = MaterialTheme.typography.titleMedium)
                                                TextButton(
                                                    onClick = { showTimelineValues = !showTimelineValues },
                                                    modifier = Modifier.heightIn(min = 48.dp),
                                                ) {
                                                    Text(if (showTimelineValues) "Hide values" else "Show values")
                                                }
                                            }
                                            Canvas(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(110.dp)
                                                    .semantics { contentDescription = timelineDescription }
                                            ) {
                                                val slotW = size.width / bars.size.coerceAtLeast(1)
                                                val barW = (slotW * 0.68f).coerceAtLeast(2f)
                                                bars.forEachIndexed { idx, bucket ->
                                                    val h = (bucket.count.toFloat() / maxCount.toFloat()) * size.height
                                                    drawRect(
                                                        color = accentColor,
                                                        topLeft = Offset(idx * slotW + (slotW - barW) / 2f, size.height - h),
                                                        size = Size(barW, h.coerceAtLeast(2f)),
                                                    )
                                                }
                                            }
                                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                Text(act.timeline.first().label, style = MaterialTheme.typography.labelMedium, color = FediColors.Muted)
                                                Text("Peak ${maxCount} plays", style = MaterialTheme.typography.labelMedium, color = FediColors.Accent)
                                                Text(act.timeline.last().label, style = MaterialTheme.typography.labelMedium, color = FediColors.Muted)
                                            }
                                            if (showTimelineValues) {
                                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    bars.forEach { bucket ->
                                                        Row(
                                                            modifier = Modifier.fillMaxWidth(),
                                                            horizontalArrangement = Arrangement.SpaceBetween,
                                                        ) {
                                                            Text(bucket.label, style = MaterialTheme.typography.bodySmall, color = FediColors.Muted)
                                                            Text("${bucket.count} plays", style = MaterialTheme.typography.bodySmall, color = FediColors.Ink)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (act.hourOfDay.size == 24) {
                                item("act_clock") {
                                    val maxHour = act.hourOfDay.maxOrNull()?.coerceAtLeast(1) ?: 1
                                    Surface(
                                        shape = FediColors.PanelShape,
                                        color = FediColors.Surface,
                                        border = FediColors.PanelBorder,
                                        modifier = Modifier.alpha(activityAlpha),
                                    ) {
                                        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text("Hourly listening (local time)", style = MaterialTheme.typography.titleMedium)
                                            for (hour in 0..23) {
                                                val count = act.hourOfDay[hour]
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                ) {
                                                    Text("%02d:00".format(hour), style = MaterialTheme.typography.labelMedium, color = FediColors.Muted, modifier = Modifier.widthIn(min = 42.dp))
                                                    Box(modifier = Modifier.weight(1f).height(8.dp).background(FediColors.SurfaceRaised, RoundedCornerShape(4.dp))) {
                                                        val frac = (count.toFloat() / maxHour.toFloat()).coerceIn(0f, 1f)
                                                        if (frac > 0f) {
                                                            Box(modifier = Modifier.fillMaxWidth(frac).height(8.dp).background(FediColors.Warm, RoundedCornerShape(4.dp)))
                                                        }
                                                    }
                                                    Text(count.toString(), style = MaterialTheme.typography.labelMedium, color = FediColors.Ink, modifier = Modifier.widthIn(min = 28.dp))
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (act.dayOfWeek.size == 7) {
                                item("act_dow") {
                                    val maxDow = act.dayOfWeek.maxOrNull()?.coerceAtLeast(1) ?: 1
                                    Surface(
                                        shape = FediColors.PanelShape,
                                        color = FediColors.Surface,
                                        border = FediColors.PanelBorder,
                                        modifier = Modifier.alpha(activityAlpha),
                                    ) {
                                        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text("Day of week (local time)", style = MaterialTheme.typography.titleMedium)
                                            for (dow in 0..6) {
                                                val count = act.dayOfWeek[dow]
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                ) {
                                                    Text(DAY_NAMES[dow], style = MaterialTheme.typography.labelMedium, color = FediColors.Muted, modifier = Modifier.widthIn(min = 36.dp))
                                                    Box(modifier = Modifier.weight(1f).height(8.dp).background(FediColors.SurfaceRaised, RoundedCornerShape(4.dp))) {
                                                        val frac = (count.toFloat() / maxDow.toFloat()).coerceIn(0f, 1f)
                                                        if (frac > 0f) {
                                                            Box(modifier = Modifier.fillMaxWidth(frac).height(8.dp).background(FediColors.Accent, RoundedCornerShape(4.dp)))
                                                        }
                                                    }
                                                    Text(count.toString(), style = MaterialTheme.typography.labelMedium, color = FediColors.Ink, modifier = Modifier.widthIn(min = 28.dp))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Periodic report summary (PC-5: peak_hour_local / peak_day_of_week_local)
                    item("report_card") {
                        ReportSummaryCard(
                            period = state.reportPeriod,
                            loading = state.reportLoading,
                            report = state.report,
                            error = state.reportError,
                            onSelectReportPeriod = onSelectReportPeriod,
                        )
                    }
                }

                else -> {
                    if (!state.tagError.isNullOrBlank()) {
                        item("tag_err") { ChartErrorBanner(state.tagError, onRetry = onRefreshCurrent) }
                    } else if (state.tagCloudLoading && state.tagCloud == null) {
                        item("tag_loading") {
                            Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = FediColors.Accent)
                            }
                        }
                    } else {
                        val isReloadingTags = state.tagCloudLoading && state.tagCloud != null
                        val tagsAlpha = if (isReloadingTags) 0.5f else 1f
                        if (isReloadingTags) {
                            item("tag_refresh_progress") {
                                LinearProgressIndicator(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(4.dp)
                                        .semantics { contentDescription = "Loading tags" },
                                    color = FediColors.Accent,
                                    trackColor = FediColors.SurfaceRaised,
                                )
                            }
                        }
                        val tags = state.tagCloud?.tags.orEmpty().sortedBy { it.tag.lowercase() }
                        if (tags.isEmpty()) {
                            item("tag_empty") {
                                Surface(
                                    shape = FediColors.PanelShape,
                                    color = FediColors.Surface,
                                    border = FediColors.PanelBorder,
                                    modifier = Modifier.alpha(tagsAlpha),
                                ) {
                                    Text(
                                        text = "No personal tags yet. Open any track, album, or artist to tag your library.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = FediColors.Muted,
                                        modifier = Modifier.padding(18.dp),
                                    )
                                }
                            }
                        } else {
                            item("tag_cloud_box") {
                                Surface(
                                    shape = FediColors.PanelShape,
                                    color = FediColors.Surface,
                                    border = FediColors.PanelBorder,
                                    modifier = Modifier.alpha(tagsAlpha),
                                ) {
                                    Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Text("Your tag cloud (${tags.size})", style = MaterialTheme.typography.titleMedium)
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            for (t in tags) {
                                                val fontSp = (13f + (t.weight.toFloat().coerceIn(0f, 1f) * 9f)).sp
                                                val isSel = state.selectedTag == t.tag
                                                Surface(
                                                    shape = RoundedCornerShape(999.dp),
                                                    color = if (isSel) FediColors.AccentContainer else FediColors.SurfaceRaised,
                                                    border = BorderStroke(1.dp, if (isSel) FediColors.Accent else FediColors.ControlBorder),
                                                    modifier = Modifier
                                                        .heightIn(min = 48.dp)
                                                        .clickable(enabled = !isReloadingTags) {
                                                            if (isSel) onClearSelectedTag() else onSelectTag(t.tag)
                                                        }
                                                        .semantics {
                                                            contentDescription = "${t.tag}, ${t.count} tagged items"
                                                        },
                                                ) {
                                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                                                        Text(
                                                            text = "${t.tag} (${t.count})",
                                                            fontSize = fontSp,
                                                            color = if (isSel) FediColors.Accent else FediColors.Ink,
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (state.selectedTag != null) {
                                if (state.tagDetailLoading) {
                                    item("tag_detail_loading") {
                                        Box(modifier = Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                                            CircularProgressIndicator(color = FediColors.Accent)
                                        }
                                    }
                                } else {
                                    state.tagDetail?.let { detail ->
                                        item("tag_detail_hdr") {
                                            Text(
                                                "Entities tagged #${detail.tag} (${detail.totalCount})",
                                                style = MaterialTheme.typography.titleMedium,
                                                modifier = Modifier.alpha(tagsAlpha),
                                            )
                                        }
                                        items(detail.items, key = { "${it.entityType}_${it.artist}_${it.name}" }) { item ->
                                            Surface(
                                                shape = FediColors.PanelShape,
                                                color = FediColors.Surface,
                                                border = FediColors.PanelBorder,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .alpha(tagsAlpha)
                                                    .clickable(enabled = !isReloadingTags) {
                                                        onOpenEntity(
                                                            EntityLookupTarget(
                                                                entityType = item.entityType,
                                                                artist = item.artist,
                                                                album = if (item.entityType == "album") item.name else null,
                                                                track = if (item.entityType == "track") item.name else null,
                                                            )
                                                        )
                                                    },
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(12.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                ) {
                                                    VinylSleeveArt(coverUrl = item.coverUrl, seed = "${item.artist}:${item.name}", size = 40.dp)
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(item.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                        Text("${item.entityType.replaceFirstChar { it.uppercase() }} · ${item.artist}", style = MaterialTheme.typography.bodySmall, color = FediColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReportSummaryCard(
    period: String,
    loading: Boolean,
    report: ActorReportResponse?,
    error: String?,
    onSelectReportPeriod: (String) -> Unit,
) {
    Surface(shape = FediColors.PanelShape, color = FediColors.Surface, border = FediColors.WarmPanelBorder) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Listening report insert", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("week" to "Week", "month" to "Month", "year" to "Year").forEach { (p, label) ->
                    FilterChip(
                        selected = period == p,
                        onClick = { onSelectReportPeriod(p) },
                        label = { Text(label) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }
            if (loading) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = FediColors.Accent)
            } else if (!error.isNullOrBlank()) {
                Text(error, style = MaterialTheme.typography.bodySmall, color = FediColors.Warm)
            } else if (report != null) {
                Text(
                    text = "${report.ref}: ${report.totalScrobbles} plays (${report.activeDays} active days, longest streak ${report.longestStreakDays}d)",
                    style = MaterialTheme.typography.bodyMedium,
                )
                val peakHour = report.peakHourLocal
                val peakDow = report.peakDayOfWeekLocal
                if (peakHour != null && peakDow != null && peakDow in DAY_NAMES.indices) {
                    Text(
                        text = "Peak local rhythm: ${DAY_NAMES[peakDow]} at %02d:00 (UTC%+d:%02d)".format(
                            peakHour,
                            report.tzOffsetMinutes / 60,
                            kotlin.math.abs(report.tzOffsetMinutes % 60),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = FediColors.Accent,
                    )
                }
                report.topArtists.firstOrNull()?.let { a ->
                    Text("Top artist: ${a.artist} (${a.plays} plays)", style = MaterialTheme.typography.bodySmall, color = FediColors.Muted)
                }
            }
        }
    }
}

@Composable
private fun ChartErrorBanner(message: String, onRetry: () -> Unit) {
    Surface(
        shape = FediColors.ControlShape,
        color = FediColors.DangerContainer,
        border = BorderStroke(1.dp, FediColors.Danger.copy(alpha = 0.5f)),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(message, style = MaterialTheme.typography.bodySmall, color = FediColors.Danger, modifier = Modifier.weight(1f))
            TextButton(onClick = onRetry, modifier = Modifier.heightIn(min = 48.dp)) { Text("Retry") }
        }
    }
}
