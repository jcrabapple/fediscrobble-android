package app.fediscrobble.android.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.fediscrobble.android.data.local.RegexTagRuleEntity
import app.fediscrobble.android.data.local.SimpleTagRuleEntity
import app.fediscrobble.android.scrobble.RegexValidationResult
import app.fediscrobble.android.scrobble.TagRuleEngine
import app.fediscrobble.android.ui.DiscoveredPlayerUi
import app.fediscrobble.android.ui.TurntableUiState
import app.fediscrobble.android.ui.theme.FediColors

enum class TagRulesTab {
    SIMPLE,
    REGEX,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TagRulesScreen(
    simpleRules: List<SimpleTagRuleEntity>,
    regexRules: List<RegexTagRuleEntity>,
    players: List<DiscoveredPlayerUi>,
    uiState: TurntableUiState,
    onBack: () -> Unit,
    onDismissBanner: () -> Unit,
    onSaveSimpleRule: (
        existingId: Long?,
        origArtist: String,
        origTrack: String,
        origAlbum: String,
        newArtist: String,
        newTrack: String,
        newAlbum: String,
        enabled: Boolean,
    ) -> Unit,
    onToggleSimpleRule: (Long, Boolean) -> Unit,
    onDeleteSimpleRule: (Long) -> Unit,
    onSaveRegexRule: (
        existingId: Long?,
        name: String,
        pattern: String,
        replacement: String,
        applyToTrack: Boolean,
        applyToArtist: Boolean,
        applyToAlbum: Boolean,
        caseSensitive: Boolean,
        packageFilter: String?,
        enabled: Boolean,
    ) -> Unit,
    onToggleRegexRule: (Long, Boolean) -> Unit,
    onDeleteRegexRule: (Long) -> Unit,
    onMoveRegexRule: (fromIndex: Int, toIndex: Int) -> Unit,
    onExportJson: () -> Unit,
    onImportJson: () -> Unit,
    initialTab: TagRulesTab = TagRulesTab.REGEX,
    modifier: Modifier = Modifier,
) {
    var selectedTab by rememberSaveable { mutableStateOf(initialTab) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var sampleTrack by rememberSaveable { mutableStateOf("Karma Police (2017 Remastered)") }
    var overflowOpen by remember { mutableStateOf(false) }

    var editingRegexRule by remember { mutableStateOf<RegexTagRuleEntity?>(null) }
    var showAddRegexDialog by remember { mutableStateOf(false) }
    var editingSimpleRule by remember { mutableStateOf<SimpleTagRuleEntity?>(null) }
    var showAddSimpleDialog by remember { mutableStateOf(false) }

    val playerNamesByPkg = remember(players) {
        players.associate { it.packageName to it.appName }
    }

    val normalizedQuery = searchQuery.trim().lowercase()
    val filteredSimple = remember(simpleRules, normalizedQuery) {
        if (normalizedQuery.isEmpty()) {
            simpleRules
        } else {
            simpleRules.filter { rule ->
                rule.origArtist.lowercase().contains(normalizedQuery) ||
                    rule.origTrack.lowercase().contains(normalizedQuery) ||
                    rule.origAlbum.lowercase().contains(normalizedQuery) ||
                    rule.newArtist.lowercase().contains(normalizedQuery) ||
                    rule.newTrack.lowercase().contains(normalizedQuery) ||
                    rule.newAlbum.lowercase().contains(normalizedQuery)
            }
        }
    }
    val filteredRegex = remember(regexRules, normalizedQuery, playerNamesByPkg) {
        if (normalizedQuery.isEmpty()) {
            regexRules
        } else {
            regexRules.filter { rule ->
                val playerLabel = rule.packageFilter?.let { playerNamesByPkg[it] ?: it } ?: "all players"
                rule.name.lowercase().contains(normalizedQuery) ||
                    rule.pattern.lowercase().contains(normalizedQuery) ||
                    rule.replacement.lowercase().contains(normalizedQuery) ||
                    playerLabel.lowercase().contains(normalizedQuery)
            }
        }
    }

    val livePreviewOutput = remember(sampleTrack, regexRules) {
        TagRuleEngine.previewRegexOnSample(sampleTrack, regexRules)
    }

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            Column(
                modifier = Modifier.background(FediColors.Bg.copy(alpha = 0.94f)),
            ) {
                TopAppBar(
                    title = { Text("Tag rules", style = MaterialTheme.typography.titleLarge) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back",
                            )
                        }
                    },
                    actions = {
                        Box {
                            IconButton(onClick = { overflowOpen = true }) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = "Import / Export JSON",
                                    tint = FediColors.Muted,
                                )
                            }
                            DropdownMenu(
                                expanded = overflowOpen,
                                onDismissRequest = { overflowOpen = false },
                                containerColor = FediColors.SurfaceRaised,
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Import rules (JSON)") },
                                    leadingIcon = { Icon(Icons.Rounded.Upload, contentDescription = null) },
                                    onClick = {
                                        overflowOpen = false
                                        onImportJson()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Export rules (JSON)") },
                                    leadingIcon = { Icon(Icons.Rounded.Download, contentDescription = null) },
                                    onClick = {
                                        overflowOpen = false
                                        onExportJson()
                                    },
                                )
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        titleContentColor = FediColors.Ink,
                        navigationIconContentColor = FediColors.Ink,
                    ),
                )

                // Segmented 2-tab bar matching Stitch mockup
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                ) {
                    TagRulesTabItem(
                        label = "Simple edits (${simpleRules.size})",
                        selected = selectedTab == TagRulesTab.SIMPLE,
                        onClick = { selectedTab = TagRulesTab.SIMPLE },
                        modifier = Modifier.weight(1f),
                    )
                    TagRulesTabItem(
                        label = "Regex rules (${regexRules.size})",
                        selected = selectedTab == TagRulesTab.REGEX,
                        onClick = { selectedTab = TagRulesTab.REGEX },
                        modifier = Modifier.weight(1f),
                    )
                }
                HorizontalDivider(color = FediColors.Line)
            }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    if (selectedTab == TagRulesTab.REGEX) {
                        editingRegexRule = null
                        showAddRegexDialog = true
                    } else {
                        editingSimpleRule = null
                        showAddSimpleDialog = true
                    }
                },
                containerColor = FediColors.Accent,
                contentColor = FediColors.AccentInk,
                shape = RoundedCornerShape(14.dp),
                icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                text = { Text("Add rule", style = MaterialTheme.typography.labelLarge) },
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
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!uiState.bannerMessage.isNullOrBlank()) {
                    item("banner") {
                        Surface(
                            shape = FediColors.ControlShape,
                            color = if (uiState.bannerIsError) FediColors.Danger.copy(alpha = 0.14f) else FediColors.Accent.copy(alpha = 0.12f),
                            border = BorderStroke(
                                1.dp,
                                if (uiState.bannerIsError) FediColors.Danger.copy(alpha = 0.5f) else FediColors.Accent.copy(alpha = 0.4f),
                            ),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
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
                                    Text("OK")
                                }
                            }
                        }
                    }
                }

                // Rule search input
                item("search_bar") {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = {
                            Text(
                                if (selectedTab == TagRulesTab.REGEX) "Search regex rules..." else "Search simple edits...",
                                color = FediColors.Muted,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                tint = FediColors.Muted,
                            )
                        },
                        trailingIcon = if (searchQuery.isNotEmpty()) {
                            {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Clear search",
                                        tint = FediColors.Muted,
                                    )
                                }
                            }
                        } else null,
                        singleLine = true,
                        colors = fediTextFieldColors(),
                        shape = FediColors.ControlShape,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                if (selectedTab == TagRulesTab.REGEX) {
                    item("live_preview_card") {
                        LivePreviewCard(
                            sampleTrack = sampleTrack,
                            onSampleTrackChange = { sampleTrack = it },
                            previewOutput = livePreviewOutput,
                        )
                    }

                    if (filteredRegex.isEmpty()) {
                        item("empty_regex") {
                            Surface(
                                shape = FediColors.PanelShape,
                                color = FediColors.Surface,
                                border = FediColors.PanelBorder,
                            ) {
                                Text(
                                    text = if (normalizedQuery.isEmpty()) {
                                        "No regex rules yet. Tap Add rule to strip suffixes like \"(2017 Remastered)\" or \" - Live\" across selected or all players."
                                    } else {
                                        "No regex rules match \"$searchQuery\"."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = FediColors.Muted,
                                    modifier = Modifier.padding(18.dp),
                                )
                            }
                        }
                    } else {
                        itemsIndexed(filteredRegex, key = { _, rule -> "regex_${rule.id}" }) { index, rule ->
                            val playerLabel = rule.packageFilter?.let { pkg ->
                                playerNamesByPkg[pkg] ?: pkg
                            } ?: "All players"
                            val canReorder = normalizedQuery.isEmpty() && filteredRegex.size > 1
                            RegexRuleCard(
                                rule = rule,
                                playerLabel = playerLabel,
                                canMoveUp = canReorder && index > 0,
                                canMoveDown = canReorder && index < filteredRegex.lastIndex,
                                onToggle = { onToggleRegexRule(rule.id, !rule.enabled) },
                                onEdit = {
                                    editingRegexRule = rule
                                    showAddRegexDialog = true
                                },
                                onDelete = { onDeleteRegexRule(rule.id) },
                                onMoveUp = { onMoveRegexRule(index, index - 1) },
                                onMoveDown = { onMoveRegexRule(index, index + 1) },
                            )
                        }
                    }

                    item("footer_note") {
                        Text(
                            text = "Edits from Fix tag and Recent spins are saved under Simple edits.",
                            style = MaterialTheme.typography.bodySmall,
                            color = FediColors.Muted.copy(alpha = 0.85f),
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                        )
                    }
                } else {
                    if (filteredSimple.isEmpty()) {
                        item("empty_simple") {
                            Surface(
                                shape = FediColors.PanelShape,
                                color = FediColors.Surface,
                                border = FediColors.PanelBorder,
                            ) {
                                Text(
                                    text = if (normalizedQuery.isEmpty()) {
                                        "No saved simple edits yet. Fix tags on Now Playing or edit a recent spin with \"Remember this edit\" checked to save one automatically."
                                    } else {
                                        "No simple edits match \"$searchQuery\"."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = FediColors.Muted,
                                    modifier = Modifier.padding(18.dp),
                                )
                            }
                        }
                    } else {
                        items(filteredSimple, key = { rule -> "simple_${rule.id}" }) { rule ->
                            SimpleRuleCard(
                                rule = rule,
                                onToggle = { onToggleSimpleRule(rule.id, !rule.enabled) },
                                onEdit = {
                                    editingSimpleRule = rule
                                    showAddSimpleDialog = true
                                },
                                onDelete = { onDeleteSimpleRule(rule.id) },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAddRegexDialog) {
        RegexRuleEditorDialog(
            existing = editingRegexRule,
            players = players,
            initialSample = sampleTrack,
            onDismiss = {
                showAddRegexDialog = false
                editingRegexRule = null
            },
            onSave = { name, pattern, replacement, applyTrack, applyArtist, applyAlbum, caseSensitive, pkgFilter ->
                onSaveRegexRule(
                    editingRegexRule?.id,
                    name,
                    pattern,
                    replacement,
                    applyTrack,
                    applyArtist,
                    applyAlbum,
                    caseSensitive,
                    pkgFilter,
                    editingRegexRule?.enabled ?: true,
                )
                showAddRegexDialog = false
                editingRegexRule = null
            },
        )
    }

    if (showAddSimpleDialog) {
        SimpleRuleEditorDialog(
            existing = editingSimpleRule,
            onDismiss = {
                showAddSimpleDialog = false
                editingSimpleRule = null
            },
            onSave = { origArtist, origTrack, origAlbum, newArtist, newTrack, newAlbum ->
                onSaveSimpleRule(
                    editingSimpleRule?.id,
                    origArtist,
                    origTrack,
                    origAlbum,
                    newArtist,
                    newTrack,
                    newAlbum,
                    editingSimpleRule?.enabled ?: true,
                )
                showAddSimpleDialog = false
                editingSimpleRule = null
            },
        )
    }
}

@Composable
private fun TagRulesTabItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clickable(role = Role.Tab, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Bottom,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) FediColors.Accent else FediColors.Muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 4.dp),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .height(2.5.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(if (selected) FediColors.Accent else Color.Transparent),
        )
    }
}

@Composable
private fun LivePreviewCard(
    sampleTrack: String,
    onSampleTrackChange: (String) -> Unit,
    previewOutput: String,
) {
    Surface(
        shape = FediColors.PanelShape,
        color = FediColors.Surface,
        border = FediColors.PanelBorder,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Test against sample track",
                    style = MaterialTheme.typography.labelMedium,
                    color = FediColors.Muted,
                )
                Text(
                    text = "Live preview",
                    style = MaterialTheme.typography.labelMedium,
                    color = FediColors.Accent,
                )
            }

            OutlinedTextField(
                value = sampleTrack,
                onValueChange = onSampleTrackChange,
                singleLine = true,
                colors = fediTextFieldColors(),
                shape = FediColors.ControlShape,
                modifier = Modifier.fillMaxWidth(),
            )

            Surface(
                shape = FediColors.ControlShape,
                color = FediColors.SurfaceRaised,
                border = BorderStroke(1.dp, FediColors.Line),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        tint = FediColors.Accent,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = previewOutput.ifBlank { "(empty)" },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = FediColors.Accent,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun RegexRuleCard(
    rule: RegexTagRuleEntity,
    playerLabel: String,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
) {
    Surface(
        shape = FediColors.PanelShape,
        color = FediColors.Surface,
        border = FediColors.PanelBorder,
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (rule.enabled) 1f else 0.72f),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onEdit)
                .padding(start = 8.dp, top = 12.dp, end = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(top = 4.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.DragIndicator,
                    contentDescription = null,
                    tint = FediColors.Muted.copy(alpha = 0.7f),
                    modifier = Modifier.size(20.dp),
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = rule.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = FediColors.Ink,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp),
                    )
                    Switch(
                        checked = rule.enabled,
                        onCheckedChange = { onToggle() },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = FediColors.AccentInk,
                            checkedTrackColor = FediColors.Accent,
                            uncheckedThumbColor = FediColors.Muted,
                            uncheckedTrackColor = FediColors.SurfaceRaised,
                        ),
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Search:",
                            style = MaterialTheme.typography.labelMedium,
                            color = FediColors.Muted,
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = FediColors.SurfaceCode,
                            border = BorderStroke(1.dp, FediColors.Line),
                        ) {
                            Text(
                                text = rule.pattern,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                color = FediColors.Ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Replace:",
                            style = MaterialTheme.typography.labelMedium,
                            color = FediColors.Muted,
                        )
                        if (rule.replacement.isEmpty()) {
                            Text(
                                text = "(empty)",
                                style = MaterialTheme.typography.bodySmall,
                                fontStyle = FontStyle.Italic,
                                color = FediColors.Muted,
                            )
                        } else {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = FediColors.SurfaceCode,
                                border = BorderStroke(1.dp, FediColors.Line),
                            ) {
                                Text(
                                    text = rule.replacement,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    color = FediColors.Ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = FediColors.SurfaceRaised,
                            border = BorderStroke(1.dp, FediColors.Line),
                        ) {
                            Text(
                                text = playerLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = FediColors.Muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                            )
                        }
                        val fieldsSummary = buildList {
                            if (rule.applyToTrack) add("Track")
                            if (rule.applyToArtist) add("Artist")
                            if (rule.applyToAlbum) add("Album")
                        }.joinToString(" · ")
                        if (fieldsSummary != "Track") {
                            Text(
                                text = fieldsSummary,
                                style = MaterialTheme.typography.labelMedium,
                                color = FediColors.Muted.copy(alpha = 0.8f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (canMoveUp) {
                            IconButton(onClick = onMoveUp) {
                                Icon(
                                    imageVector = Icons.Rounded.ArrowUpward,
                                    contentDescription = "Move ${rule.name} up",
                                    tint = FediColors.Muted,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        if (canMoveDown) {
                            IconButton(onClick = onMoveDown) {
                                Icon(
                                    imageVector = Icons.Rounded.ArrowDownward,
                                    contentDescription = "Move ${rule.name} down",
                                    tint = FediColors.Muted,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        IconButton(onClick = onDelete) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete ${rule.name}",
                                tint = FediColors.Danger,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SimpleRuleCard(
    rule: SimpleTagRuleEntity,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        shape = FediColors.PanelShape,
        color = FediColors.Surface,
        border = FediColors.PanelBorder,
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (rule.enabled) 1f else 0.72f),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onEdit)
                .padding(start = 16.dp, top = 12.dp, end = 12.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = rule.origTrack,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        color = FediColors.Muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = buildString {
                            append(rule.origArtist)
                            if (rule.origAlbum.isNotBlank()) {
                                append(" · ")
                                append(rule.origAlbum)
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = FediColors.Muted.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Switch(
                    checked = rule.enabled,
                    onCheckedChange = { onToggle() },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = FediColors.AccentInk,
                        checkedTrackColor = FediColors.Accent,
                        uncheckedThumbColor = FediColors.Muted,
                        uncheckedTrackColor = FediColors.SurfaceRaised,
                    ),
                )
            }

            Surface(
                shape = FediColors.ControlShape,
                color = FediColors.SurfaceRaised,
                border = BorderStroke(1.dp, FediColors.Line),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        tint = FediColors.Accent,
                        modifier = Modifier.size(16.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = rule.newTrack,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = FediColors.Accent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = buildString {
                                append(rule.newArtist)
                                if (rule.newAlbum.isNotBlank()) {
                                    append(" · ")
                                    append(rule.newAlbum)
                                }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = FediColors.Ink.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(onClick = onEdit) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "Edit rule for ${rule.origTrack}",
                            tint = FediColors.Muted,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    IconButton(onClick = onDelete) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete rule for ${rule.origTrack}",
                            tint = FediColors.Danger,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RegexRuleEditorDialog(
    existing: RegexTagRuleEntity?,
    players: List<DiscoveredPlayerUi>,
    initialSample: String,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        pattern: String,
        replacement: String,
        applyToTrack: Boolean,
        applyToArtist: Boolean,
        applyToAlbum: Boolean,
        caseSensitive: Boolean,
        packageFilter: String?,
    ) -> Unit,
) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var pattern by remember { mutableStateOf(existing?.pattern ?: "") }
    var replacement by remember { mutableStateOf(existing?.replacement ?: "") }
    var applyToTrack by remember { mutableStateOf(existing?.applyToTrack ?: true) }
    var applyToArtist by remember { mutableStateOf(existing?.applyToArtist ?: false) }
    var applyToAlbum by remember { mutableStateOf(existing?.applyToAlbum ?: false) }
    var caseSensitive by remember { mutableStateOf(existing?.caseSensitive ?: false) }
    var packageFilter by remember { mutableStateOf(existing?.packageFilter) }
    var playerMenuExpanded by remember { mutableStateOf(false) }

    val validation = remember(pattern, replacement, caseSensitive) {
        TagRuleEngine.validateRegexRule(pattern, replacement, caseSensitive)
    }
    val hasTargetField = applyToTrack || applyToArtist || applyToAlbum
    val isValid = validation is RegexValidationResult.Valid && hasTargetField

    val previewResult = remember(pattern, replacement, caseSensitive, initialSample, validation) {
        if (validation is RegexValidationResult.Valid) {
            val tempRule = RegexTagRuleEntity(
                name = name,
                pattern = pattern,
                replacement = replacement,
                applyToTrack = true,
                caseSensitive = caseSensitive,
            )
            TagRuleEngine.applySingleRegexSafe(initialSample, tempRule)
        } else {
            initialSample
        }
    }

    val selectedPlayerLabel = packageFilter?.let { pkg ->
        players.firstOrNull { it.packageName == pkg }?.appName ?: pkg
    } ?: "All players"

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = FediColors.Surface,
        title = { Text(if (existing == null) "Add regex rule" else "Edit regex rule") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(80) },
                    label = { Text("Rule name") },
                    placeholder = { Text("Strip Remastered suffix") },
                    singleLine = true,
                    colors = fediTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = pattern,
                    onValueChange = { pattern = it.take(TagRuleEngine.MAX_PATTERN_LENGTH) },
                    label = { Text("Search regex") },
                    placeholder = { Text("""\((?:[0-9]{4}\s*)?Remaster(?:ed)?\)""") },
                    singleLine = true,
                    isError = pattern.isNotEmpty() && validation is RegexValidationResult.Invalid,
                    supportingText = if (pattern.isNotEmpty() && validation is RegexValidationResult.Invalid) {
                        { Text(validation.message, color = FediColors.Danger) }
                    } else null,
                    colors = fediTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = replacement,
                    onValueChange = { replacement = it.take(TagRuleEngine.MAX_REPLACEMENT_LENGTH) },
                    label = { Text("Replace with (blank to strip)") },
                    singleLine = true,
                    colors = fediTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )

                Text(
                    text = "Apply to fields",
                    style = MaterialTheme.typography.labelMedium,
                    color = FediColors.Muted,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    FieldToggleChip(
                        label = "Track",
                        selected = applyToTrack,
                        onClick = { applyToTrack = !applyToTrack },
                        modifier = Modifier.weight(1f),
                    )
                    FieldToggleChip(
                        label = "Artist",
                        selected = applyToArtist,
                        onClick = { applyToArtist = !applyToArtist },
                        modifier = Modifier.weight(1f),
                    )
                    FieldToggleChip(
                        label = "Album",
                        selected = applyToAlbum,
                        onClick = { applyToAlbum = !applyToAlbum },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (!hasTargetField) {
                    Text(
                        text = "Select at least one field.",
                        style = MaterialTheme.typography.bodySmall,
                        color = FediColors.Danger,
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .toggleable(
                            value = caseSensitive,
                            role = Role.Checkbox,
                            onValueChange = { caseSensitive = it },
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Checkbox(
                        checked = caseSensitive,
                        onCheckedChange = null,
                        colors = CheckboxDefaults.colors(
                            checkedColor = FediColors.Accent,
                            checkmarkColor = FediColors.AccentInk,
                            uncheckedColor = FediColors.ControlBorder,
                        ),
                    )
                    Text(
                        text = "Case-sensitive match",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }

                Box {
                    OutlinedButton(
                        onClick = { playerMenuExpanded = true },
                        shape = FediColors.ControlShape,
                        border = BorderStroke(1.dp, FediColors.ControlBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                    ) {
                        Text(
                            text = "Player: $selectedPlayerLabel",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    DropdownMenu(
                        expanded = playerMenuExpanded,
                        onDismissRequest = { playerMenuExpanded = false },
                        containerColor = FediColors.SurfaceRaised,
                    ) {
                        DropdownMenuItem(
                            text = { Text("All players") },
                            onClick = {
                                packageFilter = null
                                playerMenuExpanded = false
                            },
                        )
                        for (player in players) {
                            DropdownMenuItem(
                                text = { Text(player.appName) },
                                onClick = {
                                    packageFilter = player.packageName
                                    playerMenuExpanded = false
                                },
                            )
                        }
                    }
                }

                if (validation is RegexValidationResult.Valid && initialSample.isNotBlank()) {
                    Surface(
                        shape = FediColors.ControlShape,
                        color = FediColors.SurfaceRaised,
                        border = BorderStroke(1.dp, FediColors.Line),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = "Preview: $initialSample",
                                style = MaterialTheme.typography.labelMedium,
                                color = FediColors.Muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "→ ${previewResult.ifBlank { "(empty)" }}",
                                style = MaterialTheme.typography.bodySmall,
                                color = FediColors.Accent,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        name,
                        pattern,
                        replacement,
                        applyToTrack,
                        applyToArtist,
                        applyToAlbum,
                        caseSensitive,
                        packageFilter,
                    )
                },
                enabled = isValid,
                colors = ButtonDefaults.buttonColors(
                    containerColor = FediColors.Accent,
                    contentColor = FediColors.AccentInk,
                ),
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text("Save")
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

@Composable
private fun FieldToggleChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Text(
                text = label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        colors = FilterChipDefaults.filterChipColors(
            containerColor = FediColors.SurfaceRaised,
            labelColor = FediColors.Muted,
            selectedContainerColor = FediColors.Accent.copy(alpha = 0.16f),
            selectedLabelColor = FediColors.Accent,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = FediColors.ControlBorder,
            selectedBorderColor = FediColors.Accent,
        ),
        modifier = modifier.heightIn(min = 48.dp),
    )
}

@Composable
private fun SimpleRuleEditorDialog(
    existing: SimpleTagRuleEntity?,
    onDismiss: () -> Unit,
    onSave: (
        origArtist: String,
        origTrack: String,
        origAlbum: String,
        newArtist: String,
        newTrack: String,
        newAlbum: String,
    ) -> Unit,
) {
    var origTrack by remember { mutableStateOf(existing?.origTrack ?: "") }
    var origArtist by remember { mutableStateOf(existing?.origArtist ?: "") }
    var origAlbum by remember { mutableStateOf(existing?.origAlbum ?: "") }
    var newTrack by remember { mutableStateOf(existing?.newTrack ?: "") }
    var newArtist by remember { mutableStateOf(existing?.newArtist ?: "") }
    var newAlbum by remember { mutableStateOf(existing?.newAlbum ?: "") }

    val canSave = origTrack.isNotBlank() &&
        origArtist.isNotBlank() &&
        newTrack.isNotBlank() &&
        newArtist.isNotBlank()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = FediColors.Surface,
        title = { Text(if (existing == null) "Add simple edit rule" else "Edit simple rule") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Match original tags",
                    style = MaterialTheme.typography.labelMedium,
                    color = FediColors.Muted,
                )
                OutlinedTextField(
                    value = origTrack,
                    onValueChange = { origTrack = it.take(TagRuleEngine.MAX_FIELD_LENGTH) },
                    label = { Text("Original track") },
                    singleLine = true,
                    colors = fediTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = origArtist,
                    onValueChange = { origArtist = it.take(TagRuleEngine.MAX_FIELD_LENGTH) },
                    label = { Text("Original artist") },
                    singleLine = true,
                    colors = fediTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = origAlbum,
                    onValueChange = { origAlbum = it.take(TagRuleEngine.MAX_FIELD_LENGTH) },
                    label = { Text("Original album (optional)") },
                    singleLine = true,
                    colors = fediTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Replace with",
                    style = MaterialTheme.typography.labelMedium,
                    color = FediColors.Accent,
                )
                OutlinedTextField(
                    value = newTrack,
                    onValueChange = { newTrack = it.take(TagRuleEngine.MAX_FIELD_LENGTH) },
                    label = { Text("Corrected track") },
                    singleLine = true,
                    colors = fediTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = newArtist,
                    onValueChange = { newArtist = it.take(TagRuleEngine.MAX_FIELD_LENGTH) },
                    label = { Text("Corrected artist") },
                    singleLine = true,
                    colors = fediTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = newAlbum,
                    onValueChange = { newAlbum = it.take(TagRuleEngine.MAX_FIELD_LENGTH) },
                    label = { Text("Corrected album (optional)") },
                    singleLine = true,
                    colors = fediTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(origArtist, origTrack, origAlbum, newArtist, newTrack, newAlbum) },
                enabled = canSave,
                colors = ButtonDefaults.buttonColors(
                    containerColor = FediColors.Accent,
                    contentColor = FediColors.AccentInk,
                ),
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text("Save")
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
