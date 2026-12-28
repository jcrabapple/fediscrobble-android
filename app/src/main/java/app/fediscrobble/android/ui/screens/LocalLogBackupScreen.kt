package app.fediscrobble.android.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.fediscrobble.android.data.local.LocalScrobbleLogEntity
import app.fediscrobble.android.ui.TurntableUiState
import app.fediscrobble.android.ui.theme.FediColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LocalLogBackupScreen(
    localLogEnabled: Boolean,
    localLogCount: Int,
    recentLogEntries: List<LocalScrobbleLogEntity>,
    uiState: TurntableUiState,
    onBack: () -> Unit,
    onDismissBanner: () -> Unit,
    onToggleLocalLog: (Boolean) -> Unit,
    onExportCsv: () -> Unit,
    onExportJsonl: () -> Unit,
    onClearLocalLog: () -> Unit,
    onExportFullBackup: () -> Unit,
    onImportFullBackup: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showClearLogDialog by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text("Data & backup", style = MaterialTheme.typography.titleLarge) },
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
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (!uiState.bannerMessage.isNullOrBlank()) {
                    item("banner") {
                        Surface(
                            shape = FediColors.ControlShape,
                            color = if (uiState.bannerIsError) FediColors.Danger.copy(alpha = 0.14f) else FediColors.Accent.copy(alpha = 0.12f),
                            border = BorderStroke(
                                1.dp,
                                if (uiState.bannerIsError) FediColors.Danger.copy(alpha = 0.5f) else FediColors.Accent.copy(alpha = 0.4f),
                            ),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = uiState.bannerMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (uiState.bannerIsError) FediColors.Danger else FediColors.Accent,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    onClick = onDismissBanner,
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) {
                                    Text("OK")
                                }
                            }
                        }
                    }
                }

                item("backup_card") {
                    Surface(
                        shape = FediColors.PanelShape,
                        color = FediColors.Surface,
                        border = FediColors.PanelBorder,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = "Settings & rules JSON backup",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = "Exports preferences, player toggles, tag rules, and blocklist entries as portable JSON. Auth tokens and secrets are never included.",
                                style = MaterialTheme.typography.bodySmall,
                                color = FediColors.Muted,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Button(
                                    onClick = onExportFullBackup,
                                    shape = FediColors.ControlShape,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = FediColors.Accent,
                                        contentColor = FediColors.AccentInk,
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp),
                                ) {
                                    Text("Export JSON")
                                }
                                OutlinedButton(
                                    onClick = onImportFullBackup,
                                    shape = FediColors.ControlShape,
                                    border = BorderStroke(1.dp, FediColors.ControlBorder),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp),
                                ) {
                                    Text("Restore JSON")
                                }
                            }
                        }
                    }
                }

                item("local_log_card") {
                    Surface(
                        shape = FediColors.PanelShape,
                        color = FediColors.Surface,
                        border = FediColors.PanelBorder,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 56.dp)
                                    .toggleable(
                                        value = localLogEnabled,
                                        role = Role.Switch,
                                        onValueChange = onToggleLocalLog,
                                    ),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Record local scrobble log",
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    Text(
                                        text = "$localLogCount logged locally on this device (kept separate from sync queue)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = FediColors.Muted,
                                    )
                                }
                                Switch(
                                    checked = localLogEnabled,
                                    onCheckedChange = null,
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = FediColors.AccentInk,
                                        checkedTrackColor = FediColors.Accent,
                                        uncheckedThumbColor = FediColors.Muted,
                                        uncheckedTrackColor = FediColors.SurfaceRaised,
                                    ),
                                )
                            }

                            HorizontalDivider(color = FediColors.Line)

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                OutlinedButton(
                                    onClick = onExportCsv,
                                    enabled = localLogCount > 0,
                                    shape = FediColors.ControlShape,
                                    border = BorderStroke(1.dp, FediColors.ControlBorder),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp),
                                ) {
                                    Text("Export CSV")
                                }
                                OutlinedButton(
                                    onClick = onExportJsonl,
                                    enabled = localLogCount > 0,
                                    shape = FediColors.ControlShape,
                                    border = BorderStroke(1.dp, FediColors.ControlBorder),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp),
                                ) {
                                    Text("Export JSONL")
                                }
                            }

                            if (localLogCount > 0) {
                                OutlinedButton(
                                    onClick = { showClearLogDialog = true },
                                    shape = FediColors.ControlShape,
                                    border = BorderStroke(1.dp, FediColors.Danger.copy(alpha = 0.6f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp),
                                ) {
                                    Text("Clear local log", color = FediColors.Danger)
                                }
                            }
                        }
                    }
                }

                if (recentLogEntries.isNotEmpty()) {
                    item("log_header") {
                        Text(
                            text = "Recent local log entries (${recentLogEntries.size})",
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                    items(recentLogEntries.take(25), key = { it.id }) { entry ->
                        val timeLabel = remember(entry.listenedAtEpochSec) {
                            DateTimeFormatter.ofPattern("MMM d, HH:mm")
                                .withZone(ZoneId.systemDefault())
                                .format(Instant.ofEpochSecond(entry.listenedAtEpochSec))
                        }
                        Surface(
                            shape = FediColors.ControlShape,
                            color = FediColors.Surface,
                            border = FediColors.PanelBorder,
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = entry.track,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${entry.artist}${if (entry.album.isNotBlank()) " · ${entry.album}" else ""}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = FediColors.Muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "$timeLabel${if (entry.mediaPlayer.isNotBlank()) " · ${entry.mediaPlayer}" else ""}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = FediColors.Muted,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showClearLogDialog) {
        AlertDialog(
            onDismissRequest = { showClearLogDialog = false },
            containerColor = FediColors.Surface,
            title = { Text("Clear local scrobble log?") },
            text = {
                Text(
                    text = "Delete all $localLogCount locally logged entries on this device? Scrobbles already synced to your FediScrobble server are untouched.",
                    color = FediColors.Muted,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearLogDialog = false
                        onClearLocalLog()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = FediColors.Danger,
                        contentColor = FediColors.OnDanger,
                    ),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Clear local log")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showClearLogDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Cancel")
                }
            },
        )
    }
}
