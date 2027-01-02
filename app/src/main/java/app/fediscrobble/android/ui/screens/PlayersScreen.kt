package app.fediscrobble.android.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.fediscrobble.android.scrobble.ListenerDiagnostics
import app.fediscrobble.android.ui.DiscoveredPlayerUi
import app.fediscrobble.android.ui.theme.FediColors
import coil.compose.AsyncImage

@Composable
fun PlayersScreen(
    players: List<DiscoveredPlayerUi>,
    diagnostics: ListenerDiagnostics,
    listenerGranted: Boolean,
    onTogglePlayer: (packageName: String, enabled: Boolean, appName: String) -> Unit,
    batteryUnrestricted: Boolean = false,
    onRequestRebind: () -> Unit = {},
    listState: LazyListState = rememberLazyListState(),
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }

    val filtered = remember(players, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) players
        else players.filter {
            it.appName.lowercase().contains(q) || it.packageName.lowercase().contains(q)
        }
    }
    val needsDecisionPlayers = filtered.filter { it.needsDecision }
    val enabledPlayers = filtered.filter { it.enabled }
    val ignoredPlayers = filtered.filter { !it.enabled && !it.needsDecision }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item("players_intro") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Detected music apps",
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        text = "Choose which apps FediScrobble listens to. Known music apps enable automatically; unlisted apps prompt before scrobbling.",
                        style = MaterialTheme.typography.bodySmall,
                        color = FediColors.Muted,
                    )
                }
            }

            item("players_search") {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search apps...") },
                    singleLine = true,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = FediColors.Muted,
                        )
                    },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Clear search",
                                    tint = FediColors.Muted,
                                )
                            }
                        }
                    },
                    colors = fediTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (needsDecisionPlayers.isNotEmpty()) {
                item("hdr_needs_decision") {
                    Text(
                        text = "NEEDS DECISION (${needsDecisionPlayers.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = FediColors.Warm,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                items(needsDecisionPlayers, key = { "decide_${it.packageName}" }) { player ->
                    NeedsDecisionPlayerCard(
                        player = player,
                        onScrobble = { onTogglePlayer(player.packageName, true, player.appName) },
                        onIgnore = { onTogglePlayer(player.packageName, false, player.appName) },
                    )
                }
            }

            if (enabledPlayers.isNotEmpty()) {
                item("hdr_enabled") {
                    Text(
                        text = "SCROBBLING (${enabledPlayers.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = FediColors.Accent,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                items(enabledPlayers, key = { "on_${it.packageName}" }) { player ->
                    PlayerToggleCard(
                        player = player,
                        onToggle = { next -> onTogglePlayer(player.packageName, next, player.appName) },
                    )
                }
            }

            if (ignoredPlayers.isNotEmpty()) {
                item("hdr_ignored") {
                    Text(
                        text = "IGNORED (${ignoredPlayers.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = FediColors.Muted,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                items(ignoredPlayers, key = { "off_${it.packageName}" }) { player ->
                    PlayerToggleCard(
                        player = player,
                        onToggle = { next -> onTogglePlayer(player.packageName, next, player.appName) },
                    )
                }
            }

            if (filtered.isEmpty()) {
                item("empty_players") {
                    Surface(
                        shape = FediColors.PanelShape,
                        color = FediColors.Surface,
                        border = FediColors.PanelBorder,
                    ) {
                        Text(
                            text = if (query.isNotBlank()) "No apps match \"$query\"." else "Play a song in any music app once and it will appear here.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = FediColors.Muted,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            }

            item("diagnostics_card") {
                Surface(
                    shape = FediColors.PanelShape,
                    color = FediColors.Surface,
                    border = FediColors.PanelBorder,
                    modifier = Modifier.padding(top = 8.dp, bottom = 12.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Listener diagnostics",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        DiagnosticRow(
                            label = "Notification access",
                            value = if (listenerGranted) "Granted" else "Missing",
                            highlight = listenerGranted,
                        )
                        DiagnosticRow(
                            label = "Playback listener",
                            value = if (diagnostics.listenerBound) "Bound" else "Waiting for Android",
                            highlight = diagnostics.listenerBound,
                        )
                        DiagnosticRow(
                            label = "Battery optimization",
                            value = if (batteryUnrestricted) "Unrestricted" else "Restricted",
                            highlight = batteryUnrestricted,
                        )
                        DiagnosticRow(
                            label = "Active session",
                            value = diagnostics.activeAppName ?: "None",
                            highlight = diagnostics.activeAppName != null,
                        )
                        DiagnosticRow(
                            label = "Last sync",
                            value = diagnostics.lastSyncError ?: diagnostics.lastSyncSummary,
                            highlight = diagnostics.lastSyncError == null,
                        )
                        if (listenerGranted && !diagnostics.listenerBound) {
                            Button(
                                onClick = onRequestRebind,
                                shape = FediColors.ControlShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = FediColors.Accent,
                                    contentColor = FediColors.AccentInk,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp)
                                    .heightIn(min = 48.dp),
                            ) {
                                Text("Reconnect listener")
                            }
                        }
                        OutlinedButton(
                            onClick = { openNotificationListenerSettings(context) },
                            shape = FediColors.ControlShape,
                            border = BorderStroke(1.dp, FediColors.ControlBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp)
                                .heightIn(min = 48.dp),
                        ) {
                            Text("Open Android Notification Access")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NeedsDecisionPlayerCard(
    player: DiscoveredPlayerUi,
    onScrobble: () -> Unit,
    onIgnore: () -> Unit,
) {
    Surface(
        shape = FediColors.PanelShape,
        color = FediColors.Surface,
        border = BorderStroke(1.dp, FediColors.Warm.copy(alpha = 0.5f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (player.icon != null) {
                    AsyncImage(
                        model = player.icon,
                        contentDescription = null,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp)),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(FediColors.WarmContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = FediColors.Warm,
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = player.appName,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = player.packageName,
                        style = MaterialTheme.typography.bodySmall,
                        color = FediColors.Muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onScrobble,
                    shape = RoundedCornerShape(24.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = FediColors.Accent,
                        contentColor = FediColors.AccentInk,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .semantics { contentDescription = "Scrobble ${player.appName}" },
                ) {
                    Text("Scrobble")
                }
                OutlinedButton(
                    onClick = onIgnore,
                    shape = RoundedCornerShape(24.dp),
                    border = BorderStroke(1.dp, FediColors.ControlBorder),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .semantics { contentDescription = "Ignore ${player.appName}" },
                ) {
                    Text("Ignore")
                }
            }
        }
    }
}

@Composable
private fun PlayerToggleCard(
    player: DiscoveredPlayerUi,
    onToggle: (Boolean) -> Unit,
) {
    Surface(
        shape = FediColors.PanelShape,
        color = FediColors.Surface,
        border = if (player.isActiveNow) FediColors.WarmPanelBorder else FediColors.PanelBorder,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 60.dp)
                .toggleable(
                    value = player.enabled,
                    role = Role.Switch,
                    onValueChange = onToggle,
                )
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (player.icon != null) {
                AsyncImage(
                    model = player.icon,
                    contentDescription = null,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(8.dp)),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(FediColors.SurfaceRaised),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = FediColors.Muted,
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = player.appName,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (player.isActiveNow) {
                        Text(
                            text = "· Live",
                            style = MaterialTheme.typography.labelMedium,
                            color = FediColors.Accent,
                        )
                    }
                }
                Text(
                    text = player.packageName,
                    style = MaterialTheme.typography.bodySmall,
                    color = FediColors.Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Switch(
                checked = player.enabled,
                onCheckedChange = null,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = FediColors.AccentInk,
                    checkedTrackColor = FediColors.Accent,
                    uncheckedThumbColor = FediColors.Muted,
                    uncheckedTrackColor = FediColors.SurfaceRaised,
                ),
            )
        }
    }
}

@Composable
private fun DiagnosticRow(
    label: String,
    value: String,
    highlight: Boolean,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = FediColors.Muted,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = if (highlight) FediColors.Accent else FediColors.Warm,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 12.dp),
        )
    }
}
