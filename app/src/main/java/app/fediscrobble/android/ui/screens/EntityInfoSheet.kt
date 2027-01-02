package app.fediscrobble.android.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.fediscrobble.android.data.remote.EntityInfoDto
import app.fediscrobble.android.data.remote.ObsessionDto
import app.fediscrobble.android.scrobble.PlayerLauncher
import app.fediscrobble.android.ui.FeedbackEvent
import app.fediscrobble.android.ui.components.FeedbackBanner
import app.fediscrobble.android.ui.components.VinylSleeveArt
import app.fediscrobble.android.ui.theme.FediColors

data class EntityLookupTarget(
    val entityType: String, // "artist" | "album" | "track"
    val artist: String,
    val album: String? = null,
    val track: String? = null,
    val albumArtist: String? = null,
    val preferredPackage: String? = null,
)

data class EntityInfoUiState(
    val target: EntityLookupTarget? = null,
    val loading: Boolean = false,
    val info: EntityInfoDto? = null,
    val error: String? = null,
    val personalTags: List<String> = emptyList(),
    val tagVisibility: String = "public",
    val tagBusy: Boolean = false,
    val tagError: String? = null,
    val activeObsession: ObsessionDto? = null,
    val obsessionBusy: Boolean = false,
    val playerLaunchError: String? = null,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EntityInfoSheet(
    state: EntityInfoUiState,
    onDismiss: () -> Unit,
    onNavigateEntity: (EntityLookupTarget) -> Unit,
    onAddTags: (List<String>, String) -> Unit,
    onRemoveTag: (String) -> Unit,
    onToggleTrackLove: () -> Unit,
    onSetObsession: (reason: String) -> Unit,
    onClearObsession: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onClearPlayerError: () -> Unit,
    feedback: FeedbackEvent? = null,
    onDismissFeedback: () -> Unit = {},
) {
    val target = state.target ?: return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current

    var tagInput by remember(target) { mutableStateOf("") }
    var selectedTagVis by remember(state.tagVisibility) { mutableStateOf(state.tagVisibility) }
    var bioExpanded by remember(target) { mutableStateOf(false) }
    var showMetadataDisclosure by remember(target) { mutableStateOf(false) }
    var showObsessionDialog by remember(target) { mutableStateOf(false) }
    var obsessionReason by remember(target) { mutableStateOf("") }
    var localPlayerError by remember(target) { mutableStateOf<String?>(null) }

    val preferredAppLabel = remember(target.preferredPackage) {
        PlayerLauncher.resolvePreferredAppLabel(context, target.preferredPackage)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = FediColors.Surface,
        contentColor = FediColors.Ink,
        scrimColor = FediColors.Bg.copy(alpha = 0.65f),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        dragHandle = {
            BottomSheetDefaults.DragHandle(color = FediColors.ControlBorder)
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding(),
        ) {
            // Top dismiss bar with explicit 48dp Close target
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = target.entityType.uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    color = FediColors.Accent,
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close info sheet",
                        tint = FediColors.Muted,
                    )
                }
            }

            if (feedback != null) {
                FeedbackBanner(
                    message = feedback.message,
                    isError = feedback.isError,
                    onDismiss = onDismissFeedback,
                    dismissLabel = feedback.dismissLabel,
                    actionLabel = feedback.actionLabel,
                    onAction = feedback.onAction,
                    elevated = true,
                    verticalPadding = 6.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Hero header
                val info = state.info
                val heroTitle = when (target.entityType) {
                    "track" -> info?.track ?: target.track.orEmpty()
                    "album" -> info?.album ?: target.album.orEmpty()
                    else -> info?.artist ?: target.artist
                }
                val cover = info?.coverUrl ?: info?.imageUrl
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VinylSleeveArt(
                        coverUrl = cover,
                        seed = "${target.artist}:${target.album ?: target.track ?: target.artist}",
                        size = 88.dp,
                        cornerRadius = 12.dp,
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = heroTitle,
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (target.entityType != "artist") {
                            Box(
                                contentAlignment = Alignment.CenterStart,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clickable(role = Role.Button) {
                                        onNavigateEntity(
                                            EntityLookupTarget(
                                                entityType = "artist",
                                                artist = target.artist,
                                                preferredPackage = target.preferredPackage,
                                            )
                                        )
                                    },
                            ) {
                                Text(
                                    text = target.artist,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = FediColors.Accent,
                                    textDecoration = TextDecoration.Underline,
                                )
                            }
                        }
                        if (target.entityType == "track" && !target.album.isNullOrBlank()) {
                            Box(
                                contentAlignment = Alignment.CenterStart,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clickable(role = Role.Button) {
                                        onNavigateEntity(
                                            EntityLookupTarget(
                                                entityType = "album",
                                                artist = target.albumArtist?.takeIf { it.isNotBlank() } ?: target.artist,
                                                album = target.album,
                                                preferredPackage = target.preferredPackage,
                                            )
                                        )
                                    },
                            ) {
                                Text(
                                    text = target.album,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = FediColors.Muted,
                                    textDecoration = TextDecoration.Underline,
                                )
                            }
                        }
                        if (!target.albumArtist.isNullOrBlank() && target.albumArtist != target.artist) {
                            Box(
                                contentAlignment = Alignment.CenterStart,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clickable(role = Role.Button) {
                                        onNavigateEntity(
                                            EntityLookupTarget(
                                                entityType = "artist",
                                                artist = target.albumArtist,
                                                preferredPackage = target.preferredPackage,
                                            )
                                        )
                                    },
                            ) {
                                Text(
                                    text = "Album artist: ${target.albumArtist}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = FediColors.Muted,
                                    textDecoration = TextDecoration.Underline,
                                )
                            }
                        }
                    }
                }

                if (state.loading) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = FediColors.Accent,
                            strokeWidth = 2.dp,
                        )
                        Text(
                            text = "Loading sleeve notes…",
                            style = MaterialTheme.typography.bodySmall,
                            color = FediColors.Muted,
                            modifier = Modifier.padding(start = 10.dp),
                        )
                    }
                }

                if (!state.error.isNullOrBlank()) {
                    Surface(
                        shape = FediColors.ControlShape,
                        color = FediColors.WarmContainer,
                        border = BorderStroke(1.dp, FediColors.Warm.copy(alpha = 0.5f)),
                    ) {
                        Text(
                            text = state.error,
                            style = MaterialTheme.typography.bodySmall,
                            color = FediColors.Warm,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }

                if (info != null) {
                    // Inline dl-style stats (no detached KPI card row per DIRECTION-parity)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        StatPair(label = "Total plays", value = info.stats.totalPlays.toString())
                        StatPair(label = "Listeners", value = info.stats.totalListeners.toString())
                        info.stats.viewerPlays?.let { vp ->
                            StatPair(label = "Your plays", value = vp.toString())
                        }
                        if (target.entityType == "track" && info.stats.loveCount != null) {
                            StatPair(label = "Loves", value = info.stats.loveCount.toString())
                        }
                    }

                    // Track-only actions: Love & Set as Obsession
                    if (target.entityType == "track") {
                        val isLoved = info.stats.viewerLoved == true
                        val isCurrentObsession = state.activeObsession != null &&
                            state.activeObsession.active &&
                            state.activeObsession.artist.equals(target.artist, ignoreCase = true) &&
                            state.activeObsession.track.equals(target.track.orEmpty(), ignoreCase = true)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = onToggleTrackLove,
                                shape = FediColors.ControlShape,
                                border = BorderStroke(1.dp, if (isLoved) FediColors.Accent else FediColors.ControlBorder),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp),
                            ) {
                                Icon(
                                    imageVector = if (isLoved) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                    contentDescription = null,
                                    tint = if (isLoved) FediColors.Accent else FediColors.Ink,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = if (isLoved) "Loved" else "Love track",
                                    color = if (isLoved) FediColors.Accent else FediColors.Ink,
                                    modifier = Modifier.padding(start = 6.dp),
                                )
                            }

                            OutlinedButton(
                                onClick = {
                                    if (isCurrentObsession) {
                                        onClearObsession()
                                    } else {
                                        obsessionReason = ""
                                        showObsessionDialog = true
                                    }
                                },
                                enabled = !state.obsessionBusy,
                                shape = FediColors.ControlShape,
                                border = BorderStroke(1.dp, if (isCurrentObsession) FediColors.Gold else FediColors.ControlBorder),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PushPin,
                                    contentDescription = null,
                                    tint = if (isCurrentObsession) FediColors.Gold else FediColors.Ink,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = if (isCurrentObsession) "Obsession" else "Pin obsession",
                                    color = if (isCurrentObsession) FediColors.Gold else FediColors.Ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(start = 6.dp),
                                )
                            }
                        }
                    }

                    // Bio (omitted silently when unavailable)
                    info.bio?.takeIf { it.summary.isNotBlank() }?.let { bio ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = bio.summary,
                                style = MaterialTheme.typography.bodyMedium,
                                color = FediColors.Ink,
                                maxLines = if (bioExpanded) Int.MAX_VALUE else 4,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                TextButton(
                                    onClick = { bioExpanded = !bioExpanded },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) {
                                    Text(if (bioExpanded) "Show less" else "Read more")
                                }
                                if (!bio.url.isNullOrBlank()) {
                                    TextButton(
                                        onClick = { onOpenUrl(bio.url) },
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    ) {
                                        Text(
                                            text = "Source: ${bio.source?.replaceFirstChar { it.uppercase() } ?: "Attribution"}",
                                            textDecoration = TextDecoration.Underline,
                                        )
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                            contentDescription = null,
                                            modifier = Modifier.padding(start = 4.dp).size(14.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Community tags
                    val communityTags = info.tags.filter { it.source == "community" }
                    if (communityTags.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "COMMUNITY TAGS",
                                style = MaterialTheme.typography.labelMedium,
                                color = FediColors.Muted,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                for (t in communityTags.take(10)) {
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = FediColors.SurfaceRaised,
                                        border = FediColors.PanelBorder,
                                    ) {
                                        Text(
                                            text = t.tag,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = FediColors.Muted,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Top albums / top tracks
                    if (info.topAlbums.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("TOP ALBUMS", style = MaterialTheme.typography.labelMedium, color = FediColors.Muted)
                            for (alb in info.topAlbums.take(4)) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .clip(FediColors.ControlShape)
                                        .clickable {
                                            onNavigateEntity(
                                                EntityLookupTarget(
                                                    entityType = "album",
                                                    artist = alb.artist,
                                                    album = alb.album,
                                                    preferredPackage = target.preferredPackage,
                                                )
                                            )
                                        }
                                        .padding(vertical = 6.dp, horizontal = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    VinylSleeveArt(coverUrl = alb.coverUrl, seed = "${alb.artist}:${alb.album}", size = 38.dp)
                                    Text(
                                        text = alb.album,
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text("${alb.plays} plays", style = MaterialTheme.typography.bodySmall, color = FediColors.Muted)
                                }
                            }
                        }
                    }

                    if (info.topTracks.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("TOP TRACKS", style = MaterialTheme.typography.labelMedium, color = FediColors.Muted)
                            for (trk in info.topTracks.take(5)) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .clip(FediColors.ControlShape)
                                        .clickable {
                                            onNavigateEntity(
                                                EntityLookupTarget(
                                                    entityType = "track",
                                                    artist = trk.artist,
                                                    track = trk.track,
                                                    album = trk.album.takeIf { it.isNotBlank() },
                                                    preferredPackage = target.preferredPackage,
                                                )
                                            )
                                        }
                                        .padding(vertical = 6.dp, horizontal = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = trk.track,
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "${trk.plays} plays",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = FediColors.Muted,
                                        modifier = Modifier.padding(start = 8.dp),
                                    )
                                }
                            }
                        }
                    }

                    if (info.topListeners.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("TOP LISTENERS", style = MaterialTheme.typography.labelMedium, color = FediColors.Muted)
                            for (l in info.topListeners.take(5)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = l.displayName.ifBlank { l.handle },
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text("${l.plays} plays", style = MaterialTheme.typography.bodySmall, color = FediColors.Muted)
                                }
                            }
                        }
                    }
                }

                // Personal tags CRUD (always accessible even when entity has few plays)
                HorizontalDivider(color = FediColors.Line)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("YOUR TAGS", style = MaterialTheme.typography.labelMedium, color = FediColors.Accent)
                    Text(
                        text = "Up to 20 tags per item, 48 characters each.",
                        style = MaterialTheme.typography.bodySmall,
                        color = FediColors.Muted,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf("public" to "Public", "unlisted" to "Unlisted", "followers" to "Followers").forEach { (vis, label) ->
                            FilterChip(
                                selected = selectedTagVis == vis,
                                onClick = { selectedTagVis = vis },
                                label = { Text(label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = FediColors.AccentContainer,
                                    selectedLabelColor = FediColors.Accent,
                                ),
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                        }
                    }
                    Text(
                        text = when (selectedTagVis) {
                            "unlisted" -> "Visible on direct item views, hidden from global tag clouds."
                            "followers" -> "Visible only to you and accepted followers."
                            else -> "Included in public tag clouds and tag search."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = FediColors.Muted,
                    )

                    if (state.personalTags.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            for (tag in state.personalTags) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = FediColors.AccentContainer,
                                    border = BorderStroke(1.dp, FediColors.Accent.copy(alpha = 0.5f)),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(start = 12.dp),
                                    ) {
                                        Text(
                                            text = tag,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = FediColors.Accent,
                                        )
                                        IconButton(
                                            onClick = { onRemoveTag(tag) },
                                            enabled = !state.tagBusy,
                                            modifier = Modifier
                                                .size(48.dp)
                                                .semantics {
                                                    contentDescription = "Remove $tag from your tags"
                                                },
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = null,
                                                tint = FediColors.Accent,
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = tagInput,
                            onValueChange = { tagInput = it.take(120) },
                            label = { Text("Add tags (comma-separated)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(
                                onDone = {
                                    val parsed = tagInput.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                                    if (parsed.isNotEmpty()) {
                                        onAddTags(parsed, selectedTagVis)
                                        tagInput = ""
                                    }
                                }
                            ),
                            colors = fediTextFieldColors(),
                            modifier = Modifier.weight(1f),
                        )
                        Button(
                            onClick = {
                                val parsed = tagInput.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                                if (parsed.isNotEmpty()) {
                                    onAddTags(parsed, selectedTagVis)
                                    tagInput = ""
                                }
                            },
                            enabled = !state.tagBusy && tagInput.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = FediColors.Accent,
                                contentColor = FediColors.AccentInk,
                            ),
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(if (state.tagBusy) "Saving…" else "Add tag")
                        }
                    }

                    if (!state.tagError.isNullOrBlank()) {
                        Text(
                            text = state.tagError,
                            style = MaterialTheme.typography.bodySmall,
                            color = FediColors.Danger,
                        )
                    }
                }

                // Collapsed metadata disclosure
                if (info != null && (info.mbids.recordingMbid != null || info.mbids.artistMbid != null || info.mbids.releaseMbid != null || info.isrc != null)) {
                    TextButton(
                        onClick = { showMetadataDisclosure = !showMetadataDisclosure },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(if (showMetadataDisclosure) "Hide recording details" else "Recording details (MBID / ISRC)")
                    }
                    if (showMetadataDisclosure) {
                        Surface(
                            shape = FediColors.ControlShape,
                            color = FediColors.SurfaceCode,
                            border = FediColors.PanelBorder,
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                info.mbids.artistMbid?.let { Text("Artist MBID: $it", style = MaterialTheme.typography.bodySmall, color = FediColors.Muted) }
                                info.mbids.releaseMbid?.let { Text("Release MBID: $it", style = MaterialTheme.typography.bodySmall, color = FediColors.Muted) }
                                info.mbids.recordingMbid?.let { Text("Recording MBID: $it", style = MaterialTheme.typography.bodySmall, color = FediColors.Muted) }
                                info.isrc?.let { Text("ISRC: $it", style = MaterialTheme.typography.bodySmall, color = FediColors.Muted) }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
            }

            if (showObsessionDialog) {
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { showObsessionDialog = false },
                    containerColor = FediColors.Surface,
                    title = { Text("Pin current obsession") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = "${target.artist} — ${target.track.orEmpty()}",
                                style = MaterialTheme.typography.titleSmall,
                                color = FediColors.Accent,
                            )
                            OutlinedTextField(
                                value = obsessionReason,
                                onValueChange = { obsessionReason = it.take(280) },
                                label = { Text("Why is it stuck on repeat? (optional)") },
                                placeholder = { Text("Optional sleeve note...") },
                                maxLines = 3,
                                colors = fediTextFieldColors(),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                onSetObsession(obsessionReason.trim())
                                showObsessionDialog = false
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = FediColors.Accent,
                                contentColor = FediColors.AccentInk,
                            ),
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text("Pin obsession")
                        }
                    },
                    dismissButton = {
                        TextButton(
                            onClick = { showObsessionDialog = false },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text("Cancel")
                        }
                    },
                )
            }

            // Sticky bottom action bar with top divider & opaque background
            HorizontalDivider(color = FediColors.Line)
            Surface(color = FediColors.Surface) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val launchErr = localPlayerError ?: state.playerLaunchError
                    if (!launchErr.isNullOrBlank()) {
                        Text(
                            text = launchErr,
                            style = MaterialTheme.typography.bodySmall,
                            color = FediColors.Warm,
                        )
                    }
                    Button(
                        onClick = {
                            onClearPlayerError()
                            val ok = PlayerLauncher.openInPlayer(
                                context = context,
                                artist = target.artist,
                                track = target.track,
                                album = target.album,
                                preferredPackage = target.preferredPackage,
                            )
                            localPlayerError = if (ok) null else "No installed player can open this item."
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
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(
                            text = if (preferredAppLabel != null) "Open in $preferredAppLabel" else "Open in player",
                            modifier = Modifier.padding(start = 6.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatPair(label: String, value: String) {
    Column {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = FediColors.Muted,
        )
    }
}
