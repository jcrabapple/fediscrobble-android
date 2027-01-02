package app.fediscrobble.android.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.fediscrobble.android.data.remote.RandomPickDto
import app.fediscrobble.android.data.remote.SearchActorDto
import app.fediscrobble.android.data.remote.SearchResultsDto
import app.fediscrobble.android.scrobble.PlayerLauncher
import app.fediscrobble.android.ui.components.VinylSleeveArt
import app.fediscrobble.android.ui.theme.FediColors

data class SearchUiState(
    val query: String = "",
    val scope: String = "me", // "me" | "global"
    val loading: Boolean = false,
    val results: SearchResultsDto? = null,
    val error: String? = null,
    val randomType: String = "track", // "track" | "album" | "artist" | "loved"
    val randomPeriod: String = "all",
    val randomLoading: Boolean = false,
    val randomPick: RandomPickDto? = null,
    val randomError: String? = null,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    state: SearchUiState,
    recentSearches: List<String>,
    onBack: () -> Unit,
    onQueryChange: (String) -> Unit,
    onScopeChange: (String) -> Unit,
    onSubmitSearch: (String) -> Unit,
    onClearRecentSearches: () -> Unit,
    onPickRandom: (type: String, period: String) -> Unit,
    onOpenEntity: (EntityLookupTarget) -> Unit,
    onOpenTag: (String) -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenListener: ((SearchActorDto) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var playerError by remember { mutableStateOf<String?>(null) }

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text("Search & discover", style = MaterialTheme.typography.titleLarge) },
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
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item("search_controls") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedTextField(
                                value = state.query,
                                onValueChange = onQueryChange,
                                placeholder = { Text("Songs, artists, albums, tags, listeners…") },
                                singleLine = true,
                                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = FediColors.Muted) },
                                trailingIcon = {
                                    if (state.query.isNotEmpty()) {
                                        IconButton(onClick = { onQueryChange("") }, modifier = Modifier.size(48.dp)) {
                                            Icon(Icons.Rounded.Close, contentDescription = "Clear search", tint = FediColors.Muted)
                                        }
                                    }
                                },
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(
                                    onSearch = { onSubmitSearch(state.query) }
                                ),
                                colors = fediTextFieldColors(),
                                modifier = Modifier.weight(1f),
                            )
                            Button(
                                onClick = { onSubmitSearch(state.query) },
                                enabled = state.query.isNotBlank() && !state.loading,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = FediColors.Accent,
                                    contentColor = FediColors.AccentInk,
                                ),
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text("Go")
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("me" to "My library", "global" to "Global").forEach { (sc, label) ->
                                FilterChip(
                                    selected = state.scope == sc,
                                    onClick = { onScopeChange(sc) },
                                    label = { Text(label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = FediColors.AccentContainer,
                                        selectedLabelColor = FediColors.Accent,
                                    ),
                                    modifier = Modifier.heightIn(min = 48.dp),
                                )
                            }
                        }
                    }
                }

                if (state.query.isBlank() && recentSearches.isNotEmpty()) {
                    item("recent_searches") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("RECENT SEARCHES", style = MaterialTheme.typography.labelMedium, color = FediColors.Muted)
                                TextButton(onClick = onClearRecentSearches, modifier = Modifier.heightIn(min = 48.dp)) {
                                    Text("Clear")
                                }
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                for (term in recentSearches) {
                                    FilterChip(
                                        selected = false,
                                        onClick = {
                                            onQueryChange(term)
                                            onSubmitSearch(term)
                                        },
                                        label = { Text(term) },
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                if (state.query.isBlank()) {
                    item("random_picker") {
                        Surface(
                            shape = FediColors.PanelShape,
                            color = FediColors.Surface,
                            border = FediColors.WarmPanelBorder,
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(Icons.Rounded.Casino, contentDescription = null, tint = FediColors.Warm)
                                    Text("Random pick", style = MaterialTheme.typography.titleMedium)
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    listOf(
                                        "track" to "Track",
                                        "album" to "Album",
                                        "artist" to "Artist",
                                        "loved" to "Loved",
                                    ).forEach { (type, label) ->
                                        FilterChip(
                                            selected = state.randomType == type,
                                            onClick = { onPickRandom(type, state.randomPeriod) },
                                            label = { Text(label) },
                                            modifier = Modifier.heightIn(min = 48.dp),
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    listOf("7d" to "7d", "30d" to "30d", "1y" to "1y", "all" to "All time").forEach { (p, label) ->
                                        FilterChip(
                                            selected = state.randomPeriod == p,
                                            onClick = { onPickRandom(state.randomType, p) },
                                            label = { Text(label) },
                                            modifier = Modifier.heightIn(min = 48.dp),
                                        )
                                    }
                                }

                                Button(
                                    onClick = { onPickRandom(state.randomType, state.randomPeriod) },
                                    enabled = !state.randomLoading,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = FediColors.Accent,
                                        contentColor = FediColors.AccentInk,
                                    ),
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                ) {
                                    Text(if (state.randomPick == null) "Pick random" else "Spin another")
                                }

                                if (!state.randomError.isNullOrBlank()) {
                                    Text(state.randomError, style = MaterialTheme.typography.bodySmall, color = FediColors.Warm)
                                }

                                state.randomPick?.let { pick ->
                                    val pickTitle = pick.track ?: pick.album ?: pick.artist
                                    Surface(
                                        shape = FediColors.ControlShape,
                                        color = FediColors.SurfaceRaised,
                                        border = FediColors.PanelBorder,
                                        modifier = Modifier.clickable {
                                            val eType = if (pick.track != null) "track" else if (pick.album != null) "album" else "artist"
                                            onOpenEntity(EntityLookupTarget(eType, pick.artist, pick.album, pick.track))
                                        },
                                    ) {
                                        Column(
                                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                            ) {
                                                VinylSleeveArt(coverUrl = pick.coverUrl, seed = "${pick.artist}:$pickTitle", size = 56.dp)
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(pickTitle, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    if (pick.track != null || pick.album != null) {
                                                        Text(pick.artist, style = MaterialTheme.typography.bodySmall, color = FediColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    }
                                                    Text("${pick.plays} plays", style = MaterialTheme.typography.labelMedium, color = FediColors.Accent)
                                                }
                                            }
                                            OutlinedButton(
                                                onClick = {
                                                    val ok = PlayerLauncher.openInPlayer(context, pick.artist, pick.track, pick.album)
                                                    playerError = if (ok) null else "No installed player can open this item."
                                                },
                                                border = BorderStroke(1.dp, FediColors.ControlBorder),
                                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                            ) {
                                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Text("Open in player", modifier = Modifier.padding(start = 6.dp))
                                            }
                                            playerError?.let {
                                                Text(it, style = MaterialTheme.typography.bodySmall, color = FediColors.Warm)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (!state.error.isNullOrBlank()) {
                    item("search_err") {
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
                                TextButton(onClick = { onSubmitSearch(state.query) }, modifier = Modifier.heightIn(min = 48.dp)) {
                                    Text("Retry")
                                }
                            }
                        }
                    }
                }

                if (state.loading) {
                    item("search_loading") {
                        Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = FediColors.Accent)
                        }
                    }
                }

                state.results?.let { res ->
                    val emptyAll = res.actors.isEmpty() && res.artists.isEmpty() && res.albums.isEmpty() && res.tracks.isEmpty() && res.tags.isEmpty()
                    if (emptyAll) {
                        item("search_empty") {
                            Surface(shape = FediColors.PanelShape, color = FediColors.Surface, border = FediColors.PanelBorder) {
                                Text(
                                    text = "No results for \"${res.query}\".",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = FediColors.Muted,
                                    modifier = Modifier.padding(18.dp),
                                )
                            }
                        }
                    }

                    if (res.artists.isNotEmpty()) {
                        item("hdr_artists") { Text("ARTISTS", style = MaterialTheme.typography.labelMedium, color = FediColors.Muted) }
                        itemsIndexed(res.artists, key = { index, a -> "art_${index}_${a.artist}" }) { _, a ->
                            SearchRowSurface(
                                title = a.artist,
                                subtitle = "Artist · ${a.plays} plays",
                                coverUrl = null,
                                seed = a.artist,
                                onClick = { onOpenEntity(EntityLookupTarget("artist", a.artist)) },
                            )
                        }
                    }

                    if (res.albums.isNotEmpty()) {
                        item("hdr_albums") { Text("ALBUMS", style = MaterialTheme.typography.labelMedium, color = FediColors.Muted) }
                        itemsIndexed(res.albums, key = { index, a -> "alb_${index}_${a.releaseId}_${a.artist}_${a.album}" }) { _, a ->
                            SearchRowSurface(
                                title = a.album,
                                subtitle = "Album · ${a.artist} · ${a.plays} plays",
                                coverUrl = a.coverUrl,
                                seed = "${a.artist}:${a.album}",
                                onClick = { onOpenEntity(EntityLookupTarget("album", a.artist, album = a.album)) },
                            )
                        }
                    }

                    if (res.tracks.isNotEmpty()) {
                        item("hdr_tracks") { Text("TRACKS", style = MaterialTheme.typography.labelMedium, color = FediColors.Muted) }
                        itemsIndexed(res.tracks, key = { index, t -> "trk_${index}_${t.artist}_${t.album}_${t.track}" }) { _, t ->
                            SearchRowSurface(
                                title = t.track,
                                subtitle = "Track · ${t.artist}${if (t.album.isNotBlank()) " · ${t.album}" else ""} · ${t.plays} plays",
                                coverUrl = null,
                                seed = "${t.artist}:${t.track}",
                                onClick = { onOpenEntity(EntityLookupTarget("track", t.artist, album = t.album.takeIf { it.isNotBlank() }, track = t.track)) },
                            )
                        }
                    }

                    if (res.tags.isNotEmpty()) {
                        item("hdr_tags") { Text("TAGS", style = MaterialTheme.typography.labelMedium, color = FediColors.Muted) }
                        itemsIndexed(res.tags, key = { index, tg -> "tag_${index}_${tg.tag}" }) { _, tg ->
                            SearchRowSurface(
                                title = "#${tg.tag}",
                                subtitle = "Tag · ${tg.count} tagged items",
                                coverUrl = null,
                                seed = tg.tag,
                                onClick = { onOpenTag(tg.tag) },
                            )
                        }
                    }

                    if (res.actors.isNotEmpty()) {
                        item("hdr_actors") { Text("LISTENERS", style = MaterialTheme.typography.labelMedium, color = FediColors.Muted) }
                        itemsIndexed(res.actors, key = { index, act -> "act_${index}_${act.handle}" }) { _, act ->
                            SearchRowSurface(
                                title = act.displayName.ifBlank { act.handle },
                                subtitle = "Listener · ${act.handle}",
                                coverUrl = act.avatarUrl,
                                seed = act.handle,
                                onClick = {
                                    if (onOpenListener != null) {
                                        onOpenListener(act)
                                    } else if (act.url.isNotBlank()) {
                                        onOpenUrl(act.url)
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchRowSurface(
    title: String,
    subtitle: String,
    coverUrl: String?,
    seed: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = FediColors.PanelShape,
        color = FediColors.Surface,
        border = FediColors.PanelBorder,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            VinylSleeveArt(coverUrl = coverUrl, seed = seed, size = 44.dp)
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = FediColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
