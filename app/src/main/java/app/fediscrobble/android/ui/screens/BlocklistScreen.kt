package app.fediscrobble.android.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.fediscrobble.android.data.local.BlocklistEntryEntity
import app.fediscrobble.android.scrobble.BlocklistEngine
import app.fediscrobble.android.ui.DiscoveredPlayerUi
import app.fediscrobble.android.ui.theme.FediColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BlocklistScreen(
    entries: List<BlocklistEntryEntity>,
    players: List<DiscoveredPlayerUi>,
    defaultAction: String,
    onBack: () -> Unit,
    onDefaultActionChanged: (String) -> Unit,
    onAddEntry: (kind: String, artist: String, track: String, album: String, packageName: String, action: String) -> Unit,
    onToggleEntry: (id: Long, enabled: Boolean) -> Unit,
    onChangeEntryAction: (id: Long, action: String) -> Unit,
    onDeleteEntry: (id: Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedKindFilter by rememberSaveable { mutableStateOf("all") }
    var showAddDialog by remember { mutableStateOf(false) }

    val filtered = remember(entries, selectedKindFilter) {
        if (selectedKindFilter == "all") entries
        else entries.filter { it.kind == selectedKindFilter }
    }

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text("Blocklist", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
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
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showAddDialog = true },
                containerColor = FediColors.Accent,
                contentColor = FediColors.AccentInk,
                shape = RoundedCornerShape(14.dp),
                icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                text = { Text("Add block", style = MaterialTheme.typography.labelLarge) },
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
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item("default_action_card") {
                    Surface(
                        shape = FediColors.PanelShape,
                        color = FediColors.Surface,
                        border = FediColors.PanelBorder,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "Default block action",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = "Choose what happens when you block an artist, track, album, or app.",
                                style = MaterialTheme.typography.bodySmall,
                                color = FediColors.Muted,
                            )
                            BlockActionOption(
                                title = "Only skip scrobbling",
                                subtitle = "Playback continues normally; play is never sent",
                                selected = defaultAction == BlocklistEngine.ACTION_SKIP_SCROBBLE,
                                onSelect = { onDefaultActionChanged(BlocklistEngine.ACTION_SKIP_SCROBBLE) },
                            )
                            BlockActionOption(
                                title = "Skip playback",
                                subtitle = "Skip scrobble and send Next Track to the player",
                                selected = defaultAction == BlocklistEngine.ACTION_SKIP_TRACK,
                                onSelect = { onDefaultActionChanged(BlocklistEngine.ACTION_SKIP_TRACK) },
                            )
                            BlockActionOption(
                                title = "Mute playback",
                                subtitle = "Mute media audio while matched; auto-unmutes when the track ends",
                                selected = defaultAction == BlocklistEngine.ACTION_MUTE_PLAYBACK,
                                onSelect = { onDefaultActionChanged(BlocklistEngine.ACTION_MUTE_PLAYBACK) },
                            )
                        }
                    }
                }

                item("kind_filters") {
                    val filters = listOf(
                        "all" to "All (${entries.size})",
                        BlocklistEngine.KIND_ARTIST to "Artist",
                        BlocklistEngine.KIND_TRACK to "Track",
                        BlocklistEngine.KIND_ALBUM to "Album",
                        BlocklistEngine.KIND_ALBUM_ARTIST to "Album artist",
                        BlocklistEngine.KIND_APP to "App",
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for ((key, label) in filters) {
                            FilterChip(
                                selected = selectedKindFilter == key,
                                onClick = { selectedKindFilter = key },
                                label = { Text(label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = FediColors.Surface,
                                    labelColor = FediColors.Muted,
                                    selectedContainerColor = FediColors.Accent.copy(alpha = 0.16f),
                                    selectedLabelColor = FediColors.Accent,
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = selectedKindFilter == key,
                                    borderColor = FediColors.ControlBorder,
                                    selectedBorderColor = FediColors.Accent,
                                ),
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                        }
                    }
                }

                if (filtered.isEmpty()) {
                    item("empty_blocklist") {
                        Surface(
                            shape = FediColors.PanelShape,
                            color = FediColors.Surface,
                            border = FediColors.PanelBorder,
                        ) {
                            Text(
                                text = "No blocklist entries yet. Tap Add block or block a track directly from Now Playing or Recent spins.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = FediColors.Muted,
                                modifier = Modifier.padding(18.dp),
                            )
                        }
                    }
                } else {
                    items(filtered, key = { it.id }) { entry ->
                        BlocklistEntryCard(
                            entry = entry,
                            players = players,
                            onToggle = { onToggleEntry(entry.id, !entry.enabled) },
                            onCycleAction = {
                                val next = when (entry.action) {
                                    BlocklistEngine.ACTION_SKIP_SCROBBLE -> BlocklistEngine.ACTION_SKIP_TRACK
                                    BlocklistEngine.ACTION_SKIP_TRACK -> BlocklistEngine.ACTION_MUTE_PLAYBACK
                                    else -> BlocklistEngine.ACTION_SKIP_SCROBBLE
                                }
                                onChangeEntryAction(entry.id, next)
                            },
                            onDelete = { onDeleteEntry(entry.id) },
                        )
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddBlocklistDialog(
            players = players,
            defaultAction = defaultAction,
            onDismiss = { showAddDialog = false },
            onSave = { kind, artist, track, album, pkg, action ->
                onAddEntry(kind, artist, track, album, pkg, action)
                showAddDialog = false
            },
        )
    }
}

@Composable
private fun BlocklistEntryCard(
    entry: BlocklistEntryEntity,
    players: List<DiscoveredPlayerUi>,
    onToggle: () -> Unit,
    onCycleAction: () -> Unit,
    onDelete: () -> Unit,
) {
    val kindLabel = when (entry.kind) {
        BlocklistEngine.KIND_ARTIST -> "Artist"
        BlocklistEngine.KIND_TRACK -> "Track"
        BlocklistEngine.KIND_ALBUM -> "Album"
        BlocklistEngine.KIND_ALBUM_ARTIST -> "Album artist"
        BlocklistEngine.KIND_APP -> "App"
        else -> entry.kind
    }
    val primaryText = when (entry.kind) {
        BlocklistEngine.KIND_TRACK -> entry.track
        BlocklistEngine.KIND_ALBUM -> entry.album
        BlocklistEngine.KIND_APP -> players.firstOrNull { it.packageName == entry.packageName }?.appName ?: entry.packageName
        else -> entry.artist
    }
    val secondaryText = when (entry.kind) {
        BlocklistEngine.KIND_TRACK, BlocklistEngine.KIND_ALBUM -> entry.artist.ifBlank { null }
        BlocklistEngine.KIND_APP -> entry.packageName
        else -> null
    }

    Surface(
        shape = FediColors.PanelShape,
        color = FediColors.Surface,
        border = FediColors.PanelBorder,
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (entry.enabled) 1f else 0.7f),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = FediColors.SurfaceRaised,
                    border = BorderStroke(1.dp, FediColors.Line),
                ) {
                    Text(
                        text = kindLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = FediColors.Warm,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = primaryText,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!secondaryText.isNullOrBlank()) {
                        Text(
                            text = secondaryText,
                            style = MaterialTheme.typography.bodySmall,
                            color = FediColors.Muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Switch(
                    checked = entry.enabled,
                    onCheckedChange = { onToggle() },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = FediColors.AccentInk,
                        checkedTrackColor = FediColors.Accent,
                        uncheckedThumbColor = FediColors.Muted,
                        uncheckedTrackColor = FediColors.SurfaceRaised,
                    ),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = onCycleAction,
                    shape = FediColors.ControlShape,
                    border = BorderStroke(1.dp, FediColors.ControlBorder),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(BlocklistEngine.describeAction(entry.action))
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete block for $primaryText",
                        tint = FediColors.Danger,
                    )
                }
            }
        }
    }
}

