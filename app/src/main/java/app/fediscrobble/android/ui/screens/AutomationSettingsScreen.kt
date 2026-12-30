package app.fediscrobble.android.ui.screens

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.os.Build
import android.os.PersistableBundle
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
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
import app.fediscrobble.android.data.AppSettings
import app.fediscrobble.android.scrobble.AutomationCommandProcessor
import app.fediscrobble.android.ui.theme.FediColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutomationSettingsScreen(
    settings: AppSettings,
    automationSecretPreview: String?,
    onBack: () -> Unit,
    onToggleAutomationEnabled: (Boolean) -> Unit,
    onToggleAutomationRequireSecret: (Boolean) -> Unit,
    onRotateAutomationSecret: () -> Unit,
    onClearAutomationSecret: () -> Unit,
    onAutomationSecretCopied: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var showAutomationHelpDialog by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text("Automation", style = MaterialTheme.typography.titleLarge) },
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
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        SettingsSwitchRow(
                            title = "Allow broadcast intents",
                            subtitle = "Accept external PAUSE, RESUME, PRIVATE_ON/OFF, LOVE_CURRENT, SKIP_CURRENT, EDIT_CURRENT, and SYNC_NOW broadcasts",
                            checked = settings.automationIntentsEnabled,
                            onCheckedChange = {
                                onToggleAutomationEnabled(!settings.automationIntentsEnabled)
                            },
                        )
                        if (settings.automationIntentsEnabled) {
                            HorizontalDivider(color = FediColors.Line)
                            SettingsSwitchRow(
                                title = "Require shared secret (extra_secret)",
                                subtitle = "Recommended: reject broadcasts missing a matching secret string",
                                checked = settings.automationRequireSecret,
                                onCheckedChange = {
                                    onToggleAutomationRequireSecret(!settings.automationRequireSecret)
                                },
                            )
                            if (settings.automationRequireSecret) {
                                Text(
                                    text = if (!automationSecretPreview.isNullOrBlank()) {
                                        "Secret active (${automationSecretPreview.take(6)}••••)"
                                    } else {
                                        "No secret generated yet — tap Rotate to generate one."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = FediColors.Muted,
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            if (!automationSecretPreview.isNullOrBlank()) {
                                                val clip = ClipData.newPlainText(
                                                    "Automation secret",
                                                    automationSecretPreview,
                                                )
                                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                                    clip.description.extras = PersistableBundle().apply {
                                                        putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                                                    }
                                                }
                                                context.getSystemService(ClipboardManager::class.java)
                                                    ?.setPrimaryClip(clip)
                                                onAutomationSecretCopied()
                                            }
                                        },
                                        enabled = !automationSecretPreview.isNullOrBlank(),
                                        border = BorderStroke(1.dp, FediColors.ControlBorder),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp),
                                    ) { Text("Copy") }
                                    OutlinedButton(
                                        onClick = onRotateAutomationSecret,
                                        border = BorderStroke(1.dp, FediColors.ControlBorder),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp),
                                    ) { Text("Rotate") }
                                    OutlinedButton(
                                        onClick = onClearAutomationSecret,
                                        enabled = !automationSecretPreview.isNullOrBlank(),
                                        border = BorderStroke(1.dp, FediColors.Danger.copy(alpha = 0.6f)),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp),
                                    ) { Text("Revoke", color = FediColors.Danger) }
                                }
                            }
                            OutlinedButton(
                                onClick = { showAutomationHelpDialog = true },
                                border = BorderStroke(1.dp, FediColors.ControlBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp),
                            ) {
                                Text("View broadcast intent actions")
                            }
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (showAutomationHelpDialog) {
        AlertDialog(
            onDismissRequest = { showAutomationHelpDialog = false },
            containerColor = FediColors.Surface,
            title = { Text("Automation broadcast intents") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "Target package: ${context.packageName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = FediColors.Accent,
                    )
                    Text(
                        text = "Actions:\n" + AutomationCommandProcessor.ALL_ACTIONS.joinToString("\n"),
                        style = MaterialTheme.typography.bodySmall,
                        color = FediColors.Ink,
                    )
                    Text(
                        text = "Extras: extra_secret (when required), extra_artist, extra_track, extra_album (for EDIT_CURRENT).",
                        style = MaterialTheme.typography.bodySmall,
                        color = FediColors.Muted,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showAutomationHelpDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Close")
                }
            },
        )
    }
}
