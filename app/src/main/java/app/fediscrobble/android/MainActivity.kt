package app.fediscrobble.android

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.fediscrobble.android.data.remote.FollowingActorDto
import app.fediscrobble.android.scrobble.DigestSchedulePlanner
import app.fediscrobble.android.scrobble.OngoingNotificationManager
import app.fediscrobble.android.ui.FeedbackSeverity
import app.fediscrobble.android.ui.MainViewModel
import app.fediscrobble.android.ui.NotificationBlockRequest
import app.fediscrobble.android.ui.NotificationEditRequest
import app.fediscrobble.android.ui.NotificationShareRequest
import app.fediscrobble.android.ui.components.FEEDBACK_AUTO_DISMISS_MS
import app.fediscrobble.android.ui.components.FloatingFeedbackOverlay
import app.fediscrobble.android.ui.components.ListenerFixItSheet
import app.fediscrobble.android.ui.components.PendingQueueSheet
import app.fediscrobble.android.ui.components.ProceduralVinylDisc
import app.fediscrobble.android.ui.components.ReauthSheet
import app.fediscrobble.android.ui.screens.AutomationSettingsScreen
import app.fediscrobble.android.ui.screens.BlocklistScreen
import app.fediscrobble.android.ui.screens.ChartsScreen
import app.fediscrobble.android.ui.screens.CollageScreen
import app.fediscrobble.android.ui.screens.EntityInfoSheet
import app.fediscrobble.android.ui.screens.EntityLookupTarget
import app.fediscrobble.android.ui.screens.FriendsScreen
import app.fediscrobble.android.ui.screens.HistoryScreen
import app.fediscrobble.android.ui.screens.LocalLogBackupScreen
import app.fediscrobble.android.ui.screens.MusicRecognitionSettingsScreen
import app.fediscrobble.android.ui.screens.NetworkProxySettingsScreen
import app.fediscrobble.android.ui.screens.OfflineQueueSystemScreen
import app.fediscrobble.android.ui.screens.OnboardingScreen
import app.fediscrobble.android.ui.screens.PlayersScreen
import app.fediscrobble.android.ui.screens.SearchScreen
import app.fediscrobble.android.ui.screens.SettingsScreen
import app.fediscrobble.android.ui.screens.TagRulesScreen
import app.fediscrobble.android.ui.screens.TurntableScreen
import app.fediscrobble.android.ui.theme.AmbientVinylBackdrop
import app.fediscrobble.android.ui.theme.FediColors
import app.fediscrobble.android.ui.theme.FediScrobbleTheme
import app.fediscrobble.android.ui.theme.LocalFediColors
import app.fediscrobble.android.ui.theme.resolveEffectiveIsLight
import app.fediscrobble.android.ui.widget.WidgetRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal fun parseSafeWebUri(url: String): String? {
    val trimmed = url.trim()
    if (trimmed.isEmpty() || trimmed.any { it.code < 0x20 || it.code == 0x7F }) return null
    val lower = trimmed.lowercase()
    val authorityStart = when {
        lower.startsWith("https://") -> "https://".length
        lower.startsWith("http://") -> "http://".length
        else -> return null
    }
    if (authorityStart >= trimmed.length || trimmed[authorityStart] == '/' || trimmed[authorityStart] == '\\') {
        return null
    }
    val parsed = trimmed.toHttpUrlOrNull() ?: return null
    val scheme = parsed.scheme.lowercase()
    if (scheme != "http" && scheme != "https") return null
    if (parsed.host.isBlank()) return null
    return parsed.toString()
}

