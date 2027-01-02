package app.fediscrobble.android.ui

import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import app.fediscrobble.android.AppContainer
import app.fediscrobble.android.auth.AuthCallbackResult
import app.fediscrobble.android.auth.PkceHelper
import app.fediscrobble.android.data.AppSettings
import app.fediscrobble.android.data.SettingsRepository
import app.fediscrobble.android.data.backup.AppBackupCodec
import app.fediscrobble.android.data.backup.LocalLogExporter
import app.fediscrobble.android.data.local.AlbumCacheEntity
import app.fediscrobble.android.data.local.BlocklistEntryEntity
import app.fediscrobble.android.data.local.CachedSpinEntity
import app.fediscrobble.android.data.local.FirstArtistExceptionEntity
import app.fediscrobble.android.data.local.LocalScrobbleLogEntity
import app.fediscrobble.android.data.local.PendingLoveEntity
import app.fediscrobble.android.data.local.PendingScrobbleEntity
import app.fediscrobble.android.data.local.PlayerRuleEntity
import app.fediscrobble.android.data.local.RegexTagRuleEntity
import app.fediscrobble.android.data.local.SimpleTagRuleEntity
import app.fediscrobble.android.data.remote.ApiException
import app.fediscrobble.android.data.remote.EntityInfoDto
import app.fediscrobble.android.data.remote.FollowingActorDto
import app.fediscrobble.android.data.remote.FriendsFeedResponse
import app.fediscrobble.android.data.remote.MobileListenDto
import app.fediscrobble.android.data.remote.NeighborsResponse
import app.fediscrobble.android.data.remote.ObsessionDto
import app.fediscrobble.android.data.remote.ProxyClientFactory
import app.fediscrobble.android.data.remote.ProxyValidationResult
import app.fediscrobble.android.data.remote.UpsertRemoteEditRuleRequest
import app.fediscrobble.android.scrobble.ActiveTrackUiState
import app.fediscrobble.android.scrobble.BlocklistEngine
import app.fediscrobble.android.scrobble.DigestSchedulePlanner
import app.fediscrobble.android.scrobble.FirstArtistExtractor
import app.fediscrobble.android.scrobble.ListenerDiagnostics
import app.fediscrobble.android.scrobble.ListenerStateBus
import app.fediscrobble.android.scrobble.LoveSyncResult
import app.fediscrobble.android.scrobble.PlayerCatalog
import app.fediscrobble.android.scrobble.RegexValidationResult
import app.fediscrobble.android.scrobble.TagRuleEngine
import app.fediscrobble.android.scrobble.TagRulesCodec
import app.fediscrobble.android.scrobble.TrackLoveKey
import app.fediscrobble.android.ui.collage.CollageGenerator
import app.fediscrobble.android.ui.collage.CollageSpec
import app.fediscrobble.android.ui.collage.CollageTileData
import app.fediscrobble.android.ui.screens.ChartsUiState
import app.fediscrobble.android.ui.screens.CollageUiState
import app.fediscrobble.android.ui.screens.EntityInfoUiState
import app.fediscrobble.android.ui.screens.EntityLookupTarget
import app.fediscrobble.android.ui.screens.FriendsUiState
import app.fediscrobble.android.ui.screens.HistoryUiState
import app.fediscrobble.android.ui.screens.SearchUiState
import app.fediscrobble.android.ui.screens.utcDatePickerMillisToLocalDate
import app.fediscrobble.android.ui.widget.WidgetRefreshWorker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.atomic.AtomicLong

data class DiscoveredPlayerUi(
    val packageName: String,
    val appName: String,
    val enabled: Boolean,
    val icon: Drawable?,
    val isActiveNow: Boolean,
    val needsDecision: Boolean = false,
)

data class TurntableUiState(
    val refreshing: Boolean = false,
    val authBusy: Boolean = false,
    val nowPlayingCoverUrl: String? = null,
    val nowPlayingLoved: Boolean = false,
    val activeObsession: ObsessionDto? = null,
)

data class NotificationEditRequest(
    val artist: String,
    val track: String,
    val album: String,
    val packageName: String,
    val scrobbled: Boolean,
    val committedScrobbleId: String?,
)

data class NotificationBlockRequest(
    val artist: String,
    val track: String,
    val album: String,
    val packageName: String,
)

data class NotificationShareRequest(
    val artist: String,
    val track: String,
    val album: String,
    val packageName: String,
    val scrobbled: Boolean,
    val committedScrobbleId: String?,
)

data class ReauthAccountMismatch(
    val currentHandle: String,
    val currentServerOrigin: String,
    val newHandle: String,
    val newOrigin: String,
    val pendingCount: Int,
    val pendingLoveCount: Int = 0,
)

private class PendingAccountSwitch(
    val newOrigin: String,
    val newUsername: String,
    val newHandle: String,
    val newDisplayName: String,
    val newAvatarUrl: String?,
    val newProfileUrl: String,
    val newInstanceDomain: String,
    val newDefaultVisibility: String,
    val newRequireFollowApproval: Boolean,
    val newTotalScrobbles: Int?,
    val newToken: String,
    val isPkceToken: Boolean,
    val recentSpins: List<CachedSpinEntity>?,
) {
    override fun toString(): String =
        "PendingAccountSwitch(origin=$newOrigin, handle=$newHandle, token=[REDACTED])"
}

