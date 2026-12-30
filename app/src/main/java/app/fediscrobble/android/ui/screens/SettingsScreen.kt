package app.fediscrobble.android.ui.screens

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import app.fediscrobble.android.BuildConfig
import app.fediscrobble.android.data.AppSettings
import app.fediscrobble.android.scrobble.AutomationCommandProcessor
import app.fediscrobble.android.scrobble.RecognitionCatalog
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
    onMinDurationChanged: (Int) -> Unit = {},
    onMaxDelayChanged: (Int) -> Unit = {},
    onCleanSpotifySmartShuffleChanged: (Boolean) -> Unit = {},
    onScrobbleSpotifyNonMusicChanged: (Boolean) -> Unit = {},
    onScrobbleRemotePlaybackChanged: (Boolean) -> Unit = {},
    blocklistCount: Int = 0,
    localLogCount: Int = 0,
    postNotificationsGranted: Boolean = true,
    onOpenBlocklist: () -> Unit = {},
    onOpenLocalLogBackup: () -> Unit = {},
    onToggleOngoingNotification: (Boolean) -> Unit = {},
    onToggleNotificationShowBlock: (Boolean) -> Unit = {},
    onToggleRecognitionScrobbling: (Boolean) -> Unit = {},
    onToggleRecognitionPackage: (String, Boolean) -> Unit = { _, _ -> },
    onRecognitionCooldownChanged: (Int) -> Unit = {},
    onToggleSyncPlayerRating: (Boolean) -> Unit = {},
    onToggleSyncPlayerUnlove: (Boolean) -> Unit = {},
    onToggleSyncEditRulesToServer: (Boolean) -> Unit = {},
    // Wave 2 callbacks
    onSelectThemeMode: (String) -> Unit = {},
    onToggleDynamicColor: (Boolean) -> Unit = {},
    onToggleSurfaceBlur: (Boolean) -> Unit = {},
    onToggleDigestWeekly: (Boolean) -> Unit = {},
    onToggleDigestMonthly: (Boolean) -> Unit = {},
    onToggleDigestYearly: (Boolean) -> Unit = {},
    onToggleAutomationEnabled: (Boolean) -> Unit = {},
    onToggleAutomationRequireSecret: (Boolean) -> Unit = {},
    automationSecretPreview: String? = null,
    onRotateAutomationSecret: () -> Unit = {},
    onClearAutomationSecret: () -> Unit = {},
    proxyUsernamePreview: String = "",
    proxyHasPassword: Boolean = false,
    proxyTestStatus: String? = null,
    onSaveProxySettings: (type: String, host: String, port: Int, username: String, password: String) -> Unit = { _, _, _, _, _ -> },
    onClearProxyCredentials: () -> Unit = {},
    onTestProxyConnection: () -> Unit = {},
    listenerBound: Boolean = false,
    batteryUnrestricted: Boolean = false,
    onRequestRebind: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    var showSignOutDialog by remember { mutableStateOf(false) }
    var showClearFailedDialog by remember { mutableStateOf(false) }
    var showAutomationHelpDialog by remember { mutableStateOf(false) }
    var sliderVal by remember(settings.thresholdPercent) {
        mutableFloatStateOf(settings.thresholdPercent.toFloat())
    }
    var minDurationVal by remember(settings.minDurationSeconds) {
        mutableFloatStateOf(settings.minDurationSeconds.toFloat())
    }
    var maxDelayVal by remember(settings.maxDelaySeconds) {
        mutableFloatStateOf(settings.maxDelaySeconds.toFloat())
    }
    var recognitionCooldownVal by remember(settings.recognitionCooldownMinutes) {
        mutableFloatStateOf(settings.recognitionCooldownMinutes.toFloat())
    }
    var proxyTypeInput by remember(settings.proxyType) { mutableStateOf(settings.proxyType) }
    var proxyHostInput by remember(settings.proxyHost) { mutableStateOf(settings.proxyHost) }
    var proxyPortInput by remember(settings.proxyPort) {
        mutableStateOf(if (settings.proxyPort > 0) settings.proxyPort.toString() else "")
    }
    var proxyUserInput by remember(proxyUsernamePreview) { mutableStateOf(proxyUsernamePreview) }
    var proxyPassInput by remember { mutableStateOf("") }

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
                // Group 1: Account & privacy
                SectionLabel("Account & privacy")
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

                // Group 2: Scrobbling
                SectionLabel("Scrobbling")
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
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Scrobble threshold",
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    text = "${sliderVal.roundToInt()}%",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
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
                                    inactiveTrackColor = FediColors.SurfaceRaised,
                                ),
                            )
                        }

                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Minimum track duration",
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    Text(
                                        text = "Skip tracks shorter than this",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = FediColors.Muted,
                                    )
                                }
                                Text(
                                    text = formatTimingDuration(minDurationVal.roundToInt()),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    color = FediColors.Accent,
                                )
                            }
                            Slider(
                                value = minDurationVal,
                                onValueChange = { minDurationVal = it },
                                onValueChangeFinished = {
                                    onMinDurationChanged(minDurationVal.roundToInt())
                                },
                                valueRange = AppSettings.MIN_DURATION_MIN_SECONDS.toFloat()..AppSettings.MIN_DURATION_MAX_SECONDS.toFloat(),
                                steps = 21,
                                colors = SliderDefaults.colors(
                                    thumbColor = FediColors.Accent,
                                    activeTrackColor = FediColors.Accent,
                                    inactiveTrackColor = FediColors.SurfaceRaised,
                                ),
                            )
                        }

                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Maximum scrobble delay",
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    Text(
                                        text = "Scrobble long tracks after this delay",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = FediColors.Muted,
                                    )
                                }
                                Text(
                                    text = formatTimingDuration(maxDelayVal.roundToInt()),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    color = FediColors.Accent,
                                )
                            }
                            Slider(
                                value = maxDelayVal,
                                onValueChange = { maxDelayVal = it },
                                onValueChangeFinished = {
                                    onMaxDelayChanged(maxDelayVal.roundToInt())
                                },
                                valueRange = AppSettings.MAX_DELAY_MIN_SECONDS.toFloat()..AppSettings.MAX_DELAY_MAX_SECONDS.toFloat(),
                                steps = 14,
                                colors = SliderDefaults.colors(
                                    thumbColor = FediColors.Accent,
                                    activeTrackColor = FediColors.Accent,
                                    inactiveTrackColor = FediColors.SurfaceRaised,
                                ),
                            )
                        }

                        HorizontalDivider(color = FediColors.Line)

                        SettingsSwitchRow(
                            title = "Clean YouTube Music tags",
                            subtitle = "Strip Topic and Official Video clutter",
                            checked = settings.cleanYouTubeTags,
                            onCheckedChange = { onCleanYouTubeChanged(!settings.cleanYouTubeTags) },
                        )

                        SettingsSwitchRow(
                            title = "Clean Spotify Smart Shuffle tags",
                            subtitle = "Remove recommended artist suffixes",
                            checked = settings.cleanSpotifySmartShuffle,
                            onCheckedChange = { onCleanSpotifySmartShuffleChanged(!settings.cleanSpotifySmartShuffle) },
                        )

                        SettingsSwitchRow(
                            title = "Scrobble Spotify podcasts & audiobooks",
                            subtitle = "Off by default to keep music history clean",
                            checked = settings.scrobbleSpotifyNonMusic,
                            onCheckedChange = { onScrobbleSpotifyNonMusicChanged(!settings.scrobbleSpotifyNonMusic) },
                        )

                        SettingsSwitchRow(
                            title = "Scrobble remote & Cast playback",
                            subtitle = "Allow Spotify Connect and Chromecast sessions",
                            checked = settings.scrobbleRemotePlayback,
                            onCheckedChange = { onScrobbleRemotePlaybackChanged(!settings.scrobbleRemotePlayback) },
                        )

                        Text(
                            text = "Audio ads are always filtered automatically.",
                            style = MaterialTheme.typography.bodySmall,
                            color = FediColors.Muted,
                            modifier = Modifier.padding(top = 2.dp),
                        )

                        HorizontalDivider(color = FediColors.Line)

                        SettingsSwitchRow(
                            title = "Sync player likes to FediScrobble love",
                            subtitle = "Heart or thumbs-up in supported players marks the track loved",
                            checked = settings.syncPlayerRatingToLove,
                            onCheckedChange = { onToggleSyncPlayerRating(!settings.syncPlayerRatingToLove) },
                        )

                        if (settings.syncPlayerRatingToLove) {
                            SettingsSwitchRow(
                                title = "Also unlove when rating removed",
                                subtitle = "Remove FediScrobble love when thumbs-down or unhearted",
                                checked = settings.syncPlayerUnlove,
                                onCheckedChange = { onToggleSyncPlayerUnlove(!settings.syncPlayerUnlove) },
                            )
                        }
                    }
                }

                // Music recognition scrobbling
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
                            text = "Music recognition",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        SettingsSwitchRow(
                            title = "Scrobble recognized songs",
                            subtitle = "Log songs identified by Shazam, Audile, Ambient Music Mod, or Now Playing notifications",
                            checked = settings.recognitionScrobblingEnabled,
                            onCheckedChange = { onToggleRecognitionScrobbling(!settings.recognitionScrobblingEnabled) },
                        )
                        if (settings.recognitionScrobblingEnabled) {
                            HorizontalDivider(color = FediColors.Line)
                            for (spec in RecognitionCatalog.SUPPORTED_APPS) {
                                SettingsSwitchRow(
                                    title = spec.displayName,
                                    subtitle = spec.note ?: spec.packageName,
                                    checked = spec.packageName in settings.recognitionEnabledPackages,
                                    onCheckedChange = {
                                        onToggleRecognitionPackage(
                                            spec.packageName,
                                            spec.packageName !in settings.recognitionEnabledPackages,
                                        )
                                    },
                                )
                            }
                            HorizontalDivider(color = FediColors.Line)
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = "Duplicate cooldown",
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    Text(
                                        text = "${recognitionCooldownVal.roundToInt()} min",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = FediColors.Accent,
                                    )
                                }
                                Slider(
                                    value = recognitionCooldownVal,
                                    onValueChange = { recognitionCooldownVal = it },
                                    onValueChangeFinished = {
                                        onRecognitionCooldownChanged(recognitionCooldownVal.roundToInt())
                                    },
                                    valueRange = 5f..120f,
                                    steps = 22,
                                    colors = SliderDefaults.colors(
                                        thumbColor = FediColors.Accent,
                                        activeTrackColor = FediColors.Accent,
                                        inactiveTrackColor = Color(0xFF1A2231),
                                    ),
                                )
                            }
                        }
                    }
                }

                // Offline queue & Android permissions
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
                        val listenerStatusLabel = when {
                            !listenerGranted -> "not enabled"
                            listenerBound -> "active"
                            else -> "disconnected"
                        }
                        Text(
                            text = "$pendingCount queued · $failedCount needing attention · Listener $listenerStatusLabel",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (listenerGranted && !listenerBound) FediColors.Warm else FediColors.Muted,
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

                // Group 3: Rules & blocklist
                SectionLabel("Rules & blocklist")
                Surface(
                    shape = FediColors.PanelShape,
                    color = FediColors.Surface,
                    border = FediColors.PanelBorder,
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        SettingsLinkRow(
                            title = "Tag rules",
                            subtitle = "$simpleRuleCount simple · $regexRuleCount regex & extraction",
                            onClick = onOpenTagRules,
                        )
                        HorizontalDivider(color = FediColors.Line)
                        SettingsLinkRow(
                            title = "Blocklist",
                            subtitle = "$blocklistCount blocked · auto-skip & mute rules",
                            onClick = onOpenBlocklist,
                        )
                        HorizontalDivider(color = FediColors.Line)
                        SettingsSwitchRow(
                            title = "Sync regex rules with server",
                            subtitle = "Save rules to your FediScrobble account when supported",
                            checked = settings.syncEditRulesToServer,
                            onCheckedChange = { onToggleSyncEditRulesToServer(!settings.syncEditRulesToServer) },
                        )
                    }
                }

                // Group 4: Notifications
                SectionLabel("Notifications")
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
                            title = "Ongoing scrobble notification",
                            subtitle = "Show live track progress with Edit, Love, and Cancel/Block actions",
                            checked = settings.showOngoingNotification,
                            onCheckedChange = { onToggleOngoingNotification(!settings.showOngoingNotification) },
                        )
                        if (!postNotificationsGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            OutlinedButton(
                                onClick = { openAppNotificationSettings(context) },
                                shape = FediColors.ControlShape,
                                border = BorderStroke(1.dp, FediColors.ControlBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp),
                            ) {
                                Text("Open notification settings")
                            }
                        }
                        if (settings.showOngoingNotification) {
                            HorizontalDivider(color = FediColors.Line)
                            SettingsSwitchRow(
                                title = "Show Block button instead of Cancel",
                                subtitle = "Android caps notifications at 3 actions (Edit, Love, Cancel or Block)",
                                checked = settings.notificationShowBlockAction,
                                onCheckedChange = { onToggleNotificationShowBlock(!settings.notificationShowBlockAction) },
                            )
                        }
                        HorizontalDivider(color = FediColors.Line)
                        Text("Listening digests", style = MaterialTheme.typography.titleMedium)
                        SettingsSwitchRow(
                            title = "Weekly top-scrobbles digest",
                            subtitle = "Posted Monday mornings with last week's highlights",
                            checked = settings.digestWeeklyEnabled,
                            onCheckedChange = { onToggleDigestWeekly(!settings.digestWeeklyEnabled) },
                        )
                        SettingsSwitchRow(
                            title = "Monthly digest",
                            subtitle = "Posted on the 1st of each month",
                            checked = settings.digestMonthlyEnabled,
                            onCheckedChange = { onToggleDigestMonthly(!settings.digestMonthlyEnabled) },
                        )
                        SettingsSwitchRow(
                            title = "Yearly digest",
                            subtitle = "Posted on January 1st",
                            checked = settings.digestYearlyEnabled,
                            onCheckedChange = { onToggleDigestYearly(!settings.digestYearlyEnabled) },
                        )
                    }
                }

                // Group 5: Data & backup
                SectionLabel("Data & backup")
                Surface(
                    shape = FediColors.PanelShape,
                    color = FediColors.Surface,
                    border = FediColors.PanelBorder,
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        SettingsLinkRow(
                            title = "Local log & JSON backup",
                            subtitle = if (settings.localLogEnabled) {
                                "$localLogCount local entries · CSV/JSONL export & settings restore"
                            } else {
                                "Local log off · JSON backup & restore available"
                            },
                            onClick = onOpenLocalLogBackup,
                        )
                    }
                }

                // Group 6: Appearance & app
                SectionLabel("Appearance & app")
                Surface(
                    shape = FediColors.PanelShape,
                    color = FediColors.Surface,
                    border = FediColors.PanelBorder,
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("Theme", style = MaterialTheme.typography.titleMedium)
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf(
                                AppSettings.THEME_NOCTURNAL to "Nocturnal",
                                AppSettings.THEME_DARK to "OLED",
                                AppSettings.THEME_LIGHT to "Light",
                                AppSettings.THEME_SYSTEM to "System",
                            ).forEach { (mode, label) ->
                                FilterChip(
                                    selected = settings.themeMode == mode,
                                    onClick = { onSelectThemeMode(mode) },
                                    label = { Text(label) },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                )
                            }
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            SettingsSwitchRow(
                                title = "Material You dynamic color",
                                subtitle = "Adapt surfaces and accent roles from your Android wallpaper",
                                checked = settings.dynamicColorEnabled,
                                onCheckedChange = { onToggleDynamicColor(!settings.dynamicColorEnabled) },
                            )
                            SettingsSwitchRow(
                                title = "Ambient backdrop blur",
                                subtitle = "Subtle blur on background glow (disabled automatically under reduced motion)",
                                checked = settings.surfaceBlurEnabled,
                                onCheckedChange = { onToggleSurfaceBlur(!settings.surfaceBlurEnabled) },
                            )
                        }
                        HorizontalDivider(color = FediColors.Line)
                        Text(
                            text = "FediScrobble Android v${BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = "ListenBrainz /1/ & FediScrobble mobile API · Zero telemetry",
                            style = MaterialTheme.typography.bodySmall,
                            color = FediColors.Muted,
                        )
                    }
                }

                // Automation (Tasker / MacroDroid)
                SectionLabel("Automation (Tasker / MacroDroid)")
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
                            onCheckedChange = { onToggleAutomationEnabled(!settings.automationIntentsEnabled) },
                        )
                        if (settings.automationIntentsEnabled) {
                            HorizontalDivider(color = FediColors.Line)
                            SettingsSwitchRow(
                                title = "Require shared secret (extra_secret)",
                                subtitle = "Recommended: reject broadcasts missing a matching secret string",
                                checked = settings.automationRequireSecret,
                                onCheckedChange = { onToggleAutomationRequireSecret(!settings.automationRequireSecret) },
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
                                                clipboard.setText(AnnotatedString(automationSecretPreview))
                                            }
                                        },
                                        enabled = !automationSecretPreview.isNullOrBlank(),
                                        border = BorderStroke(1.dp, FediColors.ControlBorder),
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                    ) { Text("Copy") }
                                    OutlinedButton(
                                        onClick = onRotateAutomationSecret,
                                        border = BorderStroke(1.dp, FediColors.ControlBorder),
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                    ) { Text("Rotate") }
                                    OutlinedButton(
                                        onClick = onClearAutomationSecret,
                                        enabled = !automationSecretPreview.isNullOrBlank(),
                                        border = BorderStroke(1.dp, FediColors.Danger.copy(alpha = 0.6f)),
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                    ) { Text("Revoke", color = FediColors.Danger) }
                                }
                            }
                            OutlinedButton(
                                onClick = { showAutomationHelpDialog = true },
                                border = BorderStroke(1.dp, FediColors.ControlBorder),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            ) {
                                Text("View broadcast intent actions")
                            }
                        }
                    }
                }

                // Network Proxy
                SectionLabel("Network proxy")
                Surface(
                    shape = FediColors.PanelShape,
                    color = FediColors.Surface,
                    border = FediColors.PanelBorder,
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                AppSettings.PROXY_NONE to "Direct (None)",
                                AppSettings.PROXY_HTTP to "HTTP",
                                AppSettings.PROXY_SOCKS to "SOCKS5",
                            ).forEach { (type, label) ->
                                FilterChip(
                                    selected = proxyTypeInput == type,
                                    onClick = {
                                        proxyTypeInput = type
                                        if (type == AppSettings.PROXY_NONE) {
                                            onSaveProxySettings(AppSettings.PROXY_NONE, "", 0, "", "")
                                        }
                                    },
                                    label = { Text(label) },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                )
                            }
                        }
                        if (proxyTypeInput != AppSettings.PROXY_NONE) {
                            OutlinedTextField(
                                value = proxyHostInput,
                                onValueChange = { proxyHostInput = it },
                                label = { Text("Proxy host (e.g. 127.0.0.1)") },
                                singleLine = true,
                                colors = fediTextFieldColors(),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = proxyPortInput,
                                onValueChange = { proxyPortInput = it.filter { ch -> ch.isDigit() }.take(5) },
                                label = { Text("Port (1–65535)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                colors = fediTextFieldColors(),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            if (proxyTypeInput == AppSettings.PROXY_HTTP) {
                                OutlinedTextField(
                                    value = proxyUserInput,
                                    onValueChange = { proxyUserInput = it },
                                    label = { Text("Username (optional)") },
                                    singleLine = true,
                                    colors = fediTextFieldColors(),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                OutlinedTextField(
                                    value = proxyPassInput,
                                    onValueChange = { proxyPassInput = it },
                                    label = { Text(if (proxyHasPassword) "Password (saved — enter to replace)" else "Password (optional)") },
                                    singleLine = true,
                                    visualTransformation = PasswordVisualTransformation(),
                                    colors = fediTextFieldColors(),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            } else {
                                Text(
                                    text = "SOCKS5 authentication is not supported by OkHttp; only unauthenticated SOCKS5 proxies can be used.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = FediColors.Muted,
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Button(
                                    onClick = {
                                        val isHttp = proxyTypeInput == AppSettings.PROXY_HTTP
                                        onSaveProxySettings(
                                            proxyTypeInput,
                                            proxyHostInput,
                                            proxyPortInput.toIntOrNull() ?: 0,
                                            if (isHttp) proxyUserInput else "",
                                            if (isHttp) proxyPassInput else "",
                                        )
                                        proxyPassInput = ""
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = FediColors.Accent, contentColor = FediColors.AccentInk),
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                ) { Text("Save proxy") }
                                OutlinedButton(
                                    onClick = onTestProxyConnection,
                                    border = BorderStroke(1.dp, FediColors.ControlBorder),
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                ) { Text("Test") }
                            }
                            if (proxyUserInput.isNotBlank() || proxyHasPassword) {
                                OutlinedButton(
                                    onClick = {
                                        proxyUserInput = ""
                                        proxyPassInput = ""
                                        onClearProxyCredentials()
                                    },
                                    border = BorderStroke(1.dp, FediColors.Danger.copy(alpha = 0.6f)),
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                ) {
                                    Text("Clear proxy credentials", color = FediColors.Danger)
                                }
                            }
                            if (!proxyTestStatus.isNullOrBlank()) {
                                Text(proxyTestStatus, style = MaterialTheme.typography.bodySmall, color = FediColors.Accent)
                            }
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
                        contentColor = FediColors.OnDanger,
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
private fun SectionLabel(title: String) {
    Text(
        text = title.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        color = FediColors.Muted,
        modifier = Modifier.padding(horizontal = 4.dp),
    )
}

@Composable
private fun SettingsLinkRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(FediColors.ControlShape)
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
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
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = FediColors.Muted,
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

internal fun formatTimingDuration(seconds: Int): String {
    val clamped = seconds.coerceAtLeast(0)
    return if (clamped < 60) {
        "${clamped}s"
    } else {
        "${clamped / 60}m ${clamped % 60}s"
    }
}

internal fun openAppNotificationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}