internal enum class MainTab {
    TURNTABLE,
    CHARTS,
    FRIENDS,
    PLAYERS,
}

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels {
        MainViewModel.Factory((application as FediScrobbleApplication).container)
    }

    private var requestedTabFromIntent by mutableStateOf<MainTab?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIncomingIntent(intent)

        setContent {
            val settings by viewModel.settings.collectAsState()
            val systemDark = isSystemInDarkTheme()
            val isLight = resolveEffectiveIsLight(settings.themeMode, systemDark)

            LaunchedEffect(isLight) {
                val barStyle = if (isLight) {
                    SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                } else {
                    SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
            }

            FediScrobbleTheme(
                themeMode = settings.themeMode,
                dynamicColorEnabled = settings.dynamicColorEnabled,
            ) {
                val palette = LocalFediColors.current
                AmbientVinylBackdrop(surfaceBlurEnabled = settings.surfaceBlurEnabled) {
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
                            openInCustomTab(url, palette.bg.toArgb())
                        }
                    }

                    FediScrobbleRoot(
                        viewModel = viewModel,
                        requestedTabFromIntent = requestedTabFromIntent,
                        onConsumeRequestedTab = { requestedTabFromIntent = null },
                        onOpenUrl = { url -> openInCustomTab(url, palette.bg.toArgb()) },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val data: Uri? = intent.data
        if (data != null &&
            data.scheme?.lowercase() == "fediscrobble" &&
            data.host?.lowercase() == "auth" &&
            data.path == "/callback"
        ) {
            intent.data = null
            viewModel.handleAuthCallbackUri(data.toString())
            return
        }

        if (intent.getBooleanExtra(OngoingNotificationManager.EXTRA_OPEN_ACTIVE_EDIT, false)) {
            intent.removeExtra(OngoingNotificationManager.EXTRA_OPEN_ACTIVE_EDIT)
            viewModel.requestNotificationEdit(
                NotificationEditRequest(
                    artist = intent.getStringExtra(OngoingNotificationManager.EXTRA_TARGET_ARTIST).orEmpty(),
                    track = intent.getStringExtra(OngoingNotificationManager.EXTRA_TARGET_TRACK).orEmpty(),
                    album = intent.getStringExtra(OngoingNotificationManager.EXTRA_TARGET_ALBUM).orEmpty(),
                    packageName = intent.getStringExtra(OngoingNotificationManager.EXTRA_TARGET_PACKAGE).orEmpty(),
                    scrobbled = intent.getBooleanExtra(OngoingNotificationManager.EXTRA_TARGET_SCROBBLED, false),
                    committedScrobbleId = intent.getStringExtra(OngoingNotificationManager.EXTRA_TARGET_COMMITTED_ID),
                )
            )
        } else if (intent.getBooleanExtra(OngoingNotificationManager.EXTRA_OPEN_BLOCK_CONFIRM, false)) {
            intent.removeExtra(OngoingNotificationManager.EXTRA_OPEN_BLOCK_CONFIRM)
            viewModel.requestNotificationBlock(
                NotificationBlockRequest(
                    artist = intent.getStringExtra(OngoingNotificationManager.EXTRA_TARGET_ARTIST).orEmpty(),
                    track = intent.getStringExtra(OngoingNotificationManager.EXTRA_TARGET_TRACK).orEmpty(),
                    album = intent.getStringExtra(OngoingNotificationManager.EXTRA_TARGET_ALBUM).orEmpty(),
                    packageName = intent.getStringExtra(OngoingNotificationManager.EXTRA_TARGET_PACKAGE).orEmpty(),
                )
            )
        } else if (intent.getBooleanExtra(OngoingNotificationManager.EXTRA_OPEN_ACTIVE_SHARE, false)) {
            intent.removeExtra(OngoingNotificationManager.EXTRA_OPEN_ACTIVE_SHARE)
            requestedTabFromIntent = MainTab.TURNTABLE
            viewModel.requestNotificationShare(
                NotificationShareRequest(
                    artist = intent.getStringExtra(OngoingNotificationManager.EXTRA_TARGET_ARTIST).orEmpty(),
                    track = intent.getStringExtra(OngoingNotificationManager.EXTRA_TARGET_TRACK).orEmpty(),
                    album = intent.getStringExtra(OngoingNotificationManager.EXTRA_TARGET_ALBUM).orEmpty(),
                    packageName = intent.getStringExtra(OngoingNotificationManager.EXTRA_TARGET_PACKAGE).orEmpty(),
                    scrobbled = intent.getBooleanExtra(OngoingNotificationManager.EXTRA_TARGET_SCROBBLED, false),
                    committedScrobbleId = intent.getStringExtra(OngoingNotificationManager.EXTRA_TARGET_COMMITTED_ID),
                )
            )
        } else if (intent.hasExtra(DigestSchedulePlanner.EXTRA_OPEN_CHARTS_REPORT)) {
            val reportPeriod = intent.getStringExtra(DigestSchedulePlanner.EXTRA_OPEN_CHARTS_REPORT) ?: "week"
            intent.removeExtra(DigestSchedulePlanner.EXTRA_OPEN_CHARTS_REPORT)
            requestedTabFromIntent = MainTab.CHARTS
            viewModel.setChartsSecondaryTab(1)
            viewModel.loadReport(reportPeriod)
        } else if (intent.hasExtra(WidgetRenderer.EXTRA_OPEN_TAB)) {
            val tabName = intent.getStringExtra(WidgetRenderer.EXTRA_OPEN_TAB)
            intent.removeExtra(WidgetRenderer.EXTRA_OPEN_TAB)
            requestedTabFromIntent = when (tabName) {
                "charts" -> MainTab.CHARTS
                "friends" -> MainTab.FRIENDS
                "players" -> MainTab.PLAYERS
                else -> MainTab.TURNTABLE
            }
        }
    }

    private fun openInCustomTab(url: String, barColorArgb: Int) {
        val resolved = resolveServerUrl(viewModel.settings.value.serverOrigin, url) ?: return
        val safeUrl = parseSafeWebUri(resolved) ?: return
        val uri = Uri.parse(safeUrl)
        val colors = CustomTabColorSchemeParams.Builder()
            .setToolbarColor(barColorArgb)
            .setNavigationBarColor(barColorArgb)
            .build()
        val customTabs = CustomTabsIntent.Builder()
            .setDefaultColorSchemeParams(colors)
            .setShowTitle(true)
            .build()
        runCatching {
            customTabs.launchUrl(this, uri)
        }.onFailure {
            runCatching {
                startActivity(Intent(Intent.ACTION_VIEW, uri))
            }
        }
    }
}

internal fun resolveServerUrl(serverOrigin: String, rawUrl: String): String? {
    val trimmed = rawUrl.trim()
    if (trimmed.isEmpty()) return null
    if (trimmed.startsWith("http://", ignoreCase = true) ||
        trimmed.startsWith("https://", ignoreCase = true)
    ) {
        return trimmed
    }
    if (trimmed.startsWith("/")) {
        val base = serverOrigin.trim().trimEnd('/')
        if (base.startsWith("http://", ignoreCase = true) ||
            base.startsWith("https://", ignoreCase = true)
        ) {
            return "$base$trimmed"
        }
    }
    return null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FediScrobbleRoot(
    viewModel: MainViewModel,
    requestedTabFromIntent: MainTab?,
    onConsumeRequestedTab: () -> Unit,
    onOpenUrl: (String) -> Unit,
) {
    val settings by viewModel.settings.collectAsState()
    val uiState by viewModel.uiState.collectAsState()
    val activeTrack by viewModel.activeTrack.collectAsState()
    val recentSpins by viewModel.recentSpins.collectAsState()
    val pendingCount by viewModel.pendingCount.collectAsState()
    val pendingLoveCount by viewModel.pendingLoveCount.collectAsState()
    val pendingLoves by viewModel.pendingLoves.collectAsState()
    val pendingLoveKeys by viewModel.pendingLoveKeys.collectAsState()
    val failedCount by viewModel.failedCount.collectAsState()
    val pendingScrobbles by viewModel.pendingScrobbles.collectAsState()
    val simpleTagRules by viewModel.simpleTagRules.collectAsState()
    val regexTagRules by viewModel.regexTagRules.collectAsState()
    val firstArtistExceptions by viewModel.firstArtistExceptions.collectAsState()
    val blocklistEntries by viewModel.blocklistEntries.collectAsState()
    val localLogEntries by viewModel.localLogEntries.collectAsState()
    val localLogCount by viewModel.localLogCount.collectAsState()
    val albumCacheCount by viewModel.albumCacheCount.collectAsState()
    val players by viewModel.players.collectAsState()
    val diagnostics by viewModel.diagnostics.collectAsState()
    val listenerGranted by viewModel.listenerGranted.collectAsState()
    val batteryUnrestricted by viewModel.batteryUnrestricted.collectAsState()
    val pendingNotifEdit by viewModel.notificationEditRequest.collectAsState()
    val pendingNotifBlock by viewModel.notificationBlockRequest.collectAsState()
    val pendingNotifShare by viewModel.notificationShareRequest.collectAsState()

    val entityInfoState by viewModel.entityInfoState.collectAsState()
    val historyState by viewModel.historyState.collectAsState()
    val searchState by viewModel.searchState.collectAsState()
    val chartsState by viewModel.chartsState.collectAsState()
    val friendsState by viewModel.friendsState.collectAsState()
    val collageState by viewModel.collageState.collectAsState()
    val automationSecretPreview by viewModel.automationSecretPreview.collectAsState()
    val proxyUsernamePreview by viewModel.proxyUsernamePreview.collectAsState()
    val proxyHasPassword by viewModel.proxyHasPassword.collectAsState()
    val proxyTestStatus by viewModel.proxyTestStatus.collectAsState()
    val reauthAccountMismatch by viewModel.reauthAccountMismatch.collectAsState()

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var currentTab by rememberSaveable { mutableStateOf(MainTab.TURNTABLE) }
    val turntableListState = rememberLazyListState()
    val chartsListState = rememberLazyListState()
    val friendsListState = rememberLazyListState()
    val playersListState = rememberLazyListState()
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showSearch by rememberSaveable { mutableStateOf(false) }
    var showHistory by rememberSaveable { mutableStateOf(false) }
    var showCollage by rememberSaveable { mutableStateOf(false) }
    var showPendingQueueSheet by rememberSaveable { mutableStateOf(false) }
    var showReauthSheet by rememberSaveable { mutableStateOf(false) }
    var showFixItSheet by rememberSaveable { mutableStateOf(false) }
    var showTagRules by rememberSaveable { mutableStateOf(false) }
    var showBlocklist by rememberSaveable { mutableStateOf(false) }
    var showLocalLogBackup by rememberSaveable { mutableStateOf(false) }
    var showMusicRecognition by rememberSaveable { mutableStateOf(false) }
    var showOfflineQueueSystem by rememberSaveable { mutableStateOf(false) }
    var showAutomation by rememberSaveable { mutableStateOf(false) }
    var showNetworkProxy by rememberSaveable { mutableStateOf(false) }
    var pendingBackupImportJson by remember { mutableStateOf<String?>(null) }
    var pendingNotificationAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var pendingNotificationDeniedAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val activeFeedback by viewModel.activeFeedback.collectAsState()

    LaunchedEffect(activeFeedback?.id) {
        val current = activeFeedback ?: return@LaunchedEffect
        if (!current.isError) {
            delay(FEEDBACK_AUTO_DISMISS_MS)
            viewModel.dismissFeedback(current.id)
        }
    }

    fun closeAllSettingsSubScreens() {
        showTagRules = false
        showBlocklist = false
        showLocalLogBackup = false
        showMusicRecognition = false
        showOfflineQueueSystem = false
        showAutomation = false
        showNetworkProxy = false
    }

    LaunchedEffect(viewModel) {
        viewModel.reauthCompletedEvents.collect {
            showReauthSheet = false
        }
    }

    LaunchedEffect(requestedTabFromIntent) {
        if (requestedTabFromIntent != null) {
            currentTab = requestedTabFromIntent
            showSettings = false
            showReauthSheet = false
            showSearch = false
            showHistory = false
            showCollage = false
            closeAllSettingsSubScreens()
            onConsumeRequestedTab()
        }
    }

    val postNotificationsGranted = remember(listenerGranted, settings.showOngoingNotification, settings.promptNewMediaApps, settings.digestWeeklyEnabled, settings.digestMonthlyEnabled, settings.digestYearlyEnabled) {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val deferred = pendingNotificationAction
        val deferredDenied = pendingNotificationDeniedAction
        pendingNotificationAction = null
        pendingNotificationDeniedAction = null
        if (granted) {
            deferred?.invoke() ?: viewModel.setShowOngoingNotification(true)
        } else {
            deferredDenied?.invoke() ?: viewModel.setShowOngoingNotification(false)
            viewModel.emitFeedback(
                message = "Notification permission was denied. Enable notifications in Android settings to receive scrobble or digest notifications.",
                severity = FeedbackSeverity.ERROR,
            )
        }
    }

    fun withNotificationPermission(
        onDenied: () -> Unit = {},
        onGranted: () -> Unit,
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingNotificationAction = onGranted
            pendingNotificationDeniedAction = onDenied
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            onGranted()
        }
    }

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
                    viewModel.emitFeedback("Exported tag rules JSON")
                }.onFailure {
                    viewModel.emitFeedback("Could not export tag rules: ${it.message}", FeedbackSeverity.ERROR)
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

    val exportCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch {
                runCatching {
                    val csvText = viewModel.exportLocalLogCsv()
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { stream ->
                            stream.write(csvText.toByteArray(Charsets.UTF_8))
                        }
                    }
                    viewModel.emitFeedback("Exported local scrobble log CSV")
                }.onFailure {
                    viewModel.emitFeedback("CSV export failed: ${it.message}", FeedbackSeverity.ERROR)
                }
            }
        }
    }

    val exportJsonlLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/x-ndjson"),
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch {
                runCatching {
                    val jsonlText = viewModel.exportLocalLogJsonl()
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { stream ->
                            stream.write(jsonlText.toByteArray(Charsets.UTF_8))
                        }
                    }
                    viewModel.emitFeedback("Exported local scrobble log JSONL")
                }.onFailure {
                    viewModel.emitFeedback("JSONL export failed: ${it.message}", FeedbackSeverity.ERROR)
                }
            }
        }
    }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch {
                runCatching {
                    val jsonText = viewModel.exportFullBackupJson()
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { stream ->
                            stream.write(jsonText.toByteArray(Charsets.UTF_8))
                        }
                    }
                    viewModel.emitFeedback("Exported FediScrobble backup JSON")
                }.onFailure {
                    viewModel.emitFeedback("Backup export failed: ${it.message}", FeedbackSeverity.ERROR)
                }
            }
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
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
                    pendingBackupImportJson = raw
                } else {
                    viewModel.emitFeedback("Could not read selected backup file", FeedbackSeverity.ERROR)
                }
            }
        }
    }

    LaunchedEffect(pendingNotifEdit, pendingNotifBlock, pendingNotifShare) {
        if (pendingNotifEdit != null || pendingNotifBlock != null || pendingNotifShare != null) {
            showSettings = false
            showReauthSheet = false
            showSearch = false
            showHistory = false
            showCollage = false
            closeAllSettingsSubScreens()
            currentTab = MainTab.TURNTABLE
        }
    }

    val inOnboarding = !settings.isConnected || !settings.onboardingCompleted
    val activeRouteKey = when {
        inOnboarding -> "onboarding"
        showTagRules -> "tag_rules"
        showBlocklist -> "blocklist"
        showLocalLogBackup -> "local_log_backup"
        showMusicRecognition -> "music_recognition"
        showOfflineQueueSystem -> "offline_queue_system"
        showAutomation -> "automation"
        showNetworkProxy -> "network_proxy"
        showCollage -> "collage"
        showHistory -> "history"
        showSearch -> "search"
        showSettings -> "settings"
        else -> "tab_${currentTab.name}"
    }

    var previousRouteKey by remember { mutableStateOf(activeRouteKey) }
    LaunchedEffect(activeRouteKey) {
        if (previousRouteKey != activeRouteKey) {
            previousRouteKey = activeRouteKey
            viewModel.clearFeedback()
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        when {
            inOnboarding -> {
                OnboardingScreen(
                    settings = settings,
                    uiState = uiState,
                    listenerGranted = listenerGranted,
                    onSignInWithFediverse = viewModel::startOneTapSignIn,
                    onConnectToken = viewModel::connectWithManualToken,
                    onRecheckPermission = viewModel::recheckPermissions,
                    onFinish = viewModel::finishOnboarding,
                    batteryUnrestricted = batteryUnrestricted,
                )
            }

            showTagRules -> {
                BackHandler { showTagRules = false }
                TagRulesScreen(
                    simpleRules = simpleTagRules,
                    regexRules = regexTagRules,
                    players = players,
                    onBack = { showTagRules = false },
                    onSaveSimpleRule = viewModel::saveSimpleTagRule,
                onToggleSimpleRule = viewModel::toggleSimpleTagRule,
                onDeleteSimpleRule = viewModel::deleteSimpleTagRule,
                onSaveRegexRule = { existingId, name, pattern, replacement, track, artist, album, cs, pkg, enabled ->
                    viewModel.saveRegexTagRule(
                        existingId = existingId,
                        name = name,
                        pattern = pattern,
                        replacement = replacement,
                        applyToTrack = track,
                        applyToArtist = artist,
                        applyToAlbum = album,
                        caseSensitive = cs,
                        packageFilter = pkg,
                        enabled = enabled,
                    )
                },
                onSaveRegexRuleExtended = { existingId, name, pattern, replacement, track, artist, album, albumArtist, extractMode, extractSourceField, blockAction, cs, pkg, enabled, fetchAlbum ->
                    viewModel.saveRegexTagRule(
                        existingId = existingId,
                        name = name,
                        pattern = pattern,
                        replacement = replacement,
                        applyToTrack = track,
                        applyToArtist = artist,
                        applyToAlbum = album,
                        caseSensitive = cs,
                        packageFilter = pkg,
                        enabled = enabled,
                        applyToAlbumArtist = albumArtist,
                        extractMode = extractMode,
                        extractSourceField = extractSourceField,
                        blockAction = blockAction,
                        fetchAlbum = fetchAlbum,
                    )
                },
                onToggleRegexRule = viewModel::toggleRegexTagRule,
                onDeleteRegexRule = viewModel::deleteRegexTagRule,
                onMoveRegexRule = viewModel::moveRegexTagRule,
                onExportJson = { exportRulesLauncher.launch("fediscrobble-tag-rules.json") },
                onImportJson = { importRulesLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                onSyncWithServer = viewModel::syncEditRulesWithServer,
                extractFirstArtistPackages = settings.extractFirstArtistPackages,
                firstArtistExceptions = firstArtistExceptions,
                onToggleFirstArtistPackage = viewModel::setExtractFirstArtistPackageEnabled,
                onAddFirstArtistException = viewModel::addFirstArtistException,
                onDeleteFirstArtistException = viewModel::deleteFirstArtistException,
            )
        }

        showBlocklist -> {
            BackHandler { showBlocklist = false }
            BlocklistScreen(
                entries = blocklistEntries,
                players = players,
                defaultAction = settings.blocklistDefaultAction,
                onBack = { showBlocklist = false },
                onDefaultActionChanged = viewModel::setBlocklistDefaultAction,
                onAddEntry = viewModel::addBlocklistEntry,
                onToggleEntry = viewModel::toggleBlocklistEntry,
                onChangeEntryAction = viewModel::updateBlocklistEntryAction,
                onDeleteEntry = viewModel::deleteBlocklistEntry,
            )
        }

        showLocalLogBackup -> {
            BackHandler { showLocalLogBackup = false }
            LocalLogBackupScreen(
                localLogEnabled = settings.localLogEnabled,
                localLogCount = localLogCount,
                recentLogEntries = localLogEntries,
                onBack = { showLocalLogBackup = false },
                onToggleLocalLog = viewModel::setLocalLogEnabled,
                onExportCsv = { exportCsvLauncher.launch("fediscrobble-log.csv") },
                onExportJsonl = { exportJsonlLauncher.launch("fediscrobble-log.jsonl") },
                onClearLocalLog = viewModel::clearLocalLog,
                onExportFullBackup = { exportBackupLauncher.launch("fediscrobble-backup.json") },
                onImportFullBackup = { importBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
            )
        }

        showMusicRecognition -> {
            BackHandler { showMusicRecognition = false }
            MusicRecognitionSettingsScreen(
                settings = settings,
                onBack = { showMusicRecognition = false },
                onToggleRecognitionScrobbling = viewModel::setRecognitionScrobblingEnabled,
                onToggleRecognitionPackage = viewModel::setRecognitionPackageEnabled,
                onRecognitionCooldownChanged = viewModel::setRecognitionCooldownMinutes,
            )
        }

        showOfflineQueueSystem -> {
            BackHandler { showOfflineQueueSystem = false }
            OfflineQueueSystemScreen(
                pendingCount = pendingCount,
                failedCount = failedCount,
                listenerGranted = listenerGranted,
                listenerBound = diagnostics.listenerBound,
                batteryUnrestricted = batteryUnrestricted,
                onBack = { showOfflineQueueSystem = false },
                onOpenPendingQueue = { showPendingQueueSheet = true },
                onSyncNow = viewModel::syncNow,
                onRetryFailed = viewModel::retryAllFailed,
                onClearFailed = viewModel::clearFailedQueue,
                onRequestRebind = viewModel::requestListenerRebind,
                pendingLoveCount = pendingLoveCount,
            )
        }

        showAutomation -> {
            BackHandler { showAutomation = false }
            AutomationSettingsScreen(
                settings = settings,
                automationSecretPreview = automationSecretPreview,
                onBack = { showAutomation = false },
                onToggleAutomationEnabled = viewModel::setAutomationIntentsEnabled,
                onToggleAutomationRequireSecret = viewModel::setAutomationRequireSecret,
                onRotateAutomationSecret = viewModel::rotateAutomationSecret,
                onClearAutomationSecret = viewModel::clearAutomationSecret,
                onAutomationSecretCopied = { viewModel.emitFeedback("Automation secret copied to clipboard") },
            )
        }

        showNetworkProxy -> {
            BackHandler { showNetworkProxy = false }
            NetworkProxySettingsScreen(
                settings = settings,
                proxyUsernamePreview = proxyUsernamePreview,
                proxyHasPassword = proxyHasPassword,
                proxyTestStatus = proxyTestStatus,
                onBack = { showNetworkProxy = false },
                onSaveProxySettings = viewModel::saveProxySettings,
                onClearProxyCredentials = viewModel::clearProxyCredentials,
                onTestProxyConnection = viewModel::testProxyConnection,
            )
        }

        showCollage -> {
            BackHandler { showCollage = false }
            CollageScreen(
                state = collageState,
                onBack = { showCollage = false },
                onGenerate = { spec -> viewModel.generateCollage(spec) },
                onShareError = { msg -> viewModel.emitFeedback(msg, FeedbackSeverity.ERROR) },
                onRefresh = { viewModel.generateCollage(collageState.spec, forceRefresh = true) },
                instanceDomain = settings.instanceDomain,
                onPostToFediverse = viewModel::postCollageToFediverse,
                onAltTextCopied = { viewModel.emitFeedback("Collage alt text copied to clipboard") },
            )
        }

        showHistory -> {
            BackHandler { showHistory = false }
            HistoryScreen(
                state = historyState,
                onBack = { showHistory = false },
                onLoadInitial = viewModel::loadHistoryInitial,
                onLoadMore = viewModel::loadMoreHistory,
                onQueryChanged = viewModel::setHistoryFilterQuery,
                onJumpToDateUtcMillis = viewModel::jumpHistoryToDateUtcMillis,
                onJumpToMonth = viewModel::jumpHistoryToMonth,
                onClearDateFilter = viewModel::clearHistoryDateFilter,
                onOpenInfo = { item ->
                    viewModel.openEntityInfo(
                        EntityLookupTarget(
                            entityType = "track",
                            artist = item.artist,
                            album = item.album,
                            track = item.track,
                            albumArtist = item.albumArtist,
                        )
                    )
                },
                onToggleLove = viewModel::toggleHistorySpinLove,
                onEditSpin = viewModel::editHistorySpin,
                onEditSpinExtended = { item, artist, track, album, albumArtist, rememberRule, applyToMatching ->
                    viewModel.editHistorySpin(
                        item = item,
                        artist = artist,
                        track = track,
                        album = album,
                        albumArtist = albumArtist,
                        rememberRule = rememberRule,
                        applyToMatching = applyToMatching,
                    )
                },
                onShareSpin = { item ->
                    viewModel.shareRecentSpin(item.id, comment = "", postToMastodon = false)
                },
                onDeleteSpin = viewModel::deleteHistorySpin,
                onRetry = viewModel::retryHistoryLoad,
                instanceDomain = settings.instanceDomain,
                onShareSpinWithOptions = { item, comment, postToMastodon, mastodonMode ->
                    viewModel.shareRecentSpin(item.id, comment, postToMastodon, mastodonMode)
                },
            )
        }

        showSearch -> {
            BackHandler { showSearch = false }
            SearchScreen(
                state = searchState,
                recentSearches = settings.recentSearches,
                onBack = { showSearch = false },
                onQueryChange = viewModel::updateSearchQuery,
                onScopeChange = viewModel::setSearchScope,
                onSubmitSearch = viewModel::executeSearch,
                onClearRecentSearches = viewModel::clearRecentSearches,
                onPickRandom = viewModel::pickRandom,
                onOpenEntity = viewModel::openEntityInfo,
                onOpenTag = { tag ->
                    showSearch = false
                    currentTab = MainTab.CHARTS
                    viewModel.setChartsSecondaryTab(2)
                    viewModel.selectTagForDetail(tag)
                },
                onOpenUrl = onOpenUrl,
                onOpenListener = { act ->
                    showSearch = false
                    currentTab = MainTab.FRIENDS
                    viewModel.openFriendDetail(
                        FollowingActorDto(
                            handle = act.handle,
                            displayName = act.displayName,
                            avatarUrl = act.avatarUrl,
                            uri = resolveServerUrl(settings.serverOrigin, act.url).orEmpty(),
                        )
                    )
                },
            )
        }

        showSettings -> {
            BackHandler { showSettings = false }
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
                onMinDurationChanged = viewModel::setMinDurationSeconds,
                onMaxDelayChanged = viewModel::setMaxDelaySeconds,
                onCleanYouTubeChanged = viewModel::setCleanYouTubeTags,
                onCleanSpotifySmartShuffleChanged = viewModel::setCleanSpotifySmartShuffle,
                onScrobbleSpotifyNonMusicChanged = viewModel::setScrobbleSpotifyNonMusic,
                onScrobbleRemotePlaybackChanged = viewModel::setScrobbleRemotePlayback,
                albumCacheCount = albumCacheCount,
                onToggleAutoFetchMissingAlbum = viewModel::setAutoFetchMissingAlbum,
                onSelectAlbumLookupSource = viewModel::setAlbumLookupSource,
                onClearAlbumCache = viewModel::clearAlbumCache,
                onSignOut = {
                    showSettings = false
                    showPendingQueueSheet = false
                    showReauthSheet = false
                    showFixItSheet = false
                    closeAllSettingsSubScreens()
                    showHistory = false
                    showSearch = false
                    showCollage = false
                    viewModel.signOut()
                },
                blocklistCount = blocklistEntries.size,
                localLogCount = localLogCount,
                postNotificationsGranted = postNotificationsGranted,
                onOpenBlocklist = { showBlocklist = true },
                onOpenLocalLogBackup = { showLocalLogBackup = true },
                onOpenMusicRecognition = { showMusicRecognition = true },
                onOpenOfflineQueueSystem = { showOfflineQueueSystem = true },
                onOpenAutomation = { showAutomation = true },
                onOpenNetworkProxy = { showNetworkProxy = true },
                onToggleOngoingNotification = { enable ->
                    if (!enable) {
                        viewModel.setShowOngoingNotification(false)
                    } else {
                        withNotificationPermission(
                            onDenied = { viewModel.setShowOngoingNotification(false) },
                        ) { viewModel.setShowOngoingNotification(true) }
                    }
                },
                onSelectNotificationThirdAction = viewModel::setNotificationThirdAction,
                onTogglePromptNewMediaApps = { enable ->
                    if (!enable) {
                        viewModel.setPromptNewMediaApps(false)
                    } else {
                        withNotificationPermission(
                            onDenied = { viewModel.setPromptNewMediaApps(false) },
                        ) { viewModel.setPromptNewMediaApps(true) }
                    }
                },
                onToggleSyncPlayerRating = viewModel::setSyncPlayerRatingToLove,
                onToggleSyncPlayerUnlove = viewModel::setSyncPlayerUnlove,
                onToggleSyncEditRulesToServer = viewModel::setSyncEditRulesToServer,
                onSelectThemeMode = viewModel::setThemeMode,
                onToggleDynamicColor = viewModel::setDynamicColorEnabled,
                onToggleSurfaceBlur = viewModel::setSurfaceBlurEnabled,
                onToggleDigestWeekly = { enable ->
                    if (!enable) viewModel.setDigestWeeklyEnabled(false)
                    else withNotificationPermission { viewModel.setDigestWeeklyEnabled(true) }
                },
                onToggleDigestMonthly = { enable ->
                    if (!enable) viewModel.setDigestMonthlyEnabled(false)
                    else withNotificationPermission { viewModel.setDigestMonthlyEnabled(true) }
                },
                onToggleDigestYearly = { enable ->
                    if (!enable) viewModel.setDigestYearlyEnabled(false)
                    else withNotificationPermission { viewModel.setDigestYearlyEnabled(true) }
                },
                automationSecretPreview = automationSecretPreview,
                listenerBound = diagnostics.listenerBound,
                batteryUnrestricted = batteryUnrestricted,
                onRequestRebind = viewModel::requestListenerRebind,
                onOpenReauth = { showReauthSheet = true },
                pendingLoveCount = pendingLoveCount,
            )
        }

        else -> {
            Row(modifier = Modifier.fillMaxSize()) {
                    val unreviewedPlayersCount = players.count { it.needsDecision }
                    if (useRail) {
                        NavigationRail(
                            containerColor = FediColors.Surface.copy(alpha = 0.96f),
                        ) {
                            MainTab.entries.forEach { tab ->
                                val (label, icon) = tabInfo(tab)
                                NavigationRailItem(
                                    selected = currentTab == tab,
                                    onClick = { currentTab = tab },
                                    icon = {
                                        if (tab == MainTab.PLAYERS && unreviewedPlayersCount > 0) {
                                            BadgedBox(
                                                badge = {
                                                    Badge(
                                                        containerColor = FediColors.Warm,
                                                        contentColor = FediColors.Bg,
                                                    ) {
                                                        Text(unreviewedPlayersCount.toString())
                                                    }
                                                }
                                            ) {
                                                Icon(icon, contentDescription = null)
                                            }
                                        } else {
                                            Icon(icon, contentDescription = null)
                                        }
                                    },
                                    label = { Text(label) },
                                    colors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = FediColors.Accent,
                                        selectedTextColor = FediColors.Accent,
                                        indicatorColor = FediColors.Accent.copy(alpha = 0.14f),
                                        unselectedIconColor = FediColors.Muted,
                                        unselectedTextColor = FediColors.Muted,
                                    ),
                                )
                            }
                        }
                    }

                    Scaffold(
                        containerColor = Color.Transparent,
                        contentWindowInsets = WindowInsets.safeDrawing,
                        topBar = {
                            TopAppBar(
                                title = {
                                    when (currentTab) {
                                        MainTab.TURNTABLE -> Row(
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
                                        MainTab.CHARTS -> Text("Charts", style = MaterialTheme.typography.titleLarge)
                                        MainTab.FRIENDS -> Text("Friends", style = MaterialTheme.typography.titleLarge)
                                        MainTab.PLAYERS -> Text("Players", style = MaterialTheme.typography.titleLarge)
                                    }
                                },
                                actions = {
                                    IconButton(
                                        onClick = { showSearch = true },
                                        modifier = Modifier.size(48.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Search,
                                            contentDescription = "Search",
                                            tint = FediColors.Muted,
                                        )
                                    }
                                    IconButton(
                                        onClick = { showSettings = true },
                                        modifier = Modifier.size(48.dp),
                                    ) {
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
                            if (!useRail) {
                                Column {
                                    HorizontalDivider(color = FediColors.Line)
                                    NavigationBar(
                                        containerColor = FediColors.Surface.copy(alpha = 0.96f),
                                        tonalElevation = 0.dp,
                                    ) {
                                        MainTab.entries.forEach { tab ->
                                            val (label, icon) = tabInfo(tab)
                                            NavigationBarItem(
                                                selected = currentTab == tab,
                                                onClick = { currentTab = tab },
                                                icon = {
                                                    if (tab == MainTab.PLAYERS && unreviewedPlayersCount > 0) {
                                                        BadgedBox(
                                                            badge = {
                                                                Badge(
                                                                    containerColor = FediColors.Warm,
                                                                    contentColor = FediColors.Bg,
                                                                ) {
                                                                    Text(unreviewedPlayersCount.toString())
                                                                }
                                                            }
                                                        ) {
                                                            Icon(icon, contentDescription = null)
                                                        }
                                                    } else {
                                                        Icon(icon, contentDescription = null)
                                                    }
                                                },
                                                label = { Text(label, maxLines = 1) },
                                                colors = fediNavItemColors(),
                                            )
                                        }
                                    }
                                }
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) { innerPadding ->
                        when (currentTab) {
                            MainTab.TURNTABLE -> TurntableScreen(
                                settings = settings,
                                uiState = uiState,
                                activeTrack = activeTrack,
                                recentSpins = recentSpins,
                                pendingCount = pendingCount,
                                failedCount = failedCount,
                                pendingLoveCount = pendingLoveCount,
                                pendingLoveKeys = pendingLoveKeys,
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
                                onOpenReauth = { showReauthSheet = true },
                                onBlockTarget = { kind, artist, track, album, pkg, action ->
                                    viewModel.addBlocklistEntry(kind, artist, track, album, pkg, action)
                                },
                                pendingNotificationEdit = pendingNotifEdit,
                                onConsumeNotificationEdit = viewModel::clearNotificationEditRequest,
                                pendingNotificationBlock = pendingNotifBlock,
                                onConsumeNotificationBlock = viewModel::clearNotificationBlockRequest,
                                pendingNotificationShare = pendingNotifShare,
                                onConsumeNotificationShare = viewModel::clearNotificationShareRequest,
                                onShowStaleTrackNotice = { msg -> viewModel.emitFeedback(msg) },
                                onOpenHistory = { showHistory = true },
                                onOpenEntityInfo = viewModel::openEntityInfo,
                                diagnostics = diagnostics,
                                batteryUnrestricted = batteryUnrestricted,
                                onRequestRebind = viewModel::requestListenerRebind,
                                onOpenUrl = onOpenUrl,
                                onOpenFixItSheet = { showFixItSheet = true },
                                listState = turntableListState,
                                modifier = Modifier.padding(innerPadding),
                            )

                            MainTab.CHARTS -> ChartsScreen(
                                state = chartsState,
                                onSelectSecondaryTab = viewModel::setChartsSecondaryTab,
                                onSelectPeriod = viewModel::setChartsPeriod,
                                onSelectCategory = viewModel::setChartsCategory,
                                onLoadPage = viewModel::loadChartsPage,
                                onSelectReportPeriod = viewModel::loadReport,
                                onOpenCollage = { showCollage = true },
                                onOpenEntity = viewModel::openEntityInfo,
                                onSelectTag = viewModel::selectTagForDetail,
                                onClearSelectedTag = viewModel::clearSelectedTag,
                                onRefreshCurrent = viewModel::refreshActiveChartsTab,
                                listState = chartsListState,
                                modifier = Modifier.padding(innerPadding),
                            )

                            MainTab.FRIENDS -> FriendsScreen(
                                state = friendsState,
                                serverOrigin = settings.serverOrigin,
                                onRefresh = viewModel::loadFriends,
                                onOpenFriend = viewModel::openFriendDetail,
                                onCloseFriend = viewModel::closeFriendDetail,
                                onCompareTaste = viewModel::compareTasteWith,
                                onOpenEntity = viewModel::openEntityInfo,
                                onOpenUrl = onOpenUrl,
                                onRetryFriendCharts = viewModel::retryFriendCharts,
                                onFollowActor = viewModel::followActor,
                                onUnfollowActor = viewModel::unfollowActor,
                                onApproveFollowRequest = viewModel::approveFollowRequest,
                                onRejectFollowRequest = viewModel::rejectFollowRequest,
                                listState = friendsListState,
                                modifier = Modifier.padding(innerPadding),
                            )

                            MainTab.PLAYERS -> PlayersScreen(
                                players = players,
                                diagnostics = diagnostics,
                                listenerGranted = listenerGranted,
                                onTogglePlayer = viewModel::togglePlayerEnabled,
                                batteryUnrestricted = batteryUnrestricted,
                                onRequestRebind = viewModel::requestListenerRebind,
                                listState = playersListState,
                                modifier = Modifier.padding(innerPadding),
                            )
                        }
                    }
                }
            }
        }

        val feedbackBottomOffset = when {
            inOnboarding -> 16.dp
            showBlocklist || showTagRules -> 84.dp
            showLocalLogBackup || showMusicRecognition || showOfflineQueueSystem || showAutomation || showNetworkProxy || showCollage || showHistory || showSearch || showSettings -> 16.dp
            !useRail -> 92.dp
            else -> 16.dp
        }

        if (
            shouldShowFloatingFeedbackOverlay(
                entityInfoOpen = entityInfoState.target != null,
                showPendingQueueSheet = showPendingQueueSheet,
                showReauthSheet = showReauthSheet,
                showFixItSheet = showFixItSheet,
            )
        ) {
            FloatingFeedbackOverlay(
                event = activeFeedback,
                onDismiss = viewModel::clearFeedback,
                bottomOffset = feedbackBottomOffset,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }

    if (entityInfoState.target != null) {
        EntityInfoSheet(
            state = entityInfoState,
            onDismiss = {
                viewModel.closeEntityInfo()
                viewModel.clearFeedback()
            },
            onNavigateEntity = viewModel::openEntityInfo,
            onAddTags = viewModel::addPersonalTags,
            onRemoveTag = viewModel::removePersonalTag,
            onToggleTrackLove = viewModel::toggleTrackLoveFromInfo,
            onSetObsession = viewModel::setObsessionFromInfo,
            onClearObsession = viewModel::clearObsessionFromInfo,
            onOpenUrl = onOpenUrl,
            onClearPlayerError = viewModel::clearEntityPlayerError,
            feedback = activeFeedback,
            onDismissFeedback = viewModel::clearFeedback,
        )
    }

    if (showPendingQueueSheet) {
        PendingQueueSheet(
            items = pendingScrobbles,
            onDismiss = {
                showPendingQueueSheet = false
                viewModel.clearFeedback()
            },
            onSyncNow = viewModel::syncNow,
            onRetryAll = viewModel::retryAllFailed,
            onRetryItem = viewModel::retryPendingItem,
            onEditAndRetry = viewModel::editAndRetryPendingItem,
            onDeleteItem = viewModel::deletePendingItem,
            feedback = activeFeedback,
            onDismissFeedback = viewModel::clearFeedback,
            pendingLoves = pendingLoves,
            onRetryLove = viewModel::retryPendingLove,
            onDeleteLove = viewModel::deletePendingLove,
        )
    }

    if (showReauthSheet) {
        ReauthSheet(
            settings = settings,
            uiState = uiState,
            pendingCount = pendingCount,
            onDismiss = {
                showReauthSheet = false
                viewModel.clearFeedback()
            },
            onSignInWithFediverse = viewModel::startOneTapSignIn,
            onConnectToken = viewModel::connectWithManualToken,
            feedback = activeFeedback,
            onDismissFeedback = viewModel::clearFeedback,
            pendingLoveCount = pendingLoveCount,
        )
    }

    if (showFixItSheet) {
        ListenerFixItSheet(
            listenerGranted = listenerGranted,
            diagnostics = diagnostics,
            batteryUnrestricted = batteryUnrestricted,
            onDismiss = {
                showFixItSheet = false
                viewModel.clearFeedback()
            },
            onRequestRebind = viewModel::requestListenerRebind,
            onOpenUrl = onOpenUrl,
            feedback = activeFeedback,
            onDismissFeedback = viewModel::clearFeedback,
        )
    }

    reauthAccountMismatch?.let { mismatch ->
        AlertDialog(
            onDismissRequest = viewModel::cancelAccountSwitch,
            containerColor = FediColors.Surface,
            title = { Text("Switch account?") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "You signed in as ${mismatch.newHandle} (${mismatch.newOrigin}), but this device was connected to ${mismatch.currentHandle} (${mismatch.currentServerOrigin}).",
                        color = FediColors.Ink,
                    )
                    val mismatchSummary = buildString {
                        if (mismatch.pendingCount > 0) {
                            append("${mismatch.pendingCount} offline scrobble${if (mismatch.pendingCount == 1) "" else "s"}")
                        }
                        if (mismatch.pendingLoveCount > 0) {
                            if (mismatch.pendingCount > 0) append(" and ")
                            append("${mismatch.pendingLoveCount} queued love${if (mismatch.pendingLoveCount == 1) "" else "s"}")
                        }
                        val singular = mismatch.pendingCount + mismatch.pendingLoveCount == 1
                        append(if (singular) " is still queued." else " are still queued.")
                        append(" Choose whether to discard them or sync them to the new account.")
                    }
                    Text(
                        text = mismatchSummary,
                        color = FediColors.Muted,
                    )
                    OutlinedButton(
                        onClick = {
                            showReauthSheet = false
                            viewModel.confirmAccountSwitchKeepQueue()
                        },
                        shape = FediColors.ControlShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                    ) {
                        Text("Sync queue to new account")
                    }
                    Button(
                        onClick = {
                            showReauthSheet = false
                            viewModel.confirmAccountSwitchDiscardQueue()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = FediColors.Danger,
                            contentColor = FediColors.OnDanger,
                        ),
                        shape = FediColors.ControlShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                    ) {
                        Text("Discard queue & switch")
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = viewModel::cancelAccountSwitch,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Cancel")
                }
            },
        )
    }

    pendingBackupImportJson?.let { rawJson ->
        AlertDialog(
            onDismissRequest = { pendingBackupImportJson = null },
            containerColor = FediColors.Surface,
            title = { Text("Restore backup") },
            text = {
                Text(
                    text = "Merge imported rules and blocklist entries with your current setup, or replace existing local rules?",
                    color = FediColors.Muted,
                )
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            viewModel.importFullBackupJson(rawJson, replaceExisting = true)
                            pendingBackupImportJson = null
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text("Replace")
                    }
                    Button(
                        onClick = {
                            viewModel.importFullBackupJson(rawJson, replaceExisting = false)
                            pendingBackupImportJson = null
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = FediColors.Accent,
                            contentColor = FediColors.AccentInk,
                        ),
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text("Merge")
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingBackupImportJson = null },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Cancel")
                }
            },
        )
    }
}

private fun tabInfo(tab: MainTab) = when (tab) {
    MainTab.TURNTABLE -> "Turntable" to Icons.Rounded.Album
    MainTab.CHARTS -> "Charts" to Icons.Rounded.BarChart
    MainTab.FRIENDS -> "Friends" to Icons.Rounded.Group
    MainTab.PLAYERS -> "Players" to Icons.Rounded.LibraryMusic
}

@Composable
private fun fediNavItemColors() = NavigationBarItemDefaults.colors(
    selectedIconColor = FediColors.Accent,
    selectedTextColor = FediColors.Accent,
    indicatorColor = FediColors.Accent.copy(alpha = 0.14f),
    unselectedIconColor = FediColors.Muted,
    unselectedTextColor = FediColors.Muted,
)

internal fun shouldShowFloatingFeedbackOverlay(
    entityInfoOpen: Boolean,
    showPendingQueueSheet: Boolean,
    showReauthSheet: Boolean,
    showFixItSheet: Boolean,
): Boolean = !entityInfoOpen && !showPendingQueueSheet && !showReauthSheet && !showFixItSheet
