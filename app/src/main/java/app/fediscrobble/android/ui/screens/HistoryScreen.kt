package app.fediscrobble.android.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.fediscrobble.android.data.remote.CalendarMonthDto
import app.fediscrobble.android.data.remote.MobileListenDto
import app.fediscrobble.android.ui.HistoryFilterHelper
import app.fediscrobble.android.ui.components.ShareSpinDialog
import app.fediscrobble.android.ui.components.VinylSleeveArt
import app.fediscrobble.android.ui.theme.FediColors
import java.time.Instant
import java.time.Month
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

data class HistoryUiState(
    val items: List<MobileListenDto> = emptyList(),
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val hasMore: Boolean = false,
    val nextOffset: Int = 0,
    val nextMaxTs: Long? = null,
    val total: Int? = null,
    val filterQuery: String = "",
    val jumpLabel: String? = null,
    val jumpMinEpochSec: Long? = null,
    val jumpMaxExclusiveEpochSec: Long? = null,
    val calendarMonths: List<CalendarMonthDto> = emptyList(),
    val error: String? = null,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    state: HistoryUiState,
    onBack: () -> Unit,
    onLoadInitial: () -> Unit,
    onLoadMore: () -> Unit,
    onQueryChanged: (String) -> Unit,
    onJumpToDateUtcMillis: (Long) -> Unit,
    onJumpToMonth: (Int, Int) -> Unit,
    onClearDateFilter: () -> Unit,
    onOpenInfo: (MobileListenDto) -> Unit,
    onToggleLove: (MobileListenDto) -> Unit,
    onEditSpin: (MobileListenDto, artist: String, track: String, album: String) -> Unit,
    onShareSpin: (MobileListenDto) -> Unit,
    onDeleteSpin: (MobileListenDto) -> Unit,
    instanceDomain: String = "",
    onShareSpinWithOptions: ((MobileListenDto, comment: String, postToMastodon: Boolean, mastodonMode: String) -> Unit)? = null,
    onEditSpinExtended: ((MobileListenDto, artist: String, track: String, album: String, albumArtist: String, rememberRule: Boolean, applyToMatching: Boolean) -> Unit)? = null,
    modifier: Modifier = Modifier,
    onRetry: () -> Unit = onLoadInitial,
) {
    var showDatePicker by remember { mutableStateOf(false) }
    var editCandidateId by rememberSaveable { mutableStateOf<String?>(null) }
    var shareCandidate by remember { mutableStateOf<MobileListenDto?>(null) }
    var deleteCandidate by remember { mutableStateOf<MobileListenDto?>(null) }

    LaunchedEffect(Unit) {
        if (state.items.isEmpty() && !state.loading) {
            onLoadInitial()
        }
    }

    val visibleItems = remember(state.items, state.filterQuery, state.jumpMinEpochSec, state.jumpMaxExclusiveEpochSec) {
        HistoryFilterHelper.filterListens(
            items = state.items,
            query = state.filterQuery,
            minEpochSec = state.jumpMinEpochSec,
            maxExclusiveEpochSec = state.jumpMaxExclusiveEpochSec,
        )
    }

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text("Scrobble history", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showDatePicker = true },
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CalendarMonth,
                            contentDescription = "Jump to date",
                            tint = FediColors.Accent,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = FediColors.Bg.copy(alpha = 0.94f),
                    titleContentColor = FediColors.Ink,
                    navigationIconContentColor = FediColors.Ink,
                ),
            )
        },
        modifier = modifier,
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item("filter_bar") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = state.filterQuery,
                            onValueChange = onQueryChanged,
                            placeholder = { Text("Search history by track, artist, or album…") },
                            singleLine = true,
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = FediColors.Muted) },
                            trailingIcon = {
                                if (state.filterQuery.isNotEmpty()) {
                                    IconButton(onClick = { onQueryChanged("") }, modifier = Modifier.size(48.dp)) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Clear filter", tint = FediColors.Muted)
                                    }
                                }
                            },
                            colors = fediTextFieldColors(),
                            modifier = Modifier.fillMaxWidth(),
                        )

                        if (state.jumpLabel != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Jumped to: ${state.jumpLabel}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = FediColors.Accent,
                                )
                                TextButton(
                                    onClick = onClearDateFilter,
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) {
                                    Text("Clear jump")
                                }
                            }
                        }

                        if (state.calendarMonths.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                for (cm in state.calendarMonths.take(24)) {
                                    val mName = Month.of(cm.month.coerceIn(1, 12))
                                        .getDisplayName(TextStyle.SHORT, Locale.getDefault())
                                    val label = "$mName ${cm.year} (${cm.count})"
                                    FilterChip(
                                        selected = state.jumpLabel == "$mName ${cm.year}",
                                        onClick = { onJumpToMonth(cm.year, cm.month) },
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
                }

                if (state.loading && visibleItems.isNotEmpty()) {
                    item("history_refresh_progress") {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .semantics { contentDescription = "Loading scrobble history" },
                            color = FediColors.Accent,
                            trackColor = FediColors.SurfaceRaised,
                        )
                    }
                }

                if (!state.error.isNullOrBlank()) {
                    item("history_err") {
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
                                Text(state.error, style = MaterialTheme.typography.bodySmall, color = FediColors.Danger, modifier = Modifier.weight(1f))
                                TextButton(onClick = onRetry, modifier = Modifier.heightIn(min = 48.dp)) {
                                    Text("Retry")
                                }
                            }
                        }
                    }
                }

                if (state.loading && visibleItems.isEmpty()) {
                    item("history_loading") {
                        Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = FediColors.Accent)
                        }
                    }
                } else if (visibleItems.isEmpty()) {
                    item("history_empty") {
                        Surface(
                            shape = FediColors.PanelShape,
                            color = FediColors.Surface,
                            border = FediColors.PanelBorder,
                        ) {
                            Text(
                                text = "No plays found for this date or filter.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = FediColors.Muted,
                                modifier = Modifier.padding(18.dp),
                            )
                        }
                    }
                } else {
                    items(visibleItems, key = { "${it.id}_${it.listenedAt}" }) { item ->
                        HistoryRowCard(
                            item = item,
                            enabled = !state.loading,
                            onInfo = { onOpenInfo(item) },
                            onToggleLove = { onToggleLove(item) },
                            onEdit = { editCandidateId = item.id },
                            onShare = {
                                if (onShareSpinWithOptions != null) {
                                    shareCandidate = item
                                } else {
                                    onShareSpin(item)
                                }
                            },
                            onDelete = { deleteCandidate = item },
                        )
                    }

                    if (state.hasMore) {
                        item("load_more") {
                            OutlinedButton(
                                onClick = onLoadMore,
                                enabled = !state.loading && !state.loadingMore,
                                border = BorderStroke(1.dp, FediColors.ControlBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp),
                            ) {
                                if (state.loadingMore) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = FediColors.Accent)
                                } else {
                                    Text("Load older plays")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        val pickerState = rememberDatePickerState()
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val ms = pickerState.selectedDateMillis
                        showDatePicker = false
                        if (ms != null) {
                            onJumpToDateUtcMillis(ms)
                        }
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Jump")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Cancel")
                }
            },
        ) {
            DatePicker(state = pickerState)
        }
    }

    val editCandidate = editCandidateId?.let { id -> state.items.firstOrNull { it.id == id } }
    editCandidate?.let { cand ->
        app.fediscrobble.android.ui.components.FixTagDialog(
            initialArtist = cand.artist,
            initialTrack = cand.track,
            initialAlbum = cand.album.orEmpty(),
            initialAlbumArtist = if (onEditSpinExtended != null) cand.albumArtist.orEmpty() else null,
            title = "Edit scrobble tags",
            subtitle = "Updates this scrobble on your FediScrobble server.",
            maxFieldLength = app.fediscrobble.android.scrobble.TagRuleEngine.MAX_FIELD_LENGTH,
            showRememberOption = onEditSpinExtended != null,
            showApplyToMatchingOption = onEditSpinExtended != null,
            onDismiss = { editCandidateId = null },
            onSave = { artist, track, album, _ ->
                onEditSpin(cand, artist, track, album)
                editCandidateId = null
            },
            onSaveExtended = if (onEditSpinExtended != null) {
                { artist, track, album, albumArtist, rememberRule, applyToMatching ->
                    onEditSpinExtended(cand, artist, track, album, albumArtist, rememberRule, applyToMatching)
                    editCandidateId = null
                }
            } else null,
        )
    }

    shareCandidate?.let { cand ->
        ShareSpinDialog(
            artist = cand.artist,
            track = cand.track,
            instanceDomain = instanceDomain,
            onDismiss = { shareCandidate = null },
            onConfirm = { comment, postToMastodon, mastodonMode ->
                if (onShareSpinWithOptions != null) {
                    onShareSpinWithOptions(cand, comment, postToMastodon, mastodonMode)
                } else {
                    onShareSpin(cand)
                }
                shareCandidate = null
            },
        )
    }

    deleteCandidate?.let { cand ->
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            containerColor = FediColors.Surface,
            title = { Text("Delete scrobble?") },
            text = {
                Text("Remove \"${cand.track}\" by ${cand.artist} from your history?", color = FediColors.Muted)
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteSpin(cand)
                        deleteCandidate = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = FediColors.Danger, contentColor = FediColors.OnDanger),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidate = null }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun HistoryRowCard(
    item: MobileListenDto,
    enabled: Boolean,
    onInfo: () -> Unit,
    onToggleLove: () -> Unit,
    onEdit: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val dateText = remember(item.listenedAt) {
        runCatching {
            val inst = Instant.parse(item.listenedAt)
            DateTimeFormatter.ofPattern("MMM d, yyyy · HH:mm").withZone(ZoneId.systemDefault()).format(inst)
        }.getOrDefault(item.listenedAt)
    }

    Surface(
        shape = FediColors.PanelShape,
        color = FediColors.Surface,
        border = FediColors.PanelBorder,
        modifier = Modifier
            .alpha(if (enabled) 1f else 0.5f)
            .clickable(enabled = enabled, onClick = onInfo),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            VinylSleeveArt(
                coverUrl = item.coverUrl,
                seed = "${item.artist}:${item.album ?: item.track}",
                size = 48.dp,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.track,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = buildString {
                        append(item.artist)
                        if (!item.album.isNullOrBlank()) {
                            append(" · ")
                            append(item.album)
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = FediColors.Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (item.visibility != "public") "$dateText · ${item.visibility}" else dateText,
                    style = MaterialTheme.typography.labelMedium,
                    color = FediColors.Muted,
                )
            }
            IconButton(onClick = onToggleLove, enabled = enabled, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = if (item.loved) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = if (item.loved) "Unlove ${item.track}" else "Love ${item.track}",
                    tint = if (item.loved) FediColors.Accent else FediColors.Muted,
                )
            }
            Box {
                IconButton(onClick = { menuOpen = true }, enabled = enabled, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "More actions for ${item.track}", tint = FediColors.Muted)
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }, containerColor = FediColors.SurfaceRaised) {
                    DropdownMenuItem(
                        text = { Text("Info & tags") },
                        leadingIcon = { Icon(Icons.Rounded.Info, contentDescription = null) },
                        onClick = { menuOpen = false; onInfo() },
                    )
                    DropdownMenuItem(
                        text = { Text("Edit tags") },
                        leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                        onClick = { menuOpen = false; onEdit() },
                    )
                    DropdownMenuItem(
                        text = { Text("Share spin") },
                        leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
                        onClick = { menuOpen = false; onShare() },
                    )
                    DropdownMenuItem(
                        text = { Text("Delete scrobble", color = FediColors.Danger) },
                        leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = FediColors.Danger) },
                        onClick = { menuOpen = false; onDelete() },
                    )
                }
            }
        }
    }
}

internal fun utcDatePickerMillisToLocalDate(millis: Long): java.time.LocalDate =
    Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