class MainViewModel(
    private val container: AppContainer,
    private val isNotificationAccessGranted: () -> Boolean = {
        ListenerStateBus.isNotificationAccessGranted(container.appContext)
    },
    private val isBatteryUnrestrictedProvider: () -> Boolean = {
        ListenerStateBus.isBatteryOptimizationIgnored(container.appContext)
    },
    private val requestRebindAction: () -> Boolean = {
        ListenerStateBus.requestListenerRebind(container.appContext)
    },
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) : ViewModel() {

    val settings: StateFlow<AppSettings> = container.settingsRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    val activeTrack: StateFlow<ActiveTrackUiState?> = container.tracker.activeState

    val recentSpins: StateFlow<List<CachedSpinEntity>> = container.database.cachedSpinDao()
        .observeAll()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val pendingCount: StateFlow<Int> = container.database.pendingScrobbleDao()
        .observeCount()
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    val pendingLoves: StateFlow<List<PendingLoveEntity>> = container.database.pendingLoveDao()
        .observeAll()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val pendingLoveCount: StateFlow<Int> = container.database.pendingLoveDao()
        .observeCount()
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    val pendingLoveKeys: StateFlow<Set<TrackLoveKey>> = pendingLoves
        .map { rows ->
            rows.map { TrackLoveKey(it.normalizedArtist, it.normalizedTrack) }.toSet()
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    val failedCount: StateFlow<Int> = combine(
        container.database.pendingScrobbleDao().observeFailedCount(),
        container.database.pendingLoveDao().observeFailedCount(),
    ) { failedScrobbles, failedLoves ->
        failedScrobbles + failedLoves
    }.stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    val pendingScrobbles: StateFlow<List<PendingScrobbleEntity>> = container.database.pendingScrobbleDao()
        .observeAll()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val simpleTagRules: StateFlow<List<SimpleTagRuleEntity>> = container.database.simpleTagRuleDao()
        .observeAll()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val regexTagRules: StateFlow<List<RegexTagRuleEntity>> = container.database.regexTagRuleDao()
        .observeAll()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val firstArtistExceptions: StateFlow<List<FirstArtistExceptionEntity>> =
        container.database.firstArtistExceptionDao()
            .observeAll()
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val blocklistEntries: StateFlow<List<BlocklistEntryEntity>> = container.database.blocklistDao()
        .observeAll()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val localLogEntries: StateFlow<List<LocalScrobbleLogEntity>> = container.database.localScrobbleLogDao()
        .observeRecent(200)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val localLogCount: StateFlow<Int> = container.database.localScrobbleLogDao()
        .observeCount()
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    val albumCacheCount: StateFlow<Int> = container.database.albumCacheDao()
        .observeCount()
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    val diagnostics: StateFlow<ListenerDiagnostics> = ListenerStateBus.diagnostics

    private val _uiState = MutableStateFlow(TurntableUiState())
    val uiState: StateFlow<TurntableUiState> = _uiState.asStateFlow()

    private val _players = MutableStateFlow<List<DiscoveredPlayerUi>>(emptyList())
    val players: StateFlow<List<DiscoveredPlayerUi>> = _players.asStateFlow()

    private val _listenerGranted = MutableStateFlow(isNotificationAccessGranted())
    val listenerGranted: StateFlow<Boolean> = _listenerGranted.asStateFlow()

    private val _batteryUnrestricted = MutableStateFlow(isBatteryUnrestrictedProvider())
    val batteryUnrestricted: StateFlow<Boolean> = _batteryUnrestricted.asStateFlow()

    private var lastAutoRebindAtMs: Long? = null

    private val _launchBrowserEvents = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val launchBrowserEvents: SharedFlow<String> = _launchBrowserEvents.asSharedFlow()

    private val nextFeedbackId = AtomicLong(0L)
    private val _activeFeedback = MutableStateFlow<FeedbackEvent?>(null)
    val activeFeedback: StateFlow<FeedbackEvent?> = _activeFeedback.asStateFlow()

    private val _reauthCompletedEvents = Channel<Unit>(Channel.BUFFERED)
    val reauthCompletedEvents = _reauthCompletedEvents.receiveAsFlow()

    private val _reauthAccountMismatch = MutableStateFlow<ReauthAccountMismatch?>(null)
    val reauthAccountMismatch: StateFlow<ReauthAccountMismatch?> = _reauthAccountMismatch.asStateFlow()

    @Volatile
    private var pendingAccountSwitch: PendingAccountSwitch? = null

    @Volatile
    private var sessionGeneration: Long = 0L

    private val _notificationEditRequest = MutableStateFlow<NotificationEditRequest?>(null)
    val notificationEditRequest: StateFlow<NotificationEditRequest?> = _notificationEditRequest.asStateFlow()

    private val _notificationBlockRequest = MutableStateFlow<NotificationBlockRequest?>(null)
    val notificationBlockRequest: StateFlow<NotificationBlockRequest?> = _notificationBlockRequest.asStateFlow()

    private val _notificationShareRequest = MutableStateFlow<NotificationShareRequest?>(null)
    val notificationShareRequest: StateFlow<NotificationShareRequest?> = _notificationShareRequest.asStateFlow()

    // Wave 2 UI States
    private val _entityInfoState = MutableStateFlow(EntityInfoUiState())
    val entityInfoState: StateFlow<EntityInfoUiState> = _entityInfoState.asStateFlow()

    private val _historyState = MutableStateFlow(HistoryUiState())
    val historyState: StateFlow<HistoryUiState> = _historyState.asStateFlow()

    private val _searchState = MutableStateFlow(SearchUiState())
    val searchState: StateFlow<SearchUiState> = _searchState.asStateFlow()

    private val _chartsState = MutableStateFlow(ChartsUiState())
    val chartsState: StateFlow<ChartsUiState> = _chartsState.asStateFlow()

    private val _friendsState = MutableStateFlow(FriendsUiState())
    val friendsState: StateFlow<FriendsUiState> = _friendsState.asStateFlow()

    private enum class AsyncReadSlot {
        SEARCH,
        RANDOM_PICK,
        ENTITY_INFO,
        FRIENDS_FEED,
        FRIEND_CHARTS,
        TASTE_COMPARE,
    }

    private data class EntityInfoLoadResult(
        val info: EntityInfoDto,
        val personalTags: List<String>,
        val tagVisibility: String,
        val activeObsession: ObsessionDto?,
    )

    private data class FriendsFeedLoadResult(
        val feed: FriendsFeedResponse,
        val neighbors: NeighborsResponse?,
    )

    private val latestWinsRunner = LatestWinsRunner<AsyncReadSlot>(viewModelScope)

    private val _collageState = MutableStateFlow(CollageUiState())
    val collageState: StateFlow<CollageUiState> = _collageState.asStateFlow()

    private data class CollageDataKey(
        val category: String,
        val period: String,
        val gridSize: Int,
        val tileSizePx: Int,
        val serverOrigin: String,
        val handle: String,
    )

    private var collageJob: Job? = null
    private var historySearchJob: Job? = null
    private var collageGeneration: Long = 0L
    private var chartsJob: Job? = null
    private var chartsGeneration: Long = 0L
    private var activityJob: Job? = null
    private var activityGeneration: Long = 0L
    private var reportJob: Job? = null
    private var reportGeneration: Long = 0L
    private var tagCloudJob: Job? = null
    private var tagCloudGeneration: Long = 0L
    private var tagDetailJob: Job? = null
    private var tagDetailGeneration: Long = 0L
    private var historyJob: Job? = null
    private var historyGeneration: Long = 0L
    private var historyLoadMoreJob: Job? = null
    private var historyLoadMoreGeneration: Long = 0L
    private var cachedCollageKey: CollageDataKey? = null
    private var cachedCollageTiles: List<CollageTileData>? = null
    private var cachedCollageBitmaps: Map<String, Bitmap>? = null

    private val _automationSecretPreview = MutableStateFlow<String?>(null)
    val automationSecretPreview: StateFlow<String?> = _automationSecretPreview.asStateFlow()

    private val _proxyUsernamePreview = MutableStateFlow("")
    val proxyUsernamePreview: StateFlow<String> = _proxyUsernamePreview.asStateFlow()

    private val _proxyHasPassword = MutableStateFlow(false)
    val proxyHasPassword: StateFlow<Boolean> = _proxyHasPassword.asStateFlow()

    private val _proxyTestStatus = MutableStateFlow<String?>(null)
    val proxyTestStatus: StateFlow<String?> = _proxyTestStatus.asStateFlow()

    init {
        observePlayers()
        viewModelScope.launch {
            container.nowPlayingLoved.collect { loved ->
                _uiState.value = _uiState.value.copy(nowPlayingLoved = loved)
            }
        }
        viewModelScope.launch {
            _automationSecretPreview.value = container.tokenStore.getAutomationSecret()
            _proxyUsernamePreview.value = container.tokenStore.getProxyUsername().orEmpty()
            _proxyHasPassword.value = !container.tokenStore.getProxyPassword().isNullOrEmpty()
        }
        viewModelScope.launch {
            val current = container.settingsRepository.current()
            if (current.isConnected && container.tokenStore.getToken() != null) {
                refreshHome()
                container.enqueueSync()
            }
        }
    }

    fun recheckPermissions() {
        val granted = isNotificationAccessGranted()
        _listenerGranted.value = granted
        _batteryUnrestricted.value = isBatteryUnrestrictedProvider()
        if (granted && !diagnostics.value.listenerBound) {
            val now = clockMs()
            val last = lastAutoRebindAtMs
            if (last == null || now - last >= AUTO_REBIND_COOLDOWN_MS) {
                lastAutoRebindAtMs = now
                requestRebindAction()
            }
        }
    }

    fun requestListenerRebind() {
        lastAutoRebindAtMs = clockMs()
        val requested = requestRebindAction()
        if (requested) {
            emitFeedback("Requested Android to reconnect the playback listener.")
        } else {
            emitFeedback(
                message = "Could not reconnect listener automatically. Open Notification Access settings to toggle it.",
                severity = FeedbackSeverity.ERROR,
            )
        }
    }

    companion object {
        internal const val AUTO_REBIND_COOLDOWN_MS = 30_000L
    }

    fun clearFeedback() {
        _activeFeedback.value = null
    }

    fun dismissFeedback(id: Long? = null) {
        if (id == null || _activeFeedback.value?.id == id) {
            _activeFeedback.value = null
        }
    }

    fun emitFeedback(
        message: String,
        severity: FeedbackSeverity = FeedbackSeverity.INFO,
        dismissLabel: String = "OK",
        actionLabel: String? = null,
        onAction: (() -> Unit)? = null,
    ) {
        if (message.isBlank()) return
        _activeFeedback.value = FeedbackEvent(
            id = nextFeedbackId.incrementAndGet(),
            message = message,
            severity = severity,
            dismissLabel = dismissLabel,
            actionLabel = actionLabel,
            onAction = onAction,
        )
    }

    fun requestNotificationEdit(request: NotificationEditRequest) {
        _notificationEditRequest.value = request
    }

    fun clearNotificationEditRequest() {
        _notificationEditRequest.value = null
    }

    fun requestNotificationBlock(request: NotificationBlockRequest) {
        _notificationBlockRequest.value = request
    }

    fun clearNotificationBlockRequest() {
        _notificationBlockRequest.value = null
    }

    fun requestNotificationShare(request: NotificationShareRequest) {
        _notificationShareRequest.value = request
    }

    fun clearNotificationShareRequest() {
        _notificationShareRequest.value = null
    }

    fun startOneTapSignIn(serverInput: String, handleInput: String) {
        if (_uiState.value.authBusy) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(authBusy = true)
            clearFeedback()
            try {
                container.api.discoverServer(serverInput)
                val normalizedOrigin = container.api.normalizeServerOrigin(serverInput)
                val pkce = PkceHelper.startSession(normalizedOrigin)
                container.tokenStore.savePendingPkceVerifier(pkce.verifier)
                container.settingsRepository.savePendingPkceStateOnly(
                    origin = normalizedOrigin,
                    state = pkce.state,
                )
                val url = PkceHelper.buildAuthorizationUrl(pkce, handleInput)
                _launchBrowserEvents.emit(url)
            } catch (err: Exception) {
                emitFeedback(
                    message = err.message ?: "Could not reach FediScrobble server.",
                    severity = FeedbackSeverity.ERROR,
                )
            } finally {
                _uiState.value = _uiState.value.copy(authBusy = false)
            }
        }
    }

    fun handleAuthCallbackUri(uriString: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(authBusy = true)
            clearFeedback()
            try {
                val cur = container.settingsRepository.current()
                val verifier = container.tokenStore.getPendingPkceVerifier() ?: cur.pendingPkceVerifier
                val expectedState = cur.pendingPkceState
                val origin = cur.pendingAuthOrigin

                if (verifier.isNullOrBlank() || expectedState.isNullOrBlank() || origin.isNullOrBlank()) {
                    emitFeedback(
                        message = "Sign-in session expired — please tap Sign in again.",
                        severity = FeedbackSeverity.ERROR,
                    )
                    return@launch
                }

                when (val parsed = PkceHelper.parseCallbackUri(uriString, expectedState)) {
                    is AuthCallbackResult.Failure -> {
                        container.tokenStore.clearPendingPkceVerifier()
                        container.settingsRepository.clearPendingPkce()
                        emitFeedback(
                            message = parsed.reason,
                            severity = FeedbackSeverity.ERROR,
                        )
                    }
                    is AuthCallbackResult.Success -> {
                        val deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim().ifBlank { "FediScrobble Android" }
                        val res = container.api.exchangeMobileToken(
                            origin = origin,
                            code = parsed.code,
                            codeVerifier = verifier,
                            deviceName = deviceName,
                        )
                        container.tokenStore.clearPendingPkceVerifier()
                        container.settingsRepository.clearPendingPkce()
                        completeAuthenticatedAccount(
                            previous = cur,
                            origin = origin,
                            token = res.token,
                            isPkceToken = true,
                            username = res.actor.username,
                            handle = res.actor.handle,
                            displayName = res.actor.displayName,
                            avatarUrl = res.actor.avatarUrl,
                            profileUrl = res.actor.profileUrl,
                            instanceDomain = res.actor.instanceDomain,
                            defaultVisibility = res.actor.defaultVisibility,
                            requireFollowApproval = res.actor.requireFollowApproval,
                            totalScrobbles = null,
                            recentSpins = null,
                        )
                    }
                }
            } catch (err: Exception) {
                emitFeedback(
                    message = err.message ?: "Sign-in exchange failed.",
                    severity = FeedbackSeverity.ERROR,
                )
            } finally {
                _uiState.value = _uiState.value.copy(authBusy = false)
            }
        }
    }

    fun connectWithManualToken(serverInput: String, rawToken: String) {
        if (_uiState.value.authBusy) return
        val cleanToken = rawToken.trim()
        if (cleanToken.isEmpty()) {
            emitFeedback(
                message = "Please paste your personal scrobble token.",
                severity = FeedbackSeverity.ERROR,
            )
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(authBusy = true)
            clearFeedback()
            try {
                container.api.discoverServer(serverInput)
                val origin = container.api.normalizeServerOrigin(skipBlank(serverInput))
                val check = container.api.validateToken(origin, cleanToken)
                if (!check.valid || check.userName.isNullOrBlank()) {
                    emitFeedback(
                        message = check.message ?: "Invalid scrobble token.",
                        severity = FeedbackSeverity.ERROR,
                    )
                    return@launch
                }
                val cur = container.settingsRepository.current()
                val home = container.api.fetchHome(origin, cleanToken, check.userName)
                val cachedSpins = home.recentSpins.mapIndexed { idx, s ->
                    CachedSpinEntity(
                        id = s.id,
                        track = s.track,
                        artist = s.artist,
                        album = s.album,
                        coverUrl = s.coverUrl,
                        durationMs = s.durationMs,
                        visibility = s.visibility,
                        listenedAtIso = s.listenedAt,
                        loved = s.loved,
                        source = s.source,
                        orderIndex = idx,
                        albumArtist = s.albumArtist,
                        mediaPlayer = s.mediaPlayer,
                    )
                }
                completeAuthenticatedAccount(
                    previous = cur,
                    origin = origin,
                    token = cleanToken,
                    isPkceToken = false,
                    username = home.account.username,
                    handle = home.account.handle,
                    displayName = home.account.displayName,
                    avatarUrl = home.account.avatarUrl,
                    profileUrl = home.account.profileUrl,
                    instanceDomain = home.account.instanceDomain,
                    defaultVisibility = home.account.defaultVisibility,
                    requireFollowApproval = home.account.requireFollowApproval,
                    totalScrobbles = home.account.totalScrobbles,
                    recentSpins = cachedSpins,
                )
            } catch (err: Exception) {
                emitFeedback(
                    message = err.message ?: "Connection failed.",
                    severity = FeedbackSeverity.ERROR,
                )
            } finally {
                _uiState.value = _uiState.value.copy(authBusy = false)
            }
        }
    }

    private suspend fun completeAuthenticatedAccount(
        previous: AppSettings,
        origin: String,
        token: String,
        isPkceToken: Boolean,
        username: String,
        handle: String,
        displayName: String,
        avatarUrl: String?,
        profileUrl: String,
        instanceDomain: String,
        defaultVisibility: String,
        requireFollowApproval: Boolean,
        totalScrobbles: Int?,
        recentSpins: List<CachedSpinEntity>?,
    ) {
        val isDifferentAccount = previous.isConnected && (
            !previous.serverOrigin.trimEnd('/').equals(origin.trimEnd('/'), ignoreCase = true) ||
                !previous.username.equals(username, ignoreCase = true)
            )
        if (isDifferentAccount) {
            val queuedCount = container.database.pendingScrobbleDao().observeCount().first()
            val queuedLoveCount = container.database.pendingLoveDao().observeCount().first()
            if (queuedCount > 0 || queuedLoveCount > 0) {
                pendingAccountSwitch = PendingAccountSwitch(
                    newOrigin = origin,
                    newUsername = username,
                    newHandle = handle,
                    newDisplayName = displayName,
                    newAvatarUrl = avatarUrl,
                    newProfileUrl = profileUrl,
                    newInstanceDomain = instanceDomain,
                    newDefaultVisibility = defaultVisibility,
                    newRequireFollowApproval = requireFollowApproval,
                    newTotalScrobbles = totalScrobbles,
                    newToken = token,
                    isPkceToken = isPkceToken,
                    recentSpins = recentSpins,
                )
                _reauthAccountMismatch.value = ReauthAccountMismatch(
                    currentHandle = previous.handle.ifBlank { previous.username },
                    currentServerOrigin = previous.serverOrigin,
                    newHandle = handle,
                    newOrigin = origin,
                    pendingCount = queuedCount,
                    pendingLoveCount = queuedLoveCount,
                )
                return
            }
            // No queued plays or loves at risk — clear stale account state before switching.
            sessionGeneration++
            container.cancelSync()
            container.database.pendingLoveDao().clearAll()
            container.database.cachedSpinDao().clearAll()
            resetInMemoryAccountState()
        }

        applyAuthenticatedAccount(
            origin = origin,
            token = token,
            username = username,
            handle = handle,
            displayName = displayName,
            avatarUrl = avatarUrl,
            profileUrl = profileUrl,
            instanceDomain = instanceDomain,
            defaultVisibility = defaultVisibility,
            requireFollowApproval = requireFollowApproval,
            totalScrobbles = totalScrobbles,
            recentSpins = recentSpins,
            enqueueSync = true,
        )
    }

    private suspend fun applyAuthenticatedAccount(
        origin: String,
        token: String,
        username: String,
        handle: String,
        displayName: String,
        avatarUrl: String?,
        profileUrl: String,
        instanceDomain: String,
        defaultVisibility: String,
        requireFollowApproval: Boolean,
        totalScrobbles: Int?,
        recentSpins: List<CachedSpinEntity>?,
        enqueueSync: Boolean,
    ) {
        val gen = ++sessionGeneration
        val saved = runCatching { container.tokenStore.saveToken(token) }
        if (saved.isFailure) {
            emitFeedback(
                message = saved.exceptionOrNull()?.message ?: "Could not securely save session token.",
                severity = FeedbackSeverity.ERROR,
            )
            return
        }
        if (gen != sessionGeneration) return
        ListenerStateBus.update { it.copy(lastSyncError = null) }
        if (recentSpins != null) {
            cacheRecentSpins(recentSpins)
        }
        container.settingsRepository.saveConnectedAccount(
            origin = origin,
            username = username,
            handle = handle,
            displayName = displayName,
            avatarUrl = avatarUrl,
            profileUrl = profileUrl,
            instanceDomain = instanceDomain,
            defaultVisibility = defaultVisibility,
            requireFollowApproval = requireFollowApproval,
            totalScrobbles = totalScrobbles,
        )
        if (enqueueSync) {
            container.enqueueSync()
        }
        recheckPermissions()
        if (_listenerGranted.value) {
            container.settingsRepository.setOnboardingCompleted(true)
        }
        if (recentSpins == null) {
            refreshHome()
        }
        _reauthCompletedEvents.trySend(Unit)
    }

    fun confirmAccountSwitchDiscardQueue() {
        val pending = pendingAccountSwitch ?: return
        pendingAccountSwitch = null
        _reauthAccountMismatch.value = null
        sessionGeneration++
        container.cancelSync()
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(authBusy = true)
            try {
                container.database.pendingScrobbleDao().clearAll()
                container.database.pendingLoveDao().clearAll()
                container.database.cachedSpinDao().clearAll()
                resetInMemoryAccountState()
                applyAuthenticatedAccount(
                    origin = pending.newOrigin,
                    token = pending.newToken,
                    username = pending.newUsername,
                    handle = pending.newHandle,
                    displayName = pending.newDisplayName,
                    avatarUrl = pending.newAvatarUrl,
                    profileUrl = pending.newProfileUrl,
                    instanceDomain = pending.newInstanceDomain,
                    defaultVisibility = pending.newDefaultVisibility,
                    requireFollowApproval = pending.newRequireFollowApproval,
                    totalScrobbles = pending.newTotalScrobbles,
                    recentSpins = pending.recentSpins,
                    enqueueSync = false,
                )
            } finally {
                _uiState.value = _uiState.value.copy(authBusy = false)
            }
        }
    }

    fun confirmAccountSwitchKeepQueue() {
        val pending = pendingAccountSwitch ?: return
        pendingAccountSwitch = null
        _reauthAccountMismatch.value = null
        sessionGeneration++
        container.cancelSync()
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(authBusy = true)
            try {
                container.database.cachedSpinDao().clearAll()
                resetInMemoryAccountState()
                applyAuthenticatedAccount(
                    origin = pending.newOrigin,
                    token = pending.newToken,
                    username = pending.newUsername,
                    handle = pending.newHandle,
                    displayName = pending.newDisplayName,
                    avatarUrl = pending.newAvatarUrl,
                    profileUrl = pending.newProfileUrl,
                    instanceDomain = pending.newInstanceDomain,
                    defaultVisibility = pending.newDefaultVisibility,
                    requireFollowApproval = pending.newRequireFollowApproval,
                    totalScrobbles = pending.newTotalScrobbles,
                    recentSpins = pending.recentSpins,
                    enqueueSync = true,
                )
            } finally {
                _uiState.value = _uiState.value.copy(authBusy = false)
            }
        }
    }

    fun cancelAccountSwitch() {
        val pending = pendingAccountSwitch
        pendingAccountSwitch = null
        _reauthAccountMismatch.value = null
        if (pending != null && pending.isPkceToken) {
            viewModelScope.launch {
                runCatching { container.api.logoutMobileToken(pending.newOrigin, pending.newToken) }
            }
        }
    }

    fun finishOnboarding() {
        viewModelScope.launch {
            container.settingsRepository.setOnboardingCompleted(true)
            refreshHome()
        }
    }

    fun refreshHome() {
        val gen = sessionGeneration
        viewModelScope.launch {
            val cur = container.settingsRepository.current()
            val token = container.tokenStore.getToken() ?: return@launch
            if (!cur.isConnected || gen != sessionGeneration) return@launch
            container.enqueueSync()
            _uiState.value = _uiState.value.copy(refreshing = true)
            try {
                val home = container.api.fetchHome(cur.serverOrigin, token, cur.username)
                if (gen != sessionGeneration) return@launch
                container.settingsRepository.saveConnectedAccount(
                    origin = cur.serverOrigin,
                    username = home.account.username,
                    handle = home.account.handle,
                    displayName = home.account.displayName,
                    avatarUrl = home.account.avatarUrl,
                    profileUrl = home.account.profileUrl,
                    instanceDomain = home.account.instanceDomain,
                    defaultVisibility = home.account.defaultVisibility,
                    requireFollowApproval = home.account.requireFollowApproval,
                    totalScrobbles = home.account.totalScrobbles,
                )
                val pendingLovesByKey = container.database.pendingLoveDao()
                    .listAll()
                    .associateBy { TrackLoveKey(it.normalizedArtist, it.normalizedTrack) }
                val activeNow = activeTrack.value
                val pendingActiveLove = activeNow?.let {
                    pendingLovesByKey[TrackLoveKey.of(it.artist, it.track)]
                }
                val npLoved = pendingActiveLove?.loved ?: (home.nowPlaying?.loved ?: false)
                container.setNowPlayingLoved(npLoved)
                _uiState.value = _uiState.value.copy(
                    nowPlayingCoverUrl = home.nowPlaying?.coverUrl,
                    nowPlayingLoved = npLoved,
                    activeObsession = home.activeObsession,
                )
                cacheRecentSpins(home.recentSpins.mapIndexed { idx, spin ->
                    val pendingLove = pendingLovesByKey[TrackLoveKey.of(spin.artist, spin.track)]
                    CachedSpinEntity(
                        id = spin.id,
                        track = spin.track,
                        artist = spin.artist,
                        album = spin.album,
                        coverUrl = spin.coverUrl,
                        durationMs = spin.durationMs,
                        visibility = spin.visibility,
                        listenedAtIso = spin.listenedAt,
                        loved = pendingLove?.loved ?: spin.loved,
                        source = spin.source,
                        orderIndex = idx,
                        albumArtist = spin.albumArtist,
                        mediaPlayer = spin.mediaPlayer,
                    )
                })
            } catch (err: ApiException) {
                if (gen == sessionGeneration && err.isAuthError) {
                    container.settingsRepository.setAuthExpired(true)
                }
            } catch (_: Exception) {
                // Keep cached spins when offline
            } finally {
                if (gen == sessionGeneration) {
                    _uiState.value = _uiState.value.copy(refreshing = false)
                }
            }
        }
    }

    fun toggleNowPlayingLove() {
        val active = activeTrack.value ?: return
        val nextLoved = !_uiState.value.nowPlayingLoved
        container.setNowPlayingLoved(nextLoved)
        _uiState.value = _uiState.value.copy(nowPlayingLoved = nextLoved)
        viewModelScope.launch {
            when (
                val result = container.loveSyncRepository.submitLove(
                    artist = active.artist,
                    track = active.track,
                    album = active.album,
                    recordingMsid = active.committedScrobbleId ?: active.nowPlayingMsid,
                    loved = nextLoved,
                    visibilityOverride = if (active.privateOverride) "followers" else null,
                )
            ) {
                is LoveSyncResult.Synced -> {
                    emitFeedback(
                        if (nextLoved) "Loved \"${active.track}\"" else "Removed love for \"${active.track}\""
                    )
                }
                is LoveSyncResult.Queued -> {
                    emitFeedback(
                        if (nextLoved) {
                            "Queued love for \"${active.track}\" offline"
                        } else {
                            "Queued unlove for \"${active.track}\" offline"
                        }
                    )
                }
                is LoveSyncResult.AuthExpired -> {
                    val currentActive = activeTrack.value
                    if (currentActive == null || (currentActive.artist == active.artist && currentActive.track == active.track)) {
                        container.setNowPlayingLoved(!nextLoved)
                        _uiState.value = _uiState.value.copy(nowPlayingLoved = !nextLoved)
                    }
                    emitFeedback(
                        message = "Session expired — please sign in again",
                        severity = FeedbackSeverity.ERROR,
                    )
                }
                is LoveSyncResult.PermanentError -> {
                    val currentActive = activeTrack.value
                    if (currentActive == null || (currentActive.artist == active.artist && currentActive.track == active.track)) {
                        container.setNowPlayingLoved(!nextLoved)
                        _uiState.value = _uiState.value.copy(nowPlayingLoved = !nextLoved)
                    }
                    emitFeedback(
                        message = result.message,
                        severity = FeedbackSeverity.ERROR,
                    )
                }
                is LoveSyncResult.NotConnected -> {
                    val currentActive = activeTrack.value
                    if (currentActive == null || (currentActive.artist == active.artist && currentActive.track == active.track)) {
                        container.setNowPlayingLoved(!nextLoved)
                        _uiState.value = _uiState.value.copy(nowPlayingLoved = !nextLoved)
                    }
                }
            }
        }
    }

    fun skipActiveTrack() {
        container.tracker.skipCurrent()
        emitFeedback("Skipped this spin")
    }

    fun editActiveTrack(artist: String, track: String, album: String, rememberRule: Boolean = true) {
        val active = activeTrack.value ?: return
        val cleanArtist = artist.trim()
        val cleanTrack = track.trim()
        val cleanAlbum = album.trim()
        val validationError = validateScrobbleFields(cleanArtist, cleanTrack, cleanAlbum)
        if (validationError != null) {
            emitFeedback(validationError, FeedbackSeverity.ERROR)
            return
        }

        viewModelScope.launch {
            if (rememberRule) {
                upsertSimpleRule(
                    origArtist = active.rawArtist,
                    origTrack = active.rawTrack,
                    origAlbum = active.rawAlbum,
                    newArtist = cleanArtist,
                    newTrack = cleanTrack,
                    newAlbum = cleanAlbum,
                )
            }

            if (!active.scrobbled) {
                container.tracker.editCurrent(cleanArtist, cleanTrack, cleanAlbum)
                if (cleanAlbum.isNotBlank()) {
                    runCatching {
                        container.albumLookupService.seedFromAlbum(
                            artist = cleanArtist,
                            track = cleanTrack,
                            album = cleanAlbum,
                            source = AlbumCacheEntity.SOURCE_LOCAL_SESSION,
                        )
                    }
                }
                emitFeedback(
                    if (rememberRule) {
                        "Updated track tags and saved rule for future plays"
                    } else {
                        "Updated track tags before scrobbling"
                    }
                )
                return@launch
            }

            val scrobbleId = active.committedScrobbleId
            if (scrobbleId.isNullOrBlank()) {
                val pending = container.database.pendingScrobbleDao().findByStartedAtAndPackage(
                    listenedAtEpochSec = active.startedAtEpochSec,
                    sourcePackage = active.packageName,
                )
                if (pending != null) {
                    container.database.pendingScrobbleDao().updateMetadataAndReset(
                        id = pending.id,
                        artist = cleanArtist,
                        track = cleanTrack,
                        album = cleanAlbum,
                    )
                    container.tracker.editCurrent(cleanArtist, cleanTrack, cleanAlbum)
                    container.enqueueSync()
                    emitFeedback(
                        if (rememberRule) {
                            "Updated queued spin and saved rule for future plays"
                        } else {
                            "Updated queued spin before syncing"
                        }
                    )
                    return@launch
                }
                emitFeedback(
                    message = if (rememberRule) {
                        "Saved rule for future plays. Wait for sync to edit this committed spin."
                    } else {
                        "Wait for this spin to finish syncing before editing."
                    },
                    severity = FeedbackSeverity.ERROR,
                )
                return@launch
            }

            val cur = container.settingsRepository.current()
            val token = container.tokenStore.getToken() ?: return@launch
            try {
                val updated = container.api.updateScrobble(
                    origin = cur.serverOrigin,
                    token = token,
                    scrobbleId = scrobbleId,
                    artist = cleanArtist,
                    track = cleanTrack,
                    album = cleanAlbum,
                )
                container.tracker.editCurrent(updated.artist, updated.track, updated.album.orEmpty())
                container.database.cachedSpinDao().updateMetadata(
                    id = updated.id,
                    track = updated.track,
                    artist = updated.artist,
                    album = updated.album,
                    coverUrl = updated.coverUrl,
                )
                updated.album?.takeIf { it.isNotBlank() }?.let { updatedAlbum ->
                    runCatching {
                        container.albumLookupService.seedFromAlbum(
                            artist = updated.artist,
                            track = updated.track,
                            album = updatedAlbum,
                            source = AlbumCacheEntity.SOURCE_LOCAL_SESSION,
                        )
                    }
                }
                emitFeedback(
                    if (rememberRule) {
                        "Updated scrobble and saved rule for future plays"
                    } else {
                        "Updated scrobble tags"
                    }
                )
            } catch (err: ApiException) {
                if (err.isAuthError) {
                    container.settingsRepository.setAuthExpired(true)
                }
                emitFeedback(
                    message = formatScrobbleEditError(err, rememberRule),
                    severity = FeedbackSeverity.ERROR,
                )
            } catch (err: Exception) {
                emitFeedback(
                    message = err.message ?: "Could not update scrobble",
                    severity = FeedbackSeverity.ERROR,
                )
            }
        }
    }

    fun editRecentSpin(
        spin: CachedSpinEntity,
        artist: String,
        track: String,
        album: String,
        rememberRule: Boolean,
    ) {
        val cleanArtist = artist.trim()
        val cleanTrack = track.trim()
        val cleanAlbum = album.trim()
        val validationError = validateScrobbleFields(cleanArtist, cleanTrack, cleanAlbum)
        if (validationError != null) {
            emitFeedback(validationError, FeedbackSeverity.ERROR)
            return
        }

        viewModelScope.launch {
            if (rememberRule) {
                upsertSimpleRule(
                    origArtist = spin.artist,
                    origTrack = spin.track,
                    origAlbum = spin.album.orEmpty(),
                    newArtist = cleanArtist,
                    newTrack = cleanTrack,
                    newAlbum = cleanAlbum,
                )
            }

            val cur = container.settingsRepository.current()
            val token = container.tokenStore.getToken() ?: return@launch
            try {
                val updated = container.api.updateScrobble(
                    origin = cur.serverOrigin,
                    token = token,
                    scrobbleId = spin.id,
                    artist = cleanArtist,
                    track = cleanTrack,
                    album = cleanAlbum,
                )
                val nextCover = updated.coverUrl ?: if (updated.album == spin.album) spin.coverUrl else null
                container.database.cachedSpinDao().updateMetadata(
                    id = updated.id,
                    track = updated.track,
                    artist = updated.artist,
                    album = updated.album,
                    coverUrl = nextCover,
                )
                updated.album?.takeIf { it.isNotBlank() }?.let { updatedAlbum ->
                    runCatching {
                        container.albumLookupService.seedFromAlbum(
                            artist = updated.artist,
                            track = updated.track,
                            album = updatedAlbum,
                            source = AlbumCacheEntity.SOURCE_LOCAL_SESSION,
                        )
                    }
                }
                emitFeedback(
                    if (rememberRule) {
                        "Updated spin and saved rule for future plays"
                    } else {
                        "Updated spin tags"
                    }
                )
            } catch (err: ApiException) {
                if (err.isAuthError) {
                    container.settingsRepository.setAuthExpired(true)
                }
                emitFeedback(
                    message = formatScrobbleEditError(err, rememberRule),
                    severity = FeedbackSeverity.ERROR,
                )
            } catch (err: Exception) {
                emitFeedback(
                    message = err.message ?: "Could not update scrobble",
                    severity = FeedbackSeverity.ERROR,
                )
            }
        }
    }

    fun saveSimpleTagRule(
        existingId: Long? = null,
        origArtist: String,
        origTrack: String,
        origAlbum: String,
        newArtist: String,
        newTrack: String,
        newAlbum: String,
        enabled: Boolean = true,
    ) {
        val cleanOrigArtist = origArtist.trim()
        val cleanOrigTrack = origTrack.trim()
        val cleanOrigAlbum = origAlbum.trim()
        val cleanNewArtist = newArtist.trim()
        val cleanNewTrack = newTrack.trim()
        val cleanNewAlbum = newAlbum.trim()

        val err1 = validateScrobbleFields(cleanOrigArtist, cleanOrigTrack, cleanOrigAlbum)
        val err2 = validateScrobbleFields(cleanNewArtist, cleanNewTrack, cleanNewAlbum)
        val err = err1 ?: err2
        if (err != null) {
            emitFeedback(err, FeedbackSeverity.ERROR)
            return
        }

        viewModelScope.launch {
            container.database.simpleTagRuleDao().upsert(
                SimpleTagRuleEntity(
                    id = existingId ?: 0L,
                    origArtistNormalized = TagRuleEngine.normalizeKeyPart(cleanOrigArtist),
                    origTrackNormalized = TagRuleEngine.normalizeKeyPart(cleanOrigTrack),
                    origAlbumNormalized = TagRuleEngine.normalizeKeyPart(cleanOrigAlbum),
                    origArtist = cleanOrigArtist,
                    origTrack = cleanOrigTrack,
                    origAlbum = cleanOrigAlbum,
                    newArtist = cleanNewArtist,
                    newTrack = cleanNewTrack,
                    newAlbum = cleanNewAlbum,
                    enabled = enabled,
                    updatedAtMs = System.currentTimeMillis(),
                )
            )
            emitFeedback("Saved simple edit rule")
        }
    }

    fun toggleSimpleTagRule(id: Long, enabled: Boolean) {
        viewModelScope.launch {
            container.database.simpleTagRuleDao().setEnabled(id, enabled)
        }
    }

    fun deleteSimpleTagRule(id: Long) {
        viewModelScope.launch {
            container.database.simpleTagRuleDao().deleteById(id)
        }
    }

    fun saveRegexTagRule(
        existingId: Long? = null,
        name: String,
        pattern: String,
        replacement: String,
        applyToTrack: Boolean,
        applyToArtist: Boolean,
        applyToAlbum: Boolean,
        caseSensitive: Boolean,
        packageFilter: String?,
        enabled: Boolean = true,
        applyToAlbumArtist: Boolean = false,
        extractMode: Boolean = false,
        extractSourceField: String = TagRuleEngine.SOURCE_TRACK,
        blockAction: String? = null,
        fetchAlbum: Boolean = false,
    ) {
        val normalizedBlockAction = TagRuleEngine.normalizeBlockAction(blockAction)
        val isBlockRule = normalizedBlockAction != null
        val effectiveExtractMode = !isBlockRule && extractMode
        val effectiveReplacement = if (isBlockRule) "" else replacement
        val validation = TagRuleEngine.validateRegexRule(
            pattern = pattern,
            replacement = effectiveReplacement,
            caseSensitive = caseSensitive,
            extractMode = effectiveExtractMode,
            extractSourceField = extractSourceField,
            blockAction = blockAction,
        )
        if (validation is RegexValidationResult.Invalid) {
            emitFeedback(validation.message, FeedbackSeverity.ERROR)
            return
        }
        if (!effectiveExtractMode && !applyToTrack && !applyToArtist && !applyToAlbum && !applyToAlbumArtist) {
            emitFeedback(
                message = "Select at least one target field (Track, Artist, Album, or Album artist).",
                severity = FeedbackSeverity.ERROR,
            )
            return
        }

        viewModelScope.launch {
            val currentList = container.database.regexTagRuleDao().listAll()
            val existing = existingId?.let { id -> currentList.firstOrNull { it.id == id } }
            val nextOrder = existing?.orderIndex ?: ((currentList.maxOfOrNull { it.orderIndex } ?: -1) + 1)
            val entity = RegexTagRuleEntity(
                id = existingId ?: 0L,
                name = name.trim().ifEmpty { pattern.take(40) },
                pattern = pattern,
                replacement = effectiveReplacement,
                applyToTrack = applyToTrack,
                applyToArtist = applyToArtist,
                applyToAlbum = applyToAlbum,
                caseSensitive = caseSensitive,
                packageFilter = packageFilter?.trim()?.takeIf { it.isNotEmpty() },
                enabled = enabled,
                orderIndex = nextOrder,
                updatedAtMs = System.currentTimeMillis(),
                applyToAlbumArtist = applyToAlbumArtist,
                extractMode = effectiveExtractMode,
                extractSourceField = extractSourceField,
                remoteRuleId = existing?.remoteRuleId,
                blockAction = normalizedBlockAction,
                fetchAlbum = !isBlockRule && fetchAlbum,
            )
            val savedId = container.database.regexTagRuleDao().upsert(entity)
            val curSettings = container.settingsRepository.current()
            var syncNote = ""
            if (!isBlockRule && curSettings.syncEditRulesToServer && curSettings.isConnected) {
                val token = container.tokenStore.getToken()
                if (!token.isNullOrBlank()) {
                    try {
                        val fields = buildList {
                            if (applyToTrack) add("track")
                            if (applyToArtist) add("artist")
                            if (applyToAlbum) add("album")
                            if (applyToAlbumArtist) add("album_artist")
                        }.ifEmpty { listOf("track") }
                        val req = UpsertRemoteEditRuleRequest(
                            kind = "regex",
                            name = entity.name,
                            enabled = entity.enabled,
                            priority = entity.orderIndex,
                            regexPattern = entity.pattern,
                            regexFlags = if (entity.caseSensitive) "u" else "iu",
                            regexFields = fields,
                            extractMode = entity.extractMode,
                            extractSourceField = entity.extractSourceField,
                            replaceTrack = if (!entity.extractMode && entity.applyToTrack) entity.replacement else null,
                            replaceArtist = if (!entity.extractMode && entity.applyToArtist) entity.replacement else null,
                            replaceAlbum = if (!entity.extractMode && entity.applyToAlbum) entity.replacement else null,
                            replaceAlbumArtist = if (!entity.extractMode && entity.applyToAlbumArtist) entity.replacement else null,
                        )
                        val remote = if (existing?.remoteRuleId != null) {
                            container.api.updateEditRule(curSettings.serverOrigin, token, existing.remoteRuleId, req)
                        } else {
                            container.api.createEditRule(curSettings.serverOrigin, token, req)
                        }
                        val targetId = if (entity.id > 0L) entity.id else savedId
                        container.database.regexTagRuleDao().setRemoteRuleId(targetId, remote.id)
                    } catch (err: ApiException) {
                        if (err.isAuthError) {
                            container.settingsRepository.setAuthExpired(true)
                        }
                        if (err.statusCode == 404) {
                            syncNote = " This server does not support synced rules. The rule is saved on this device only."
                        }
                    } catch (_: Exception) {
                        syncNote = " Saved locally; server sync will retry later."
                    }
                }
            }
            emitFeedback("Rule saved. It will apply to new plays as they arrive.$syncNote")
        }
    }

    fun syncEditRulesWithServer() {
        viewModelScope.launch {
            val cur = container.settingsRepository.current()
            val token = container.tokenStore.getToken()
            if (!cur.isConnected || token.isNullOrBlank()) {
                emitFeedback(
                    message = "Sign in to sync rules with your FediScrobble server.",
                    severity = FeedbackSeverity.ERROR,
                )
                return@launch
            }
            try {
                val remoteRules = container.api.listEditRules(cur.serverOrigin, token)
                val existingSimple = container.database.simpleTagRuleDao().listAll()
                val existingRegex = container.database.regexTagRuleDao().listAll()
                val now = System.currentTimeMillis()
                var importedCount = 0

                for (r in remoteRules) {
                    if (r.kind == "exact" && !r.matchArtist.isNullOrBlank() && !r.matchTrack.isNullOrBlank()) {
                        val newArtist = r.replaceArtist?.takeIf { it.isNotBlank() } ?: r.matchArtist
                        val newTrack = r.replaceTrack?.takeIf { it.isNotBlank() } ?: r.matchTrack
                        val newAlbum = r.replaceAlbum ?: r.matchAlbum.orEmpty()
                        val exists = existingSimple.any {
                            it.remoteRuleId == r.id || (
                                it.origArtistNormalized == TagRuleEngine.normalizeKeyPart(r.matchArtist) &&
                                    it.origTrackNormalized == TagRuleEngine.normalizeKeyPart(r.matchTrack)
                                )
                        }
                        if (!exists) {
                            container.database.simpleTagRuleDao().upsert(
                                SimpleTagRuleEntity(
                                    origArtistNormalized = TagRuleEngine.normalizeKeyPart(r.matchArtist),
                                    origTrackNormalized = TagRuleEngine.normalizeKeyPart(r.matchTrack),
                                    origAlbumNormalized = TagRuleEngine.normalizeKeyPart(r.matchAlbum.orEmpty()),
                                    origArtist = r.matchArtist,
                                    origTrack = r.matchTrack,
                                    origAlbum = r.matchAlbum.orEmpty(),
                                    newArtist = newArtist,
                                    newTrack = newTrack,
                                    newAlbum = newAlbum,
                                    enabled = r.enabled,
                                    updatedAtMs = now,
                                    remoteRuleId = r.id,
                                )
                            )
                            importedCount++
                        }
                    } else if (r.kind == "regex" && !r.regexPattern.isNullOrBlank()) {
                        val replacement = r.replaceTrack ?: r.replaceArtist ?: r.replaceAlbum ?: r.replaceAlbumArtist ?: ""
                        val validation = TagRuleEngine.validateRegexRule(
                            pattern = r.regexPattern,
                            replacement = replacement,
                            caseSensitive = 'i' !in r.regexFlags,
                            extractMode = r.extractMode,
                            extractSourceField = r.extractSourceField,
                        )
                        if (validation is RegexValidationResult.Valid) {
                            val exists = existingRegex.any { it.remoteRuleId == r.id || it.pattern == r.regexPattern }
                            if (!exists) {
                                container.database.regexTagRuleDao().upsert(
                                    RegexTagRuleEntity(
                                        name = r.name.ifBlank { r.regexPattern.take(40) },
                                        pattern = r.regexPattern,
                                        replacement = replacement,
                                        applyToTrack = "track" in r.regexFields,
                                        applyToArtist = "artist" in r.regexFields,
                                        applyToAlbum = "album" in r.regexFields,
                                        applyToAlbumArtist = "album_artist" in r.regexFields,
                                        extractMode = r.extractMode,
                                        extractSourceField = r.extractSourceField,
                                        caseSensitive = 'i' !in r.regexFlags,
                                        enabled = r.enabled,
                                        orderIndex = existingRegex.size + importedCount,
                                        updatedAtMs = now,
                                        remoteRuleId = r.id,
                                    )
                                )
                                importedCount++
                            }
                        }
                    }
                }
                emitFeedback(
                    if (importedCount > 0) {
                        "Synced $importedCount new rule${if (importedCount == 1) "" else "s"} from server"
                    } else {
                        "Rules are up to date with server (${remoteRules.size} remote)"
                    }
                )
            } catch (err: ApiException) {
                if (err.isAuthError) {
                    container.settingsRepository.setAuthExpired(true)
                }
                emitFeedback(
                    message = if (err.statusCode == 404) {
                        "This server does not support synced rules. Rules stay saved on this device only."
                    } else {
                        err.message
                    },
                    severity = if (err.statusCode == 404) FeedbackSeverity.INFO else FeedbackSeverity.ERROR,
                )
            } catch (err: Exception) {
                emitFeedback(
                    message = err.message ?: "Could not sync rules",
                    severity = FeedbackSeverity.ERROR,
                )
            }
        }
    }

    fun toggleRegexTagRule(id: Long, enabled: Boolean) {
        viewModelScope.launch {
            container.database.regexTagRuleDao().setEnabled(id, enabled)
        }
    }

    fun deleteRegexTagRule(id: Long) {
        viewModelScope.launch {
            container.database.regexTagRuleDao().deleteById(id)
        }
    }

    fun moveRegexTagRule(fromIndex: Int, toIndex: Int) {
        val currentList = regexTagRules.value.toMutableList()
        if (fromIndex !in currentList.indices || toIndex !in currentList.indices || fromIndex == toIndex) {
            return
        }
        val moved = currentList.removeAt(fromIndex)
        currentList.add(toIndex, moved)
        val orderedIds = currentList.map { it.id }
        viewModelScope.launch {
            container.database.regexTagRuleDao().reorder(orderedIds)
        }
    }

    suspend fun exportTagRulesJson(): String = withContext(Dispatchers.IO) {
        val simple = container.database.simpleTagRuleDao().listAll()
        val regex = container.database.regexTagRuleDao().listAll()
        TagRulesCodec.exportToJson(simple, regex)
    }

    fun importTagRulesJson(rawJson: String) {
        viewModelScope.launch {
            try {
                val parsed = withContext(Dispatchers.IO) {
                    TagRulesCodec.importFromJson(rawJson)
                }
                if (parsed.simpleRules.isNotEmpty()) {
                    container.database.simpleTagRuleDao().upsertAll(parsed.simpleRules)
                }
                if (parsed.regexRules.isNotEmpty()) {
                    container.database.regexTagRuleDao().replaceAll(parsed.regexRules)
                }
                val skippedNote = if (parsed.skippedInvalidCount > 0) {
                    " (${parsed.skippedInvalidCount} invalid skipped)"
                } else {
                    ""
                }
                emitFeedback("Imported ${parsed.simpleRules.size} simple & ${parsed.regexRules.size} regex rules$skippedNote")
            } catch (err: Exception) {
                emitFeedback(
                    message = "Import failed: ${err.message ?: "invalid JSON"}",
                    severity = FeedbackSeverity.ERROR,
                )
            }
        }
    }

    // First-artist extraction settings & exceptions
    fun setExtractFirstArtistPackageEnabled(packageName: String, enabled: Boolean) {
        viewModelScope.launch {
            container.settingsRepository.setExtractFirstArtistPackageEnabled(packageName, enabled)
        }
    }

    fun addFirstArtistException(artist: String) {
        val trimmed = artist.trim()
        if (trimmed.isEmpty()) {
            emitFeedback("Enter an artist name to add an exception.", FeedbackSeverity.ERROR)
            return
        }
        if (trimmed.length > TagRuleEngine.MAX_FIELD_LENGTH) {
            emitFeedback(
                "Artist name must be ${TagRuleEngine.MAX_FIELD_LENGTH} characters or fewer.",
                FeedbackSeverity.ERROR,
            )
            return
        }
        val normalized = FirstArtistExtractor.normalizeForAllowlist(trimmed)
        if (normalized.isEmpty()) return
        viewModelScope.launch {
            container.database.firstArtistExceptionDao().upsert(
                FirstArtistExceptionEntity(
                    artist = trimmed,
                    normalizedArtist = normalized,
                    createdAtMs = clockMs(),
                )
            )
            emitFeedback("Added \"$trimmed\" to artist exceptions")
        }
    }

    fun deleteFirstArtistException(id: Long) {
        viewModelScope.launch {
            container.database.firstArtistExceptionDao().deleteById(id)
        }
    }

    // Blocklist CRUD
    fun addBlocklistEntry(
        kind: String,
        artist: String = "",
        track: String = "",
        album: String = "",
        packageName: String = "",
        action: String = BlocklistEngine.ACTION_SKIP_SCROBBLE,
    ) {
        val entry = BlocklistEngine.createEntry(
            kind = kind,
            artist = artist,
            track = track,
            album = album,
            packageName = packageName,
            action = action,
        )
        val hasTarget = when (entry.kind) {
            BlocklistEngine.KIND_APP -> entry.packageName.isNotBlank()
            BlocklistEngine.KIND_TRACK -> entry.normalizedTrack.isNotBlank()
            BlocklistEngine.KIND_ALBUM -> entry.normalizedAlbum.isNotBlank()
            else -> entry.normalizedArtist.isNotBlank()
        }
        if (!hasTarget) {
            emitFeedback("Enter a valid target to block.", FeedbackSeverity.ERROR)
            return
        }

        viewModelScope.launch {
            container.database.blocklistDao().upsert(entry)
            emitFeedback("Added blocklist entry (${BlocklistEngine.describeAction(entry.action)})")
        }
    }

    fun toggleBlocklistEntry(id: Long, enabled: Boolean) {
        viewModelScope.launch {
            container.database.blocklistDao().setEnabled(id, enabled)
            if (!enabled) {
                container.playbackMuteGuard.unmuteIfNeeded()
            }
        }
    }

    fun updateBlocklistEntryAction(id: Long, action: String) {
        val normalized = BlocklistEngine.normalizeAction(action)
        viewModelScope.launch {
            container.database.blocklistDao().setAction(id, normalized)
            if (normalized != BlocklistEngine.ACTION_MUTE_PLAYBACK) {
                container.playbackMuteGuard.unmuteIfNeeded()
            }
        }
    }

    fun deleteBlocklistEntry(id: Long) {
        viewModelScope.launch {
            container.database.blocklistDao().deleteById(id)
            container.playbackMuteGuard.unmuteIfNeeded()
        }
    }

    // Local Log & Full Backup
    suspend fun exportLocalLogCsv(): String = withContext(Dispatchers.IO) {
        val rows = container.database.localScrobbleLogDao().listAllAsc()
        LocalLogExporter.toCsv(rows)
    }

    suspend fun exportLocalLogJsonl(): String = withContext(Dispatchers.IO) {
        val rows = container.database.localScrobbleLogDao().listAllAsc()
        LocalLogExporter.toJsonl(rows)
    }

    fun clearLocalLog() {
        viewModelScope.launch {
            container.database.localScrobbleLogDao().clearAll()
            emitFeedback("Cleared local scrobble log")
        }
    }

    suspend fun exportFullBackupJson(): String = withContext(Dispatchers.IO) {
        val cur = container.settingsRepository.current()
        val players = container.database.playerRuleDao().listAll()
        val simple = container.database.simpleTagRuleDao().listAll()
        val regex = container.database.regexTagRuleDao().listAll()
        val blocklist = container.database.blocklistDao().listAll()
        val firstArtistExceptions = container.database.firstArtistExceptionDao().listAll()
        AppBackupCodec.exportToJson(
            settings = cur,
            playerRules = players,
            simpleRules = simple,
            regexRules = regex,
            blocklistEntries = blocklist,
            firstArtistExceptions = firstArtistExceptions,
        )
    }

    fun importFullBackupJson(rawJson: String, replaceExisting: Boolean) {
        viewModelScope.launch {
            try {
                val parsed = withContext(Dispatchers.IO) {
                    AppBackupCodec.importFromJson(
                        rawJson = rawJson,
                        allowCleartextLocalhost = container.api.allowCleartextLocalhost,
                    )
                }
                val currentSettings = container.settingsRepository.current()
                val currentOriginNormalized = runCatching {
                    container.api.normalizeServerOrigin(currentSettings.serverOrigin)
                }.getOrElse {
                    currentSettings.serverOrigin.trim().trimEnd('/').lowercase()
                }
                val restoredOrigin = parsed.settings.serverOrigin
                val serverOriginChanged = !restoredOrigin.isNullOrBlank() &&
                    !restoredOrigin.equals(currentOriginNormalized, ignoreCase = true)

                val currentProxyType = SettingsRepository.normalizeProxyType(currentSettings.proxyType)
                val currentProxyHost = if (currentProxyType == AppSettings.PROXY_NONE) "" else currentSettings.proxyHost.trim()
                val currentProxyPort = if (currentProxyType == AppSettings.PROXY_NONE) 0 else currentSettings.proxyPort.coerceIn(0, 65535)

                val restoredProxyType = SettingsRepository.normalizeProxyType(parsed.settings.proxyType)
                val restoredProxyHost = if (restoredProxyType == AppSettings.PROXY_NONE) "" else parsed.settings.proxyHost.trim()
                val restoredProxyPort = if (restoredProxyType == AppSettings.PROXY_NONE) 0 else parsed.settings.proxyPort.coerceIn(0, 65535)

                val proxyChanged = currentProxyType != restoredProxyType ||
                    !currentProxyHost.equals(restoredProxyHost, ignoreCase = true) ||
                    currentProxyPort != restoredProxyPort

                if (serverOriginChanged) {
                    sessionGeneration++
                    pendingAccountSwitch = null
                    _reauthAccountMismatch.value = null
                    container.cancelSync()
                    container.tokenStore.clearToken()
                    container.settingsRepository.clearAccountSession()
                    resetInMemoryAccountState()
                }
                if (proxyChanged) {
                    container.tokenStore.clearProxyCredentials()
                    _proxyUsernamePreview.value = ""
                    _proxyHasPassword.value = false
                }

                container.settingsRepository.applyRestoredPreferences(parsed.settings)
                container.refreshProxyClientFromSettings()
                runCatching {
                    DigestSchedulePlanner.syncSchedule(
                        container.appContext,
                        container.settingsRepository.current(),
                    )
                }
                if (replaceExisting) {
                    container.database.playerRuleDao().replaceAll(parsed.playerRules)
                    container.database.simpleTagRuleDao().replaceAll(parsed.simpleRules)
                    container.database.regexTagRuleDao().replaceAll(parsed.regexRules)
                    container.database.blocklistDao().replaceAll(parsed.blocklistEntries)
                    container.database.firstArtistExceptionDao().replaceAll(parsed.firstArtistExceptions)
                } else {
                    if (parsed.playerRules.isNotEmpty()) {
                        container.database.playerRuleDao().upsertAll(parsed.playerRules)
                    }
                    if (parsed.simpleRules.isNotEmpty()) {
                        container.database.simpleTagRuleDao().upsertAll(parsed.simpleRules)
                    }
                    if (parsed.regexRules.isNotEmpty()) {
                        container.database.regexTagRuleDao().upsertAll(parsed.regexRules)
                    }
                    if (parsed.blocklistEntries.isNotEmpty()) {
                        container.database.blocklistDao().upsertAll(parsed.blocklistEntries)
                    }
                    if (parsed.firstArtistExceptions.isNotEmpty()) {
                        container.database.firstArtistExceptionDao().upsertAll(parsed.firstArtistExceptions)
                    }
                }
                val skippedNote = if (parsed.skippedInvalidCount > 0) {
                    " (${parsed.skippedInvalidCount} invalid skipped)"
                } else {
                    ""
                }
                emitFeedback(
                    "Restored backup: ${parsed.playerRules.size} players, ${parsed.simpleRules.size} simple, ${parsed.regexRules.size} regex, ${parsed.blocklistEntries.size} blocklist$skippedNote"
                )
            } catch (err: Exception) {
                emitFeedback(
                    message = "Backup restore failed: ${err.message ?: "invalid JSON"}",
                    severity = FeedbackSeverity.ERROR,
                )
            }
        }
    }

    // Wave 1 settings toggles
    fun setShowOngoingNotification(enabled: Boolean) {
        viewModelScope.launch {
            container.settingsRepository.setShowOngoingNotification(enabled)
            if (!enabled) {
                container.ongoingNotificationManager.cancelOnBackground()
            } else {
                val cur = container.settingsRepository.current()
                container.ongoingNotificationManager.updateOnBackground(
                    active = container.tracker.activeState.value,
                    enabled = true,
                    paused = cur.scrobblingPaused,
                    loved = container.nowPlayingLoved.value,
                    thirdAction = cur.notificationThirdAction,
                    pendingCount = pendingCount.value,
                )
            }
        }
    }

    fun setNotificationThirdAction(mode: String) {
        viewModelScope.launch {
            container.settingsRepository.setNotificationThirdAction(mode)
            val cur = container.settingsRepository.current()
            if (cur.showOngoingNotification) {
                container.ongoingNotificationManager.updateOnBackground(
                    active = container.tracker.activeState.value,
                    enabled = true,
                    paused = cur.scrobblingPaused,
                    loved = container.nowPlayingLoved.value,
                    thirdAction = cur.notificationThirdAction,
                    pendingCount = pendingCount.value,
                )
            }
        }
    }

    fun setPromptNewMediaApps(enabled: Boolean) {
        viewModelScope.launch {
            container.settingsRepository.setPromptNewMediaApps(enabled)
        }
    }

    fun setRecognitionScrobblingEnabled(enabled: Boolean) {
        viewModelScope.launch {
            container.settingsRepository.setRecognitionScrobblingEnabled(enabled)
        }
    }

    fun setRecognitionPackageEnabled(packageName: String, enabled: Boolean) {
        viewModelScope.launch {
            container.settingsRepository.setRecognitionPackageEnabled(packageName, enabled)
        }
    }

    fun setRecognitionCooldownMinutes(minutes: Int) {
        viewModelScope.launch {
            container.settingsRepository.setRecognitionCooldownMinutes(minutes)
        }
    }

    fun setSyncPlayerRatingToLove(enabled: Boolean) {
        viewModelScope.launch {
            container.settingsRepository.setSyncPlayerRatingToLove(enabled)
        }
    }

    fun setSyncPlayerUnlove(enabled: Boolean) {
        viewModelScope.launch {
            container.settingsRepository.setSyncPlayerUnlove(enabled)
        }
    }

    fun setBlocklistDefaultAction(action: String) {
        viewModelScope.launch {
            container.settingsRepository.setBlocklistDefaultAction(action)
        }
    }

    fun setLocalLogEnabled(enabled: Boolean) {
        viewModelScope.launch {
            container.settingsRepository.setLocalLogEnabled(enabled)
        }
    }

    fun setSyncEditRulesToServer(enabled: Boolean) {
        viewModelScope.launch {
            container.settingsRepository.setSyncEditRulesToServer(enabled)
        }
    }

    // ==================== Wave 2: Entity Info & Personal Tags ====================

    fun openEntityInfo(target: EntityLookupTarget) {
        _entityInfoState.value = EntityInfoUiState(target = target, loading = true)
        latestWinsRunner.launch(
            slot = AsyncReadSlot.ENTITY_INFO,
            block = {
                val cur = container.settingsRepository.current()
                val token = container.tokenStore.getToken()
                val info = when (target.entityType) {
                    "album" -> container.api.fetchAlbumInfo(
                        cur.serverOrigin,
                        token,
                        target.artist,
                        target.album.orEmpty(),
                    )
                    "track" -> container.api.fetchTrackInfo(
                        cur.serverOrigin,
                        token,
                        target.artist,
                        target.track.orEmpty(),
                    )
                    else -> container.api.fetchArtistInfo(cur.serverOrigin, token, target.artist)
                }
                val tagsResp = if (!token.isNullOrBlank()) {
                    runCatchingCancellable {
                        container.api.fetchEntityPersonalTags(
                            origin = cur.serverOrigin,
                            token = token,
                            entityType = target.entityType,
                            artist = target.artist,
                            album = target.album,
                            track = target.track,
                        )
                    }.getOrNull()
                } else {
                    null
                }
                val obsessions = if (target.entityType == "track" && !token.isNullOrBlank()) {
                    runCatchingCancellable {
                        container.api.fetchObsessions(cur.serverOrigin, token)
                    }.getOrNull()
                } else {
                    null
                }
                EntityInfoLoadResult(
                    info = info,
                    personalTags = tagsResp?.tags ?: info.viewerTags.orEmpty(),
                    tagVisibility = tagsResp?.visibility ?: cur.defaultVisibility,
                    activeObsession = obsessions?.active,
                )
            },
            onSuccess = { loaded ->
                _entityInfoState.value = _entityInfoState.value.copy(
                    loading = false,
                    info = loaded.info,
                    error = null,
                    personalTags = loaded.personalTags,
                    tagVisibility = loaded.tagVisibility,
                    activeObsession = loaded.activeObsession,
                )
            },
            onError = { err ->
                _entityInfoState.value = _entityInfoState.value.copy(
                    loading = false,
                    error = err.message ?: "Could not load details from server.",
                )
            },
        )
    }

    fun closeEntityInfo() {
        latestWinsRunner.cancel(AsyncReadSlot.ENTITY_INFO)
        _entityInfoState.value = EntityInfoUiState()
    }

    fun clearEntityPlayerError() {
        _entityInfoState.value = _entityInfoState.value.copy(playerLaunchError = null)
    }

    fun addPersonalTags(rawTags: List<String>, visibility: String) {
        val target = _entityInfoState.value.target ?: return
        val cleanTags = rawTags.map { it.trim() }.filter { it.isNotEmpty() }.take(10)
        if (cleanTags.isEmpty()) return
        _entityInfoState.value = _entityInfoState.value.copy(tagBusy = true, tagError = null)
        viewModelScope.launch {
            val cur = container.settingsRepository.current()
            val token = container.tokenStore.getToken() ?: return@launch
            try {
                val updated = container.api.addEntityPersonalTags(
                    origin = cur.serverOrigin,
                    token = token,
                    entityType = target.entityType,
                    artist = target.artist,
                    album = target.album,
                    track = target.track,
                    tags = cleanTags,
                    visibility = visibility,
                )
                _entityInfoState.value = _entityInfoState.value.copy(
                    tagBusy = false,
                    personalTags = updated,
                    tagVisibility = visibility,
                )
            } catch (err: Exception) {
                _entityInfoState.value = _entityInfoState.value.copy(
                    tagBusy = false,
                    tagError = err.message ?: "Could not save tags.",
                )
            }
        }
    }

    fun removePersonalTag(tag: String) {
        val target = _entityInfoState.value.target ?: return
        _entityInfoState.value = _entityInfoState.value.copy(tagBusy = true, tagError = null)
        viewModelScope.launch {
            val cur = container.settingsRepository.current()
            val token = container.tokenStore.getToken() ?: return@launch
            try {
                val updated = container.api.removeEntityPersonalTag(
                    origin = cur.serverOrigin,
                    token = token,
                    entityType = target.entityType,
                    artist = target.artist,
                    album = target.album,
                    track = target.track,
                    tag = tag,
                )
                _entityInfoState.value = _entityInfoState.value.copy(
                    tagBusy = false,
                    personalTags = updated,
                )
            } catch (err: Exception) {
                _entityInfoState.value = _entityInfoState.value.copy(
                    tagBusy = false,
                    tagError = err.message ?: "Could not remove tag.",
                )
            }
        }
    }

    fun toggleTrackLoveFromInfo() {
        val target = _entityInfoState.value.target ?: return
        val info = _entityInfoState.value.info ?: return
        if (target.entityType != "track") return
        val previousLoved = info.stats.viewerLoved ?: false
        val previousLoveCount = info.stats.loveCount
        val nextLoved = !previousLoved
        _entityInfoState.value = _entityInfoState.value.copy(
            info = info.copy(
                stats = info.stats.copy(
                    viewerLoved = nextLoved,
                    loveCount = ((previousLoveCount ?: 0) + if (nextLoved) 1 else -1).coerceAtLeast(0),
                )
            )
        )
        viewModelScope.launch {
            when (
                val result = container.loveSyncRepository.submitLove(
                    artist = target.artist,
                    track = target.track.orEmpty(),
                    album = target.album,
                    recordingMsid = null,
                    loved = nextLoved,
                )
            ) {
                is LoveSyncResult.Synced -> Unit
                is LoveSyncResult.Queued -> {
                    emitFeedback(
                        if (nextLoved) {
                            "Queued love for \"${target.track}\" offline"
                        } else {
                            "Queued unlove for \"${target.track}\" offline"
                        }
                    )
                }
                is LoveSyncResult.AuthExpired, is LoveSyncResult.PermanentError, is LoveSyncResult.NotConnected -> {
                    val latestInfo = _entityInfoState.value.info
                    if (latestInfo != null && _entityInfoState.value.target == target) {
                        _entityInfoState.value = _entityInfoState.value.copy(
                            info = latestInfo.copy(
                                stats = latestInfo.stats.copy(
                                    viewerLoved = previousLoved,
                                    loveCount = previousLoveCount,
                                )
                            )
                        )
                    }
                    when (result) {
                        is LoveSyncResult.AuthExpired -> emitFeedback(
                            message = "Session expired — please sign in again",
                            severity = FeedbackSeverity.ERROR,
                        )
                        is LoveSyncResult.PermanentError -> emitFeedback(
                            message = result.message,
                            severity = FeedbackSeverity.ERROR,
                            actionLabel = "Retry",
                            onAction = { toggleTrackLoveFromInfo() },
                        )
                        else -> Unit
                    }
                }
            }
        }
    }

    fun setObsessionFromInfo(reason: String) {
        val target = _entityInfoState.value.target ?: return
        if (target.entityType != "track") return
        _entityInfoState.value = _entityInfoState.value.copy(obsessionBusy = true)
        viewModelScope.launch {
            val cur = container.settingsRepository.current()
            val token = container.tokenStore.getToken()
            if (token.isNullOrBlank()) {
                _entityInfoState.value = _entityInfoState.value.copy(obsessionBusy = false)
                emitFeedback(
                    message = "Sign in to pin an obsession.",
                    severity = FeedbackSeverity.ERROR,
                )
                return@launch
            }
            runCatching {
                val active = container.api.setObsession(
                    origin = cur.serverOrigin,
                    token = token,
                    artist = target.artist,
                    track = target.track.orEmpty(),
                    album = target.album.orEmpty(),
                    recordingMbid = _entityInfoState.value.info?.mbids?.recordingMbid,
                    reason = reason,
                    visibility = cur.defaultVisibility,
                )
                _entityInfoState.value = _entityInfoState.value.copy(obsessionBusy = false, activeObsession = active)
                _uiState.value = _uiState.value.copy(activeObsession = active)
            }.onFailure { err ->
                if (err is ApiException && err.isAuthError) {
                    container.settingsRepository.setAuthExpired(true)
                }
                _entityInfoState.value = _entityInfoState.value.copy(obsessionBusy = false)
                emitFeedback(
                    message = err.message?.takeIf { it.isNotBlank() } ?: "Could not pin obsession. Check your connection.",
                    severity = FeedbackSeverity.ERROR,
                    actionLabel = "Retry",
                    onAction = { setObsessionFromInfo(reason) },
                )
            }
        }
    }

    fun clearObsessionFromInfo() {
        _entityInfoState.value = _entityInfoState.value.copy(obsessionBusy = true)
        viewModelScope.launch {
            val cur = container.settingsRepository.current()
            val token = container.tokenStore.getToken()
            if (token.isNullOrBlank()) {
                _entityInfoState.value = _entityInfoState.value.copy(obsessionBusy = false)
                emitFeedback(
                    message = "Sign in to clear your obsession.",
                    severity = FeedbackSeverity.ERROR,
                )
                return@launch
            }
            runCatching {
                container.api.clearObsession(cur.serverOrigin, token)
                _entityInfoState.value = _entityInfoState.value.copy(obsessionBusy = false, activeObsession = null)
                _uiState.value = _uiState.value.copy(activeObsession = null)
            }.onFailure { err ->
                if (err is ApiException && err.isAuthError) {
                    container.settingsRepository.setAuthExpired(true)
                }
                _entityInfoState.value = _entityInfoState.value.copy(obsessionBusy = false)
                emitFeedback(
                    message = err.message?.takeIf { it.isNotBlank() } ?: "Could not clear obsession. Check your connection.",
                    severity = FeedbackSeverity.ERROR,
                    actionLabel = "Retry",
                    onAction = { clearObsessionFromInfo() },
                )
            }
        }
    }

    // ==================== Wave 2: History Browser ====================

    fun loadHistoryInitial() {
        val generation = ++historyGeneration
        historyJob?.cancel()
        ++historyLoadMoreGeneration
        historyLoadMoreJob?.cancel()
        _historyState.value = _historyState.value.copy(
            loading = true,
            loadingMore = false,
            error = null,
            jumpLabel = null,
            jumpMinEpochSec = null,
            jumpMaxExclusiveEpochSec = null,
        )
        historyJob = viewModelScope.launch {
            try {
                val cur = container.settingsRepository.current()
                val token = container.tokenStore.getToken()
                if (token == null) {
                    if (historyGeneration == generation) {
                        _historyState.value = _historyState.value.copy(loading = false)
                    }
                    return@launch
                }
                val handle = cur.handle.ifBlank { cur.username }
                val tz = TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 60_000
                val page = container.api.fetchListensPage(cur.serverOrigin, token, cur.username, limit = 50, offset = 0)
                val months = try {
                    container.api.fetchActorActivity(cur.serverOrigin, token, handle, period = "all", tzOffsetMinutes = tz).calendarMonths
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    emptyList()
                }
                if (historyGeneration == generation) {
                    _historyState.value = _historyState.value.copy(
                        items = page.items,
                        loading = false,
                        hasMore = page.hasMore,
                        nextOffset = page.nextOffset,
                        nextMaxTs = page.nextMaxTs,
                        total = page.total,
                        calendarMonths = months,
                        error = null,
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Throwable) {
                if (historyGeneration == generation) {
                    _historyState.value = _historyState.value.copy(
                        loading = false,
                        error = err.message ?: "Could not load scrobble history.",
                    )
                }
            }
        }
    }

    fun retryHistoryLoad() {
        val st = _historyState.value
        val label = st.jumpLabel
        val minSec = st.jumpMinEpochSec
        val maxExclSec = st.jumpMaxExclusiveEpochSec
        if (label != null && minSec != null && maxExclSec != null) {
            fetchHistoryBounds(label, minSec, maxExclSec)
        } else {
            loadHistoryInitial()
        }
    }

    fun loadMoreHistory() {
        val st = _historyState.value
        if (st.loading || st.loadingMore || !st.hasMore) return
        val baseHistoryGeneration = historyGeneration
        val generation = ++historyLoadMoreGeneration
        historyLoadMoreJob?.cancel()
        _historyState.value = st.copy(loadingMore = true)
        historyLoadMoreJob = viewModelScope.launch {
            try {
                val cur = container.settingsRepository.current()
                val token = container.tokenStore.getToken()
                if (token == null) {
                    if (historyGeneration == baseHistoryGeneration && historyLoadMoreGeneration == generation) {
                        _historyState.value = _historyState.value.copy(loadingMore = false)
                    }
                    return@launch
                }
                val isJumpMode = st.jumpMaxExclusiveEpochSec != null
                val page = container.api.fetchListensPage(
                    origin = cur.serverOrigin,
                    token = token,
                    username = cur.username,
                    limit = 50,
                    offset = st.nextOffset,
                    maxTs = if (isJumpMode) st.jumpMaxExclusiveEpochSec else null,
                    minTs = if (isJumpMode) (st.jumpMinEpochSec?.minus(1L)?.coerceAtLeast(1L)) else null,
                    query = st.filterQuery,
                )
                if (historyGeneration == baseHistoryGeneration && historyLoadMoreGeneration == generation) {
                    val merged = (_historyState.value.items + page.items).distinctBy { "${it.id}_${it.listenedAt}" }
                    _historyState.value = _historyState.value.copy(
                        items = merged,
                        loadingMore = false,
                        hasMore = page.hasMore,
                        nextOffset = page.nextOffset,
                        nextMaxTs = page.nextMaxTs,
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Throwable) {
                if (historyGeneration == baseHistoryGeneration && historyLoadMoreGeneration == generation) {
                    if (err is ApiException && err.isAuthError) {
                        container.settingsRepository.setAuthExpired(true)
                    }
                    _historyState.value = _historyState.value.copy(
                        loadingMore = false,
                        error = err.message ?: "Could not load older plays.",
                    )
                }
            }
        }
    }

    fun jumpHistoryToDateUtcMillis(utcMillis: Long) {
        val date = utcDatePickerMillisToLocalDate(utcMillis)
        val (minSec, maxExclSec) = HistoryFilterHelper.dayBoundsEpochSec(date)
        val label = date.toString()
        fetchHistoryBounds(label, minSec, maxExclSec)
    }

    fun jumpHistoryToMonth(year: Int, month: Int) {
        val (minSec, maxExclSec) = HistoryFilterHelper.monthBoundsEpochSec(year, month)
        val mName = Month.of(month.coerceIn(1, 12)).getDisplayName(TextStyle.SHORT, Locale.getDefault())
        fetchHistoryBounds("$mName $year", minSec, maxExclSec)
    }

    private fun fetchHistoryBounds(label: String, minSec: Long, maxExclSec: Long) {
        val generation = ++historyGeneration
        historyJob?.cancel()
        ++historyLoadMoreGeneration
        historyLoadMoreJob?.cancel()
        _historyState.value = _historyState.value.copy(
            loading = true,
            loadingMore = false,
            error = null,
            jumpLabel = label,
            jumpMinEpochSec = minSec,
            jumpMaxExclusiveEpochSec = maxExclSec,
        )
        historyJob = viewModelScope.launch {
            try {
                val cur = container.settingsRepository.current()
                val token = container.tokenStore.getToken()
                if (token == null) {
                    if (historyGeneration == generation) {
                        _historyState.value = _historyState.value.copy(loading = false)
                    }
                    return@launch
                }
                val page = container.api.fetchListensPage(
                    origin = cur.serverOrigin,
                    token = token,
                    username = cur.username,
                    limit = 100,
                    offset = 0,
                    maxTs = maxExclSec,
                    minTs = (minSec - 1L).coerceAtLeast(1L),
                    query = _historyState.value.filterQuery,
                )
                if (historyGeneration == generation) {
                    _historyState.value = _historyState.value.copy(
                        items = page.items,
                        loading = false,
                        hasMore = page.hasMore,
                        nextOffset = page.nextOffset,
                        nextMaxTs = page.nextMaxTs,
                        total = page.total,
                        error = null,
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Throwable) {
                if (historyGeneration == generation) {
                    if (err is ApiException && err.isAuthError) {
                        container.settingsRepository.setAuthExpired(true)
                    }
                    _historyState.value = _historyState.value.copy(
                        loading = false,
                        error = err.message ?: "Date jump failed.",
                    )
                }
            }
        }
    }

    fun setHistoryFilterQuery(q: String) {
        _historyState.value = _historyState.value.copy(filterQuery = q)
        historySearchJob?.cancel()
        historySearchJob = viewModelScope.launch {
            delay(350L)
            val st = _historyState.value
            val cur = container.settingsRepository.current()
            val token = container.tokenStore.getToken() ?: return@launch
            val isJumpMode = st.jumpMaxExclusiveEpochSec != null
            runCatching {
                val page = container.api.fetchListensPage(
                    origin = cur.serverOrigin,
                    token = token,
                    username = cur.username,
                    limit = if (isJumpMode) 100 else 50,
                    offset = 0,
                    maxTs = if (isJumpMode) st.jumpMaxExclusiveEpochSec else null,
                    minTs = if (isJumpMode) (st.jumpMinEpochSec?.minus(1L)?.coerceAtLeast(1L)) else null,
                    query = q,
                )
                _historyState.value = _historyState.value.copy(
                    items = page.items,
                    loading = false,
                    hasMore = page.hasMore,
                    nextOffset = page.nextOffset,
                    nextMaxTs = page.nextMaxTs,
                    total = page.total,
                    error = null,
                )
            }.onFailure { err ->
                if (err is ApiException && err.isAuthError) {
                    container.settingsRepository.setAuthExpired(true)
                }
            }
        }
    }

    fun toggleHistorySpinLove(item: MobileListenDto) {
        val nextLoved = !item.loved
        _historyState.value = _historyState.value.copy(
            items = _historyState.value.items.map { if (it.id == item.id) it.copy(loved = nextLoved) else it }
        )
        viewModelScope.launch {
            when (
                val result = container.loveSyncRepository.submitLove(
                    artist = item.artist,
                    track = item.track,
                    album = item.album,
                    recordingMsid = item.id,
                    loved = nextLoved,
                )
            ) {
                is LoveSyncResult.Synced -> Unit
                is LoveSyncResult.Queued -> {
                    emitFeedback(
                        if (nextLoved) {
                            "Queued love for \"${item.track}\" offline"
                        } else {
                            "Queued unlove for \"${item.track}\" offline"
                        }
                    )
                }
                is LoveSyncResult.AuthExpired, is LoveSyncResult.PermanentError, is LoveSyncResult.NotConnected -> {
                    _historyState.value = _historyState.value.copy(
                        items = _historyState.value.items.map { if (it.id == item.id) it.copy(loved = !nextLoved) else it }
                    )
                    when (result) {
                        is LoveSyncResult.AuthExpired -> emitFeedback(
                            message = "Session expired — please sign in again",
                            severity = FeedbackSeverity.ERROR,
                        )
                        is LoveSyncResult.PermanentError -> emitFeedback(
                            message = result.message,
                            severity = FeedbackSeverity.ERROR,
                            actionLabel = "Retry",
                            onAction = { toggleHistorySpinLove(item) },
                        )
                        else -> Unit
                    }
                }
            }
        }
    }

    fun editHistorySpin(
        item: MobileListenDto,
        artist: String,
        track: String,
        album: String,
        albumArtist: String? = null,
        rememberRule: Boolean = false,
        applyToMatching: Boolean = false,
    ) {
        viewModelScope.launch {
            val cur = container.settingsRepository.current()
            val token = container.tokenStore.getToken() ?: return@launch
            runCatching {
                val updated = container.api.updateScrobble(
                    origin = cur.serverOrigin,
                    token = token,
                    scrobbleId = item.id,
                    artist = artist.trim(),
                    track = track.trim(),
                    album = album.trim(),
                    albumArtist = albumArtist,
                    rememberRule = rememberRule.takeIf { it },
                    applyToMatching = applyToMatching.takeIf { it },
                )
                _historyState.value = _historyState.value.copy(
                    items = _historyState.value.items.map {
                        if (it.id == item.id) {
                            it.copy(
                                artist = updated.artist,
                                track = updated.track,
                                album = updated.album,
                                albumArtist = updated.albumArtist,
                            )
                        } else {
                            it
                        }
                    }
                )
                emitFeedback("Updated \"${updated.track}\"")
            }.onFailure { err ->
                if (err is ApiException && err.isAuthError) {
                    container.settingsRepository.setAuthExpired(true)
                }
                emitFeedback(
                    message = err.message ?: "Could not update scrobble",
                    severity = FeedbackSeverity.ERROR,
                    actionLabel = "Retry",
                    onAction = { editHistorySpin(item, artist, track, album, albumArtist, rememberRule, applyToMatching) },
                )
            }
        }
    }

    fun deleteHistorySpin(item: MobileListenDto) {
        viewModelScope.launch {
            val cur = container.settingsRepository.current()
            val token = container.tokenStore.getToken() ?: return@launch
            val epochSec = runCatching { Instant.parse(item.listenedAt).epochSecond }.getOrNull()
            runCatching {
                container.api.deleteListen(cur.serverOrigin, token, item.id, epochSec)
                _historyState.value = _historyState.value.copy(
                    items = _historyState.value.items.filterNot { it.id == item.id }
                )
                emitFeedback("Deleted \"${item.track}\"")
            }.onFailure { err ->
                if (err is ApiException && err.isAuthError) {
                    container.settingsRepository.setAuthExpired(true)
                }
                emitFeedback(
                    message = err.message ?: "Delete failed",
                    severity = FeedbackSeverity.ERROR,
                    actionLabel = "Retry",
                    onAction = { deleteHistorySpin(item) },
                )
            }
        }
    }

    // ==================== Wave 2: Search & Random Picker ====================

    fun updateSearchQuery(query: String) {
        if (query.isBlank()) {
            latestWinsRunner.cancel(AsyncReadSlot.SEARCH)
            _searchState.value = _searchState.value.copy(
                query = query,
                loading = false,
                results = null,
                error = null,
            )
        } else {
            _searchState.value = _searchState.value.copy(query = query)
        }
    }

    fun setSearchScope(scope: String) {
        _searchState.value = _searchState.value.copy(scope = scope)
        if (_searchState.value.query.isNotBlank()) {
            executeSearch(_searchState.value.query)
        }
    }

    fun executeSearch(query: String) {
        val clean = query.trim()
        if (clean.isEmpty()) return
        val scope = _searchState.value.scope
        _searchState.value = _searchState.value.copy(query = clean, loading = true, error = null)
        latestWinsRunner.launch(
            slot = AsyncReadSlot.SEARCH,
            block = {
                container.settingsRepository.addRecentSearch(clean)
                val cur = container.settingsRepository.current()
                val token = container.tokenStore.getToken()
                container.api.search(
                    origin = cur.serverOrigin,
                    token = token,
                    query = clean,
                    scope = scope,
                )
            },
            onSuccess = { res ->
                _searchState.value = _searchState.value.copy(loading = false, results = res, error = null)
            },
            onError = { err ->
                _searchState.value = _searchState.value.copy(
                    loading = false,
                    error = err.message ?: "Search could not finish. Your query is still here. Try again.",
                )
            },
        )
    }

    fun clearRecentSearches() {
        viewModelScope.launch {
            container.settingsRepository.clearRecentSearches()
        }
    }

    fun pickRandom(type: String, period: String) {
        _searchState.value = _searchState.value.copy(
            randomType = type,
            randomPeriod = period,
            randomLoading = true,
            randomError = null,
        )
        latestWinsRunner.launch(
            slot = AsyncReadSlot.RANDOM_PICK,
            block = {
                val cur = container.settingsRepository.current()
                val token = container.tokenStore.getToken()
                if (token == null) {
                    null
                } else {
                    container.api.pickRandom(cur.serverOrigin, token, type = type, period = period)
                }
            },
            onSuccess = { pick ->
                if (pick != null) {
                    _searchState.value = _searchState.value.copy(
                        randomLoading = false,
                        randomPick = pick,
                        randomError = null,
                    )
                } else {
                    _searchState.value = _searchState.value.copy(randomLoading = false)
                }
            },
            onError = { err ->
                _searchState.value = _searchState.value.copy(
                    randomLoading = false,
                    randomError = err.message ?: "No matching plays found for a random pick.",
                )
            },
        )
    }

    // ==================== Wave 2: Charts, Activity, Report & Tags ====================

    fun setChartsSecondaryTab(tabIndex: Int) {
        _chartsState.value = _chartsState.value.copy(secondaryTab = tabIndex)
        refreshActiveChartsTab()
    }

    fun setChartsPeriod(period: String) {
        _chartsState.value = _chartsState.value.copy(period = period)
        refreshActiveChartsTab()
    }

    fun setChartsCategory(category: String) {
        _chartsState.value = _chartsState.value.copy(category = category)
        loadChartsPage(1)
    }

    fun refreshActiveChartsTab() {
        when (_chartsState.value.secondaryTab) {
            0 -> loadChartsPage(1)
            1 -> {
                loadActivity()
                loadReport(_chartsState.value.reportPeriod)
            }
            else -> loadTagCloud()
        }
    }

    fun loadChartsPage(page: Int) {
        val generation = ++chartsGeneration
        chartsJob?.cancel()
        val category = _chartsState.value.category
        val period = _chartsState.value.period
        _chartsState.value = _chartsState.value.copy(chartsLoading = true, chartsError = null)
        chartsJob = viewModelScope.launch {
            try {
                val cur = container.settingsRepository.current()
                val token = container.tokenStore.getToken()
                val handle = cur.handle.ifBlank { cur.username }
                val resp = container.api.fetchActorCharts(
                    origin = cur.serverOrigin,
                    token = token,
                    handle = handle,
                    category = category,
                    period = period,
                    page = page,
                    limit = 25,
                    includeDeltas = true,
                )
                if (chartsGeneration == generation) {
                    _chartsState.value = _chartsState.value.copy(chartsLoading = false, charts = resp, chartsError = null)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Throwable) {
                if (chartsGeneration == generation) {
                    _chartsState.value = _chartsState.value.copy(chartsLoading = false, chartsError = err.message ?: "Could not load charts.")
                }
            }
        }
    }

    fun loadActivity() {
        val generation = ++activityGeneration
        activityJob?.cancel()
        val period = _chartsState.value.period
        _chartsState.value = _chartsState.value.copy(activityLoading = true, activityError = null)
        activityJob = viewModelScope.launch {
            try {
                val cur = container.settingsRepository.current()
                val token = container.tokenStore.getToken()
                val handle = cur.handle.ifBlank { cur.username }
                val tz = TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 60_000
                val resp = container.api.fetchActorActivity(cur.serverOrigin, token, handle, period = period, tzOffsetMinutes = tz)
                if (activityGeneration == generation) {
                    _chartsState.value = _chartsState.value.copy(activityLoading = false, activity = resp, activityError = null)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Throwable) {
                if (activityGeneration == generation) {
                    _chartsState.value = _chartsState.value.copy(activityLoading = false, activityError = err.message ?: "Could not load activity.")
                }
            }
        }
    }

    fun loadReport(period: String) {
        val generation = ++reportGeneration
        reportJob?.cancel()
        _chartsState.value = _chartsState.value.copy(reportPeriod = period, reportLoading = true, reportError = null)
        reportJob = viewModelScope.launch {
            try {
                val cur = container.settingsRepository.current()
                val token = container.tokenStore.getToken()
                val handle = cur.handle.ifBlank { cur.username }
                val tz = TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 60_000
                val resp = container.api.fetchActorReport(cur.serverOrigin, token, handle, period = period, tzOffsetMinutes = tz)
                if (reportGeneration == generation) {
                    _chartsState.value = _chartsState.value.copy(reportLoading = false, report = resp, reportError = null)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Throwable) {
                if (reportGeneration == generation) {
                    _chartsState.value = _chartsState.value.copy(reportLoading = false, reportError = err.message ?: "Report unavailable.")
                }
            }
        }
    }

    fun loadTagCloud() {
        val generation = ++tagCloudGeneration
        tagCloudJob?.cancel()
        _chartsState.value = _chartsState.value.copy(tagCloudLoading = true, tagError = null)
        tagCloudJob = viewModelScope.launch {
            try {
                val cur = container.settingsRepository.current()
                val token = container.tokenStore.getToken()
                val handle = cur.handle.ifBlank { cur.username }
                val resp = container.api.fetchActorTagCloud(cur.serverOrigin, token, handle, limit = 60)
                if (tagCloudGeneration == generation) {
                    _chartsState.value = _chartsState.value.copy(tagCloudLoading = false, tagCloud = resp, tagError = null)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Throwable) {
                if (tagCloudGeneration == generation) {
                    _chartsState.value = _chartsState.value.copy(tagCloudLoading = false, tagError = err.message ?: "Could not load tags.")
                }
            }
        }
    }

    fun selectTagForDetail(tag: String) {
        val generation = ++tagDetailGeneration
        tagDetailJob?.cancel()
        _chartsState.value = _chartsState.value.copy(selectedTag = tag, tagDetailLoading = true, tagError = null)
        tagDetailJob = viewModelScope.launch {
            try {
                val cur = container.settingsRepository.current()
                val token = container.tokenStore.getToken()
                val detail = container.api.fetchTagDetail(cur.serverOrigin, token, tag)
                if (tagDetailGeneration == generation) {
                    _chartsState.value = _chartsState.value.copy(tagDetailLoading = false, tagDetail = detail)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Throwable) {
                if (tagDetailGeneration == generation) {
                    _chartsState.value = _chartsState.value.copy(tagDetailLoading = false, tagError = err.message ?: "Could not load tag details.")
                }
            }
        }
    }

    fun clearSelectedTag() {
        ++tagDetailGeneration
        tagDetailJob?.cancel()
        _chartsState.value = _chartsState.value.copy(selectedTag = null, tagDetail = null, tagDetailLoading = false)
    }

    // ==================== Wave 2: Friends & Taste Compare ====================

    fun loadFriends() {
        _friendsState.value = _friendsState.value.copy(loading = true, error = null)
        latestWinsRunner.launch(
            slot = AsyncReadSlot.FRIENDS_FEED,
            block = {
                val cur = container.settingsRepository.current()
                val token = container.tokenStore.getToken()
                if (token == null) {
                    null
                } else {
                    val handle = cur.handle.ifBlank { cur.username }
                    val feed = container.api.fetchFriends(cur.serverOrigin, token)
                    val neighbors = runCatchingCancellable {
                        container.api.fetchNeighbors(cur.serverOrigin, token, handle)
                    }.getOrNull()
                    FriendsFeedLoadResult(feed = feed, neighbors = neighbors)
                }
            },
            onSuccess = { loaded ->
                if (loaded != null) {
                    _friendsState.value = _friendsState.value.copy(
                        loading = false,
                        feed = loaded.feed,
                        neighbors = loaded.neighbors,
                        error = null,
                    )
                } else {
                    _friendsState.value = _friendsState.value.copy(loading = false)
                }
            },
            onError = { err ->
                _friendsState.value = _friendsState.value.copy(
                    loading = false,
                    error = err.message ?: "Could not load friends feed.",
                )
            },
        )
    }

    fun openFriendDetail(friend: FollowingActorDto) {
        latestWinsRunner.cancel(AsyncReadSlot.TASTE_COMPARE)
        _friendsState.value = _friendsState.value.copy(
            selectedFriend = friend,
            friendChartsLoading = true,
            friendCharts = null,
            friendChartsError = null,
            compareLoading = false,
            comparison = null,
            compareError = null,
        )
        loadFriendCharts(friend)
    }

    fun retryFriendCharts() {
        val friend = _friendsState.value.selectedFriend ?: return
        _friendsState.value = _friendsState.value.copy(
            friendChartsLoading = true,
            friendChartsError = null,
        )
        loadFriendCharts(friend)
    }

    private fun loadFriendCharts(friend: FollowingActorDto) {
        latestWinsRunner.launch(
            slot = AsyncReadSlot.FRIEND_CHARTS,
            block = {
                val cur = container.settingsRepository.current()
                val token = container.tokenStore.getToken()
                container.api.fetchActorCharts(
                    cur.serverOrigin,
                    token,
                    friend.handle,
                    category = "artists",
                    period = "30d",
                    limit = 15,
                    includeDeltas = false,
                )
            },
            onSuccess = { charts ->
                if (_friendsState.value.selectedFriend?.handle == friend.handle) {
                    _friendsState.value = _friendsState.value.copy(
                        friendChartsLoading = false,
                        friendCharts = charts,
                        friendChartsError = null,
                    )
                }
            },
            onError = { err ->
                if (_friendsState.value.selectedFriend?.handle == friend.handle) {
                    _friendsState.value = _friendsState.value.copy(
                        friendChartsLoading = false,
                        friendChartsError = err.message?.takeIf { it.isNotBlank() } ?: "Could not load top artists.",
                    )
                }
            },
        )
    }

    fun closeFriendDetail() {
        latestWinsRunner.cancel(AsyncReadSlot.FRIEND_CHARTS)
        latestWinsRunner.cancel(AsyncReadSlot.TASTE_COMPARE)
        _friendsState.value = _friendsState.value.copy(
            selectedFriend = null,
            friendChartsLoading = false,
            friendCharts = null,
            friendChartsError = null,
            compareLoading = false,
            comparison = null,
            compareError = null,
        )
    }

    fun compareTasteWith(friendHandle: String, period: String) {
        _friendsState.value = _friendsState.value.copy(comparePeriod = period, compareLoading = true, compareError = null)
        latestWinsRunner.launch(
            slot = AsyncReadSlot.TASTE_COMPARE,
            block = {
                val cur = container.settingsRepository.current()
                val token = container.tokenStore.getToken()
                val myHandle = cur.handle.ifBlank { cur.username }
                container.api.fetchTasteCompare(cur.serverOrigin, token, myHandle, friendHandle, period)
            },
            onSuccess = { cmp ->
                _friendsState.value = _friendsState.value.copy(
                    compareLoading = false,
                    comparison = cmp,
                    compareError = null,
                )
            },
            onError = { err ->
                _friendsState.value = _friendsState.value.copy(
                    compareLoading = false,
                    compareError = err.message ?: "Could not compare taste.",
                )
            },
        )
    }

    fun followActor(target: String) {
        val cleaned = target.trim()
        if (cleaned.isEmpty()) return
        viewModelScope.launch {
            val cur = container.settingsRepository.current()
            val token = container.tokenStore.getToken() ?: return@launch
            runCatching {
                container.api.followActor(cur.serverOrigin, token, cleaned)
            }.onSuccess { res ->
                val stateMsg = if (res.state == "pending") "Follow request sent to ${res.targetHandle.ifBlank { cleaned }}" else "Now following ${res.targetHandle.ifBlank { cleaned }}"
                emitFeedback(stateMsg)
                loadFriends()
            }.onFailure { err ->
                if (err is ApiException && err.isAuthError) {
                    container.settingsRepository.setAuthExpired(true)
                }
                emitFeedback(err.message ?: "Could not follow listener", FeedbackSeverity.ERROR)
            }
        }
    }

    fun unfollowActor(followId: String) {
        if (followId.isBlank()) return
        viewModelScope.launch {
            val cur = container.settingsRepository.current()
            val token = container.tokenStore.getToken() ?: return@launch
            runCatching {
                container.api.unfollowActor(cur.serverOrigin, token, followId)
            }.onSuccess {
                emitFeedback("Unfollowed listener")
                loadFriends()
            }.onFailure { err ->
                if (err is ApiException && err.isAuthError) {
                    container.settingsRepository.setAuthExpired(true)
                }
                emitFeedback(err.message ?: "Could not unfollow listener", FeedbackSeverity.ERROR)
            }
        }
    }

    fun approveFollowRequest(followId: String) {
        if (followId.isBlank()) return
        viewModelScope.launch {
            val cur = container.settingsRepository.current()
            val token = container.tokenStore.getToken() ?: return@launch
            runCatching {
                container.api.approveFollowRequest(cur.serverOrigin, token, followId)
            }.onSuccess {
                emitFeedback("Follow request approved")
                loadFriends()
            }.onFailure { err ->
                if (err is ApiException && err.isAuthError) {
                    container.settingsRepository.setAuthExpired(true)
                }
                emitFeedback(err.message ?: "Could not approve request", FeedbackSeverity.ERROR)
            }
        }
    }

    fun rejectFollowRequest(followId: String) {
        if (followId.isBlank()) return
        viewModelScope.launch {
            val cur = container.settingsRepository.current()
            val token = container.tokenStore.getToken() ?: return@launch
            runCatching {
                container.api.rejectFollowRequest(cur.serverOrigin, token, followId)
            }.onSuccess {
                emitFeedback("Follow request declined")
                loadFriends()
            }.onFailure { err ->
                if (err is ApiException && err.isAuthError) {
                    container.settingsRepository.setAuthExpired(true)
                }
                emitFeedback(err.message ?: "Could not decline request", FeedbackSeverity.ERROR)
            }
        }
    }

    fun postCollageToFediverse(caption: String, postToMastodon: Boolean, mastodonMode: String) {
        val spec = _collageState.value.spec
        if (spec.category != "albums") {
            emitFeedback("Server Fediverse posting supports album collages only.", FeedbackSeverity.INFO)
            return
        }
        _collageState.value = _collageState.value.copy(posting = true)
        viewModelScope.launch {
            val cur = container.settingsRepository.current()
            val token = container.tokenStore.getToken() ?: run {
                _collageState.value = _collageState.value.copy(posting = false)
                return@launch
            }
            runCatching {
                container.api.postCollage(
                    origin = cur.serverOrigin,
                    token = token,
                    size = spec.clampedGridSize,
                    period = spec.period,
                    showLabels = spec.showLabels,
                    caption = caption,
                    postToMastodon = postToMastodon,
                    mastodonMode = mastodonMode,
                )
            }.onSuccess { res ->
                _collageState.value = _collageState.value.copy(posting = false)
                val msg = when {
                    res.mastodonUrl != null ->
                        if (mastodonMode == "boost") "Posted collage & boosted on ${cur.instanceDomain}"
                        else "Posted collage to Fediverse & ${cur.instanceDomain}"
                    !res.mastodonWarning.isNullOrBlank() -> "Posted collage. ${res.mastodonWarning}"
                    else -> "Posted collage to your followers"
                }
                emitFeedback(msg)
            }.onFailure { err ->
                if (err is ApiException && err.isAuthError) {
                    container.settingsRepository.setAuthExpired(true)
                }
                _collageState.value = _collageState.value.copy(posting = false)
                emitFeedback(err.message ?: "Could not post collage", FeedbackSeverity.ERROR)
            }
        }
    }

    // ==================== Wave 2: Collage Generator ====================

    fun generateCollage(spec: CollageSpec, forceRefresh: Boolean = false) {
        val generation = ++collageGeneration
        collageJob?.cancel()
        val canReuseLikely = !forceRefresh &&
            cachedCollageTiles != null &&
            cachedCollageBitmaps != null &&
            cachedCollageKey?.let {
                it.category == spec.category &&
                    it.period == spec.period &&
                    it.gridSize == spec.clampedGridSize &&
                    it.tileSizePx == spec.tileSizePx
            } == true
        _collageState.value = _collageState.value.copy(
            spec = spec,
            loading = !canReuseLikely,
            error = null,
        )
        collageJob = viewModelScope.launch {
            try {
                val cur = container.settingsRepository.current()
                val handle = cur.handle.ifBlank { cur.username }
                val dataKey = CollageDataKey(
                    category = spec.category,
                    period = spec.period,
                    gridSize = spec.clampedGridSize,
                    tileSizePx = spec.tileSizePx,
                    serverOrigin = cur.serverOrigin,
                    handle = handle,
                )

                val existingTiles = cachedCollageTiles
                val existingBitmaps = cachedCollageBitmaps
                if (!forceRefresh && cachedCollageKey == dataKey && existingTiles != null && existingBitmaps != null) {
                    val rendered = withContext(Dispatchers.Default) {
                        CollageGenerator.renderCollageBitmap(spec, existingTiles, existingBitmaps)
                    }
                    if (collageGeneration == generation) {
                        _collageState.value = _collageState.value.copy(
                            spec = spec,
                            loading = false,
                            items = existingTiles,
                            previewBitmap = rendered,
                            error = null,
                        )
                    }
                    return@launch
                }

                if (cachedCollageKey != dataKey) {
                    clearCollageCache()
                }
                if (collageGeneration == generation && !_collageState.value.loading) {
                    _collageState.value = _collageState.value.copy(loading = true)
                }

                val token = container.tokenStore.getToken()
                val chart = container.api.fetchActorCharts(
                    origin = cur.serverOrigin,
                    token = token,
                    handle = handle,
                    category = spec.category,
                    period = spec.period,
                    page = 1,
                    limit = spec.totalCells,
                    includeDeltas = false,
                )
                val tiles = chart.items.take(spec.totalCells).map { item ->
                    val title = if (spec.category == "albums") item.albumName ?: item.artistName else item.artistName
                    val sub = if (spec.category == "albums") item.artistName else ""
                    CollageTileData(
                        title = title,
                        subtitle = sub,
                        playCount = item.playCount,
                        coverUrl = item.coverUrl,
                        seed = "${item.artistName}:$title",
                    )
                }
                val urls = tiles.mapNotNull { it.coverUrl }
                val bitmaps = CollageGenerator.fetchCoverBitmaps(
                    client = container.coverArtOkHttpClient,
                    urls = urls,
                    maxEdgePx = spec.tileSizePx,
                )
                val rendered = withContext(Dispatchers.Default) {
                    CollageGenerator.renderCollageBitmap(spec, tiles, bitmaps)
                }
                if (collageGeneration == generation) {
                    cachedCollageKey = dataKey
                    cachedCollageTiles = tiles
                    cachedCollageBitmaps = bitmaps
                    _collageState.value = _collageState.value.copy(
                        spec = spec,
                        loading = false,
                        items = tiles,
                        previewBitmap = rendered,
                        error = null,
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Throwable) {
                if (collageGeneration == generation) {
                    _collageState.value = _collageState.value.copy(
                        loading = false,
                        error = err.message ?: "Could not generate collage.",
                    )
                }
            }
        }
    }

    private fun clearCollageCache() {
        cachedCollageKey = null
        cachedCollageTiles = null
        cachedCollageBitmaps = null
    }

    // ==================== Wave 2: Appearance, Digests, Automation, Proxy ====================

    fun setThemeMode(mode: String) {
        viewModelScope.launch {
            container.settingsRepository.setThemeMode(mode)
            WidgetRefreshWorker.enqueueImmediate(container.appContext)
        }
    }

    fun setDynamicColorEnabled(enabled: Boolean) {
        viewModelScope.launch {
            container.settingsRepository.setDynamicColorEnabled(enabled)
        }
    }

    fun setSurfaceBlurEnabled(enabled: Boolean) {
        viewModelScope.launch {
            container.settingsRepository.setSurfaceBlurEnabled(enabled)
        }
    }

    fun setDigestWeeklyEnabled(enabled: Boolean) {
        viewModelScope.launch {
            container.settingsRepository.setDigestWeeklyEnabled(enabled)
            DigestSchedulePlanner.syncSchedule(container.appContext, container.settingsRepository.current())
        }
    }

    fun setDigestMonthlyEnabled(enabled: Boolean) {
        viewModelScope.launch {
            container.settingsRepository.setDigestMonthlyEnabled(enabled)
            DigestSchedulePlanner.syncSchedule(container.appContext, container.settingsRepository.current())
        }
    }

    fun setDigestYearlyEnabled(enabled: Boolean) {
        viewModelScope.launch {
            container.settingsRepository.setDigestYearlyEnabled(enabled)
            DigestSchedulePlanner.syncSchedule(container.appContext, container.settingsRepository.current())
        }
    }

    fun setAutomationIntentsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            container.settingsRepository.setAutomationIntentsEnabled(enabled)
        }
    }

    fun setAutomationRequireSecret(require: Boolean) {
        viewModelScope.launch {
            container.settingsRepository.setAutomationRequireSecret(require)
            if (require && container.tokenStore.getAutomationSecret().isNullOrBlank()) {
                _automationSecretPreview.value = container.tokenStore.rotateAutomationSecret()
            }
        }
    }

    fun rotateAutomationSecret() {
        viewModelScope.launch {
            _automationSecretPreview.value = container.tokenStore.rotateAutomationSecret()
        }
    }

    fun clearAutomationSecret() {
        viewModelScope.launch {
            container.tokenStore.clearAutomationSecret()
            _automationSecretPreview.value = null
        }
    }

    fun saveProxySettings(type: String, host: String, port: Int, username: String, password: String) {
        val validation = ProxyClientFactory.validateProxyConfig(type, host, port)
        if (validation is ProxyValidationResult.Invalid) {
            _proxyTestStatus.value = validation.message
            return
        }
        viewModelScope.launch {
            container.settingsRepository.setProxyConfig(type, host, port)
            if (type == AppSettings.PROXY_NONE) {
                container.tokenStore.clearProxyCredentials()
                _proxyUsernamePreview.value = ""
                _proxyHasPassword.value = false
                _proxyTestStatus.value = "Direct connection restored."
            } else {
                if (username.isNotBlank() || password.isNotEmpty()) {
                    container.tokenStore.saveProxyCredentials(username, password)
                }
                _proxyUsernamePreview.value = container.tokenStore.getProxyUsername().orEmpty()
                _proxyHasPassword.value = !container.tokenStore.getProxyPassword().isNullOrEmpty()
                _proxyTestStatus.value = "Saved $type proxy ($host:$port)."
            }
            container.refreshProxyClientFromSettings()
        }
    }

    fun clearProxyCredentials() {
        viewModelScope.launch {
            container.tokenStore.clearProxyCredentials()
            _proxyUsernamePreview.value = ""
            _proxyHasPassword.value = false
            _proxyTestStatus.value = "Cleared saved proxy credentials."
            container.refreshProxyClientFromSettings()
        }
    }

    fun testProxyConnection() {
        _proxyTestStatus.value = "Testing connection…"
        viewModelScope.launch {
            val cur = container.settingsRepository.current()
            if (cur.serverOrigin.isBlank()) {
                _proxyTestStatus.value = "Configure a FediScrobble server first."
                return@launch
            }
            runCatching {
                container.api.testConnection(cur.serverOrigin)
            }.onSuccess { ms ->
                _proxyTestStatus.value = "Connected in ${ms}ms"
            }.onFailure { err ->
                _proxyTestStatus.value = "Connection failed: ${err.message ?: "unknown error"}"
            }
        }
    }

    private suspend fun upsertSimpleRule(
        origArtist: String,
        origTrack: String,
        origAlbum: String,
        newArtist: String,
        newTrack: String,
        newAlbum: String,
    ) {
        container.database.simpleTagRuleDao().upsert(
            SimpleTagRuleEntity(
                origArtistNormalized = TagRuleEngine.normalizeKeyPart(origArtist),
                origTrackNormalized = TagRuleEngine.normalizeKeyPart(origTrack),
                origAlbumNormalized = TagRuleEngine.normalizeKeyPart(origAlbum),
                origArtist = origArtist.trim(),
                origTrack = origTrack.trim(),
                origAlbum = origAlbum.trim(),
                newArtist = newArtist.trim(),
                newTrack = newTrack.trim(),
                newAlbum = newAlbum.trim(),
                enabled = true,
                updatedAtMs = System.currentTimeMillis(),
            )
        )
    }

    private fun validateScrobbleFields(artist: String, track: String, album: String): String? = when {
        track.isBlank() -> "Track name is required."
        artist.isBlank() -> "Artist name is required."
        track.length > TagRuleEngine.MAX_FIELD_LENGTH -> "Track name must be ${TagRuleEngine.MAX_FIELD_LENGTH} characters or fewer."
        artist.length > TagRuleEngine.MAX_FIELD_LENGTH -> "Artist name must be ${TagRuleEngine.MAX_FIELD_LENGTH} characters or fewer."
        album.length > TagRuleEngine.MAX_FIELD_LENGTH -> "Album name must be ${TagRuleEngine.MAX_FIELD_LENGTH} characters or fewer."
        else -> null
    }

    private fun formatScrobbleEditError(err: ApiException, savedLocalRule: Boolean): String {
        val localNote = if (savedLocalRule) " Local tag rule was still saved." else ""
        return when {
            err.statusCode == 404 && !err.message.contains("Scrobble not found", ignoreCase = true) ->
                "Server update required to edit past scrobbles.$localNote"
            err.statusCode == 403 ->
                "You can only edit your own scrobbles.$localNote"
            else ->
                "${err.message}$localNote"
        }
    }

    fun shareActiveSpin(comment: String, postToMastodon: Boolean, mastodonMode: String = "boost") {
        viewModelScope.launch {
            val cur = container.settingsRepository.current()
            val token = container.tokenStore.getToken() ?: return@launch
            try {
                val res = container.api.shareSpin(
                    origin = cur.serverOrigin,
                    token = token,
                    useNowPlaying = true,
                    comment = comment,
                    postToMastodon = postToMastodon,
                    mastodonMode = mastodonMode,
                )
                val msg = when {
                    res.mastodonUrl != null ->
                        if (mastodonMode == "boost") "Shared spin & boosted on ${cur.instanceDomain}"
                        else "Shared spin & posted to ${cur.instanceDomain}"
                    !res.mastodonWarning.isNullOrBlank() -> "Shared spin. ${res.mastodonWarning}"
                    else -> "Shared spin to followers"
                }
                emitFeedback(msg)
            } catch (err: Exception) {
                if (err is ApiException && err.isAuthError) {
                    container.settingsRepository.setAuthExpired(true)
                }
                emitFeedback(
                    message = err.message ?: "Could not share spin",
                    severity = FeedbackSeverity.ERROR,
                )
            }
        }
    }

    fun shareRecentSpin(spinId: String, comment: String, postToMastodon: Boolean, mastodonMode: String = "boost") {
        viewModelScope.launch {
            val cur = container.settingsRepository.current()
            val token = container.tokenStore.getToken() ?: return@launch
            try {
                val res = container.api.shareSpin(
                    origin = cur.serverOrigin,
                    token = token,
                    scrobbleId = spinId,
                    comment = comment,
                    postToMastodon = postToMastodon,
                    mastodonMode = mastodonMode,
                )
                val msg = when {
                    res.mastodonUrl != null ->
                        if (mastodonMode == "boost") "Shared spin & boosted on ${cur.instanceDomain}"
                        else "Shared spin & posted to ${cur.instanceDomain}"
                    !res.mastodonWarning.isNullOrBlank() -> "Shared spin. ${res.mastodonWarning}"
                    else -> "Shared spin to followers"
                }
                emitFeedback(msg)
            } catch (err: Exception) {
                if (err is ApiException && err.isAuthError) {
                    container.settingsRepository.setAuthExpired(true)
                }
                emitFeedback(
                    message = err.message ?: "Could not share spin",
                    severity = FeedbackSeverity.ERROR,
                )
            }
        }
    }

    fun toggleSpinLove(spin: CachedSpinEntity) {
        val nextLoved = !spin.loved
        viewModelScope.launch {
            container.database.cachedSpinDao().setLoved(spin.id, nextLoved)
            when (
                val result = container.loveSyncRepository.submitLove(
                    artist = spin.artist,
                    track = spin.track,
                    album = spin.album,
                    recordingMsid = spin.id,
                    loved = nextLoved,
                )
            ) {
                is LoveSyncResult.Synced -> Unit
                is LoveSyncResult.Queued -> {
                    emitFeedback(
                        if (nextLoved) {
                            "Queued love for \"${spin.track}\" offline"
                        } else {
                            "Queued unlove for \"${spin.track}\" offline"
                        }
                    )
                }
                is LoveSyncResult.AuthExpired -> {
                    container.database.cachedSpinDao().setLoved(spin.id, !nextLoved)
                    emitFeedback(
                        message = "Session expired — please sign in again",
                        severity = FeedbackSeverity.ERROR,
                    )
                }
                is LoveSyncResult.PermanentError -> {
                    container.database.cachedSpinDao().setLoved(spin.id, !nextLoved)
                    emitFeedback(
                        message = result.message,
                        severity = FeedbackSeverity.ERROR,
                    )
                }
                is LoveSyncResult.NotConnected -> {
                    container.database.cachedSpinDao().setLoved(spin.id, !nextLoved)
                }
            }
        }
    }

    fun deleteSpin(spin: CachedSpinEntity) {
        viewModelScope.launch {
            val cur = container.settingsRepository.current()
            val token = container.tokenStore.getToken() ?: return@launch
            val epochSec = runCatching { Instant.parse(spin.listenedAtIso).epochSecond }.getOrNull()
            try {
                container.api.deleteListen(
                    origin = cur.serverOrigin,
                    token = token,
                    recordingMsid = spin.id,
                    listenedAtEpochSec = epochSec,
                )
                container.database.cachedSpinDao().deleteById(spin.id)
                emitFeedback("Deleted \"${spin.track}\"")
            } catch (err: Exception) {
                emitFeedback(
                    message = err.message ?: "Delete failed",
                    severity = FeedbackSeverity.ERROR,
                )
            }
        }
    }

    fun togglePaused() {
        viewModelScope.launch {
            val cur = container.settingsRepository.current()
            container.settingsRepository.setScrobblingPaused(!cur.scrobblingPaused)
        }
    }

    fun togglePrivateSession() {
        viewModelScope.launch {
            val cur = container.settingsRepository.current()
            container.settingsRepository.setPrivateSession(!cur.privateSession)
        }
    }

    fun setThresholdPercent(percent: Int) {
        viewModelScope.launch {
            container.settingsRepository.setThresholdPercent(percent)
        }
    }

    fun setMinDurationSeconds(seconds: Int) {
        viewModelScope.launch {
            container.settingsRepository.setMinDurationSeconds(seconds)
        }
    }

    fun setMaxDelaySeconds(seconds: Int) {
        viewModelScope.launch {
            container.settingsRepository.setMaxDelaySeconds(seconds)
        }
    }

    fun setCleanYouTubeTags(clean: Boolean) {
        viewModelScope.launch {
            container.settingsRepository.setCleanYouTubeTags(clean)
        }
    }

    fun setCleanSpotifySmartShuffle(clean: Boolean) {
        viewModelScope.launch {
            container.settingsRepository.setCleanSpotifySmartShuffle(clean)
        }
    }

    fun setScrobbleSpotifyNonMusic(enabled: Boolean) {
        viewModelScope.launch {
            container.settingsRepository.setScrobbleSpotifyNonMusic(enabled)
        }
    }

    fun setScrobbleRemotePlayback(enabled: Boolean) {
        viewModelScope.launch {
            container.settingsRepository.setScrobbleRemotePlayback(enabled)
        }
    }

    fun setAutoFetchMissingAlbum(enabled: Boolean) {
        viewModelScope.launch {
            container.settingsRepository.setAutoFetchMissingAlbum(enabled)
        }
    }

    fun setAlbumLookupSource(source: String) {
        viewModelScope.launch {
            container.settingsRepository.setAlbumLookupSource(source)
        }
    }

    fun clearAlbumCache() {
        viewModelScope.launch {
            container.database.albumCacheDao().clearAll()
            emitFeedback("Cleared album cache")
        }
    }

    fun updateDefaultVisibility(visibility: String) {
        viewModelScope.launch {
            val cur = container.settingsRepository.current()
            val token = container.tokenStore.getToken() ?: return@launch
            try {
                val res = container.api.updateVisibility(cur.serverOrigin, token, visibility)
                container.settingsRepository.setVisibilityState(res.defaultVisibility, res.requireFollowApproval)
                emitFeedback("Default scope updated to ${res.defaultVisibility}")
            } catch (err: Exception) {
                emitFeedback(
                    message = err.message ?: "Failed to update visibility",
                    severity = FeedbackSeverity.ERROR,
                )
            }
        }
    }

    fun syncNow() {
        container.enqueueSync()
        emitFeedback("Queued offline sync")
    }

    fun retryPendingItem(id: Long) {
        viewModelScope.launch {
            container.database.pendingScrobbleDao().resetAttempts(id)
            container.enqueueSync()
            emitFeedback("Retrying queued spin")
        }
    }

    fun retryAllFailed() {
        viewModelScope.launch {
            container.database.pendingScrobbleDao().resetAllFailed()
            container.database.pendingLoveDao().resetAllFailed()
            container.enqueueSync()
            emitFeedback("Retrying failed queue items")
        }
    }

    fun editAndRetryPendingItem(id: Long, artist: String, track: String, album: String) {
        val cleanArtist = artist.trim()
        val cleanTrack = track.trim()
        val cleanAlbum = album.trim()
        if (cleanArtist.isEmpty() || cleanTrack.isEmpty()) return
        viewModelScope.launch {
            container.database.pendingScrobbleDao().updateMetadataAndReset(
                id = id,
                artist = cleanArtist,
                track = cleanTrack,
                album = cleanAlbum,
            )
            container.enqueueSync()
            emitFeedback("Updated tags and queued retry")
        }
    }

    fun deletePendingItem(id: Long) {
        viewModelScope.launch {
            container.database.pendingScrobbleDao().deleteById(id)
        }
    }

    fun retryPendingLove(id: Long) {
        viewModelScope.launch {
            container.database.pendingLoveDao().resetAttempts(id)
            container.enqueueSync()
            emitFeedback("Retrying queued love")
        }
    }

    fun deletePendingLove(id: Long) {
        viewModelScope.launch {
            container.database.pendingLoveDao().deleteById(id)
            emitFeedback("Removed queued love")
        }
    }

    fun clearFailedQueue() {
        viewModelScope.launch {
            container.database.pendingScrobbleDao().clearFailed()
            container.database.pendingLoveDao().deleteFailed()
        }
    }

    fun togglePlayerEnabled(pkg: String, enabled: Boolean, appName: String) {
        viewModelScope.launch {
            container.database.playerRuleDao().upsert(
                PlayerRuleEntity(
                    packageName = pkg,
                    appName = appName,
                    enabled = enabled,
                    autoDetected = false,
                    lastSeenAtMs = System.currentTimeMillis(),
                    reviewed = true,
                    prompted = true,
                )
            )
            container.newAppPromptNotificationManager.cancel(pkg)
            ListenerStateBus.requestSessionEvaluation()
        }
    }

    fun signOut() {
        sessionGeneration++
        pendingAccountSwitch = null
        _reauthAccountMismatch.value = null
        container.cancelSync()
        container.playbackMuteGuard.onListenerDisconnectedOrDestroyed()
        container.tracker.reset()
        ListenerStateBus.update { it.copy(lastSyncError = null) }
        resetInMemoryAccountState()
        clearFeedback()
        viewModelScope.launch {
            val cur = container.settingsRepository.current()
            val token = container.tokenStore.getToken()
            container.ongoingNotificationManager.cancelOnBackground()
            container.tokenStore.clearToken()
            container.database.cachedSpinDao().clearAll()
            container.database.pendingScrobbleDao().clearAll()
            container.database.pendingLoveDao().clearAll()
            container.settingsRepository.clearAccountSession()
            if (!token.isNullOrBlank() && cur.isConnected) {
                runCatching { container.api.logoutMobileToken(cur.serverOrigin, token) }
            }
        }
    }

    private fun cancelChartsAndHistoryJobs() {
        ++chartsGeneration
        chartsJob?.cancel()
        chartsJob = null
        ++activityGeneration
        activityJob?.cancel()
        activityJob = null
        ++reportGeneration
        reportJob?.cancel()
        reportJob = null
        ++tagCloudGeneration
        tagCloudJob?.cancel()
        tagCloudJob = null
        ++tagDetailGeneration
        tagDetailJob?.cancel()
        tagDetailJob = null
        ++historyGeneration
        historyJob?.cancel()
        historyJob = null
        ++historyLoadMoreGeneration
        historyLoadMoreJob?.cancel()
        historyLoadMoreJob = null
    }

    private fun resetInMemoryAccountState() {
        latestWinsRunner.cancelAll()
        collageJob?.cancel()
        collageJob = null
        cancelChartsAndHistoryJobs()
        historySearchJob?.cancel()
        historySearchJob = null
        clearCollageCache()
        container.setNowPlayingLoved(false)
        clearFeedback()
        _uiState.value = TurntableUiState()
        _historyState.value = HistoryUiState()
        _chartsState.value = ChartsUiState()
        _friendsState.value = FriendsUiState()
        _searchState.value = SearchUiState()
        _entityInfoState.value = EntityInfoUiState()
        _collageState.value = CollageUiState()
    }

    private fun observePlayers() {
        viewModelScope.launch {
            combine(
                container.database.playerRuleDao().observeAll(),
                ListenerStateBus.diagnostics,
            ) { dbRules, diag ->
                withContext(Dispatchers.IO) {
                    buildMergedPlayerList(dbRules, diag.activePackage)
                }
            }.collect { merged ->
                _players.value = merged
            }
        }
    }

    private fun buildMergedPlayerList(
        dbRules: List<PlayerRuleEntity>,
        activePackage: String?,
    ): List<DiscoveredPlayerUi> {
        val pm = container.appContext.packageManager
        val byPkg = LinkedHashMap<String, DiscoveredPlayerUi>()

        for (rule in dbRules) {
            byPkg[rule.packageName] = DiscoveredPlayerUi(
                packageName = rule.packageName,
                appName = rule.appName,
                enabled = rule.enabled,
                icon = loadAppIcon(pm, rule.packageName),
                isActiveNow = rule.packageName == activePackage,
                needsDecision = !rule.enabled && !rule.reviewed,
            )
        }

        val mediaPackages = LinkedHashSet<String>()
        mediaPackages.addAll(PlayerCatalog.KNOWN_MUSIC_PACKAGES)

        val mediaButtonIntent = Intent(Intent.ACTION_MEDIA_BUTTON)
        @Suppress("DEPRECATION")
        val receivers = runCatching { pm.queryBroadcastReceivers(mediaButtonIntent, 0) }.getOrDefault(emptyList())
        for (ri in receivers) {
            ri.activityInfo?.packageName?.let { mediaPackages.add(it) }
        }

        val browserIntent = Intent("android.media.browse.MediaBrowserService")
        @Suppress("DEPRECATION")
        val services = runCatching { pm.queryIntentServices(browserIntent, 0) }.getOrDefault(emptyList())
        for (ri in services) {
            ri.serviceInfo?.packageName?.let { mediaPackages.add(it) }
        }

        for (pkg in mediaPackages) {
            if (pkg == container.appContext.packageName || pkg in byPkg) continue
            val appInfo = runCatching {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(pkg, 0)
            }.getOrNull() ?: continue
            val label = runCatching { pm.getApplicationLabel(appInfo).toString() }.getOrDefault(pkg)
            byPkg[pkg] = DiscoveredPlayerUi(
                packageName = pkg,
                appName = label,
                enabled = PlayerCatalog.isAutoEnabledByDefault(pkg),
                icon = loadAppIcon(pm, pkg),
                isActiveNow = pkg == activePackage,
            )
        }

        return byPkg.values.sortedWith(
            compareByDescending<DiscoveredPlayerUi> { it.needsDecision }
                .thenByDescending { it.enabled }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.appName }
        )
    }

    private fun loadAppIcon(pm: PackageManager, pkg: String): Drawable? = try {
        pm.getApplicationIcon(pkg)
    } catch (_: Throwable) {
        null
    }

    private suspend fun cacheRecentSpins(items: List<CachedSpinEntity>) {
        container.database.cachedSpinDao().replaceAll(items)
        runCatching { container.albumLookupService.seedFromSpins(items) }
    }

    private fun skipBlank(s: String): String = s.trim().ifEmpty { AppSettings.DEFAULT_ORIGIN }

    override fun onCleared() {
        pendingAccountSwitch = null
        collageJob?.cancel()
        collageJob = null
        cancelChartsAndHistoryJobs()
        historySearchJob?.cancel()
        historySearchJob = null
        clearCollageCache()
        super.onCleared()
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(container) as T
        }
    }
}
