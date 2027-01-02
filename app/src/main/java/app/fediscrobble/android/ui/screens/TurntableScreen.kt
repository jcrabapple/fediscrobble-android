package app.fediscrobble.android.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.fediscrobble.android.data.AppSettings
import app.fediscrobble.android.data.local.CachedSpinEntity
import app.fediscrobble.android.scrobble.ActiveTrackUiState
import app.fediscrobble.android.scrobble.BlocklistEngine
import app.fediscrobble.android.scrobble.ListenerDiagnostics
import app.fediscrobble.android.scrobble.TagRuleEngine
import app.fediscrobble.android.scrobble.TrackLoveKey
import app.fediscrobble.android.ui.FeedbackEvent
import app.fediscrobble.android.ui.NotificationBlockRequest
import app.fediscrobble.android.ui.NotificationEditRequest
import app.fediscrobble.android.ui.NotificationShareRequest
import app.fediscrobble.android.ui.TurntableUiState
import app.fediscrobble.android.ui.components.EqualizerBars
import app.fediscrobble.android.ui.components.FixTagDialog
import app.fediscrobble.android.ui.components.ListenerFixItSheet
import app.fediscrobble.android.ui.components.ProceduralVinylDisc
import app.fediscrobble.android.ui.components.ShareSpinDialog
import app.fediscrobble.android.ui.components.VinylSleeveArt
import app.fediscrobble.android.ui.theme.FediColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TurntableScreen(
    settings: AppSettings,
    uiState: TurntableUiState,
    activeTrack: ActiveTrackUiState?,
    recentSpins: List<CachedSpinEntity>,
    pendingCount: Int,
    failedCount: Int,
    listenerGranted: Boolean,
    onRefresh: () -> Unit,
    onTogglePaused: () -> Unit,
    onTogglePrivateSession: () -> Unit,
    onOpenPendingQueue: () -> Unit,
    onToggleNowPlayingLove: () -> Unit,
    onSkipActive: () -> Unit,
    onEditActive: (artist: String, track: String, album: String, rememberRule: Boolean) -> Unit,
    onEditRecentSpin: (spin: CachedSpinEntity, artist: String, track: String, album: String, rememberRule: Boolean) -> Unit,
    onShareActive: (comment: String, postToMastodon: Boolean, mastodonMode: String) -> Unit,
    onShareRecent: (spinId: String, comment: String, postToMastodon: Boolean, mastodonMode: String) -> Unit,
    onToggleSpinLove: (CachedSpinEntity) -> Unit,
    onDeleteSpin: (CachedSpinEntity) -> Unit,
    onOpenSettingsForReauth: () -> Unit = {},
    onOpenReauth: () -> Unit = onOpenSettingsForReauth,
    onBlockTarget: (kind: String, artist: String, track: String, album: String, packageName: String, action: String) -> Unit = { _, _, _, _, _, _ -> },
    pendingNotificationEdit: NotificationEditRequest? = null,
    onConsumeNotificationEdit: () -> Unit = {},
    pendingNotificationBlock: NotificationBlockRequest? = null,
    onConsumeNotificationBlock: () -> Unit = {},
    pendingNotificationShare: NotificationShareRequest? = null,
    onConsumeNotificationShare: () -> Unit = {},
    onShowStaleTrackNotice: (String) -> Unit = {},
    onOpenHistory: () -> Unit = {},
    onOpenEntityInfo: (EntityLookupTarget) -> Unit = {},
    diagnostics: ListenerDiagnostics = ListenerDiagnostics(),
    batteryUnrestricted: Boolean = true,
    onRequestRebind: () -> Unit = {},
    onOpenUrl: (String) -> Unit = {},
    onOpenFixItSheet: (() -> Unit)? = null,
    feedback: FeedbackEvent? = null,
    onDismissFeedback: () -> Unit = {},
    pendingLoveCount: Int = 0,
    pendingLoveKeys: Set<TrackLoveKey> = emptySet(),
    listState: LazyListState = rememberLazyListState(),
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var showEditDialog by rememberSaveable { mutableStateOf(false) }
    var editSpinCandidateId by rememberSaveable { mutableStateOf<String?>(null) }
    var shareTarget by remember { mutableStateOf<ShareTarget?>(null) }
    var deleteCandidate by remember { mutableStateOf<CachedSpinEntity?>(null) }
    var blockTarget by remember { mutableStateOf<BlockTarget?>(null) }
    var showFixItSheet by remember { mutableStateOf(false) }

    LaunchedEffect(pendingNotificationEdit) {
        val req = pendingNotificationEdit ?: return@LaunchedEffect
        val current = activeTrack
        if (current != null &&
            current.artist == req.artist &&
            current.track == req.track &&
            current.packageName == req.packageName
        ) {
            showEditDialog = true
        } else {
            val matchingSpin = recentSpins.firstOrNull {
                it.artist.equals(req.artist, ignoreCase = true) &&
                    it.track.equals(req.track, ignoreCase = true)
            }
            if (matchingSpin != null) {
                editSpinCandidateId = matchingSpin.id
            } else {
                onShowStaleTrackNotice("\"${req.track}\" has ended. Edit it in Recent spins if needed.")
            }
        }
        onConsumeNotificationEdit()
    }

    LaunchedEffect(pendingNotificationBlock) {
        val req = pendingNotificationBlock ?: return@LaunchedEffect
        blockTarget = BlockTarget(
            artist = req.artist,
            track = req.track,
            album = req.album,
            packageName = req.packageName,
        )
        onConsumeNotificationBlock()
    }

    LaunchedEffect(pendingNotificationShare) {
        val req = pendingNotificationShare ?: return@LaunchedEffect
        val current = activeTrack
        if (current != null &&
            current.artist == req.artist &&
            current.track == req.track &&
            current.packageName == req.packageName
        ) {
            val committedId = current.committedScrobbleId?.takeIf { it.isNotBlank() }
                ?: req.committedScrobbleId?.takeIf { it.isNotBlank() }
            shareTarget = if (committedId != null) {
                ShareTarget.RecentSpin(
                    id = committedId,
                    artist = current.artist,
                    track = current.track,
                )
            } else {
                ShareTarget.NowPlaying(
                    artist = current.artist,
                    track = current.track,
                )
            }
        } else if (!req.committedScrobbleId.isNullOrBlank()) {
            shareTarget = ShareTarget.RecentSpin(
                id = req.committedScrobbleId,
                artist = req.artist,
                track = req.track,
            )
        } else {
            val matchingSpin = recentSpins.firstOrNull {
                it.artist.equals(req.artist, ignoreCase = true) &&
                    it.track.equals(req.track, ignoreCase = true)
            }
            if (matchingSpin != null) {
                shareTarget = ShareTarget.RecentSpin(
                    id = matchingSpin.id,
                    artist = matchingSpin.artist,
                    track = matchingSpin.track,
                )
            } else {
                onShowStaleTrackNotice("\"${req.track}\" has ended. Share it from Recent spins if needed.")
            }
        }
        onConsumeNotificationShare()
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        PullToRefreshBox(
            isRefreshing = uiState.refreshing,
            onRefresh = onRefresh,
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (!listenerGranted) {
                    item("perm_banner") {
                        StatusBannerCard(
                            title = "Enable Notification Access",
                            subtitle = "Required so FediScrobble can detect music in your players.",
                            actionLabel = "Enable",
                            isWarning = true,
                            onAction = { openNotificationListenerSettings(context) },
                        )
                    }
                } else if (!diagnostics.listenerBound) {
                    item("listener_disconnected_banner") {
                        StatusBannerCard(
                            title = "Playback listener disconnected",
                            subtitle = "Android stopped background scrobbling. Tap Fix it to reconnect.",
                            actionLabel = "Fix it",
                            isWarning = true,
                            onAction = {
                                if (onOpenFixItSheet != null) {
                                    onOpenFixItSheet()
                                } else {
                                    showFixItSheet = true
                                }
                            },
                        )
                    }
                }

                if (settings.authExpired) {
                    item("auth_banner") {
                        val subtitle = when {
                            pendingCount > 0 && pendingLoveCount > 0 ->
                                "Sign back in to keep syncing your $pendingCount queued play${if (pendingCount == 1) "" else "s"} and $pendingLoveCount love${if (pendingLoveCount == 1) "" else "s"}."
                            pendingCount > 0 ->
                                "Sign back in to keep syncing your $pendingCount queued play${if (pendingCount == 1) "" else "s"}."
                            pendingLoveCount > 0 ->
                                "Sign back in to keep syncing your $pendingLoveCount queued love${if (pendingLoveCount == 1) "" else "s"}."
                            else ->
                                "Sign back in to keep syncing your plays."
                        }
                        StatusBannerCard(
                            title = "Session token expired",
                            subtitle = subtitle,
                            actionLabel = "Sign in",
                            isWarning = true,
                            onAction = onOpenReauth,
                        )
                    }
                }

                if (pendingCount > 0 || pendingLoveCount > 0) {
                    item("queue_banner") {
                        QueueSummaryBanner(
                            pendingCount = pendingCount,
                            pendingLoveCount = pendingLoveCount,
                            failedCount = failedCount,
                            onClick = onOpenPendingQueue,
                        )
                    }
                }

                item("now_playing_hero") {
                    val nowPlayingLovePending = activeTrack != null &&
                        TrackLoveKey.of(activeTrack.artist, activeTrack.track) in pendingLoveKeys
                    NowPlayingHeroCard(
                        active = activeTrack,
                        coverUrl = uiState.nowPlayingCoverUrl,
                        loved = uiState.nowPlayingLoved,
                        lovePending = nowPlayingLovePending,
                        paused = settings.scrobblingPaused,
                        privateSession = settings.privateSession,
                        onToggleLove = onToggleNowPlayingLove,
                        onSkip = onSkipActive,
                        onEdit = { showEditDialog = true },
                        onBlock = {
                            if (activeTrack != null) {
                                blockTarget = BlockTarget(
                                    artist = activeTrack.artist,
                                    track = activeTrack.track,
                                    album = activeTrack.album,
                                    packageName = activeTrack.packageName,
                                )
                            }
                        },
                        onShare = {
                            if (activeTrack != null) {
                                shareTarget = ShareTarget.NowPlaying(
                                    artist = activeTrack.artist,
                                    track = activeTrack.track,
                                )
                            }
                        },
                        onInfo = {
                            if (activeTrack != null) {
                                onOpenEntityInfo(
                                    EntityLookupTarget(
                                        entityType = "track",
                                        artist = activeTrack.artist,
                                        album = activeTrack.album.takeIf { it.isNotBlank() },
                                        track = activeTrack.track,
                                        albumArtist = activeTrack.albumArtist.takeIf { it.isNotBlank() },
                                        preferredPackage = activeTrack.packageName,
                                    )
                                )
                            }
                        },
                    )
                }

                uiState.activeObsession?.takeIf { it.active }?.let { obs ->
                    item("active_obsession_card") {
                        Surface(
                            shape = FediColors.PanelShape,
                            color = FediColors.Surface,
                            border = BorderStroke(1.dp, FediColors.Gold.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onOpenEntityInfo(
                                        EntityLookupTarget(
                                            entityType = "track",
                                            artist = obs.artist,
                                            album = obs.album.takeIf { it.isNotBlank() },
                                            track = obs.track,
                                        )
                                    )
                                },
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = "CURRENT OBSESSION",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = FediColors.Gold,
                                )
                                Text(
                                    text = obs.track,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = obs.artist + if (obs.album.isNotBlank()) " · ${obs.album}" else "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = FediColors.Muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (obs.reason.isNotBlank()) {
                                    Text(
                                        text = obs.reason,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = FediColors.Ink,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(top = 2.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                item("quick_controls") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        FilterChip(
                            selected = settings.privateSession,
                            onClick = onTogglePrivateSession,
                            label = {
                                Text(
                                    text = if (settings.privateSession) "Private: ON" else "Private session",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = FediColors.Surface,
                                labelColor = FediColors.Muted,
                                iconColor = FediColors.Muted,
                                selectedContainerColor = FediColors.Warm.copy(alpha = 0.16f),
                                selectedLabelColor = FediColors.Warm,
                                selectedLeadingIconColor = FediColors.Warm,
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = settings.privateSession,
                                borderColor = FediColors.ControlBorder,
                                selectedBorderColor = FediColors.Warm,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp),
                        )

                        FilterChip(
                            selected = settings.scrobblingPaused,
                            onClick = onTogglePaused,
                            label = {
                                Text(
                                    text = if (settings.scrobblingPaused) "Paused · Resume" else "Pause scrobbling",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (settings.scrobblingPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = FediColors.Surface,
                                labelColor = FediColors.Muted,
                                iconColor = FediColors.Muted,
                                selectedContainerColor = FediColors.Gold.copy(alpha = 0.16f),
                                selectedLabelColor = FediColors.Gold,
                                selectedLeadingIconColor = FediColors.Gold,
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = settings.scrobblingPaused,
                                borderColor = FediColors.ControlBorder,
                                selectedBorderColor = FediColors.Gold,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp),
                        )
                    }
                }

                item("recent_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Recent spins",
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (settings.totalScrobbles > 0) {
                                Text(
                                    text = "${settings.totalScrobbles} total",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = FediColors.Muted,
                                )
                            }
                            TextButton(
                                onClick = onOpenHistory,
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.History,
                                    contentDescription = null,
                                    tint = FediColors.Accent,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = "History",
                                    color = FediColors.Accent,
                                    modifier = Modifier.padding(start = 4.dp),
                                )
                            }
                        }
                    }
                }

                if (recentSpins.isEmpty()) {
                    item("empty_spins") {
                        Surface(
                            shape = FediColors.PanelShape,
                            color = FediColors.Surface,
                            border = FediColors.PanelBorder,
                        ) {
                            Text(
                                text = "No recent spins synced yet. Play a track in Spotify, Bandcamp, Tidal, Plexamp, or any enabled app and pull down to refresh.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = FediColors.Muted,
                                modifier = Modifier.padding(18.dp),
                            )
                        }
                    }
                } else {
                    itemsIndexed(recentSpins, key = { _, item -> item.id }) { idx, spin ->
                        val spinLovePending = TrackLoveKey.of(spin.artist, spin.track) in pendingLoveKeys
                        SpinRowCard(
                            spin = spin,
                            lovePending = spinLovePending,
                            onInfo = {
                                onOpenEntityInfo(
                                    EntityLookupTarget(
                                        entityType = "track",
                                        artist = spin.artist,
                                        album = spin.album,
                                        track = spin.track,
                                        albumArtist = spin.albumArtist,
                                        preferredPackage = spin.sourcePackage,
                                    )
                                )
                            },
                            onToggleLove = { onToggleSpinLove(spin) },
                            onEdit = { editSpinCandidateId = spin.id },
                            onBlock = {
                                blockTarget = BlockTarget(
                                    artist = spin.artist,
                                    track = spin.track,
                                    album = spin.album.orEmpty(),
                                    packageName = spin.sourcePackage.orEmpty(),
                                )
                            },
                            onShare = {
                                shareTarget = ShareTarget.RecentSpin(
                                    id = spin.id,
                                    artist = spin.artist,
                                    track = spin.track,
                                )
                            },
                            onRequestDelete = { deleteCandidate = spin },
                        )
                        if (idx == recentSpins.lastIndex) {
                            Spacer(Modifier.height(12.dp))
                        }
                    }
                }
            }
        }
    }

    if (onOpenFixItSheet == null && showFixItSheet) {
        ListenerFixItSheet(
            listenerGranted = listenerGranted,
            diagnostics = diagnostics,
            batteryUnrestricted = batteryUnrestricted,
            onDismiss = {
                showFixItSheet = false
                onDismissFeedback()
            },
            onRequestRebind = onRequestRebind,
            onOpenUrl = onOpenUrl,
            feedback = feedback,
            onDismissFeedback = onDismissFeedback,
        )
    }

    if (showEditDialog && activeTrack != null) {
        FixTagDialog(
            title = if (activeTrack.scrobbled) "Edit scrobble tags" else "Fix track tags",
            subtitle = if (activeTrack.scrobbled) {
                "Updates this scrobble on your FediScrobble server."
            } else {
                "Applies before this spin commits to FediScrobble."
            },
            initialArtist = activeTrack.artist,
            initialTrack = activeTrack.track,
            initialAlbum = activeTrack.album,
            maxFieldLength = TagRuleEngine.MAX_FIELD_LENGTH,
            showRememberOption = true,
            defaultRemember = true,
            onDismiss = { showEditDialog = false },
            onSave = { artist, track, album, rememberRule ->
                onEditActive(artist, track, album, rememberRule)
                showEditDialog = false
            },
        )
    }

    val editSpinCandidate = editSpinCandidateId?.let { id -> recentSpins.firstOrNull { it.id == id } }
    editSpinCandidate?.let { candidate ->
        FixTagDialog(
            title = "Edit scrobble tags",
            subtitle = "Updates this scrobble on your FediScrobble server.",
            initialArtist = candidate.artist,
            initialTrack = candidate.track,
            initialAlbum = candidate.album.orEmpty(),
            maxFieldLength = TagRuleEngine.MAX_FIELD_LENGTH,
            showRememberOption = true,
            defaultRemember = false,
            onDismiss = { editSpinCandidateId = null },
            onSave = { artist, track, album, rememberRule ->
                onEditRecentSpin(candidate, artist, track, album, rememberRule)
                editSpinCandidateId = null
            },
        )
    }

    blockTarget?.let { target ->
        BlockConfirmationDialog(
            target = target,
            defaultAction = settings.blocklistDefaultAction,
            onDismiss = { blockTarget = null },
            onConfirm = { kind, action ->
                onBlockTarget(
                    kind,
                    target.artist,
                    target.track,
                    target.album,
                    target.packageName,
                    action,
                )
                blockTarget = null
            },
        )
    }

    shareTarget?.let { target ->
        ShareSpinDialog(
            artist = target.artist,
            track = target.track,
            instanceDomain = settings.instanceDomain,
            onDismiss = { shareTarget = null },
            onConfirm = { comment, postToMastodon, mastodonMode ->
                when (target) {
                    is ShareTarget.NowPlaying -> onShareActive(comment, postToMastodon, mastodonMode)
                    is ShareTarget.RecentSpin -> onShareRecent(target.id, comment, postToMastodon, mastodonMode)
                }
                shareTarget = null
            },
            onSystemShare = {
                val origin = settings.serverOrigin.trimEnd('/')
                val user = settings.username.trim()
                val shareText = buildString {
                    append("Listening to \"${target.track}\" by ${target.artist}")
                    if (origin.isNotBlank() && user.isNotBlank()) {
                        val encodedUser = Uri.encode(user)
                        val url = when (target) {
                            is ShareTarget.RecentSpin -> "$origin/users/$encodedUser/listens/${Uri.encode(target.id)}"
                            is ShareTarget.NowPlaying -> "$origin/users/$encodedUser"
                        }
                        append("\n$url")
                    }
                }
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, shareText)
                }
                runCatching {
                    context.startActivity(Intent.createChooser(shareIntent, "Share spin"))
                }
                shareTarget = null
            },
        )
    }

    deleteCandidate?.let { candidate ->
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            containerColor = FediColors.Surface,
            title = { Text("Delete scrobble?") },
            text = {
                Text(
                    text = "Remove \"${candidate.track}\" by ${candidate.artist} from your history and federated timeline?",
                    color = FediColors.Muted,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteSpin(candidate)
                        deleteCandidate = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = FediColors.Danger,
                        contentColor = FediColors.OnDanger,
                    ),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { deleteCandidate = null },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun NowPlayingHeroCard(
    active: ActiveTrackUiState?,
    coverUrl: String?,
    loved: Boolean,
    lovePending: Boolean = false,
    paused: Boolean,
    privateSession: Boolean,
    onToggleLove: () -> Unit,
    onSkip: () -> Unit,
    onEdit: () -> Unit,
    onBlock: () -> Unit,
    onShare: () -> Unit,
    onInfo: () -> Unit,
) {
    var moreOpen by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(FediColors.PanelShape)
            .background(FediColors.WarmPanelBrush)
    ) {
        Surface(
            shape = FediColors.PanelShape,
            color = Color.Transparent,
            border = FediColors.WarmPanelBorder,
        ) {
            if (active == null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    ProceduralVinylDisc(
                        primaryLabel = FediColors.Accent,
                        secondaryLabel = FediColors.Warm,
                        modifier = Modifier.size(64.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (paused) "Scrobbling is paused" else "Turntable is idle",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = if (paused) {
                                "Tap Pause below or use the Quick Settings tile when you want to resume."
                            } else {
                                "Play music in any enabled player and it will appear right here."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = FediColors.Muted,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            EqualizerBars(active = active.isPlaying)
                            Text(
                                text = when {
                                    paused -> "PAUSED"
                                    active.blockedByRule -> "BLOCKED · ${active.appName.uppercase()}"
                                    active.isPlaying -> "SPINNING · ${active.appName.uppercase()}"
                                    else -> "PAUSED · ${active.appName.uppercase()}"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = FediColors.Warm,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        if (active.privateOverride || privateSession) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = FediColors.Warm.copy(alpha = 0.16f),
                            ) {
                                Text(
                                    text = "Followers only",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = FediColors.Warm,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(FediColors.ControlShape)
                            .clickable(onClick = onInfo),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Box(modifier = Modifier.size(width = 104.dp, height = 84.dp)) {
                            ProceduralVinylDisc(
                                primaryLabel = FediColors.Accent,
                                secondaryLabel = FediColors.Warm,
                                modifier = Modifier
                                    .size(72.dp)
                                    .align(Alignment.CenterEnd)
                                    .offset(x = 2.dp),
                            )
                            VinylSleeveArt(
                                coverUrl = coverUrl,
                                seed = "${active.artist}:${active.album.ifBlank { active.track }}",
                                size = 84.dp,
                                cornerRadius = 12.dp,
                                spinning = active.isPlaying,
                            )
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = active.track,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = active.artist,
                                style = MaterialTheme.typography.bodyMedium,
                                color = FediColors.Ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (active.album.isNotBlank()) {
                                Text(
                                    text = active.album,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = FediColors.Muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val progress = when {
                            active.scrobbled -> 1f
                            active.tooShort || active.targetScrobbleMs <= 0L -> 0f
                            else -> (active.activePlayMs.toFloat() / active.targetScrobbleMs.toFloat()).coerceIn(0f, 1f)
                        }
                        LinearProgressIndicator(
                            progress = { progress },
                            color = if (active.scrobbled) FediColors.Accent else FediColors.Warm,
                            trackColor = FediColors.SurfaceRaised,
                            gapSize = 0.dp,
                            drawStopIndicator = {},
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(RoundedCornerShape(999.dp)),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val statusText = when {
                                active.blockedByRule -> "Blocked (${BlocklistEngine.describeAction(active.blockAction.orEmpty())})"
                                active.skipped -> "Skipped for this spin"
                                active.scrobbled -> "Scrobbled"
                                active.tooShort -> "Under 30s · won't scrobble"
                                else -> "${formatDurationMs(active.activePlayMs)} / ${formatDurationMs(active.targetScrobbleMs)} until scrobble"
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                if (active.scrobbled && !active.skipped) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = FediColors.Accent,
                                        modifier = Modifier.size(15.dp),
                                    )
                                }
                                Text(
                                    text = statusText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (active.scrobbled && !active.skipped) FediColors.Accent else FediColors.Muted,
                                )
                            }
                            if (active.durationMs > 0L) {
                                Text(
                                    text = formatDurationMs(active.durationMs),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = FediColors.Muted,
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = FediColors.Line)

                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.Start),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        val heroLoveDesc = buildString {
                            append(if (loved) "Unlove ${active.track}" else "Love ${active.track}")
                            if (lovePending) append(", queued offline")
                        }
                        TurntableActionButton(
                            icon = if (loved) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            label = if (loved) "Loved" else "Love",
                            tint = if (loved) FediColors.Accent else FediColors.Ink,
                            badgeText = if (lovePending) "Queued" else null,
                            badgeMuted = lovePending && !loved,
                            highlighted = loved,
                            contentDescription = heroLoveDesc,
                            onClick = onToggleLove,
                        )
                        TurntableActionButton(
                            icon = Icons.Rounded.SkipNext,
                            label = "Skip",
                            tint = if (active.skipped) FediColors.Muted else FediColors.Ink,
                            enabled = !active.scrobbled && !active.skipped,
                            onClick = onSkip,
                        )
                        TurntableActionButton(
                            icon = Icons.Rounded.Edit,
                            label = "Fix tag",
                            tint = FediColors.Ink,
                            enabled = !active.skipped && (!active.scrobbled || active.committedScrobbleId != null),
                            onClick = onEdit,
                        )
                        IconButton(
                            onClick = onShare,
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = "Share ${active.track}",
                                tint = FediColors.Muted,
                            )
                        }
                        Box {
                            IconButton(
                                onClick = { moreOpen = true },
                                modifier = Modifier.size(48.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = "More actions for ${active.track}",
                                    tint = FediColors.Muted,
                                )
                            }
                            DropdownMenu(
                                expanded = moreOpen,
                                onDismissRequest = { moreOpen = false },
                                containerColor = FediColors.SurfaceRaised,
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Info & tags") },
                                    leadingIcon = { Icon(Icons.Rounded.Info, contentDescription = null) },
                                    onClick = {
                                        moreOpen = false
                                        onInfo()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Block artist or track") },
                                    leadingIcon = { Icon(Icons.Rounded.Block, contentDescription = null) },
                                    onClick = {
                                        moreOpen = false
                                        onBlock()
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TurntableActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    enabled: Boolean = true,
    badgeText: String? = null,
    badgeMuted: Boolean = false,
    highlighted: Boolean = false,
    contentDescription: String? = null,
    onClick: () -> Unit,
) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        shape = FediColors.ControlShape,
        colors = ButtonDefaults.textButtonColors(
            containerColor = if (highlighted && enabled) FediColors.Accent.copy(alpha = 0.12f) else Color.Transparent,
        ),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .then(
                if (contentDescription != null) {
                    Modifier.semantics { this.contentDescription = contentDescription }
                } else {
                    Modifier
                }
            ),
        contentPadding = PaddingValues(horizontal = if (badgeText != null) 10.dp else 8.dp, vertical = 6.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (enabled) tint else FediColors.Muted.copy(alpha = 0.45f),
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (enabled) tint else FediColors.Muted.copy(alpha = 0.45f),
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(start = 5.dp),
        )
        if (!badgeText.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = if (badgeMuted) FediColors.SurfaceRaised else FediColors.Accent.copy(alpha = 0.18f),
                modifier = Modifier.padding(start = 6.dp),
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (badgeMuted) FediColors.Muted else FediColors.Accent,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun QueueSummaryBanner(
    pendingCount: Int,
    pendingLoveCount: Int,
    failedCount: Int,
    onClick: () -> Unit,
) {
    val isWarning = failedCount > 0
    val spinsLabel = if (pendingCount > 0) {
        "$pendingCount spin${if (pendingCount == 1) "" else "s"}"
    } else {
        null
    }
    val lovesLabel = if (pendingLoveCount > 0) {
        "$pendingLoveCount love${if (pendingLoveCount == 1) "" else "s"}"
    } else {
        null
    }
    val countsLabel = listOfNotNull(spinsLabel, lovesLabel).joinToString(" · ")
    val title = if (isWarning) {
        "$countsLabel queued · $failedCount failed"
    } else {
        "$countsLabel queued offline"
    }
    val subtitle = when {
        isWarning -> "Tap to inspect errors, edit tags, or retry."
        pendingCount > 0 -> "Tap to view queue · auto-syncs on reconnect"
        else -> "Auto-syncs on reconnect"
    }

    Surface(
        shape = FediColors.PanelShape,
        color = if (isWarning) FediColors.Warm.copy(alpha = 0.12f) else FediColors.SurfaceRaised,
        border = BorderStroke(
            1.dp,
            if (isWarning) FediColors.Warm.copy(alpha = 0.45f) else FediColors.ControlBorder,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(FediColors.PanelShape)
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (isWarning) {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = FediColors.Warm,
                )
            } else {
                Surface(
                    shape = FediColors.ControlShape,
                    color = FediColors.Accent.copy(alpha = 0.12f),
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.CloudOff,
                            contentDescription = null,
                            tint = FediColors.Accent,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (isWarning) FediColors.Warm else FediColors.Ink,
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
                tint = if (isWarning) FediColors.Warm else FediColors.Muted,
            )
        }
    }
}

@Composable
private fun StatusBannerCard(
    title: String,
    subtitle: String,
    actionLabel: String,
    isWarning: Boolean,
    onAction: () -> Unit,
) {
    Surface(
        shape = FediColors.PanelShape,
        color = if (isWarning) FediColors.Warm.copy(alpha = 0.12f) else FediColors.SurfaceRaised,
        border = BorderStroke(
            1.dp,
            if (isWarning) FediColors.Warm.copy(alpha = 0.45f) else FediColors.ControlBorder,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (isWarning) {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = FediColors.Warm,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.titleMedium)
                Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = FediColors.Muted)
            }
            OutlinedButton(
                onClick = onAction,
                shape = FediColors.ControlShape,
                border = BorderStroke(1.dp, FediColors.ControlBorder),
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
private fun SpinRowCard(
    spin: CachedSpinEntity,
    lovePending: Boolean = false,
    onInfo: () -> Unit,
    onToggleLove: () -> Unit,
    onEdit: () -> Unit,
    onBlock: () -> Unit,
    onShare: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }

    Surface(
        shape = FediColors.PanelShape,
        color = FediColors.Surface,
        border = FediColors.PanelBorder,
        modifier = Modifier.clickable(onClick = onInfo),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            VinylSleeveArt(
                coverUrl = spin.coverUrl,
                seed = "${spin.artist}:${spin.album?.ifBlank { spin.track } ?: spin.track}",
                size = 48.dp,
                cornerRadius = 8.dp,
            )

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = spin.track,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle = buildString {
                    append(spin.artist)
                    if (!spin.album.isNullOrBlank()) {
                        append(" · ")
                        append(spin.album)
                    }
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = FediColors.Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 2.dp),
                ) {
                    Text(
                        text = formatRelativeTime(spin.listenedAtIso),
                        style = MaterialTheme.typography.bodySmall,
                        color = FediColors.Muted,
                    )
                    if (spin.visibility != "public") {
                        Text(
                            text = if (spin.visibility == "followers") "Followers only" else spin.visibility,
                            style = MaterialTheme.typography.labelMedium,
                            color = FediColors.Warm,
                        )
                    }
                }
            }

            val loveActionDescription = buildString {
                append(if (spin.loved) "Unlove ${spin.track}" else "Love ${spin.track}")
                if (lovePending) {
                    append(", queued offline")
                }
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .widthIn(min = 48.dp)
                    .heightIn(min = 48.dp)
                    .clip(FediColors.ControlShape)
                    .clickable(role = Role.Button, onClick = onToggleLove)
                    .semantics(mergeDescendants = true) {
                        contentDescription = loveActionDescription
                    }
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            ) {
                Icon(
                    imageVector = if (spin.loved) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = null,
                    tint = if (spin.loved) FediColors.Accent else FediColors.Muted,
                    modifier = Modifier.size(20.dp),
                )
                if (lovePending) {
                    Text(
                        text = "Queued",
                        style = MaterialTheme.typography.labelSmall,
                        color = FediColors.Muted,
                        maxLines = 1,
                        modifier = Modifier.clearAndSetSemantics {},
                    )
                }
            }

            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "More actions for ${spin.track}",
                        tint = FediColors.Muted,
                    )
                }
                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                    containerColor = FediColors.SurfaceRaised,
                ) {
                    DropdownMenuItem(
                        text = { Text("Info & tags") },
                        leadingIcon = { Icon(Icons.Rounded.Info, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onInfo()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Edit tags") },
                        leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onEdit()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Share spin") },
                        leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onShare()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Block artist or track") },
                        leadingIcon = { Icon(Icons.Rounded.Block, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onBlock()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Delete scrobble", color = FediColors.Danger) },
                        leadingIcon = {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                tint = FediColors.Danger,
                            )
                        },
                        onClick = {
                            menuOpen = false
                            onRequestDelete()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun BlockConfirmationDialog(
    target: BlockTarget,
    defaultAction: String,
    onDismiss: () -> Unit,
    onConfirm: (kind: String, action: String) -> Unit,
) {
    var selectedKind by remember { mutableStateOf(BlocklistEngine.KIND_ARTIST) }
    var selectedAction by remember { mutableStateOf(defaultAction) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = FediColors.Surface,
        title = { Text("Block playback or scrobbles?") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Choose what to block and what should happen. Playback changes begin only after you confirm.",
                    style = MaterialTheme.typography.bodySmall,
                    color = FediColors.Muted,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = selectedKind == BlocklistEngine.KIND_ARTIST,
                        onClick = { selectedKind = BlocklistEngine.KIND_ARTIST },
                        label = { Text("Block artist", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                    )
                    FilterChip(
                        selected = selectedKind == BlocklistEngine.KIND_TRACK,
                        onClick = { selectedKind = BlocklistEngine.KIND_TRACK },
                        label = { Text("Block track", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                    )
                }
                Text(
                    text = if (selectedKind == BlocklistEngine.KIND_ARTIST) {
                        "Artist: ${target.artist}"
                    } else {
                        "Track: ${target.track} (${target.artist})"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = FediColors.Accent,
                )

                BlockActionOption(
                    title = "Only skip scrobbling",
                    subtitle = "Keep playing; never log to FediScrobble",
                    selected = selectedAction == BlocklistEngine.ACTION_SKIP_SCROBBLE,
                    onSelect = { selectedAction = BlocklistEngine.ACTION_SKIP_SCROBBLE },
                )
                BlockActionOption(
                    title = "Skip playback",
                    subtitle = "Send Next Track to the active player",
                    selected = selectedAction == BlocklistEngine.ACTION_SKIP_TRACK,
                    onSelect = { selectedAction = BlocklistEngine.ACTION_SKIP_TRACK },
                )
                BlockActionOption(
                    title = "Mute playback",
                    subtitle = "Mute media volume until the track changes",
                    selected = selectedAction == BlocklistEngine.ACTION_MUTE_PLAYBACK,
                    onSelect = { selectedAction = BlocklistEngine.ACTION_MUTE_PLAYBACK },
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(selectedKind, selectedAction) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = FediColors.Danger,
                    contentColor = FediColors.OnDanger,
                ),
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text("Confirm block")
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

private data class BlockTarget(
    val artist: String,
    val track: String,
    val album: String,
    val packageName: String,
)

private sealed interface ShareTarget {
    val artist: String
    val track: String

    data class NowPlaying(override val artist: String, override val track: String) : ShareTarget
    data class RecentSpin(val id: String, override val artist: String, override val track: String) : ShareTarget
}

private fun formatDurationMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return "%d:%02d".format(mins, secs)
}

private fun formatRelativeTime(iso: String): String {
    val parsed = runCatching { Instant.parse(iso) }.getOrNull() ?: return ""
    val diffSec = ((System.currentTimeMillis() - parsed.toEpochMilli()) / 1000L).coerceAtLeast(0L)
    return when {
        diffSec < 60L -> "just now"
        diffSec < 3600L -> "${diffSec / 60L}m ago"
        diffSec < 86_400L -> "${diffSec / 3600L}h ago"
        diffSec < 2_592_000L -> "${diffSec / 86_400L}d ago"
        else -> DateTimeFormatter.ofPattern("MMM d")
            .withZone(ZoneId.systemDefault())
            .format(parsed)
    }
}
