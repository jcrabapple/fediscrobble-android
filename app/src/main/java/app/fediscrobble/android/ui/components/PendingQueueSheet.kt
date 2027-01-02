package app.fediscrobble.android.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.fediscrobble.android.data.local.PendingLoveEntity
import app.fediscrobble.android.data.local.PendingScrobbleEntity
import app.fediscrobble.android.scrobble.ScrobbleSyncWorker
import app.fediscrobble.android.ui.FeedbackEvent
import app.fediscrobble.android.ui.theme.FediColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PendingQueueSheet(
    items: List<PendingScrobbleEntity>,
    onDismiss: () -> Unit,
    onSyncNow: () -> Unit,
    onRetryAll: () -> Unit,
    onRetryItem: (Long) -> Unit,
    onEditAndRetry: (id: Long, artist: String, track: String, album: String) -> Unit,
    onDeleteItem: (Long) -> Unit,
    feedback: FeedbackEvent? = null,
    onDismissFeedback: () -> Unit = {},
    pendingLoves: List<PendingLoveEntity> = emptyList(),
    onRetryLove: (Long) -> Unit = {},
    onDeleteLove: (Long) -> Unit = {},
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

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
        PendingQueueSheetContent(
            items = items,
            onSyncNow = onSyncNow,
            onRetryAll = onRetryAll,
            onRetryItem = onRetryItem,
            onEditAndRetry = onEditAndRetry,
            onDeleteItem = onDeleteItem,
            feedback = feedback,
            onDismissFeedback = onDismissFeedback,
            pendingLoves = pendingLoves,
            onRetryLove = onRetryLove,
            onDeleteLove = onDeleteLove,
        )
    }
}

@Composable
internal fun PendingQueueSheetContent(
    items: List<PendingScrobbleEntity>,
    onSyncNow: () -> Unit,
    onRetryAll: () -> Unit,
    onRetryItem: (Long) -> Unit,
    onEditAndRetry: (id: Long, artist: String, track: String, album: String) -> Unit,
    onDeleteItem: (Long) -> Unit,
    modifier: Modifier = Modifier,
    feedback: FeedbackEvent? = null,
    onDismissFeedback: () -> Unit = {},
    pendingLoves: List<PendingLoveEntity> = emptyList(),
    onRetryLove: (Long) -> Unit = {},
    onDeleteLove: (Long) -> Unit = {},
) {
    var editingItemId by rememberSaveable { mutableStateOf<Long?>(null) }

    val failedScrobbles = items.count { it.attempts >= ScrobbleSyncWorker.MAX_ATTEMPTS }
    val failedLoves = pendingLoves.count { it.attempts >= ScrobbleSyncWorker.MAX_ATTEMPTS }
    val failedCount = failedScrobbles + failedLoves
    val queuedCount = (items.size + pendingLoves.size - failedCount).coerceAtLeast(0)
    val hasRetryableErrors = items.any { it.attempts > 0 || !it.lastError.isNullOrBlank() } ||
        pendingLoves.any { it.attempts > 0 || !it.lastError.isNullOrBlank() }
    val hasAnyQueued = items.isNotEmpty() || pendingLoves.isNotEmpty()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Pending queue",
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (failedCount > 0) {
                        "$queuedCount queued · $failedCount failed"
                    } else {
                        "$queuedCount queued"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = FediColors.Muted,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }

            OutlinedButton(
                onClick = onSyncNow,
                enabled = hasAnyQueued,
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(1.dp, FediColors.ControlBorder),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text("Sync now", maxLines = 1)
            }

            Button(
                onClick = onRetryAll,
                enabled = hasRetryableErrors,
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = FediColors.Accent,
                    contentColor = FediColors.AccentInk,
                ),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text("Retry all", maxLines = 1)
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

        if (!hasAnyQueued) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "Queue is empty",
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = "All offline scrobbles and loves have been synced.",
                    style = MaterialTheme.typography.bodySmall,
                    color = FediColors.Muted,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(items, key = { it.id }) { item ->
                    PendingQueueItemCard(
                        item = item,
                        onRetry = { onRetryItem(item.id) },
                        onEdit = { editingItemId = item.id },
                        onDelete = { onDeleteItem(item.id) },
                    )
                }
                if (pendingLoves.isNotEmpty()) {
                    item(key = "queued_loves_header") {
                        Text(
                            text = "QUEUED LOVES (${pendingLoves.size})",
                            style = MaterialTheme.typography.labelSmall,
                            color = FediColors.Muted,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    items(pendingLoves, key = { "love_${it.id}" }) { love ->
                        PendingLoveItemCard(
                            love = love,
                            onRetry = { onRetryLove(love.id) },
                            onDelete = { onDeleteLove(love.id) },
                        )
                    }
                }
            }
        }
    }

    val editingItem = editingItemId?.let { id -> items.firstOrNull { it.id == id } }
    editingItem?.let { target ->
        FixTagDialog(
            initialArtist = target.artist,
            initialTrack = target.track,
            initialAlbum = target.album,
            title = "Edit & retry",
            subtitle = "Updates track tags, resets retry attempts, and syncs this spin.",
            confirmLabel = "Save & retry",
            onDismiss = { editingItemId = null },
            onSave = { artist, track, album ->
                onEditAndRetry(target.id, artist, track, album)
                editingItemId = null
            },
        )
    }
}