@Composable
private fun AddBlocklistDialog(
    players: List<DiscoveredPlayerUi>,
    defaultAction: String,
    onDismiss: () -> Unit,
    onSave: (kind: String, artist: String, track: String, album: String, packageName: String, action: String) -> Unit,
) {
    var kind by remember { mutableStateOf(BlocklistEngine.KIND_ARTIST) }
    var artist by remember { mutableStateOf("") }
    var track by remember { mutableStateOf("") }
    var album by remember { mutableStateOf("") }
    var packageName by remember { mutableStateOf(players.firstOrNull()?.packageName.orEmpty()) }
    var action by remember { mutableStateOf(defaultAction) }

    val canSave = when (kind) {
        BlocklistEngine.KIND_APP -> packageName.isNotBlank()
        BlocklistEngine.KIND_TRACK -> track.isNotBlank()
        BlocklistEngine.KIND_ALBUM -> album.isNotBlank()
        else -> artist.isNotBlank()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = FediColors.Surface,
        title = { Text("Add blocklist rule") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(
                        BlocklistEngine.KIND_ARTIST to "Artist",
                        BlocklistEngine.KIND_TRACK to "Track",
                        BlocklistEngine.KIND_ALBUM to "Album",
                        BlocklistEngine.KIND_ALBUM_ARTIST to "Album artist",
                        BlocklistEngine.KIND_APP to "App",
                    ).forEach { (k, label) ->
                        FilterChip(
                            selected = kind == k,
                            onClick = { kind = k },
                            label = { Text(label) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                }

                when (kind) {
                    BlocklistEngine.KIND_ARTIST, BlocklistEngine.KIND_ALBUM_ARTIST -> {
                        OutlinedTextField(
                            value = artist,
                            onValueChange = { artist = it },
                            label = { Text(if (kind == BlocklistEngine.KIND_ALBUM_ARTIST) "Album artist" else "Artist") },
                            singleLine = true,
                            colors = fediTextFieldColors(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    BlocklistEngine.KIND_TRACK -> {
                        OutlinedTextField(
                            value = track,
                            onValueChange = { track = it },
                            label = { Text("Track") },
                            singleLine = true,
                            colors = fediTextFieldColors(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = artist,
                            onValueChange = { artist = it },
                            label = { Text("Artist (optional)") },
                            singleLine = true,
                            colors = fediTextFieldColors(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    BlocklistEngine.KIND_ALBUM -> {
                        OutlinedTextField(
                            value = album,
                            onValueChange = { album = it },
                            label = { Text("Album") },
                            singleLine = true,
                            colors = fediTextFieldColors(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = artist,
                            onValueChange = { artist = it },
                            label = { Text("Artist (optional)") },
                            singleLine = true,
                            colors = fediTextFieldColors(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    BlocklistEngine.KIND_APP -> {
                        OutlinedTextField(
                            value = packageName,
                            onValueChange = { packageName = it },
                            label = { Text("Package name") },
                            singleLine = true,
                            colors = fediTextFieldColors(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                Text(
                    text = "Consequence",
                    style = MaterialTheme.typography.labelMedium,
                    color = FediColors.Muted,
                )
                BlockActionOption(
                    title = "Only skip scrobbling",
                    subtitle = "Playback continues",
                    selected = action == BlocklistEngine.ACTION_SKIP_SCROBBLE,
                    onSelect = { action = BlocklistEngine.ACTION_SKIP_SCROBBLE },
                )
                BlockActionOption(
                    title = "Skip playback",
                    subtitle = "Skips to next track",
                    selected = action == BlocklistEngine.ACTION_SKIP_TRACK,
                    onSelect = { action = BlocklistEngine.ACTION_SKIP_TRACK },
                )
                BlockActionOption(
                    title = "Mute playback",
                    subtitle = "Mutes until track ends",
                    selected = action == BlocklistEngine.ACTION_MUTE_PLAYBACK,
                    onSelect = { action = BlocklistEngine.ACTION_MUTE_PLAYBACK },
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(kind, artist, track, album, packageName, action) },
                enabled = canSave,
                colors = ButtonDefaults.buttonColors(
                    containerColor = FediColors.Accent,
                    contentColor = FediColors.AccentInk,
                ),
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text("Save block")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text("Cancel")
            }
        },
    )
}

@Composable
internal fun BlockActionOption(
    title: String,
    subtitle: String,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(FediColors.ControlShape)
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                onClick = onSelect,
            )
            .padding(vertical = 4.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            colors = RadioButtonDefaults.colors(
                selectedColor = FediColors.Accent,
                unselectedColor = FediColors.ControlBorder,
            ),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = if (selected) FediColors.Accent else FediColors.Ink,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = FediColors.Muted,
            )
        }
    }
}
