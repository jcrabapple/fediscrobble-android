package app.fediscrobble.android.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.fediscrobble.android.data.AppSettings
import app.fediscrobble.android.ui.theme.FediColors
import coil.compose.AsyncImage
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    pendingCount: Int,
    failedCount: Int,
    simpleRuleCount: Int,
    regexRuleCount: Int,
    listenerGranted: Boolean,
    onBack: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenTagRules: () -> Unit,
    onUpdateVisibility: (String) -> Unit,
    onTogglePaused: () -> Unit,
    onThresholdChanged: (Int) -> Unit,
    onCleanYouTubeChanged: (Boolean) -> Unit,
    onOpenPendingQueue: () -> Unit,
    onSyncNow: () -> Unit,
    onRetryFailed: () -> Unit,
    onClearFailed: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var showSignOutDialog by remember { mutableStateOf(false) }
    var showClearFailedDialog by remember { mutableStateOf(false) }
    var sliderVal by remember(settings.thresholdPercent) {
        mutableFloatStateOf(settings.thresholdPercent.toFloat())
    }

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text("Settings", style = MaterialTheme.typography.titleLarge) },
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
                // Account & Web links
                Surface(
                    shape = FediColors.PanelShape,
                    color = FediColors.Surface,
                    border = FediColors.WarmPanelBorder,
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            if (!settings.avatarUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = settings.avatarUrl,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape),
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(FediColors.Accent.copy(alpha = 0.18f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = settings.username.take(1).uppercase().ifEmpty { "F" },
                                        style = MaterialTheme.typography.titleMedium,
                                        color = FediColors.Accent,
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = settings.displayName.ifBlank { settings.username },
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${settings.handle} · ${settings.serverOrigin}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = FediColors.Muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (settings.profileUrl.isNotBlank()) {
                                OutlinedButton(
                                    onClick = { onOpenUrl(settings.profileUrl) },
                                    shape = FediColors.ControlShape,
                                    border = BorderStroke(1.dp, FediColors.ControlBorder),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp),
                                ) {
                                    Text("Web profile", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                        contentDescription = null,
                                        modifier = Modifier
                                            .padding(start = 6.dp)
                                            .size(16.dp),
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = { onOpenUrl("${settings.serverOrigin.trimEnd('/')}/settings") },
                                shape = FediColors.ControlShape,
                                border = BorderStroke(1.dp, FediColors.ControlBorder),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp),
                            ) {
                                Text("Web settings", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                    contentDescription = null,
                                    modifier = Modifier
                                        .padding(start = 6.dp)
                                        .size(16.dp),
                                )
                            }
                        }
                    }
                }

                // Default play scope (synced with server)
                Surface(
                    shape = FediColors.PanelShape,
                    color = FediColors.Surface,
                    border = FediColors.PanelBorder,
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Default play scope",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = if (settings.requireFollowApproval) {
                                "Manual follow approval is currently enabled."
                            } else {
                                "Switching to Followers only automatically enables follow approval."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = FediColors.Muted,
                        )

                        VisibilityOptionRow(
                            title = "Public",
                            subtitle = "Visible in club charts, relays, profile, and pills",
                            selected = settings.defaultVisibility == "public",
                            onSelect = { onUpdateVisibility("public") },
                        )
                        VisibilityOptionRow(
                            title = "Unlisted",
                            subtitle = "Profile, friends, and direct listening pills — hidden from Club",
                            selected = settings.defaultVisibility == "unlisted",
                            onSelect = { onUpdateVisibility("unlisted") },
                        )
                        VisibilityOptionRow(
                            title = "Followers only",
                            subtitle = "Approved followers only — excluded from public APIs & collages",
                            selected = settings.defaultVisibility == "followers",
                            onSelect = { onUpdateVisibility("followers") },
                        )
                    }
                }

                // Scrobble Behavior
                Surface(
                    shape = FediColors.PanelShape,
                    color = FediColors.Surface,
                    border = FediColors.PanelBorder,
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Scrobbling",
                            style = MaterialTheme.typography.titleMedium,
                        )

                        SettingsSwitchRow(
                            title = "Pause scrobbling",
                            subtitle = "Stop detecting and queuing plays across all apps",
                            checked = settings.scrobblingPaused,
                            onCheckedChange = { onTogglePaused() },
                        )

                        HorizontalDivider(color = FediColors.Line)

                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "Scrobble threshold",
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    text = "${sliderVal.roundToInt()}% (max 4m)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = FediColors.Accent,
                                )
                            }
                            Slider(
                                value = sliderVal,
                                onValueChange = { sliderVal = it },
                                onValueChangeFinished = {
                                    onThresholdChanged(sliderVal.roundToInt())
                                },
                                valueRange = 30f..90f,
                                steps = 11,
                                colors = SliderDefaults.colors(
                                    thumbColor = FediColors.Accent,
                                    activeTrackColor = FediColors.Accent,
                                    inactiveTrackColor = Color(0xFF1A2231),
                                ),
                            )
                        }

                        HorizontalDivider(color = FediColors.Line)

                        SettingsSwitchRow(
                            title = "Clean YouTube Music tags",
                            subtitle = "Strip \" - Topic\" and \"(Official Audio / Video)\" clutter",
                            checked = settings.cleanYouTubeTags,
                            onCheckedChange = { onCleanYouTubeChanged(!settings.cleanYouTubeTags) },
                        )

                        HorizontalDivider(color = FediColors.Line)

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .clip(FediColors.ControlShape)
                                .clickable(onClick = onOpenTagRules)
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Tag rules",
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    text = "$simpleRuleCount simple · $regexRuleCount regex",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = FediColors.Muted,
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = FediColors.Muted,
                            )
                        }
                    }
                }

                // Queue & System
                Surface(
                    shape = FediColors.PanelShape,
                    color = FediColors.Surface,
                    border = FediColors.PanelBorder,
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = "Offline queue & system",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = "$pendingCount queued · $failedCount needing attention · Listener ${if (listenerGranted) "active" else "not enabled"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = FediColors.Muted,
                        )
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
                                enabled = pendingCount > 0,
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

                // Sign out
                OutlinedButton(
                    onClick = { showSignOutDialog = true },
                    shape = FediColors.ControlShape,
                    border = BorderStroke(1.dp, FediColors.Danger.copy(alpha = 0.65f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Logout,
                        contentDescription = null,
                        tint = FediColors.Danger,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "Sign out of this device",
                        color = FediColors.Danger,
                        modifier = Modifier.padding(start = 8.dp),
                    )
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
                        contentColor = Color(0xFF2B070C),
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

    if (showSignOutDialog) {
        AlertDialog(
            onDismissRequest = { showSignOutDialog = false },
            containerColor = FediColors.Surface,
            title = { Text("Sign out?") },
            text = {
                Text(
                    text = "Revokes this device's scrobble token and clears local cached history. Your web session and ListenBrainz token stay intact.",
                    color = FediColors.Muted,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showSignOutDialog = false
                        onSignOut()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = FediColors.Danger,
                        contentColor = Color(0xFF2B070C),
                    ),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Sign out")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showSignOutDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun VisibilityOptionRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(FediColors.ControlShape)
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                onClick = onSelect,
            )
            .padding(vertical = 6.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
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
                style = MaterialTheme.typography.bodyLarge,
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

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = { onCheckedChange() },
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = FediColors.Muted,
            )
        }
        Switch(
            checked = checked,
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
