package app.fediscrobble.android.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.fediscrobble.android.data.remote.ActorChartsResponse
import app.fediscrobble.android.data.remote.FollowingActorDto
import app.fediscrobble.android.data.remote.FriendsFeedResponse
import app.fediscrobble.android.data.remote.NeighborsResponse
import app.fediscrobble.android.data.remote.TasteComparisonDto
import app.fediscrobble.android.ui.components.EqualizerBars
import app.fediscrobble.android.ui.components.VinylSleeveArt
import app.fediscrobble.android.ui.theme.FediColors
import coil.compose.AsyncImage

data class FriendsUiState(
    val loading: Boolean = false,
    val feed: FriendsFeedResponse? = null,
    val error: String? = null,
    val neighborsLoading: Boolean = false,
    val neighbors: NeighborsResponse? = null,
    val selectedFriend: FollowingActorDto? = null,
    val friendChartsLoading: Boolean = false,
    val friendCharts: ActorChartsResponse? = null,
    val friendChartsError: String? = null,
    val comparePeriod: String = "30d",
    val compareLoading: Boolean = false,
    val comparison: TasteComparisonDto? = null,
    val compareError: String? = null,
)

@Composable
fun FriendsScreen(
    state: FriendsUiState,
    serverOrigin: String,
    onRefresh: () -> Unit,
    onOpenFriend: (FollowingActorDto) -> Unit,
    onCloseFriend: () -> Unit,
    onCompareTaste: (handle: String, period: String) -> Unit,
    onOpenEntity: (EntityLookupTarget) -> Unit,
    onOpenUrl: (String) -> Unit,
    onRetryFriendCharts: () -> Unit = {},
    onFollowActor: ((String) -> Unit)? = null,
    onUnfollowActor: ((String) -> Unit)? = null,
    onApproveFollowRequest: ((String) -> Unit)? = null,
    onRejectFollowRequest: ((String) -> Unit)? = null,
    listState: LazyListState = rememberLazyListState(),
    modifier: Modifier = Modifier,
) {
    var followInput by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        if (state.feed == null && !state.loading) {
            onRefresh()
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val twoPane = maxWidth >= 840.dp
        val selectedFriend = state.selectedFriend
        val matchedFollow = selectedFriend?.let { sel ->
            state.feed?.following?.firstOrNull { it.handle.equals(sel.handle, ignoreCase = true) }
        }

        if (!twoPane && selectedFriend != null) {
            BackHandler(onBack = onCloseFriend)
            FriendDetailView(
                friend = selectedFriend,
                state = state,
                followRecord = matchedFollow,
                onBack = onCloseFriend,
                onCompare = { p -> onCompareTaste(selectedFriend.handle, p) },
                onOpenEntity = onOpenEntity,
                onRetryCharts = onRetryFriendCharts,
                onFollow = onFollowActor?.let { cb -> { cb(selectedFriend.handle) } },
                onUnfollow = onUnfollowActor?.let { cb ->
                    matchedFollow?.followId?.takeIf { it.isNotBlank() }?.let { fid -> { cb(fid) } }
                },
            )
            return@BoxWithConstraints
        }

        if (twoPane) {
            Row(modifier = Modifier.fillMaxSize()) {
                Box(modifier = Modifier.weight(0.45f).fillMaxSize()) {
                    FriendsListPaneContent(
                        state = state,
                        serverOrigin = serverOrigin,
                        followInput = followInput,
                        onFollowInputChange = { followInput = it },
                        listState = listState,
                        onRefresh = onRefresh,
                        onOpenFriend = onOpenFriend,
                        onOpenEntity = onOpenEntity,
                        onOpenUrl = onOpenUrl,
                        onFollowActor = onFollowActor,
                        onApproveFollowRequest = onApproveFollowRequest,
                        onRejectFollowRequest = onRejectFollowRequest,
                    )
                }
                Box(modifier = Modifier.weight(0.55f).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    if (selectedFriend != null) {
                        FriendDetailView(
                            friend = selectedFriend,
                            state = state,
                            followRecord = matchedFollow,
                            onBack = onCloseFriend,
                            onCompare = { p -> onCompareTaste(selectedFriend.handle, p) },
                            onOpenEntity = onOpenEntity,
                            onRetryCharts = onRetryFriendCharts,
                            onFollow = onFollowActor?.let { cb -> { cb(selectedFriend.handle) } },
                            onUnfollow = onUnfollowActor?.let { cb ->
                                matchedFollow?.followId?.takeIf { it.isNotBlank() }?.let { fid -> { cb(fid) } }
                            },
                        )
                    } else {
                        Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                            Surface(
                                shape = FediColors.PanelShape,
                                color = FediColors.Surface,
                                border = FediColors.PanelBorder,
                            ) {
                                Text(
                                    text = "Select a friend or taste neighbor to compare listening habits and top artists.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = FediColors.Muted,
                                    modifier = Modifier.padding(20.dp),
                                )
                            }
                        }
                    }
                }
            }
            return@BoxWithConstraints
        }

        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            FriendsListPaneContent(
                state = state,
                serverOrigin = serverOrigin,
                followInput = followInput,
                onFollowInputChange = { followInput = it },
                listState = listState,
                onRefresh = onRefresh,
                onOpenFriend = onOpenFriend,
                onOpenEntity = onOpenEntity,
                onOpenUrl = onOpenUrl,
                onFollowActor = onFollowActor,
                onApproveFollowRequest = onApproveFollowRequest,
                onRejectFollowRequest = onRejectFollowRequest,
            )
        }
    }
}

