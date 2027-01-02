package app.fediscrobble.android.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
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
import app.fediscrobble.android.data.local.FirstArtistExceptionEntity
import app.fediscrobble.android.data.local.RegexTagRuleEntity
import app.fediscrobble.android.data.local.SimpleTagRuleEntity
import app.fediscrobble.android.scrobble.BlocklistEngine
import app.fediscrobble.android.scrobble.FirstArtistExtractionResult
import app.fediscrobble.android.scrobble.FirstArtistExtractor
import app.fediscrobble.android.scrobble.FirstArtistMatchSource
import app.fediscrobble.android.scrobble.RegexStarterPreset
import app.fediscrobble.android.scrobble.RegexValidationResult
import app.fediscrobble.android.scrobble.SamplePreviewResult
import app.fediscrobble.android.scrobble.TagRuleEngine
import app.fediscrobble.android.ui.DiscoveredPlayerUi
import app.fediscrobble.android.ui.theme.FediColors

enum class TagRulesTab {
    SIMPLE,
    REGEX,
    FIRST_ARTIST,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TagRulesScreen(
    simpleRules: List<SimpleTagRuleEntity>,
    regexRules: List<RegexTagRuleEntity>,
    players: List<DiscoveredPlayerUi>,
    onBack: () -> Unit,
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
    onSaveRegexRuleExtended: ((
        existingId: Long?,
        name: String,
        pattern: String,
        replacement: String,
        applyToTrack: Boolean,
        applyToArtist: Boolean,
        applyToAlbum: Boolean,
        applyToAlbumArtist: Boolean,
        extractMode: Boolean,
        extractSourceField: String,
        blockAction: String?,
        caseSensitive: Boolean,
        packageFilter: String?,
        enabled: Boolean,
        fetchAlbum: Boolean,
    ) -> Unit)? = null,
    onSyncWithServer: (() -> Unit)? = null,
    extractFirstArtistPackages: Set<String> = emptySet(),
    firstArtistExceptions: List<FirstArtistExceptionEntity> = emptyList(),
    onToggleFirstArtistPackage: (packageName: String, enabled: Boolean) -> Unit = { _, _ -> },
    onAddFirstArtistException: (artist: String) -> Unit = {},
    onDeleteFirstArtistException: (id: Long) -> Unit = {},
    firstArtistExtractor: FirstArtistExtractor = FirstArtistExtractor.default,
    modifier: Modifier = Modifier,
) {
    var selectedTab by rememberSaveable { mutableStateOf(initialTab) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var sampleTrack by rememberSaveable { mutableStateOf("Karma Police (2017 Remastered)") }
    var sampleArtist by rememberSaveable { mutableStateOf("Radiohead") }
    var sampleAlbum by rememberSaveable { mutableStateOf("OK Computer") }
    var sampleAlbumArtist by rememberSaveable { mutableStateOf("") }
    var showMultiFieldSample by rememberSaveable { mutableStateOf(false) }
    var testFirstArtistInput by rememberSaveable { mutableStateOf("Simon & Garfunkel, Art Garfunkel") }
    var exceptionSearchOrAdd by rememberSaveable { mutableStateOf("") }
    var overflowOpen by remember { mutableStateOf(false) }

    var editingRegexRule by remember { mutableStateOf<RegexTagRuleEntity?>(null) }
    var presetSeed by remember { mutableStateOf<RegexStarterPreset?>(null) }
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
                val blockLabel = TagRuleEngine.normalizeBlockAction(rule.blockAction)
                    ?.let { BlocklistEngine.describeAction(it) }
                    .orEmpty()
                rule.name.lowercase().contains(normalizedQuery) ||
                    rule.pattern.lowercase().contains(normalizedQuery) ||
                    rule.replacement.lowercase().contains(normalizedQuery) ||
                    blockLabel.lowercase().contains(normalizedQuery) ||
                    playerLabel.lowercase().contains(normalizedQuery)
            }
        }
    }

    val livePreview = remember(sampleArtist, sampleTrack, sampleAlbum, sampleAlbumArtist, regexRules) {
        TagRuleEngine.previewPipelineOnSample(
            sampleArtist = sampleArtist,
            sampleTrack = sampleTrack,
            sampleAlbum = sampleAlbum,
            sampleAlbumArtist = sampleAlbumArtist,
            regexRules = regexRules,
        )
    }

    val firstArtistExceptionNames = remember(firstArtistExceptions) {
        firstArtistExceptions.map { it.artist }
    }
    val firstArtistPreview = remember(testFirstArtistInput, firstArtistExceptionNames, firstArtistExtractor) {
        firstArtistExtractor.extract(
            artist = testFirstArtistInput,
            userExceptions = firstArtistExceptionNames,
        )
    }
    val normalizedExceptionQuery = exceptionSearchOrAdd.trim().lowercase()
    val filteredExceptions = remember(firstArtistExceptions, normalizedExceptionQuery) {
        if (normalizedExceptionQuery.isEmpty()) {
            firstArtistExceptions
        } else {
            firstArtistExceptions.filter { entry ->
                entry.artist.lowercase().contains(normalizedExceptionQuery)
            }
        }
    }
    val pickerPlayers = remember(players, extractFirstArtistPackages) {
        buildFirstArtistPickerPlayers(players, extractFirstArtistPackages)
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
                                    contentDescription = "Rule options and JSON import/export",
                                    tint = FediColors.Muted,
                                )
                            }
                            DropdownMenu(
                                expanded = overflowOpen,
                                onDismissRequest = { overflowOpen = false },
                                containerColor = FediColors.SurfaceRaised,
                            ) {
                                if (onSyncWithServer != null) {
                                    DropdownMenuItem(
                                        text = { Text("Sync rules with server") },
                                        leadingIcon = { Icon(Icons.Rounded.Sync, contentDescription = null) },
                                        onClick = {
                                            overflowOpen = false
                                            onSyncWithServer()
                                        },
                                    )
                                }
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
                    TagRulesTabItem(
                        label = "First artist",
                        selected = selectedTab == TagRulesTab.FIRST_ARTIST,
                        onClick = { selectedTab = TagRulesTab.FIRST_ARTIST },
                        modifier = Modifier.weight(1f),
                    )
                }
                HorizontalDivider(color = FediColors.Line)
            }
        },
        floatingActionButton = {
            if (selectedTab != TagRulesTab.FIRST_ARTIST) {
                ExtendedFloatingActionButton(
                    onClick = {
                        if (selectedTab == TagRulesTab.REGEX) {
                            editingRegexRule = null
                            presetSeed = null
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
            }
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
                if (selectedTab != TagRulesTab.FIRST_ARTIST) {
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
                }

                when (selectedTab) {
                TagRulesTab.FIRST_ARTIST -> {
                    item("first_artist_enabled_players") {
                        FirstArtistEnabledPlayersCard(
                            players = pickerPlayers,
                            enabledPackages = extractFirstArtistPackages,
                            onTogglePackage = onToggleFirstArtistPackage,
                        )
                    }

                    item("first_artist_live_preview") {
                        FirstArtistLivePreviewCard(
                            testInput = testFirstArtistInput,
                            onTestInputChange = { testFirstArtistInput = it.take(TagRuleEngine.MAX_FIELD_LENGTH) },
                            result = firstArtistPreview,
                            onAddExceptionFromPreview = {
                                val trimmed = testFirstArtistInput.trim()
                                if (trimmed.isNotEmpty()) {
                                    onAddFirstArtistException(trimmed)
                                }
                            },
                        )
                    }

                    item("first_artist_exceptions") {
                        FirstArtistExceptionsCard(
                            totalCount = firstArtistExceptions.size,
                            filteredExceptions = filteredExceptions,
                            query = exceptionSearchOrAdd,
                            onQueryChange = { exceptionSearchOrAdd = it.take(TagRuleEngine.MAX_FIELD_LENGTH) },
                            onAddException = {
                                val trimmed = exceptionSearchOrAdd.trim()
                                if (trimmed.isNotEmpty()) {
                                    onAddFirstArtistException(trimmed)
                                    exceptionSearchOrAdd = ""
                                }
                            },
                            onDeleteException = onDeleteFirstArtistException,
                        )
                    }
                }

                TagRulesTab.REGEX -> {
                    item("starter_presets") {
                        StarterPresetsSection(
                            onSelectPreset = { preset ->
                                sampleArtist = preset.sampleArtist
                                sampleTrack = preset.sampleTrack
                                sampleAlbum = preset.sampleAlbum
                                editingRegexRule = null
                                presetSeed = preset
                                showAddRegexDialog = true
                            },
                        )
                    }

                    item("live_preview_card") {
                        LivePreviewCard(
                            sampleTrack = sampleTrack,
                            onSampleTrackChange = { sampleTrack = it.take(TagRuleEngine.MAX_FIELD_LENGTH) },
                            sampleArtist = sampleArtist,
                            onSampleArtistChange = { sampleArtist = it.take(TagRuleEngine.MAX_FIELD_LENGTH) },
                            sampleAlbum = sampleAlbum,
                            onSampleAlbumChange = { sampleAlbum = it.take(TagRuleEngine.MAX_FIELD_LENGTH) },
                            sampleAlbumArtist = sampleAlbumArtist,
                            onSampleAlbumArtistChange = { sampleAlbumArtist = it.take(TagRuleEngine.MAX_FIELD_LENGTH) },
                            showAllFields = showMultiFieldSample,
                            onToggleShowAllFields = { showMultiFieldSample = !showMultiFieldSample },
                            previewResult = livePreview,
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
                                        "No regex rules yet. Pick a starter preset above or tap Add rule to clean future plays as they arrive."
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
                                    presetSeed = null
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
                            text = "Corrections fix future plays as they arrive. Edits from Fix tag are saved under Simple edits.",
                            style = MaterialTheme.typography.bodySmall,
                            color = FediColors.Muted,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                        )
                    }
                }

                TagRulesTab.SIMPLE -> {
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
    }

    if (showAddRegexDialog) {
        RegexRuleEditorDialog(
            existing = editingRegexRule,
            preset = presetSeed,
            players = players,
            initialSampleArtist = sampleArtist,
            initialSampleTrack = sampleTrack,
            initialSampleAlbum = sampleAlbum,
            initialSampleAlbumArtist = sampleAlbumArtist,
            onDismiss = {
                showAddRegexDialog = false
                editingRegexRule = null
                presetSeed = null
            },
            onSave = { name, pattern, replacement, applyTrack, applyArtist, applyAlbum, applyAlbumArtist, extractMode, extractSourceField, blockAction, caseSensitive, pkgFilter, fetchAlbum ->
                val enabled = editingRegexRule?.enabled ?: true
                if (onSaveRegexRuleExtended != null) {
                    onSaveRegexRuleExtended(
                        editingRegexRule?.id,
                        name,
                        pattern,
                        replacement,
                        applyTrack,
                        applyArtist,
                        applyAlbum,
                        applyAlbumArtist,
                        extractMode,
                        extractSourceField,
                        blockAction,
                        caseSensitive,
                        pkgFilter,
                        enabled,
                        fetchAlbum,
                    )
                } else {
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
                        enabled,
                    )
                }
                showAddRegexDialog = false
                editingRegexRule = null
                presetSeed = null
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
private fun StarterPresetsSection(
    onSelectPreset: (RegexStarterPreset) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "Starter presets",
            style = MaterialTheme.typography.labelMedium,
            color = FediColors.Muted,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (preset in TagRuleEngine.STARTER_PRESETS) {
                AssistChip(
                    onClick = { onSelectPreset(preset) },
                    label = { Text(preset.title) },
                    colors = AssistChipDefaults.assistChipColors(
                        containerColor = FediColors.SurfaceRaised,
                        labelColor = FediColors.Accent,
                    ),
                    border = BorderStroke(1.dp, FediColors.ControlBorder),
                    modifier = Modifier.heightIn(min = 48.dp),
                )
            }
        }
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
    sampleArtist: String,
    onSampleArtistChange: (String) -> Unit,
    sampleAlbum: String,
    onSampleAlbumChange: (String) -> Unit,
    sampleAlbumArtist: String,
    onSampleAlbumArtistChange: (String) -> Unit,
    showAllFields: Boolean,
    onToggleShowAllFields: () -> Unit,
    previewResult: SamplePreviewResult,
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
                label = { Text("Sample track") },
                singleLine = true,
                colors = fediTextFieldColors(),
                shape = FediColors.ControlShape,
                modifier = Modifier.fillMaxWidth(),
            )

            if (showAllFields) {
                OutlinedTextField(
                    value = sampleArtist,
                    onValueChange = onSampleArtistChange,
                    label = { Text("Sample artist") },
                    singleLine = true,
                    colors = fediTextFieldColors(),
                    shape = FediColors.ControlShape,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = sampleAlbum,
                    onValueChange = onSampleAlbumChange,
                    label = { Text("Sample album") },
                    singleLine = true,
                    colors = fediTextFieldColors(),
                    shape = FediColors.ControlShape,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = sampleAlbumArtist,
                    onValueChange = onSampleAlbumArtistChange,
                    label = { Text("Sample album artist") },
                    singleLine = true,
                    colors = fediTextFieldColors(),
                    shape = FediColors.ControlShape,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            TextButton(
                onClick = onToggleShowAllFields,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(if (showAllFields) "Hide artist / album inputs" else "Test artist, album & extraction")
            }

            val blockedAction = previewResult.blockedAction
            if (blockedAction != null) {
                Surface(
                    shape = FediColors.ControlShape,
                    color = FediColors.Danger.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, FediColors.Danger.copy(alpha = 0.45f)),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Block,
                                contentDescription = null,
                                tint = FediColors.Danger,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "Blocked: ${BlocklistEngine.describeAction(blockedAction)}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = FediColors.Danger,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        val matchedName = previewResult.blockedRuleName?.takeIf { it.isNotBlank() }
                        if (matchedName != null) {
                            Text(
                                text = "Matched: $matchedName",
                                style = MaterialTheme.typography.bodySmall,
                                color = FediColors.Ink.copy(alpha = 0.85f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            } else {
                Surface(
                    shape = FediColors.ControlShape,
                    color = FediColors.SurfaceRaised,
                    border = BorderStroke(1.dp, FediColors.Line),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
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
                                text = previewResult.track.ifBlank { "(empty)" },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = FediColors.Accent,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (showAllFields || previewResult.artist != sampleArtist || previewResult.album != sampleAlbum || previewResult.albumArtist != sampleAlbumArtist) {
                            Text(
                                text = buildString {
                                    append("Artist: ${previewResult.artist.ifBlank { "(empty)" }}")
                                    if (previewResult.album.isNotBlank()) {
                                        append(" · Album: ${previewResult.album}")
                                    }
                                    if (previewResult.albumArtist.isNotBlank()) {
                                        append(" · Album artist: ${previewResult.albumArtist}")
                                    }
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = FediColors.Muted,
                            )
                        }
                        if (previewResult.matchedRuleNames.isNotEmpty()) {
                            Text(
                                text = "Matched: ${previewResult.matchedRuleNames.joinToString(", ")}",
                                style = MaterialTheme.typography.labelMedium,
                                color = FediColors.Warm,
                            )
                        }
                    }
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
                    tint = FediColors.Muted,
                    modifier = Modifier.size(20.dp),
                )
            }

            val normalizedBlockAction = TagRuleEngine.normalizeBlockAction(rule.blockAction)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top,
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = rule.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = FediColors.Ink,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (normalizedBlockAction != null) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = FediColors.Danger.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, FediColors.Danger.copy(alpha = 0.45f)),
                            ) {
                                Text(
                                    text = BlocklistEngine.describeAction(normalizedBlockAction),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = FediColors.Danger,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                                )
                            }
                        }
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

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = when {
                                normalizedBlockAction != null -> "Match:"
                                rule.extractMode -> "Extract (${rule.extractSourceField}):"
                                else -> "Search:"
                            },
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

                    if (!rule.extractMode && normalizedBlockAction == null) {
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
                        val fieldsSummary = if (rule.extractMode) {
                            "Named groups"
                        } else {
                            buildList {
                                if (rule.applyToTrack) add("Track")
                                if (rule.applyToArtist) add("Artist")
                                if (rule.applyToAlbum) add("Album")
                                if (rule.applyToAlbumArtist) add("Album artist")
                            }.joinToString(" · ")
                        }
                        if (fieldsSummary != "Track") {
                            Text(
                                text = fieldsSummary,
                                style = MaterialTheme.typography.labelMedium,
                                color = FediColors.Muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (normalizedBlockAction == null && rule.fetchAlbum) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = FediColors.Accent.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, FediColors.Accent.copy(alpha = 0.4f)),
                            ) {
                                Text(
                                    text = "Fetch album",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = FediColors.Accent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                )
                            }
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
                        IconButton(onClick = onEdit, modifier = Modifier.size(48.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = "Edit ${rule.name}",
                                tint = FediColors.Muted,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        IconButton(onClick = onDelete, modifier = Modifier.size(48.dp)) {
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
                        color = FediColors.Muted,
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
                            color = FediColors.Ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(onClick = onEdit, modifier = Modifier.size(48.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "Edit rule for ${rule.origTrack}",
                            tint = FediColors.Muted,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(48.dp)) {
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

private enum class RegexRuleMode {
    REPLACE,
    EXTRACT,
    BLOCK,
}

@Composable
internal fun RegexRuleEditorDialog(
    existing: RegexTagRuleEntity?,
    preset: RegexStarterPreset?,
    players: List<DiscoveredPlayerUi>,
    initialSampleArtist: String,
    initialSampleTrack: String,
    initialSampleAlbum: String,
    initialSampleAlbumArtist: String,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        pattern: String,
        replacement: String,
        applyToTrack: Boolean,
        applyToArtist: Boolean,
        applyToAlbum: Boolean,
        applyToAlbumArtist: Boolean,
        extractMode: Boolean,
        extractSourceField: String,
        blockAction: String?,
        caseSensitive: Boolean,
        packageFilter: String?,
        fetchAlbum: Boolean,
    ) -> Unit,
    useAlertDialog: Boolean = true,
) {
    val initialBlockAction = TagRuleEngine.normalizeBlockAction(existing?.blockAction ?: preset?.blockAction)
    val initialMode = when {
        initialBlockAction != null -> RegexRuleMode.BLOCK
        existing?.extractMode ?: preset?.extractMode ?: false -> RegexRuleMode.EXTRACT
        else -> RegexRuleMode.REPLACE
    }

    var name by remember { mutableStateOf(existing?.name ?: preset?.title.orEmpty()) }
    var pattern by remember { mutableStateOf(existing?.pattern ?: preset?.pattern.orEmpty()) }
    var replacement by remember { mutableStateOf(existing?.replacement ?: preset?.replacement.orEmpty()) }
    var ruleMode by remember { mutableStateOf(initialMode) }
    var blockAction by remember {
        mutableStateOf(initialBlockAction ?: BlocklistEngine.ACTION_SKIP_SCROBBLE)
    }
    var extractSourceField by remember {
        mutableStateOf(existing?.extractSourceField ?: preset?.extractSourceField ?: TagRuleEngine.SOURCE_TRACK)
    }
    var applyToTrack by remember { mutableStateOf(existing?.applyToTrack ?: preset?.applyToTrack ?: true) }
    var applyToArtist by remember { mutableStateOf(existing?.applyToArtist ?: preset?.applyToArtist ?: false) }
    var applyToAlbum by remember { mutableStateOf(existing?.applyToAlbum ?: preset?.applyToAlbum ?: false) }
    var applyToAlbumArtist by remember { mutableStateOf(existing?.applyToAlbumArtist ?: preset?.applyToAlbumArtist ?: false) }
    var caseSensitive by remember { mutableStateOf(existing?.caseSensitive ?: false) }
    var fetchAlbum by remember { mutableStateOf(existing?.fetchAlbum ?: false) }
    var packageFilter by remember { mutableStateOf(existing?.packageFilter) }
    var playerMenuExpanded by remember { mutableStateOf(false) }

    val effectiveExtractMode = ruleMode == RegexRuleMode.EXTRACT
    val effectiveBlockAction = if (ruleMode == RegexRuleMode.BLOCK) blockAction else null
    val effectiveReplacement = if (ruleMode == RegexRuleMode.REPLACE) replacement else ""

    val validation = remember(pattern, effectiveReplacement, caseSensitive, effectiveExtractMode, extractSourceField, effectiveBlockAction) {
        TagRuleEngine.validateRegexRule(
            pattern = pattern,
            replacement = effectiveReplacement,
            caseSensitive = caseSensitive,
            extractMode = effectiveExtractMode,
            extractSourceField = extractSourceField,
            blockAction = effectiveBlockAction,
        )
    }
    val hasTargetField = effectiveExtractMode || applyToTrack || applyToArtist || applyToAlbum || applyToAlbumArtist
    val isValid = validation is RegexValidationResult.Valid && hasTargetField

    val previewResult = remember(
        name,
        pattern,
        effectiveReplacement,
        effectiveExtractMode,
        extractSourceField,
        effectiveBlockAction,
        applyToTrack,
        applyToArtist,
        applyToAlbum,
        applyToAlbumArtist,
        caseSensitive,
        initialSampleArtist,
        initialSampleTrack,
        initialSampleAlbum,
        initialSampleAlbumArtist,
        validation,
    ) {
        if (validation is RegexValidationResult.Valid) {
            val tempRule = RegexTagRuleEntity(
                name = name.ifBlank { "Preview" },
                pattern = pattern,
                replacement = effectiveReplacement,
                applyToTrack = applyToTrack,
                applyToArtist = applyToArtist,
                applyToAlbum = applyToAlbum,
                applyToAlbumArtist = applyToAlbumArtist,
                extractMode = effectiveExtractMode,
                extractSourceField = extractSourceField,
                caseSensitive = caseSensitive,
                blockAction = effectiveBlockAction,
            )
            TagRuleEngine.previewPipelineOnSample(
                sampleArtist = initialSampleArtist,
                sampleTrack = initialSampleTrack,
                sampleAlbum = initialSampleAlbum,
                sampleAlbumArtist = initialSampleAlbumArtist,
                regexRules = listOf(tempRule),
            )
        } else {
            SamplePreviewResult(
                artist = initialSampleArtist,
                track = initialSampleTrack,
                album = initialSampleAlbum,
                albumArtist = initialSampleAlbumArtist,
                matchedRuleNames = emptyList(),
            )
        }
    }

    val selectedPlayerLabel = packageFilter?.let { pkg ->
        players.firstOrNull { it.packageName == pkg }?.appName ?: pkg
    } ?: "All players"

    val formContent: @Composable () -> Unit = {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(80) },
                    label = { Text("Rule name") },
                    placeholder = {
                        Text(
                            if (ruleMode == RegexRuleMode.BLOCK) "Skip karaoke versions"
                            else "Strip Remastered suffix"
                        )
                    },
                    singleLine = true,
                    colors = fediTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )

                Text(
                    text = "Rule mode",
                    style = MaterialTheme.typography.labelMedium,
                    color = FediColors.Muted,
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        FieldToggleChip(
                            label = "Find and replace",
                            selected = ruleMode == RegexRuleMode.REPLACE,
                            onClick = { ruleMode = RegexRuleMode.REPLACE },
                            modifier = Modifier.weight(1f),
                        )
                        FieldToggleChip(
                            label = "Extract details",
                            selected = ruleMode == RegexRuleMode.EXTRACT,
                            onClick = { ruleMode = RegexRuleMode.EXTRACT },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    FieldToggleChip(
                        label = "Block match",
                        selected = ruleMode == RegexRuleMode.BLOCK,
                        onClick = { ruleMode = RegexRuleMode.BLOCK },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                if (ruleMode == RegexRuleMode.EXTRACT) {
                    Text(
                        text = "Named groups supported: (?<artist>...), (?<track>...), (?<album>...), (?<albumArtist>...)",
                        style = MaterialTheme.typography.bodySmall,
                        color = FediColors.Muted,
                    )
                    Text(
                        text = "Extract from",
                        style = MaterialTheme.typography.labelMedium,
                        color = FediColors.Muted,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf(
                            TagRuleEngine.SOURCE_TRACK to "Track",
                            TagRuleEngine.SOURCE_ARTIST to "Artist",
                            TagRuleEngine.SOURCE_ALBUM to "Album",
                            TagRuleEngine.SOURCE_COMBINED to "Combined",
                        ).forEach { (key, label) ->
                            FieldToggleChip(
                                label = label,
                                selected = extractSourceField == key,
                                onClick = { extractSourceField = key },
                            )
                        }
                    }
                } else {
                    Text(
                        text = "Apply to fields",
                        style = MaterialTheme.typography.labelMedium,
                        color = FediColors.Muted,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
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
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        FieldToggleChip(
                            label = "Album",
                            selected = applyToAlbum,
                            onClick = { applyToAlbum = !applyToAlbum },
                            modifier = Modifier.weight(1f),
                        )
                        FieldToggleChip(
                            label = "Album artist",
                            selected = applyToAlbumArtist,
                            onClick = { applyToAlbumArtist = !applyToAlbumArtist },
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
                }

                OutlinedTextField(
                    value = pattern,
                    onValueChange = { pattern = it.take(TagRuleEngine.MAX_PATTERN_LENGTH) },
                    label = {
                        Text(
                            when (ruleMode) {
                                RegexRuleMode.EXTRACT -> "Extraction pattern"
                                RegexRuleMode.BLOCK -> "Match regex"
                                RegexRuleMode.REPLACE -> "Search regex"
                            }
                        )
                    },
                    placeholder = {
                        Text(
                            when (ruleMode) {
                                RegexRuleMode.EXTRACT -> """^(?<artist>.+?)\s+-\s+(?<track>.+)$"""
                                RegexRuleMode.BLOCK -> """\b(karaoke|white noise|rain sounds)\b"""
                                RegexRuleMode.REPLACE -> """\((?:[0-9]{4}\s*)?Remaster(?:ed)?\)"""
                            }
                        )
                    },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    singleLine = true,
                    isError = pattern.isNotEmpty() && validation is RegexValidationResult.Invalid,
                    supportingText = if (pattern.isNotEmpty() && validation is RegexValidationResult.Invalid) {
                        { Text(validation.message, color = FediColors.Danger) }
                    } else null,
                    colors = fediTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )

                if (ruleMode == RegexRuleMode.REPLACE) {
                    OutlinedTextField(
                        value = replacement,
                        onValueChange = { replacement = it.take(TagRuleEngine.MAX_REPLACEMENT_LENGTH) },
                        label = { Text("Replace with (blank to strip)") },
                        singleLine = true,
                        colors = fediTextFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                if (ruleMode == RegexRuleMode.BLOCK) {
                    Text(
                        text = "Consequence",
                        style = MaterialTheme.typography.labelMedium,
                        color = FediColors.Muted,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        BlockActionOption(
                            title = "Only skip scrobbling",
                            subtitle = "Do not scrobble matching tracks; playback continues.",
                            selected = blockAction == BlocklistEngine.ACTION_SKIP_SCROBBLE,
                            onSelect = { blockAction = BlocklistEngine.ACTION_SKIP_SCROBBLE },
                        )
                        BlockActionOption(
                            title = "Skip playback",
                            subtitle = "Do not scrobble and ask the player to skip to the next track.",
                            selected = blockAction == BlocklistEngine.ACTION_SKIP_TRACK,
                            onSelect = { blockAction = BlocklistEngine.ACTION_SKIP_TRACK },
                        )
                        BlockActionOption(
                            title = "Mute playback",
                            subtitle = "Do not scrobble and mute media volume until the track changes.",
                            selected = blockAction == BlocklistEngine.ACTION_MUTE_PLAYBACK,
                            onSelect = { blockAction = BlocklistEngine.ACTION_MUTE_PLAYBACK },
                        )
                    }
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

                if (ruleMode != RegexRuleMode.BLOCK) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .toggleable(
                                value = fetchAlbum,
                                role = Role.Checkbox,
                                onValueChange = { fetchAlbum = it },
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Checkbox(
                            checked = fetchAlbum,
                            onCheckedChange = null,
                            colors = CheckboxDefaults.colors(
                                checkedColor = FediColors.Accent,
                                checkmarkColor = FediColors.AccentInk,
                                uncheckedColor = FediColors.ControlBorder,
                            ),
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Fetch missing album",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                text = "Look up album metadata when album is blank after this rule matches",
                                style = MaterialTheme.typography.bodySmall,
                                color = FediColors.Muted,
                            )
                        }
                    }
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

                if (validation is RegexValidationResult.Valid && initialSampleTrack.isNotBlank()) {
                    val dialogBlockedAction = previewResult.blockedAction
                    if (dialogBlockedAction != null) {
                        Surface(
                            shape = FediColors.ControlShape,
                            color = FediColors.Danger.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, FediColors.Danger.copy(alpha = 0.45f)),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Block,
                                        contentDescription = null,
                                        tint = FediColors.Danger,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = "Blocked: ${BlocklistEngine.describeAction(dialogBlockedAction)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = FediColors.Danger,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Text(
                                    text = "Matched: ${previewResult.blockedRuleName?.ifBlank { name.ifBlank { "Preview" } } ?: name.ifBlank { "Preview" }}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = FediColors.Ink.copy(alpha = 0.85f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    } else {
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
                                    text = "Preview: $initialSampleArtist — $initialSampleTrack",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = FediColors.Muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "→ ${previewResult.artist} — ${previewResult.track.ifBlank { "(empty)" }}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = FediColors.Accent,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }

    val confirmAction: @Composable () -> Unit = {
        Button(
            onClick = {
                onSave(
                    name,
                    pattern,
                    effectiveReplacement,
                    applyToTrack,
                    applyToArtist,
                    applyToAlbum,
                    applyToAlbumArtist,
                    effectiveExtractMode,
                    extractSourceField,
                    effectiveBlockAction,
                    caseSensitive,
                    packageFilter,
                    ruleMode != RegexRuleMode.BLOCK && fetchAlbum,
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
    }

    val dismissAction: @Composable () -> Unit = {
        TextButton(
            onClick = onDismiss,
            modifier = Modifier.heightIn(min = 48.dp),
        ) {
            Text("Cancel")
        }
    }

    if (useAlertDialog) {
        AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = FediColors.Surface,
            title = { Text(if (existing == null) "Add regex rule" else "Edit regex rule") },
            text = formContent,
            confirmButton = confirmAction,
            dismissButton = dismissAction,
        )
    } else {
        Surface(color = FediColors.Surface) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = if (existing == null) "Add regex rule" else "Edit regex rule",
                    style = MaterialTheme.typography.headlineSmall,
                )
                Box(modifier = Modifier.weight(1f, fill = false)) {
                    formContent()
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                ) {
                    dismissAction()
                    confirmAction()
                }
            }
        }
    }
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

private data class FirstArtistPickerItem(
    val packageName: String,
    val appName: String,
)

private val DEFAULT_FIRST_ARTIST_PLAYERS = listOf(
    FirstArtistPickerItem("com.spotify.music", "Spotify"),
    FirstArtistPickerItem("com.google.android.apps.youtube.music", "YouTube Music"),
    FirstArtistPickerItem("com.aspiro.tidal", "Tidal"),
)

private fun buildFirstArtistPickerPlayers(
    discoveredPlayers: List<DiscoveredPlayerUi>,
    enabledPackages: Set<String>,
): List<FirstArtistPickerItem> {
    val byPackage = LinkedHashMap<String, FirstArtistPickerItem>()
    for (player in discoveredPlayers) {
        byPackage[player.packageName] = FirstArtistPickerItem(
            packageName = player.packageName,
            appName = player.appName,
        )
    }
    if (byPackage.isEmpty()) {
        for (fallback in DEFAULT_FIRST_ARTIST_PLAYERS) {
            byPackage[fallback.packageName] = fallback
        }
    }
    for (pkg in enabledPackages.sorted()) {
        if (pkg !in byPackage) {
            val defaultLabel = DEFAULT_FIRST_ARTIST_PLAYERS.firstOrNull { it.packageName == pkg }?.appName ?: pkg
            byPackage[pkg] = FirstArtistPickerItem(packageName = pkg, appName = defaultLabel)
        }
    }
    return byPackage.values.toList()
}

@Composable
private fun FirstArtistEnabledPlayersCard(
    players: List<FirstArtistPickerItem>,
    enabledPackages: Set<String>,
    onTogglePackage: (packageName: String, enabled: Boolean) -> Unit,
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
        ) {
            Text(
                text = "Enabled players",
                style = MaterialTheme.typography.titleMedium,
                color = FediColors.Ink,
            )
            Text(
                text = "Extract only the first artist for selected apps.",
                style = MaterialTheme.typography.bodySmall,
                color = FediColors.Muted,
                modifier = Modifier.padding(top = 2.dp, bottom = 8.dp),
            )

            players.forEachIndexed { index, player ->
                val checked = player.packageName in enabledPackages
                if (index > 0) {
                    HorizontalDivider(color = FediColors.Line.copy(alpha = 0.6f))
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .toggleable(
                            value = checked,
                            role = Role.Switch,
                            onValueChange = { next -> onTogglePackage(player.packageName, next) },
                        )
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = player.appName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = FediColors.Ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp),
                    )
                    Switch(
                        checked = checked,
                        onCheckedChange = null,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = FediColors.AccentInk,
                            checkedTrackColor = FediColors.Accent,
                            uncheckedThumbColor = FediColors.Muted,
                            uncheckedTrackColor = FediColors.SurfaceRaised,
                            uncheckedBorderColor = FediColors.ControlBorder,
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun FirstArtistLivePreviewCard(
    testInput: String,
    onTestInputChange: (String) -> Unit,
    result: FirstArtistExtractionResult,
    onAddExceptionFromPreview: () -> Unit,
) {
    val trimmedInput = testInput.trim()
    val primaryArtist = result.artist.ifBlank { "—" }
    val caption = when {
        trimmedInput.isEmpty() -> "Enter an artist string to preview"
        result.matchSource == FirstArtistMatchSource.BUNDLED_ALLOWLIST -> "Matched bundled MusicBrainz allowlist"
        result.matchSource == FirstArtistMatchSource.USER_EXCEPTION -> "Matched your artist exception"
        result.matchSource == FirstArtistMatchSource.SPLIT_DELIMITER -> "Extracted first artist before delimiter"
        else -> "Single artist — no split needed"
    }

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
                    text = "Test artist name",
                    style = MaterialTheme.typography.titleMedium,
                    color = FediColors.Ink,
                )
                Text(
                    text = "Live preview",
                    style = MaterialTheme.typography.labelMedium,
                    color = FediColors.Accent,
                )
            }

            OutlinedTextField(
                value = testInput,
                onValueChange = onTestInputChange,
                placeholder = { Text("e.g. Simon & Garfunkel, Art Garfunkel", color = FediColors.Muted) },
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
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = null,
                            tint = FediColors.Accent,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = primaryArtist,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                            color = FediColors.Ink,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = "Album artist synced: $primaryArtist",
                        style = MaterialTheme.typography.bodySmall,
                        color = FediColors.Muted,
                        modifier = Modifier.padding(start = 26.dp),
                    )
                    Text(
                        text = caption,
                        style = MaterialTheme.typography.labelSmall,
                        color = FediColors.Muted,
                        modifier = Modifier.padding(start = 26.dp, top = 2.dp),
                    )
                    if (trimmedInput.isNotEmpty() && result.matchSource == FirstArtistMatchSource.SPLIT_DELIMITER) {
                        TextButton(
                            onClick = onAddExceptionFromPreview,
                            modifier = Modifier
                                .padding(start = 14.dp, top = 2.dp)
                                .heightIn(min = 48.dp),
                        ) {
                            Text(
                                text = "Add exception",
                                color = FediColors.Accent,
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
private fun FirstArtistExceptionsCard(
    totalCount: Int,
    filteredExceptions: List<FirstArtistExceptionEntity>,
    query: String,
    onQueryChange: (String) -> Unit,
    onAddException: () -> Unit,
    onDeleteException: (Long) -> Unit,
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
            Text(
                text = "Artist exceptions ($totalCount)",
                style = MaterialTheme.typography.titleMedium,
                color = FediColors.Ink,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    placeholder = { Text("Search or add artist...", color = FediColors.Muted) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = FediColors.Muted,
                        )
                    },
                    trailingIcon = if (query.isNotEmpty()) {
                        {
                            IconButton(onClick = { onQueryChange("") }) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Clear artist exception input",
                                    tint = FediColors.Muted,
                                )
                            }
                        }
                    } else null,
                    singleLine = true,
                    colors = fediTextFieldColors(),
                    shape = FediColors.ControlShape,
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = onAddException,
                    enabled = query.trim().isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = FediColors.Accent,
                        contentColor = FediColors.AccentInk,
                    ),
                    shape = FediColors.ControlShape,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Add", style = MaterialTheme.typography.labelLarge)
                }
            }

            if (filteredExceptions.isEmpty()) {
                Text(
                    text = if (query.trim().isEmpty()) {
                        "No custom artist exceptions yet. Add a band name above to keep it intact."
                    } else {
                        "No saved exceptions match \"${query.trim()}\". Tap Add to protect it."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = FediColors.Muted,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
            } else {
                Column(modifier = Modifier.fillMaxWidth()) {
                    filteredExceptions.forEachIndexed { index, entry ->
                        if (index > 0) {
                            HorizontalDivider(color = FediColors.Line.copy(alpha = 0.6f))
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = entry.artist,
                                style = MaterialTheme.typography.bodyMedium,
                                color = FediColors.Ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 8.dp),
                            )
                            IconButton(
                                onClick = { onDeleteException(entry.id) },
                                modifier = Modifier.size(48.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Remove ${entry.artist}",
                                    tint = FediColors.Muted,
                                )
                            }
                        }
                    }
                }
            }

            Text(
                text = "Bundled MusicBrainz list active offline",
                style = MaterialTheme.typography.labelSmall,
                color = FediColors.Muted,
            )
        }
    }
}
