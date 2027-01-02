package app.fediscrobble.android.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.fediscrobble.android.ui.collage.CollageGenerator
import app.fediscrobble.android.ui.collage.CollageSpec
import app.fediscrobble.android.ui.collage.CollageTileData
import app.fediscrobble.android.ui.components.MASTODON_MODE_BOOST
import app.fediscrobble.android.ui.components.MastodonCrossPostModeSelector
import app.fediscrobble.android.ui.theme.FediColors
import kotlinx.coroutines.launch

data class CollageUiState(
    val spec: CollageSpec = CollageSpec(),
    val loading: Boolean = false,
    val posting: Boolean = false,
    val items: List<CollageTileData> = emptyList(),
    val previewBitmap: Bitmap? = null,
    val error: String? = null,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CollageScreen(
    state: CollageUiState,
    onBack: () -> Unit,
    onGenerate: (CollageSpec) -> Unit,
    onShareError: (String) -> Unit,
    onRefresh: () -> Unit = { onGenerate(state.spec) },
    instanceDomain: String = "",
    onPostToFediverse: ((caption: String, postToMastodon: Boolean, mastodonMode: String) -> Unit)? = null,
    onAltTextCopied: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sharing by remember { mutableStateOf(false) }
    var showPostDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (state.previewBitmap == null && !state.loading) {
            onGenerate(state.spec)
        }
    }

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text("Collage generator", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = FediColors.Bg.copy(alpha = 0.94f),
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
                .padding(16.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text("Source", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("albums" to "Top Albums", "artists" to "Top Artists").forEach { (cat, label) ->
                        FilterChip(
                            selected = state.spec.category == cat,
                            onClick = { onGenerate(state.spec.copy(category = cat)) },
                            label = { Text(label) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                }

                Text("Grid size", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(3 to "3×3", 4 to "4×4", 5 to "5×5").forEach { (size, label) ->
                        FilterChip(
                            selected = state.spec.gridSize == size,
                            onClick = { onGenerate(state.spec.copy(gridSize = size)) },
                            label = { Text(label) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                }

                Text("Period", style = MaterialTheme.typography.titleMedium)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf("7d" to "7d", "30d" to "30d", "90d" to "90d", "180d" to "6m", "1y" to "1y", "all" to "All").forEach { (p, label) ->
                        FilterChip(
                            selected = state.spec.period == p,
                            onClick = { onGenerate(state.spec.copy(period = p)) },
                            label = { Text(label) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                }

                Surface(shape = FediColors.PanelShape, color = FediColors.Surface, border = FediColors.PanelBorder) {
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .toggleable(value = state.spec.showLabels, role = Role.Switch, onValueChange = { onGenerate(state.spec.copy(showLabels = it)) }),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("Show titles", style = MaterialTheme.typography.bodyLarge)
                            Switch(checked = state.spec.showLabels, onCheckedChange = null)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .toggleable(value = state.spec.showCounts, role = Role.Switch, onValueChange = { onGenerate(state.spec.copy(showCounts = it)) }),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("Show play counts", style = MaterialTheme.typography.bodyLarge)
                            Switch(checked = state.spec.showCounts, onCheckedChange = null)
                        }
                    }
                }

                if (!state.error.isNullOrBlank()) {
                    Text(state.error, style = MaterialTheme.typography.bodySmall, color = FediColors.Danger)
                }

                Surface(
                    shape = FediColors.PanelShape,
                    color = FediColors.Surface,
                    border = FediColors.PanelBorder,
                    modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                ) {
                    when {
                        state.loading -> {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                CircularProgressIndicator(color = FediColors.Accent)
                            }
                        }
                        state.previewBitmap != null -> {
                            Image(
                                bitmap = state.previewBitmap.asImageBitmap(),
                                contentDescription = CollageGenerator.buildShareAltText(state.spec, state.items),
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize().clip(FediColors.PanelShape),
                            )
                        }
                        else -> {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize().padding(20.dp)) {
                                Text("Tap Refresh preview to build your collage.", color = FediColors.Muted)
                            }
                        }
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = onRefresh,
                        enabled = !state.loading,
                        border = BorderStroke(1.dp, FediColors.ControlBorder),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) {
                        Text("Refresh")
                    }
                    Button(
                        onClick = {
                            val bmp = state.previewBitmap ?: return@Button
                            sharing = true
                            scope.launch {
                                runCatching {
                                    val (_, uri) = CollageGenerator.saveCollagePng(context, bmp)
                                    val shortCaption = "My ${state.spec.gridSize}×${state.spec.gridSize} top ${state.spec.category} (${state.spec.period}) on FediScrobble"
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "image/png"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        putExtra(Intent.EXTRA_TEXT, shortCaption)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(shareIntent, "Share collage"))
                                }.onFailure { err ->
                                    onShareError(err.message ?: "Could not share collage PNG")
                                }
                                sharing = false
                            }
                        },
                        enabled = state.previewBitmap != null && !state.loading && !sharing,
                        colors = ButtonDefaults.buttonColors(containerColor = FediColors.Accent, contentColor = FediColors.AccentInk),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("Share PNG", modifier = Modifier.padding(start = 6.dp))
                    }
                }

                if (onPostToFediverse != null) {
                    Button(
                        onClick = { showPostDialog = true },
                        enabled = state.previewBitmap != null && !state.loading && !state.posting && state.spec.category == "albums",
                        colors = ButtonDefaults.buttonColors(containerColor = FediColors.Warm, contentColor = FediColors.Bg),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Text(if (state.posting) "Posting collage…" else "Post collage to Fediverse")
                    }
                    if (state.spec.category != "albums") {
                        Text(
                            text = "Fediverse posting supports album collages. Switch Source to Top Albums to post directly.",
                            style = MaterialTheme.typography.bodySmall,
                            color = FediColors.Muted,
                        )
                    }
                }

                OutlinedButton(
                    onClick = {
                        val altText = CollageGenerator.buildShareAltText(state.spec, state.items)
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        clipboard?.setPrimaryClip(ClipData.newPlainText("Collage alt text", altText))
                        onAltTextCopied()
                    },
                    enabled = state.items.isNotEmpty(),
                    border = BorderStroke(1.dp, FediColors.ControlBorder),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("Copy alt text", modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
    }

    if (showPostDialog && onPostToFediverse != null) {
        var caption by remember { mutableStateOf("") }
        var postToMastodon by remember { mutableStateOf(false) }
        var mastodonMode by remember { mutableStateOf(MASTODON_MODE_BOOST) }

        AlertDialog(
            onDismissRequest = { showPostDialog = false },
            containerColor = FediColors.Surface,
            title = { Text("Post collage to Fediverse") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedTextField(
                        value = caption,
                        onValueChange = { caption = it.take(280) },
                        label = { Text("Optional caption") },
                        placeholder = { Text("My ${state.spec.gridSize}×${state.spec.gridSize} top albums (${state.spec.period})") },
                        maxLines = 3,
                        colors = fediTextFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .toggleable(
                                value = postToMastodon,
                                role = Role.Switch,
                                onValueChange = { postToMastodon = it },
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = if (instanceDomain.isNotBlank()) "Also cross-post to $instanceDomain" else "Also cross-post to Mastodon",
                            style = MaterialTheme.typography.bodySmall,
                            color = FediColors.Ink,
                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                        )
                        Switch(
                            checked = postToMastodon,
                            onCheckedChange = null,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = FediColors.AccentInk,
                                checkedTrackColor = FediColors.Accent,
                            ),
                        )
                    }
                    if (postToMastodon) {
                        MastodonCrossPostModeSelector(
                            selectedMode = mastodonMode,
                            onSelectMode = { mastodonMode = it },
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onPostToFediverse(caption, postToMastodon, mastodonMode)
                        showPostDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = FediColors.Accent,
                        contentColor = FediColors.AccentInk,
                    ),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Publish")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showPostDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Cancel")
                }
            },
        )
    }
}