@Composable
private fun FriendsListPaneContent(
    state: FriendsUiState,
    serverOrigin: String,
    followInput: String,
    onFollowInputChange: (String) -> Unit,
    listState: LazyListState,
    onRefresh: () -> Unit,
    onOpenFriend: (FollowingActorDto) -> Unit,
    onOpenEntity: (EntityLookupTarget) -> Unit,
    onOpenUrl: (String) -> Unit,
    onFollowActor: ((String) -> Unit)?,
    onApproveFollowRequest: ((String) -> Unit)?,
    onRejectFollowRequest: ((String) -> Unit)?,
) {
    val setFollowInput = onFollowInputChange
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!state.error.isNullOrBlank()) {
                item("friends_err") {
                    Surface(
                        shape = FediColors.ControlShape,
                        color = FediColors.DangerContainer,
                        border = BorderStroke(1.dp, FediColors.Danger.copy(alpha = 0.5f)),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(state.error, style = MaterialTheme.typography.bodySmall, color = FediColors.Danger, modifier = Modifier.weight(1f))
                            TextButton(onClick = onRefresh, modifier = Modifier.heightIn(min = 48.dp)) { Text("Retry") }
                        }
                    }
                }
            }

            val feed = state.feed
            if (state.loading && feed == null) {
                item("friends_loading") {
                    Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = FediColors.Accent)
                    }
                }
            } else if (feed != null) {
                if (onFollowActor != null) {
                    item("follow_by_handle") {
                        Surface(
                            shape = FediColors.PanelShape,
                            color = FediColors.Surface,
                            border = FediColors.PanelBorder,
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedTextField(
                                    value = followInput,
                                    onValueChange = setFollowInput,
                                    placeholder = { Text("@user@domain") },
                                    singleLine = true,
                                    colors = fediTextFieldColors(),
                                    modifier = Modifier.weight(1f),
                                )
                                Button(
                                    onClick = {
                                        val target = followInput.trim()
                                        if (target.isNotEmpty()) {
                                            onFollowActor(target)
                                            setFollowInput("")
                                        }
                                    },
                                    enabled = followInput.isNotBlank(),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = FediColors.Accent,
                                        contentColor = FediColors.AccentInk,
                                    ),
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) {
                                    Text("Follow")
                                }
                            }
                        }
                    }
                }

                if (feed.pendingRequests.isNotEmpty() && onApproveFollowRequest != null && onRejectFollowRequest != null) {
                    item("hdr_pending_reqs") {
                        Text(
                            text = "FOLLOW REQUESTS (${feed.pendingRequests.size})",
                            style = MaterialTheme.typography.labelMedium,
                            color = FediColors.Gold,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                    items(feed.pendingRequests, key = { "req_${it.followId}_${it.handle}" }) { req ->
                        Surface(
                            shape = FediColors.PanelShape,
                            color = FediColors.GoldContainer,
                            border = BorderStroke(1.dp, FediColors.Gold.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    FriendAvatar(avatarUrl = req.avatarUrl, fallback = req.displayName.ifBlank { req.handle })
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = req.displayName.ifBlank { req.handle },
                                            style = MaterialTheme.typography.bodyLarge,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = req.handle,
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
                                        onClick = { onApproveFollowRequest(req.followId) },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = FediColors.Accent,
                                            contentColor = FediColors.AccentInk,
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp),
                                    ) {
                                        Text("Approve")
                                    }
                                    OutlinedButton(
                                        onClick = { onRejectFollowRequest(req.followId) },
                                        border = BorderStroke(1.dp, FediColors.ControlBorder),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp),
                                    ) {
                                        Text("Reject")
                                    }
                                }
                            }
                        }
                    }
                } else if (feed.pendingRequestsCount > 0) {
                    item("follow_requests") {
                        Surface(
                            shape = FediColors.PanelShape,
                            color = FediColors.GoldContainer,
                            border = BorderStroke(1.dp, FediColors.Gold.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenUrl("${serverOrigin.trimEnd('/')}/friends") },
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "${feed.pendingRequestsCount} pending follow request${if (feed.pendingRequestsCount == 1) "" else "s"}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = FediColors.Gold,
                                )
                                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = FediColors.Gold)
                            }
                        }
                    }
                }

                item("hdr_room") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Spinning now", style = MaterialTheme.typography.titleLarge)
                        TextButton(onClick = onRefresh, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text("Refresh")
                        }
                    }
                }

                if (feed.listeningRoom.isEmpty()) {
                    item("room_empty") {
                        Surface(shape = FediColors.PanelShape, color = FediColors.Surface, border = FediColors.PanelBorder) {
                            Text(
                                text = "Nobody you follow is actively playing a track right now.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = FediColors.Muted,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                } else {
                    items(feed.listeningRoom, key = { "np_${it.actorId}_${it.trackName}" }) { np ->
                        Surface(
                            shape = FediColors.PanelShape,
                            color = FediColors.Surface,
                            border = FediColors.WarmPanelBorder,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onOpenEntity(EntityLookupTarget("track", np.artistName, album = np.albumName, track = np.trackName))
                                },
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                VinylSleeveArt(coverUrl = np.coverUrl, seed = "${np.artistName}:${np.trackName}", size = 52.dp)
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        EqualizerBars(active = true)
                                        Text(
                                            text = "${np.displayName.ifBlank { np.handle }} · Live",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = FediColors.Warm,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Text(np.trackName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(np.artistName, style = MaterialTheme.typography.bodySmall, color = FediColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }

                if (feed.following.isNotEmpty()) {
                    item("hdr_following") {
                        Text("FOLLOWING (${feed.following.size})", style = MaterialTheme.typography.labelMedium, color = FediColors.Muted, modifier = Modifier.padding(top = 6.dp))
                    }
                    items(feed.following, key = { "fol_${it.followId}_${it.handle}" }) { friend ->
                        Surface(
                            shape = FediColors.PanelShape,
                            color = FediColors.Surface,
                            border = FediColors.PanelBorder,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenFriend(friend) },
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                FriendAvatar(avatarUrl = friend.avatarUrl, fallback = friend.displayName.ifBlank { friend.handle })
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(friend.displayName.ifBlank { friend.handle }, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${friend.handle}${if (friend.state != "accepted") " · ${friend.state}" else ""}", style = MaterialTheme.typography.bodySmall, color = FediColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = FediColors.Muted)
                            }
                        }
                    }
                }

                if (feed.recentPlays.isNotEmpty()) {
                    item("hdr_recent_friends") {
                        Text("RECENT FRIENDS' PLAYS", style = MaterialTheme.typography.labelMedium, color = FediColors.Muted, modifier = Modifier.padding(top = 6.dp))
                    }
                    items(feed.recentPlays.take(25), key = { "fp_${it.id}" }) { play ->
                        Surface(
                            shape = FediColors.PanelShape,
                            color = FediColors.Surface,
                            border = FediColors.PanelBorder,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onOpenEntity(EntityLookupTarget("track", play.artistName, album = play.albumName, track = play.trackName))
                                },
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                VinylSleeveArt(coverUrl = play.coverUrl, seed = "${play.artistName}:${play.trackName}", size = 44.dp)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(play.trackName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${play.artistName} · by ${play.actorDisplayName.ifBlank { play.actorHandle }}", style = MaterialTheme.typography.bodySmall, color = FediColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }

                state.neighbors?.let { nb ->
                    if (nb.neighbors.isNotEmpty()) {
                        item("hdr_neighbors") {
                            Text("TASTE NEIGHBORS", style = MaterialTheme.typography.labelMedium, color = FediColors.Accent, modifier = Modifier.padding(top = 6.dp))
                        }
                        items(nb.neighbors.take(6), key = { "nb_${it.handle}" }) { n ->
                            Surface(
                                shape = FediColors.PanelShape,
                                color = FediColors.Surface,
                                border = FediColors.PanelBorder,
                                modifier = Modifier.fillMaxWidth().clickable {
                                    onOpenFriend(
                                        FollowingActorDto(
                                            handle = n.handle,
                                            displayName = n.displayName,
                                            avatarUrl = n.avatarUrl,
                                        )
                                    )
                                },
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    FriendAvatar(avatarUrl = n.avatarUrl, fallback = n.displayName.ifBlank { n.handle })
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(n.displayName.ifBlank { n.handle }, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                        Text("${n.score}% · ${n.label}${if (n.sharedArtists.isNotEmpty()) " · ${n.sharedArtists.take(2).joinToString(", ")}" else ""}", style = MaterialTheme.typography.bodySmall, color = FediColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FriendDetailView(
    friend: FollowingActorDto,
    state: FriendsUiState,
    followRecord: FollowingActorDto? = null,
    onBack: () -> Unit,
    onCompare: (String) -> Unit,
    onOpenEntity: (EntityLookupTarget) -> Unit,
    onRetryCharts: () -> Unit = {},
    onFollow: (() -> Unit)? = null,
    onUnfollow: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item("friend_hdr") {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to friends")
                    }
                    FriendAvatar(avatarUrl = friend.avatarUrl, fallback = friend.displayName.ifBlank { friend.handle })
                    Column(modifier = Modifier.weight(1f)) {
                        Text(friend.displayName.ifBlank { friend.handle }, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(friend.handle, style = MaterialTheme.typography.bodySmall, color = FediColors.Muted)
                    }
                }
            }

            if (onFollow != null || onUnfollow != null) {
                item("friend_follow_action") {
                    if (followRecord != null && onUnfollow != null) {
                        OutlinedButton(
                            onClick = onUnfollow,
                            border = BorderStroke(1.dp, FediColors.ControlBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                        ) {
                            Text(if (followRecord.state == "pending") "Cancel follow request" else "Unfollow")
                        }
                    } else if (followRecord == null && onFollow != null) {
                        Button(
                            onClick = onFollow,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = FediColors.Accent,
                                contentColor = FediColors.AccentInk,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                        ) {
                            Text("Follow ${friend.handle}")
                        }
                    }
                }
            }

            item("friend_compare_card") {
                Surface(shape = FediColors.PanelShape, color = FediColors.Surface, border = FediColors.WarmPanelBorder) {
                    Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("30d" to "30 days", "all" to "All time").forEach { (p, label) ->
                                FilterChip(
                                    selected = state.comparePeriod == p,
                                    onClick = { onCompare(p) },
                                    label = { Text(label) },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                )
                            }
                        }
                        Button(
                            onClick = { onCompare(state.comparePeriod) },
                            enabled = !state.compareLoading,
                            colors = ButtonDefaults.buttonColors(containerColor = FediColors.Accent, contentColor = FediColors.AccentInk),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.CompareArrows, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("Compare taste", modifier = Modifier.padding(start = 6.dp))
                        }

                        if (!state.compareError.isNullOrBlank()) {
                            Text(state.compareError, style = MaterialTheme.typography.bodySmall, color = FediColors.Warm)
                        }

                        state.comparison?.let { cmp ->
                            Text("${cmp.score}% · ${cmp.label}", style = MaterialTheme.typography.titleLarge, color = FediColors.Accent)
                            if (cmp.sharedArtists.isNotEmpty()) {
                                Text("Shared artists: ${cmp.sharedArtists.take(5).joinToString(", ") { it.artistName }}", style = MaterialTheme.typography.bodySmall, color = FediColors.Ink)
                            }
                            if (cmp.recommendationsForA.isNotEmpty()) {
                                Text("Fresh picks for you: ${cmp.recommendationsForA.take(3).joinToString(", ") { it.artistName }}", style = MaterialTheme.typography.bodySmall, color = FediColors.Muted)
                            }
                        }
                    }
                }
            }

            item("friend_charts_hdr") {
                Text("Top artists (30 days)", style = MaterialTheme.typography.titleMedium)
            }
            if (state.friendChartsLoading) {
                item("fc_loading") {
                    Box(modifier = Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = FediColors.Accent)
                    }
                }
            } else if (!state.friendChartsError.isNullOrBlank()) {
                item("fc_error") {
                    Surface(
                        shape = FediColors.ControlShape,
                        color = FediColors.DangerContainer,
                        border = BorderStroke(1.dp, FediColors.Danger.copy(alpha = 0.5f)),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = state.friendChartsError,
                                style = MaterialTheme.typography.bodySmall,
                                color = FediColors.Danger,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                onClick = onRetryCharts,
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text("Retry")
                            }
                        }
                    }
                }
            } else {
                val items = state.friendCharts?.items.orEmpty()
                if (items.isEmpty()) {
                    item("fc_empty") {
                        Surface(
                            shape = FediColors.PanelShape,
                            color = FediColors.Surface,
                            border = FediColors.PanelBorder,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "No top artists in the last 30 days.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = FediColors.Muted,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                } else {
                    items(items.take(15), key = { "fc_${it.rank}_${it.artistName}" }) { item ->
                        Surface(
                            shape = FediColors.PanelShape,
                            color = FediColors.Surface,
                            border = FediColors.PanelBorder,
                            modifier = Modifier.fillMaxWidth().clickable {
                                onOpenEntity(EntityLookupTarget("artist", item.artistName))
                            },
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("#${item.rank} ${item.artistName}", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${item.playCount} plays", style = MaterialTheme.typography.bodySmall, color = FediColors.Accent)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FriendAvatar(avatarUrl: String?, fallback: String) {
    if (!avatarUrl.isNullOrBlank()) {
        AsyncImage(
            model = avatarUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(40.dp).clip(CircleShape),
        )
    } else {
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = FediColors.AccentContainer,
            modifier = Modifier.size(40.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = fallback.trimStart('@').take(1).uppercase().ifEmpty { "?" },
                    style = MaterialTheme.typography.titleMedium,
                    color = FediColors.Accent,
                )
            }
        }
    }
}
