package app.fediscrobble.android.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.fediscrobble.android.BuildConfig
import app.fediscrobble.android.data.AppSettings
import app.fediscrobble.android.scrobble.RecognitionCatalog
import app.fediscrobble.android.ui.theme.FediColors
import coil.compose.AsyncImage
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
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
    onSignOut: () -> Unit,
    onMinDurationChanged: (Int) -> Unit = {},
    onMaxDelayChanged: (Int) -> Unit = {},
    onCleanSpotifySmartShuffleChanged: (Boolean) -> Unit = {},
    onScrobbleSpotifyNonMusicChanged: (Boolean) -> Unit = {},
    onScrobbleRemotePlaybackChanged: (Boolean) -> Unit = {},
    albumCacheCount: Int = 0,
    onToggleAutoFetchMissingAlbum: (Boolean) -> Unit = {},
    onSelectAlbumLookupSource: (String) -> Unit = {},
    onClearAlbumCache: () -> Unit = {},
    blocklistCount: Int = 0,
    localLogCount: Int = 0,
    postNotificationsGranted: Boolean = true,
    onOpenBlocklist: () -> Unit = {},
    onOpenLocalLogBackup: () -> Unit = {},
    onOpenMusicRecognition: () -> Unit = {},
    onOpenOfflineQueueSystem: () -> Unit = {},
    onOpenAutomation: () -> Unit = {},
    onOpenNetworkProxy: () -> Unit = {},
    onToggleOngoingNotification: (Boolean) -> Unit = {},
    onSelectNotificationThirdAction: (String) -> Unit = {},
    onTogglePromptNewMediaApps: (Boolean) -> Unit = {},
    onToggleSyncPlayerRating: (Boolean) -> Unit = {},
    onToggleSyncPlayerUnlove: (Boolean) -> Unit = {},
    onToggleSyncEditRulesToServer: (Boolean) -> Unit = {},
    onSelectThemeMode: (String) -> Unit = {},
    onToggleDynamicColor: (Boolean) -> Unit = {},
    onToggleSurfaceBlur: (Boolean) -> Unit = {},
    onToggleDigestWeekly: (Boolean) -> Unit = {},
    onToggleDigestMonthly: (Boolean) -> Unit = {},
    onToggleDigestYearly: (Boolean) -> Unit = {},
    automationSecretPreview: String? = null,
    listenerBound: Boolean = false,
    batteryUnrestricted: Boolean = false,
    onRequestRebind: () -> Unit = {},
    onOpenReauth: () -> Unit = {},
    pendingLoveCount: Int = 0,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var showSignOutDialog by remember { mutableStateOf(false) }
    var sliderVal by remember(settings.thresholdPercent) {
        mutableFloatStateOf(settings.thresholdPercent.toFloat())
    }
    var minDurationVal by remember(settings.minDurationSeconds) {
        mutableFloatStateOf(settings.minDurationSeconds.toFloat())
    }
    var maxDelayVal by remember(settings.maxDelaySeconds) {
        mutableFloatStateOf(settings.maxDelaySeconds.toFloat())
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
                // Section 1: Account & privacy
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

                        if (settings.authExpired) {
                            Surface(
                                shape = FediColors.ControlShape,
                                color = FediColors.Warm.copy(alpha = 0.12f),
                                border = BorderStroke(1.dp, FediColors.Warm.copy(alpha = 0.45f)),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.Top,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.WarningAmber,
                                            contentDescription = null,
                                            tint = FediColors.Warm,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            Text(
                                                text = "Session expired",
                                                style = MaterialTheme.typography.titleSmall,
                                                color = FediColors.Ink,
                                            )
                                            Text(
                                                text = expiredSessionSubtitle(
                                                    pendingCount = pendingCount,
                                                    pendingLoveCount = pendingLoveCount,
                                                ),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = FediColors.Muted,
                                            )
                                        }
                                    }
                                    Button(
                                        onClick = onOpenReauth,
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
                                            text = "Sign in again",
                                            style = MaterialTheme.typography.labelLarge,
                                        )
                                    }
                                }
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

                        if (settings.profileUrl.isNotBlank()) {
                            var copiedRelMe by remember { mutableStateOf(false) }
                            Surface(
                                shape = FediColors.ControlShape,
                                color = FediColors.SurfaceRaised,
                                border = FediColors.PanelBorder,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Fediverse verification link",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = FediColors.Ink,
                                        )
                                        Text(
                                            text = "Paste this link in your Mastodon profile fields to show a verified badge.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = FediColors.Muted,
                                        )
                                        Text(
                                            text = settings.profileUrl,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = FediColors.Accent,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                            clipboard?.setPrimaryClip(
                                                ClipData.newPlainText("FediScrobble profile URL", settings.profileUrl)
                                            )
                                            copiedRelMe = true
                                        },
                                        modifier = Modifier.size(48.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ContentCopy,
                                            contentDescription = if (copiedRelMe) "Copied verification link" else "Copy verification link",
                                            tint = if (copiedRelMe) FediColors.Accent else FediColors.Muted,
                                        )
                                    }
                                }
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

                // Section 2: Scrobbling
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
                                modifier = Modifier.semantics {
                                    contentDescription = "Scrobble threshold"
                                    stateDescription = "${sliderVal.roundToInt()} percent"
                                },
                            )
                        }

                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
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
                                modifier = Modifier.semantics {
                                    contentDescription = "Minimum track duration"
                                    stateDescription = formatTimingDuration(minDurationVal.roundToInt())
                                },
                            )
                        }

                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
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
                                modifier = Modifier.semantics {
                                    contentDescription = "Maximum scrobble delay"
                                    stateDescription = formatTimingDuration(maxDelayVal.roundToInt())
                                },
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
                            title = "Auto-fetch missing album",
                            subtitle = "Look up blank album tags from local cache or metadata services",
                            checked = settings.autoFetchMissingAlbum,
                            onCheckedChange = { onToggleAutoFetchMissingAlbum(!settings.autoFetchMissingAlbum) },
                        )

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Lookup source",
                                style = MaterialTheme.typography.labelLarge,
                                color = FediColors.Muted,
                            )
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                listOf(
                                    AppSettings.ALBUM_SOURCE_LOCAL_ONLY to "Local cache only",
                                    AppSettings.ALBUM_SOURCE_MUSICBRAINZ to "Local cache & MusicBrainz",
                                    AppSettings.ALBUM_SOURCE_MUSICBRAINZ_ITUNES to "Local cache, MusicBrainz & iTunes",
                                ).forEach { (sourceKey, label) ->
                                    val selected = settings.albumLookupSource == sourceKey
                                    FilterChip(
                                        selected = selected,
                                        onClick = { onSelectAlbumLookupSource(sourceKey) },
                                        label = {
                                            Text(
                                                text = label,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        },
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = "Album cache",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = FediColors.Ink,
                                )
                                Text(
                                    text = "$albumCacheCount cached ${if (albumCacheCount == 1) "entry" else "entries"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = FediColors.Muted,
                                )
                            }
                            OutlinedButton(
                                onClick = onClearAlbumCache,
                                enabled = albumCacheCount > 0,
                                shape = FediColors.ControlShape,
                                border = BorderStroke(1.dp, FediColors.ControlBorder),
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text("Clear")
                            }
                        }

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

                        HorizontalDivider(color = FediColors.Line)

                        SettingsLinkRow(
                            title = "Music recognition",
                            subtitle = musicRecognitionSummary(settings),
                            onClick = onOpenMusicRecognition,
                        )
                    }
                }

                // Section 3: Notifications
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
                            subtitle = "Show live track progress with Edit, Love, and Share/Cancel/Block actions",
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
                            val thirdActionExplanation = when (settings.notificationThirdAction) {
                                AppSettings.NOTIF_THIRD_ACTION_SHARE ->
                                    "Always shows Share alongside Edit and Love"
                                AppSettings.NOTIF_THIRD_ACTION_BLOCK ->
                                    "Shows Block alongside Edit and Love"
                                else ->
                                    "Shows Cancel while pending, then Share once scrobbled"
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "Third notification button",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    text = thirdActionExplanation,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = FediColors.Muted,
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    listOf(
                                        AppSettings.NOTIF_THIRD_ACTION_CANCEL_OR_SHARE to "Cancel → Share",
                                        AppSettings.NOTIF_THIRD_ACTION_SHARE to "Always Share",
                                        AppSettings.NOTIF_THIRD_ACTION_BLOCK to "Block",
                                    ).forEach { (mode, label) ->
                                        FilterChip(
                                            selected = settings.notificationThirdAction == mode,
                                            onClick = { onSelectNotificationThirdAction(mode) },
                                            label = { Text(label) },
                                            modifier = Modifier.heightIn(min = 48.dp),
                                        )
                                    }
                                }
                            }
                        }
                        HorizontalDivider(color = FediColors.Line)
                        SettingsSwitchRow(
                            title = "Prompt for new media apps",
                            subtitle = "Notify when an unlisted media app plays so you can scrobble or ignore it in one tap",
                            checked = settings.promptNewMediaApps,
                            onCheckedChange = { onTogglePromptNewMediaApps(!settings.promptNewMediaApps) },
                        )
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

                // Section 4: Appearance & app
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
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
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

                // Section 5: Advanced & tools
                SectionLabel("Advanced & tools")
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
                        val offlineQueueWarning = failedCount > 0 || (listenerGranted && !listenerBound)
                        SettingsLinkRow(
                            title = "Offline queue & system",
                            subtitle = offlineQueueSummary(
                                pendingCount = pendingCount,
                                failedCount = failedCount,
                                listenerGranted = listenerGranted,
                                listenerBound = listenerBound,
                                pendingLoveCount = pendingLoveCount,
                            ),
                            subtitleColor = if (offlineQueueWarning) FediColors.Warm else FediColors.Muted,
                            onClick = onOpenOfflineQueueSystem,
                        )
                        HorizontalDivider(color = FediColors.Line)
                        SettingsLinkRow(
                            title = "Local log & JSON backup",
                            subtitle = if (settings.localLogEnabled) {
                                "$localLogCount local entries · CSV/JSONL export & settings restore"
                            } else {
                                "Local log off · JSON backup & restore available"
                            },
                            onClick = onOpenLocalLogBackup,
                        )
                        HorizontalDivider(color = FediColors.Line)
                        SettingsLinkRow(
                            title = "Automation (Tasker / MacroDroid)",
                            subtitle = automationSummary(settings, automationSecretPreview),
                            onClick = onOpenAutomation,
                        )
                        HorizontalDivider(color = FediColors.Line)
                        SettingsLinkRow(
                            title = "Network proxy",
                            subtitle = networkProxySummary(settings),
                            onClick = onOpenNetworkProxy,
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

    if (showSignOutDialog) {
        AlertDialog(
            onDismissRequest = { showSignOutDialog = false },
            containerColor = FediColors.Surface,
            title = { Text("Sign out?") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (pendingCount > 0 || pendingLoveCount > 0) {
                        val queueWarning = buildString {
                            if (pendingCount > 0) {
                                append("$pendingCount unsynced play${if (pendingCount == 1) "" else "s"}")
                            }
                            if (pendingLoveCount > 0) {
                                if (pendingCount > 0) append(" and ")
                                append("$pendingLoveCount queued love${if (pendingLoveCount == 1) "" else "s"}")
                            }
                            if (failedCount > 0) {
                                append(" ($failedCount failed)")
                            }
                            append(" in your offline queue will be permanently deleted.")
                        }
                        Surface(
                            shape = FediColors.ControlShape,
                            color = FediColors.Danger.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, FediColors.Danger.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.WarningAmber,
                                    contentDescription = null,
                                    tint = FediColors.Danger,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = queueWarning,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = FediColors.Danger,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                    Text(
                        text = "Revokes this device's scrobble token and clears local cached history. Your web session and ListenBrainz token stay intact.",
                        color = FediColors.Muted,
                    )
                    if (pendingCount > 0 || pendingLoveCount > 0 || settings.authExpired) {
                        Button(
                            onClick = {
                                showSignOutDialog = false
                                onOpenReauth()
                            },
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
                                text = "Reconnect instead",
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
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

internal fun musicRecognitionSummary(settings: AppSettings): String {
    if (!settings.recognitionScrobblingEnabled) {
        return "Off · Shazam, Audile, Now Playing"
    }
    val enabledCount = RecognitionCatalog.SUPPORTED_APPS.count {
        it.packageName in settings.recognitionEnabledPackages
    }
    val appLabel = if (enabledCount == 1) "1 app" else "$enabledCount apps"
    return "On · $appLabel · ${settings.recognitionCooldownMinutes} min cooldown"
}

internal fun expiredSessionSubtitle(
    pendingCount: Int,
    pendingLoveCount: Int,
): String = when {
    pendingCount > 0 && pendingLoveCount > 0 ->
        "Sign in again to resume syncing your $pendingCount queued play${if (pendingCount == 1) "" else "s"} and $pendingLoveCount love${if (pendingLoveCount == 1) "" else "s"} without losing them."
    pendingCount > 0 ->
        "Sign in again to resume syncing your $pendingCount queued play${if (pendingCount == 1) "" else "s"} without losing them."
    pendingLoveCount > 0 ->
        "Sign in again to resume syncing your $pendingLoveCount queued love${if (pendingLoveCount == 1) "" else "s"} without losing ${if (pendingLoveCount == 1) "it" else "them"}."
    else ->
        "Sign in again to resume syncing your plays."
}

internal fun offlineQueueSummary(
    pendingCount: Int,
    failedCount: Int,
    listenerGranted: Boolean,
    listenerBound: Boolean,
    pendingLoveCount: Int = 0,
    includeZeroFailed: Boolean = false,
): String {
    val listenerStatusLabel = when {
        !listenerGranted -> "not enabled"
        listenerBound -> "active"
        else -> "disconnected"
    }
    return buildList {
        when {
            pendingCount == 0 && pendingLoveCount > 0 ->
                add("$pendingLoveCount love${if (pendingLoveCount == 1) "" else "s"} queued")
            pendingLoveCount > 0 -> {
                add("$pendingCount queued")
                add("$pendingLoveCount love${if (pendingLoveCount == 1) "" else "s"}")
            }
            else -> add("$pendingCount queued")
        }
        if (failedCount > 0 || includeZeroFailed) {
            add("$failedCount needing attention")
        }
        add("Listener $listenerStatusLabel")
    }.joinToString(" · ")
}

internal fun automationSummary(
    settings: AppSettings,
    automationSecretPreview: String?,
): String {
    if (!settings.automationIntentsEnabled) return "Off"
    if (!settings.automationRequireSecret) return "On · No secret required"
    return if (!automationSecretPreview.isNullOrBlank()) {
        "On · Secret required"
    } else {
        "On · Secret not set"
    }
}

internal fun networkProxySummary(settings: AppSettings): String {
    val endpoint = if (settings.proxyHost.isNotBlank() && settings.proxyPort > 0) {
        " · ${settings.proxyHost}:${settings.proxyPort}"
    } else {
        ""
    }
    return when (settings.proxyType) {
        AppSettings.PROXY_HTTP -> "HTTP$endpoint"
        AppSettings.PROXY_SOCKS -> "SOCKS5$endpoint"
        else -> "Direct (None)"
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
    subtitleColor: Color = FediColors.Muted,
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
                color = subtitleColor,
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
internal fun SettingsSwitchRow(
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
