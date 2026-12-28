package app.fediscrobble.android.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.fediscrobble.android.data.AppSettings
import app.fediscrobble.android.ui.TurntableUiState
import app.fediscrobble.android.ui.components.ProceduralVinylDisc
import app.fediscrobble.android.ui.theme.FediColors

@Composable
fun OnboardingScreen(
    settings: AppSettings,
    uiState: TurntableUiState,
    listenerGranted: Boolean,
    onSignInWithFediverse: (serverOrigin: String, handle: String) -> Unit,
    onConnectToken: (serverOrigin: String, token: String) -> Unit,
    onRecheckPermission: () -> Unit,
    onFinish: () -> Unit,
    onDismissBanner: () -> Unit,
    batteryUnrestricted: Boolean = false,
    isAndroid13Plus: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var serverOrigin by rememberSaveable(settings.serverOrigin) {
        mutableStateOf(settings.serverOrigin.ifBlank { AppSettings.DEFAULT_ORIGIN })
    }
    var fediverseHandle by rememberSaveable { mutableStateOf("") }
    var manualExpanded by rememberSaveable { mutableStateOf(false) }
    var manualToken by rememberSaveable { mutableStateOf("") }
    var restrictedSettingsExpanded by rememberSaveable(isAndroid13Plus, listenerGranted) {
        mutableStateOf(isAndroid13Plus && !listenerGranted)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 20.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ProceduralVinylDisc(
                    primaryLabel = FediColors.Accent,
                    secondaryLabel = FediColors.Warm,
                    modifier = Modifier.size(38.dp),
                )
                Text(
                    text = buildAnnotatedString {
                        append("Fedi")
                        withStyle(SpanStyle(color = FediColors.Accent)) { append("Scrobble") }
                    },
                    style = MaterialTheme.typography.titleLarge,
                )
            }

            if (!uiState.bannerMessage.isNullOrBlank()) {
                Surface(
                    shape = FediColors.ControlShape,
                    color = if (uiState.bannerIsError) FediColors.Danger.copy(alpha = 0.14f) else FediColors.Accent.copy(alpha = 0.14f),
                    border = BorderStroke(
                        1.dp,
                        if (uiState.bannerIsError) FediColors.Danger.copy(alpha = 0.5f) else FediColors.Accent.copy(alpha = 0.45f),
                    ),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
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
                            Text("Dismiss")
                        }
                    }
                }
            }

            if (!settings.isConnected) {
                // Step 1: Server & 1-Tap Sign In
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(FediColors.PanelShape)
                        .background(FediColors.WarmPanelBrush)
                ) {
                    Surface(
                        shape = FediColors.PanelShape,
                        color = androidx.compose.ui.graphics.Color.Transparent,
                        border = FediColors.WarmPanelBorder,
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Text(
                                text = "STEP 1 OF 2 · ACCOUNT",
                                style = MaterialTheme.typography.labelMedium,
                                color = FediColors.Accent,
                            )
                            Text(
                                text = "Scrobble what you spin across the Fediverse",
                                style = MaterialTheme.typography.displaySmall,
                            )
                            Text(
                                text = "Simple, silent music scrobbling for Android built cleanly for your FediScrobble account.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = FediColors.Muted,
                            )

                            OutlinedTextField(
                                value = serverOrigin,
                                onValueChange = { serverOrigin = it },
                                label = { Text("FediScrobble server") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Uri,
                                    imeAction = ImeAction.Next,
                                    capitalization = KeyboardCapitalization.None,
                                    autoCorrectEnabled = false,
                                ),
                                colors = fediTextFieldColors(),
                                modifier = Modifier.fillMaxWidth(),
                            )

                            OutlinedTextField(
                                value = fediverseHandle,
                                onValueChange = { fediverseHandle = it },
                                label = { Text("Fediverse handle (optional)") },
                                placeholder = { Text("@you@mastodon.social") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Email,
                                    imeAction = ImeAction.Go,
                                    capitalization = KeyboardCapitalization.None,
                                    autoCorrectEnabled = false,
                                ),
                                keyboardActions = KeyboardActions(
                                    onGo = { onSignInWithFediverse(serverOrigin, fediverseHandle) }
                                ),
                                colors = fediTextFieldColors(),
                                modifier = Modifier.fillMaxWidth(),
                            )

                            Button(
                                onClick = { onSignInWithFediverse(serverOrigin, fediverseHandle) },
                                enabled = !uiState.authBusy,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = FediColors.Accent,
                                    contentColor = FediColors.AccentInk,
                                ),
                                shape = FediColors.ControlShape,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp),
                            ) {
                                if (uiState.authBusy) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        color = FediColors.AccentInk,
                                        strokeWidth = 2.dp,
                                    )
                                } else {
                                    Text(
                                        text = "Sign in with Fediverse",
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                }
                            }
                        }
                    }
                }

                // Fallback: Manual token entry
                Surface(
                    shape = FediColors.PanelShape,
                    color = FediColors.Surface,
                    border = FediColors.PanelBorder,
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        TextButton(
                            onClick = { manualExpanded = !manualExpanded },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .padding(horizontal = 8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Or connect with a scrobble token",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = FediColors.Muted,
                                )
                                Icon(
                                    imageVector = if (manualExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = if (manualExpanded) "Collapse manual token" else "Expand manual token",
                                    tint = FediColors.Muted,
                                )
                            }
                        }

                        AnimatedVisibility(visible = manualExpanded) {
                            Column(
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                OutlinedTextField(
                                    value = manualToken,
                                    onValueChange = { manualToken = it },
                                    label = { Text("Personal ListenBrainz token") },
                                    placeholder = { Text("fs_...") },
                                    singleLine = true,
                                    visualTransformation = PasswordVisualTransformation(),
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Password,
                                        imeAction = ImeAction.Done,
                                        autoCorrectEnabled = false,
                                    ),
                                    keyboardActions = KeyboardActions(
                                        onDone = { onConnectToken(serverOrigin, manualToken) }
                                    ),
                                    colors = fediTextFieldColors(),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                OutlinedButton(
                                    onClick = { onConnectToken(serverOrigin, manualToken) },
                                    enabled = !uiState.authBusy && manualToken.isNotBlank(),
                                    shape = FediColors.ControlShape,
                                    border = BorderStroke(1.dp, FediColors.ControlBorder),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp),
                                ) {
                                    Text("Connect token")
                                }
                            }
                        }
                    }
                }
            } else {
                // Step 2: Notification Access Wizard
                Surface(
                    shape = FediColors.PanelShape,
                    color = FediColors.Surface,
                    border = FediColors.WarmPanelBorder,
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Text(
                            text = "STEP 2 OF 2 · PLAYBACK DETECTION",
                            style = MaterialTheme.typography.labelMedium,
                            color = FediColors.Accent,
                        )
                        Text(
                            text = "Detect music automatically",
                            style = MaterialTheme.typography.displaySmall,
                        )
                        Text(
                            text = "Connected as ${settings.handle}. Allow Notification Access so FediScrobble can read active music playback sessions from Spotify, Bandcamp, Tidal, Plexamp, and other players.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = FediColors.Muted,
                        )
                        Text(
                            text = "Privacy promise: FediScrobble ignores all regular messages and notifications — it only inspects active media sessions.",
                            style = MaterialTheme.typography.bodySmall,
                            color = FediColors.Ink.copy(alpha = 0.85f),
                        )

                        Surface(
                            shape = FediColors.ControlShape,
                            color = if (listenerGranted) FediColors.Accent.copy(alpha = 0.12f) else FediColors.SurfaceRaised,
                            border = BorderStroke(
                                1.dp,
                                if (listenerGranted) FediColors.Accent else FediColors.ControlBorder,
                            ),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                if (listenerGranted) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = FediColors.Accent,
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(FediColors.Warm)
                                    )
                                }
                                Text(
                                    text = if (listenerGranted) {
                                        "Notification Access enabled"
                                    } else {
                                        "Notification Access not yet enabled"
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (listenerGranted) FediColors.Accent else FediColors.Ink,
                                )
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
                            Text(
                                if (listenerGranted) "Review Notification Access" else "Open Notification Access settings"
                            )
                        }

                        if (!listenerGranted) {
                            TextButton(
                                onClick = onRecheckPermission,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp),
                            ) {
                                Text("I enabled it — re-check status", color = FediColors.Muted)
                            }
                        }

                        // Collapsible Android 13+ Restricted Settings walkthrough for sideloaded APKs
                        Surface(
                            shape = FediColors.ControlShape,
                            color = FediColors.SurfaceRaised,
                            border = BorderStroke(
                                1.dp,
                                if (isAndroid13Plus && !listenerGranted) {
                                    FediColors.Warm.copy(alpha = 0.55f)
                                } else {
                                    FediColors.Line
                                },
                            ),
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                TextButton(
                                    onClick = { restrictedSettingsExpanded = !restrictedSettingsExpanded },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .padding(horizontal = 6.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "Sideloaded on Android 13+? Allow Restricted Settings",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = if (isAndroid13Plus && !listenerGranted) FediColors.Warm else FediColors.Ink,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Icon(
                                            imageVector = if (restrictedSettingsExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                            contentDescription = if (restrictedSettingsExpanded) {
                                                "Collapse Restricted Settings guide"
                                            } else {
                                                "Expand Restricted Settings guide"
                                            },
                                            tint = FediColors.Muted,
                                        )
                                    }
                                }

                                AnimatedVisibility(visible = restrictedSettingsExpanded) {
                                    Column(
                                        modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            text = "If the Notification Access switch is greyed out after installing from GitHub Releases or Obtainium:",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = FediColors.Muted,
                                        )
                                        Text(
                                            text = "1. Tap Open App info below.\n2. Tap the 3-dot menu (⋮) in the top-right corner.\n3. Choose Allow restricted settings, then return and enable Notification Access.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = FediColors.Ink,
                                        )
                                        OutlinedButton(
                                            onClick = { openAppDetailsSettings(context) },
                                            shape = FediColors.ControlShape,
                                            border = BorderStroke(1.dp, FediColors.ControlBorder),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 4.dp)
                                                .heightIn(min = 48.dp),
                                        ) {
                                            Text("Open App info")
                                        }
                                    }
                                }
                            }
                        }

                        // Live Battery optimization status row
                        Surface(
                            shape = FediColors.ControlShape,
                            color = if (batteryUnrestricted) FediColors.Accent.copy(alpha = 0.12f) else FediColors.SurfaceRaised,
                            border = BorderStroke(
                                1.dp,
                                if (batteryUnrestricted) FediColors.Accent else FediColors.ControlBorder,
                            ),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                if (batteryUnrestricted) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = FediColors.Accent,
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(FediColors.Warm)
                                    )
                                }
                                Text(
                                    text = if (batteryUnrestricted) {
                                        "Battery optimization: Unrestricted"
                                    } else {
                                        "Battery optimization: Restricted"
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (batteryUnrestricted) FediColors.Accent else FediColors.Ink,
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = { openBatteryOptimizationSettings(context) },
                            shape = FediColors.ControlShape,
                            border = BorderStroke(1.dp, FediColors.ControlBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                        ) {
                            Text("Battery settings (recommended: Unrestricted)")
                        }

                        Spacer(Modifier.height(4.dp))

                        Button(
                            onClick = onFinish,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = FediColors.Accent,
                                contentColor = FediColors.AccentInk,
                            ),
                            shape = FediColors.ControlShape,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                        ) {
                            Text(
                                text = if (listenerGranted) "Open Turntable" else "Continue anyway",
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun fediTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = FediColors.Accent,
    unfocusedBorderColor = FediColors.ControlBorder,
    focusedContainerColor = FediColors.SurfaceInput,
    unfocusedContainerColor = FediColors.SurfaceInput,
    focusedTextColor = FediColors.Ink,
    unfocusedTextColor = FediColors.Ink,
    focusedLabelColor = FediColors.Accent,
    unfocusedLabelColor = FediColors.Muted,
    focusedPlaceholderColor = FediColors.Muted.copy(alpha = 0.7f),
    unfocusedPlaceholderColor = FediColors.Muted.copy(alpha = 0.7f),
    cursorColor = FediColors.Accent,
)

internal fun openNotificationListenerSettings(context: Context) {
    val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
        .onFailure { openSystemSettingsFallback(context) }
}

internal fun openBatteryOptimizationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
        .onFailure { openSystemSettingsFallback(context) }
}

internal fun openAppDetailsSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.fromParts("package", context.packageName, null)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
        .onFailure { openSystemSettingsFallback(context) }
}

private fun openSystemSettingsFallback(context: Context) {
    val fallback = Intent(Settings.ACTION_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(fallback) }
}
