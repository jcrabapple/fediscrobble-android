package app.fediscrobble.android

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.fediscrobble.android.ui.MainViewModel
import app.fediscrobble.android.ui.components.PendingQueueSheet
import app.fediscrobble.android.ui.components.ProceduralVinylDisc
import app.fediscrobble.android.ui.screens.OnboardingScreen
import app.fediscrobble.android.ui.screens.PlayersScreen
import app.fediscrobble.android.ui.screens.SettingsScreen
import app.fediscrobble.android.ui.screens.TagRulesScreen
import app.fediscrobble.android.ui.screens.TurntableScreen
import app.fediscrobble.android.ui.theme.AmbientVinylBackdrop
import app.fediscrobble.android.ui.theme.FediColors
import app.fediscrobble.android.ui.theme.FediScrobbleTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class MainTab {
    TURNTABLE,
    PLAYERS,
}

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels {
        MainViewModel.Factory((application as FediScrobbleApplication).container)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val darkBar = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = darkBar, navigationBarStyle = darkBar)

        handleAuthIntent(intent)

        setContent {
            FediScrobbleTheme {
                AmbientVinylBackdrop {
                    val lifecycleOwner = LocalLifecycleOwner.current
                    DisposableEffect(lifecycleOwner) {
                        val observer = LifecycleEventObserver { _, event ->
                            if (event == Lifecycle.Event.ON_RESUME) {
                                viewModel.recheckPermissions()
                            }
                        }
                        lifecycleOwner.lifecycle.addObserver(observer)
                        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                    }

                    LaunchedEffect(Unit) {
                        viewModel.launchBrowserEvents.collect { url ->
                            openInCustomTab(url)
                        }
                    }

                    FediScrobbleRoot(
                        viewModel = viewModel,
                        onOpenUrl = ::openInCustomTab,
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAuthIntent(intent)
    }

    private fun handleAuthIntent(intent: Intent?) {
        val data: Uri = intent?.data ?: return
        if (data.scheme?.lowercase() == "fediscrobble" &&
            data.host?.lowercase() == "auth" &&
            data.path == "/callback"
        ) {
            intent.data = null
            viewModel.handleAuthCallbackUri(data.toString())
        }
    }

    private fun openInCustomTab(url: String) {
        val colors = CustomTabColorSchemeParams.Builder()
            .setToolbarColor(FediColors.Bg.toArgb())
            .setNavigationBarColor(FediColors.Bg.toArgb())
            .build()
        val customTabs = CustomTabsIntent.Builder()
            .setDefaultColorSchemeParams(colors)
            .setShowTitle(true)
            .build()
        runCatching {
            customTabs.launchUrl(this, Uri.parse(url))
        }.onFailure {
            runCatching {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FediScrobbleRoot(
    viewModel: MainViewModel,
    onOpenUrl: (String) -> Unit,
) {
    val settings by viewModel.settings.collectAsState()
    val uiState by viewModel.uiState.collectAsState()
    val activeTrack by viewModel.activeTrack.collectAsState()
    val recentSpins by viewModel.recentSpins.collectAsState()
    val pendingCount by viewModel.pendingCount.collectAsState()
    val failedCount by viewModel.failedCount.collectAsState()
    val pendingScrobbles by viewModel.pendingScrobbles.collectAsState()
    val simpleTagRules by viewModel.simpleTagRules.collectAsState()
    val regexTagRules by viewModel.regexTagRules.collectAsState()
    val players by viewModel.players.collectAsState()
    val diagnostics by viewModel.diagnostics.collectAsState()
    val listenerGranted by viewModel.listenerGranted.collectAsState()

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var currentTab by rememberSaveable { mutableStateOf(MainTab.TURNTABLE) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showPendingQueueSheet by rememberSaveable { mutableStateOf(false) }
    var showTagRules by rememberSaveable { mutableStateOf(false) }

    val exportRulesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch {
                runCatching {
                    val jsonText = viewModel.exportTagRulesJson()
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { stream ->
                            stream.write(jsonText.toByteArray(Charsets.UTF_8))
                        }
                    }
                }
            }
        }
    }

    val importRulesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch {
                val raw = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                    }.getOrNull()
                }
                if (raw != null) {
                    viewModel.importTagRulesJson(raw)
                }
            }
        }
    }

    if (!settings.isConnected || !settings.onboardingCompleted) {
        OnboardingScreen(
            settings = settings,
            uiState = uiState,
            listenerGranted = listenerGranted,
            onSignInWithFediverse = viewModel::startOneTapSignIn,
            onConnectToken = viewModel::connectWithManualToken,
            onRecheckPermission = viewModel::recheckPermissions,
            onFinish = viewModel::finishOnboarding,
            onDismissBanner = viewModel::clearBanner,
        )
        return
    }

    if (showTagRules) {
        TagRulesScreen(
            simpleRules = simpleTagRules,
            regexRules = regexTagRules,
            players = players,
            uiState = uiState,
            onBack = { showTagRules = false },
            onDismissBanner = viewModel::clearBanner,
            onSaveSimpleRule = viewModel::saveSimpleTagRule,
            onToggleSimpleRule = viewModel::toggleSimpleTagRule,
            onDeleteSimpleRule = viewModel::deleteSimpleTagRule,
            onSaveRegexRule = viewModel::saveRegexTagRule,
            onToggleRegexRule = viewModel::toggleRegexTagRule,
            onDeleteRegexRule = viewModel::deleteRegexTagRule,
            onMoveRegexRule = viewModel::moveRegexTagRule,
            onExportJson = { exportRulesLauncher.launch("fediscrobble-tag-rules.json") },
            onImportJson = { importRulesLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
        )
        return
    }

    if (showSettings) {
        SettingsScreen(
            settings = settings,
            pendingCount = pendingCount,
            failedCount = failedCount,
            simpleRuleCount = simpleTagRules.size,
            regexRuleCount = regexTagRules.size,
            listenerGranted = listenerGranted,
            onBack = { showSettings = false },
            onOpenUrl = onOpenUrl,
            onOpenTagRules = { showTagRules = true },
            onUpdateVisibility = viewModel::updateDefaultVisibility,
            onTogglePaused = viewModel::togglePaused,
            onThresholdChanged = viewModel::setThresholdPercent,
            onCleanYouTubeChanged = viewModel::setCleanYouTubeTags,
            onOpenPendingQueue = { showPendingQueueSheet = true },
            onSyncNow = viewModel::syncNow,
            onRetryFailed = viewModel::retryAllFailed,
            onClearFailed = viewModel::clearFailedQueue,
            onSignOut = {
                showSettings = false
                showPendingQueueSheet = false
                showTagRules = false
                viewModel.signOut()
            },
        )
    } else {
        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            topBar = {
                TopAppBar(
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            ProceduralVinylDisc(
                                primaryLabel = FediColors.Accent,
                                secondaryLabel = FediColors.Warm,
                                modifier = Modifier.size(28.dp),
                            )
                            Text(
                                text = buildAnnotatedString {
                                    append("Fedi")
                                    withStyle(SpanStyle(color = FediColors.Accent)) { append("Scrobble") }
                                },
                                style = MaterialTheme.typography.titleLarge,
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = { showSettings = true }) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = "Settings",
                                tint = FediColors.Muted,
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = FediColors.Bg.copy(alpha = 0.92f),
                        titleContentColor = FediColors.Ink,
                    ),
                )
            },
            bottomBar = {
                androidx.compose.foundation.layout.Column {
                    HorizontalDivider(color = FediColors.Line)
                    NavigationBar(
                        containerColor = FediColors.Surface.copy(alpha = 0.96f),
                        tonalElevation = 0.dp,
                    ) {
                        NavigationBarItem(
                            selected = currentTab == MainTab.TURNTABLE,
                            onClick = { currentTab = MainTab.TURNTABLE },
                            icon = { Icon(Icons.Rounded.Album, contentDescription = null) },
                            label = { Text("Turntable") },
                            colors = fediNavItemColors(),
                        )
                        NavigationBarItem(
                            selected = currentTab == MainTab.PLAYERS,
                            onClick = { currentTab = MainTab.PLAYERS },
                            icon = { Icon(Icons.Rounded.LibraryMusic, contentDescription = null) },
                            label = { Text("Players") },
                            colors = fediNavItemColors(),
                        )
                    }
                }
            },
        ) { innerPadding ->
            when (currentTab) {
                MainTab.TURNTABLE -> TurntableScreen(
                    settings = settings,
                    uiState = uiState,
                    activeTrack = activeTrack,
                    recentSpins = recentSpins,
                    pendingCount = pendingCount,
                    failedCount = failedCount,
                    listenerGranted = listenerGranted,
                    onRefresh = viewModel::refreshHome,
                    onTogglePaused = viewModel::togglePaused,
                    onTogglePrivateSession = viewModel::togglePrivateSession,
                    onOpenPendingQueue = { showPendingQueueSheet = true },
                    onToggleNowPlayingLove = viewModel::toggleNowPlayingLove,
                    onSkipActive = viewModel::skipActiveTrack,
                    onEditActive = viewModel::editActiveTrack,
                    onEditRecentSpin = viewModel::editRecentSpin,
                    onShareActive = viewModel::shareActiveSpin,
                    onShareRecent = viewModel::shareRecentSpin,
                    onToggleSpinLove = viewModel::toggleSpinLove,
                    onDeleteSpin = viewModel::deleteSpin,
                    onOpenSettingsForReauth = { showSettings = true },
                    onDismissBanner = viewModel::clearBanner,
                    modifier = Modifier.padding(innerPadding),
                )

                MainTab.PLAYERS -> PlayersScreen(
                    players = players,
                    diagnostics = diagnostics,
                    listenerGranted = listenerGranted,
                    onTogglePlayer = viewModel::togglePlayerEnabled,
                    modifier = Modifier.padding(innerPadding),
                )
            }
        }
    }

    if (showPendingQueueSheet) {
        PendingQueueSheet(
            items = pendingScrobbles,
            onDismiss = { showPendingQueueSheet = false },
            onSyncNow = viewModel::syncNow,
            onRetryAll = viewModel::retryAllFailed,
            onRetryItem = viewModel::retryPendingItem,
            onEditAndRetry = viewModel::editAndRetryPendingItem,
            onDeleteItem = viewModel::deletePendingItem,
        )
    }
}

@Composable
private fun fediNavItemColors() = NavigationBarItemDefaults.colors(
    selectedIconColor = FediColors.Accent,
    selectedTextColor = FediColors.Accent,
    indicatorColor = FediColors.Accent.copy(alpha = 0.14f),
    unselectedIconColor = FediColors.Muted,
    unselectedTextColor = FediColors.Muted,
)