@Composable
private fun PendingQueueItemCard(
    item: PendingScrobbleEntity,
    onRetry: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val isFailed = item.attempts >= ScrobbleSyncWorker.MAX_ATTEMPTS
    val hasError = isFailed || item.attempts > 0 || !item.lastError.isNullOrBlank()
    val metadataLine = listOfNotNull(
        item.artist.takeIf { it.isNotBlank() },
        item.album.takeIf { it.isNotBlank() },
        formatRelativeEpochSec(item.listenedAtEpochSec).takeIf { it.isNotBlank() },
    ).joinToString(" · ")

    Surface(
        shape = FediColors.PanelShape,
        color = FediColors.SurfaceRaised,
        border = BorderStroke(
            1.dp,
            if (hasError) FediColors.Warm.copy(alpha = 0.45f) else FediColors.Line,
        ),
    ) {
        if (hasError) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.track,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = metadataLine,
                            style = MaterialTheme.typography.bodySmall,
                            color = FediColors.Muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                    Surface(
                        color = FediColors.Warm.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text(
                            text = if (isFailed) {
                                "Failed (${item.attempts}/${ScrobbleSyncWorker.MAX_ATTEMPTS})"
                            } else {
                                "Retrying (${item.attempts}/${ScrobbleSyncWorker.MAX_ATTEMPTS})"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = FediColors.Warm,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }

                if (!item.lastError.isNullOrBlank()) {
                    Text(
                        text = item.lastError,
                        style = MaterialTheme.typography.bodySmall,
                        color = FediColors.Warm,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                HorizontalDivider(color = FediColors.Line)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        TextButton(
                            onClick = onRetry,
                            modifier = Modifier.heightIn(min = 48.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                tint = FediColors.Accent,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "Retry",
                                color = FediColors.Accent,
                                modifier = Modifier.padding(start = 6.dp),
                            )
                        }
                        TextButton(
                            onClick = onEdit,
                            modifier = Modifier.heightIn(min = 48.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = null,
                                tint = FediColors.Ink,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "Edit",
                                color = FediColors.Ink,
                                modifier = Modifier.padding(start = 6.dp),
                            )
                        }
                    }

                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete ${item.track}",
                            tint = FediColors.Danger,
                        )
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.track,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = metadataLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = FediColors.Muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Queued · waiting for connection",
                        style = MaterialTheme.typography.labelMedium,
                        color = FediColors.Muted.copy(alpha = 0.85f),
                    )
                }

                IconButton(
                    onClick = onEdit,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Edit ${item.track}",
                        tint = FediColors.Muted,
                    )
                }

                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete ${item.track}",
                        tint = FediColors.Muted,
                    )
                }
            }
        }
    }
}

@Composable
private fun PendingLoveItemCard(
    love: PendingLoveEntity,
    onRetry: () -> Unit,
    onDelete: () -> Unit,
) {
    val isFailed = love.attempts >= ScrobbleSyncWorker.MAX_ATTEMPTS
    val hasError = isFailed || love.attempts > 0 || !love.lastError.isNullOrBlank()
    val actionTitle = "${if (love.loved) "Love" else "Unlove"}: ${love.track}"
    val retryDescription = "Retry ${if (love.loved) "love" else "unlove"} for ${love.track}"
    val deleteDescription = "Delete queued ${if (love.loved) "love" else "unlove"} for ${love.track}"
    val metadataLine = listOfNotNull(
        love.artist.takeIf { it.isNotBlank() },
        love.album?.takeIf { it.isNotBlank() },
        formatRelativeEpochSec(love.updatedAtMs / 1000L).takeIf { it.isNotBlank() },
    ).joinToString(" · ")

    Surface(
        shape = FediColors.PanelShape,
        color = FediColors.SurfaceRaised,
        border = BorderStroke(
            1.dp,
            if (hasError) FediColors.Warm.copy(alpha = 0.45f) else FediColors.Line,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        if (hasError) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = actionTitle,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = metadataLine,
                            style = MaterialTheme.typography.bodySmall,
                            color = FediColors.Muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                    Surface(
                        color = FediColors.Warm.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text(
                            text = if (isFailed) {
                                "Failed (${love.attempts}/${ScrobbleSyncWorker.MAX_ATTEMPTS})"
                            } else {
                                "Retrying (${love.attempts}/${ScrobbleSyncWorker.MAX_ATTEMPTS})"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = FediColors.Warm,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }

                if (!love.lastError.isNullOrBlank()) {
                    Text(
                        text = love.lastError,
                        style = MaterialTheme.typography.bodySmall,
                        color = FediColors.Warm,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                HorizontalDivider(color = FediColors.Line)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    TextButton(
                        onClick = onRetry,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .semantics { contentDescription = retryDescription },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            tint = FediColors.Accent,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "Retry",
                            color = FediColors.Accent,
                            modifier = Modifier.padding(start = 6.dp),
                        )
                    }

                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = deleteDescription,
                            tint = FediColors.Danger,
                        )
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = actionTitle,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = metadataLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = FediColors.Muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Queued · waiting for connection",
                        style = MaterialTheme.typography.labelMedium,
                        color = FediColors.Muted.copy(alpha = 0.85f),
                    )
                }

                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = deleteDescription,
                        tint = FediColors.Muted,
                    )
                }
            }
        }
    }
}

internal fun formatRelativeEpochSec(epochSec: Long, nowMs: Long = System.currentTimeMillis()): String {
    if (epochSec <= 0L) return ""
    val instant = Instant.ofEpochSecond(epochSec)
    val diffSec = ((nowMs - instant.toEpochMilli()) / 1000L).coerceAtLeast(0L)
    return when {
        diffSec < 60L -> "just now"
        diffSec < 3600L -> "${diffSec / 60L}m ago"
        diffSec < 86_400L -> "${diffSec / 3600L}h ago"
        diffSec < 2_592_000L -> "${diffSec / 86_400L}d ago"
        else -> DateTimeFormatter.ofPattern("MMM d")
            .withZone(ZoneId.systemDefault())
            .format(instant)
    }
}
