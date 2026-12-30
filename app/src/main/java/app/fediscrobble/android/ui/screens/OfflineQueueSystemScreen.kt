package app.fediscrobble.android.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.fediscrobble.android.ui.theme.FediColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OfflineQueueSystemScreen(
    pendingCount: Int,
    failedCount: Int,
    listenerGranted: Boolean,
    listenerBound: Boolean,
    batteryUnrestricted: Boolean,
    onBack: () -> Unit,
    onOpenPendingQueue: () -> Unit,
    onSyncNow: () -> Unit,
    onRetryFailed: () -> Unit,
    onClearFailed: () -> Unit,
    onRequestRebind: () -> Unit,
    pendingLoveCount: Int = 0,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var showClearFailedDialog by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text("Offline queue & system", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = FediColors.Bg.copy(alpha = 0.92f),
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
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 720.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Surface(
                    shape = FediColors.PanelShape,
                    color = FediColors.Surface,
                    border = FediColors.PanelBorder,
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        val listenerStatusLabel = when {
                            !listenerGranted -> "not enabled"
                            listenerBound -> "active"
                            else -> "disconnected"
                        }
                        val queuedSummary = if (pendingLoveCount > 0) {
                            "$pendingCount queued · $pendingLoveCount love${if (pendingLoveCount == 1) "" else "s"} · $failedCount needing attention · Listener $listenerStatusLabel"
                        } else {
                            "$pendingCount queued · $failedCount needing attention · Listener $listenerStatusLabel"
                        }
                        Text(
                            text = queuedSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (failedCount > 0 || (listenerGranted && !listenerBound)) FediColors.Warm else FediColors.Muted,
                        )
                        Text(
                            text = "Battery optimization: ${if (batteryUnrestricted) "Unrestricted" else "Restricted"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (batteryUnrestricted) FediColors.Accent else FediColors.Warm,
                        )
                        if (listenerGranted && !listenerBound) {
                            Button(
                                onClick = onRequestRebind,
                                shape = FediColors.ControlShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = FediColors.Accent,
                                    contentColor = FediColors.AccentInk,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp),
                            ) {
                                Text("Reconnect listener")
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedButton(
                                onClick = onOpenPendingQueue,
                                shape = FediColors.ControlShape,
                                border = BorderStroke(1.dp, FediColors.ControlBorder),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp),
                            ) {
                                Text("View queue")
                            }
                            OutlinedButton(
                                onClick = onSyncNow,
                                enabled = pendingCount > 0 || pendingLoveCount > 0,
                                shape = FediColors.ControlShape,
                                border = BorderStroke(1.dp, FediColors.ControlBorder),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp),
                            ) {
                                Text("Sync now")
                            }
                        }
                        if (failedCount > 0) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Button(
                                    onClick = onRetryFailed,
                                    shape = FediColors.ControlShape,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = FediColors.Accent,
                                        contentColor = FediColors.AccentInk,
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp),
                                ) {
                                    Text("Retry failed")
                                }
                                OutlinedButton(
                                    onClick = { showClearFailedDialog = true },
                                    shape = FediColors.ControlShape,
                                    border = BorderStroke(1.dp, FediColors.Danger.copy(alpha = 0.6f)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp),
                                ) {
                                    Text("Clear failed", color = FediColors.Danger)
                                }
                            }
                        }
                        OutlinedButton(
                            onClick = { openNotificationListenerSettings(context) },
                            shape = FediColors.ControlShape,
                            border = BorderStroke(1.dp, FediColors.ControlBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                        ) {
                            Text("Notification Access settings")
                        }
                        OutlinedButton(
                            onClick = { openBatteryOptimizationSettings(context) },
                            shape = FediColors.ControlShape,
                            border = BorderStroke(1.dp, FediColors.ControlBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                        ) {
                            Text("Battery optimization settings")
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (showClearFailedDialog) {
        AlertDialog(
            onDismissRequest = { showClearFailedDialog = false },
            containerColor = FediColors.Surface,
            title = { Text("Clear failed scrobbles?") },
            text = {
                Text(
                    text = "Permanently remove $failedCount failed scrobble${if (failedCount == 1) "" else "s"} from the offline queue? You can inspect or retry them from View queue instead.",
                    color = FediColors.Muted,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearFailedDialog = false
                        onClearFailed()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = FediColors.Danger,
                        contentColor = FediColors.OnDanger,
                    ),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Clear failed")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showClearFailedDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Cancel")
                }
            },
        )
    }
}
