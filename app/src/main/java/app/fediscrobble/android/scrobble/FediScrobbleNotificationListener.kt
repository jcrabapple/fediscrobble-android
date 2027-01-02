package app.fediscrobble.android.scrobble

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import app.fediscrobble.android.AppContainer
import app.fediscrobble.android.FediScrobbleApplication
import app.fediscrobble.android.data.AppSettings
import app.fediscrobble.android.data.local.AlbumCacheEntity
import app.fediscrobble.android.data.local.BlocklistEntryEntity
import app.fediscrobble.android.data.local.LocalScrobbleLogEntity
import app.fediscrobble.android.data.local.PendingScrobbleEntity
import app.fediscrobble.android.data.local.PlayerRuleEntity
import app.fediscrobble.android.data.local.RegexTagRuleEntity
import app.fediscrobble.android.data.local.SimpleTagRuleEntity
import app.fediscrobble.android.data.remote.ApiException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class ListenerDiagnostics(
    val listenerBound: Boolean = false,
    val activePackage: String? = null,
    val activeAppName: String? = null,
    val lastSyncSummary: String = "Ready",
    val lastSyncError: String? = null,
)

object ListenerStateBus {
    private val _diagnostics = MutableStateFlow(ListenerDiagnostics())
    val diagnostics: StateFlow<ListenerDiagnostics> = _diagnostics.asStateFlow()

    private val _sessionEvaluationRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val sessionEvaluationRequests: SharedFlow<Unit> = _sessionEvaluationRequests.asSharedFlow()

    fun update(transform: (ListenerDiagnostics) -> ListenerDiagnostics) {
        _diagnostics.value = transform(_diagnostics.value)
    }

    fun requestSessionEvaluation() {
        _sessionEvaluationRequests.tryEmit(Unit)
    }

    fun isNotificationAccessGranted(context: Context): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    fun isBatteryOptimizationIgnored(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return runCatching { pm.isIgnoringBatteryOptimizations(context.packageName) }.getOrDefault(false)
    }

    fun requestListenerRebind(context: Context): Boolean = runCatching {
        NotificationListenerService.requestRebind(
            ComponentName(context, FediScrobbleNotificationListener::class.java)
        )
        true
    }.getOrDefault(false)
}

class FediScrobbleNotificationListener : NotificationListenerService() {
    internal var containerOverride: AppContainer? = null
    internal var workerDispatcherOverride: CoroutineDispatcher? = null
    internal var onTickCompleted: (() -> Unit)? = null

    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var scope: CoroutineScope
    private lateinit var container: AppContainer

    private var sessionManager: MediaSessionManager? = null
    @Volatile
    internal var latestSettings = AppSettings()
        private set
    @Volatile
    private var latestSimpleRules: List<SimpleTagRuleEntity> = emptyList()
    @Volatile
    private var latestRegexRules: List<RegexTagRuleEntity> = emptyList()
    @Volatile
    private var latestBlocklist: List<BlocklistEntryEntity> = emptyList()
    @Volatile
    private var latestFirstArtistExceptionHashes: Set<Long> = emptySet()
    @Volatile
    private var latestPendingCount: Int = 0
    @Volatile
    private var latestLoved: Boolean = false
    private val callbacksLock = Any()
    private val callbacks = LinkedHashMap<MediaSession.Token, RegisteredController>()
    private val playerRuleMutex = Mutex()
    private var tickerJob: Job? = null
    private var currentTickerIntervalMs: Long? = null

    internal val isTickerActive: Boolean
        get() = tickerJob?.isActive == true

    private var lastSkippedIdentity: String? = null
    private var lastTrackedIdentityForLove: String? = null
    @Volatile
    internal var lastSyncedRating: Pair<String, Boolean>? = null
    @Volatile
    private var inFlightSyncedRating: Pair<String, Boolean>? = null

    private data class RegisteredController(
        val controller: MediaController,
        val callback: MediaController.Callback,
    )

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { list ->
        if (!::scope.isInitialized) return@OnActiveSessionsChangedListener
        scope.launch {
            syncControllers(list.orEmpty())
        }
    }

    override fun onCreate() {
        super.onCreate()
        container = containerOverride ?: (application as FediScrobbleApplication).container
        val dispatcher = workerDispatcherOverride ?: container.ongoingNotificationManager.dispatcher
        scope = CoroutineScope(SupervisorJob() + dispatcher)
        scope.launch {
            container.settingsRepository.settingsFlow.collect { settings ->
                latestSettings = settings
                if (!settings.showOngoingNotification) {
                    container.ongoingNotificationManager.cancel()
                }
                evaluateActiveSessions()
            }
        }
        scope.launch {
            container.database.simpleTagRuleDao().observeAll().collect { rules ->
                latestSimpleRules = rules
            }
        }
        scope.launch {
            container.database.regexTagRuleDao().observeAll().collect { rules ->
                latestRegexRules = rules
            }
        }
        scope.launch {
            container.database.firstArtistExceptionDao().observeAll().collect { entries ->
                latestFirstArtistExceptionHashes = FirstArtistExtractor.buildExceptionHashSet(
                    entries.map { it.artist }
                )
            }
        }
        scope.launch {
            container.database.blocklistDao().observeAll().collect { entries ->
                latestBlocklist = entries
                evaluateActiveSessions()
            }
        }
        scope.launch {
            container.database.playerRuleDao().observeAll().collect {
                evaluateActiveSessions()
            }
        }
        scope.launch {
            runCatching {
                val raw = container.settingsRepository.getActiveTrackCheckpointJson()
                if (!raw.isNullOrBlank()) {
                    val cp = Json.decodeFromString<ActiveTrackCheckpoint>(raw)
                    container.tracker.restoreCheckpoint(cp)
                }
            }
        }
        scope.launch {
            ListenerStateBus.sessionEvaluationRequests.collect {
                evaluateActiveSessions()
            }
        }
        scope.launch {
            container.database.pendingScrobbleDao().observeCount().collect { count ->
                latestPendingCount = count
                updateOngoingNotification()
            }
        }
        scope.launch {
            container.nowPlayingLoved.collect { loved ->
                latestLoved = loved
                updateOngoingNotification()
            }
        }
        scope.launch {
            container.tracker.activeState.collect { active ->
                syncTickerState(active)
                updateOngoingNotification()
            }
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        ListenerStateBus.update { it.copy(listenerBound = true) }
        val mgr = getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
        sessionManager = mgr
        if (mgr != null) {
            val component = ComponentName(this, FediScrobbleNotificationListener::class.java)
            try {
                mgr.addOnActiveSessionsChangedListener(sessionsListener, component)
                val initial = mgr.getActiveSessions(component)
                scope.launch { syncControllers(initial) }
            } catch (_: SecurityException) {
                ListenerStateBus.update { it.copy(listenerBound = false) }
            }
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        ListenerStateBus.update {
            it.copy(listenerBound = false, activePackage = null, activeAppName = null)
        }
        if (::container.isInitialized) {
            container.tracker.onListenerDisconnected()
            persistCheckpointAsync()
            container.playbackMuteGuard.onListenerDisconnectedOrDestroyed()
            container.ongoingNotificationManager.cancelAsync()
        }
        clearControllers()
        if (::scope.isInitialized) {
            scope.launch { stopTicker() }
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val settings = latestSettings
        if (!settings.recognitionScrobblingEnabled || settings.scrobblingPaused) return
        val pkg = sbn?.packageName ?: return
        if (pkg !in settings.recognitionEnabledPackages) return

        val recognized = RecognitionNotificationParser.parseStatusBarNotification(sbn) ?: return
        if (!container.recognitionDeduplicator.shouldAccept(
                artist = recognized.artist,
                track = recognized.track,
                cooldownMinutes = settings.recognitionCooldownMinutes,
                nowMs = recognized.detectedAtMs,
            )
        ) {
            return
        }

        val simpleSnapshot = latestSimpleRules
        val regexSnapshot = latestRegexRules
        val blocklistSnapshot = latestBlocklist
        val firstArtistExceptionHashesSnapshot = latestFirstArtistExceptionHashes
        scope.launch(Dispatchers.IO) {
            val pipelineResult = TagRuleEngine.applyPipelineWithTrace(
                artist = recognized.artist,
                track = recognized.track,
                album = recognized.album,
                packageName = recognized.packageName,
                cleanYouTubeTags = settings.cleanYouTubeTags,
                cleanSpotifySmartShuffle = false,
                regexRules = regexSnapshot,
                simpleRules = simpleSnapshot,
                extractFirstArtistPackages = settings.extractFirstArtistPackages,
                firstArtistExceptionHashes = firstArtistExceptionHashesSnapshot,
            )
            if (pipelineResult.blockMatch != null) return@launch
            val cleaned = pipelineResult.metadata
            if (cleaned.artist.isBlank() || cleaned.track.isBlank()) return@launch

            val blocked = BlocklistEngine.findMatch(
                artist = cleaned.artist,
                track = cleaned.track,
                album = cleaned.album,
                albumArtist = cleaned.albumArtist,
                packageName = recognized.packageName,
                entries = blocklistSnapshot,
                rawArtist = recognized.artist,
                rawTrack = recognized.track,
                rawAlbum = recognized.album,
            )
            if (blocked != null) return@launch

            val listenedAtSec = (recognized.detectedAtMs / 1000L).coerceAtLeast(1L)
            val visOverride = if (settings.privateSession) "followers" else null
            container.database.pendingScrobbleDao().insert(
                PendingScrobbleEntity(
                    artist = cleaned.artist,
                    track = cleaned.track,
                    album = cleaned.album,
                    durationMs = null,
                    listenedAtEpochSec = listenedAtSec,
                    visibilityOverride = visOverride,
                    sourcePackage = recognized.packageName,
                    albumArtist = cleaned.albumArtist.takeIf { it.isNotBlank() },
                    mediaPlayer = recognized.appName,
                    fetchAlbum = pipelineResult.fetchAlbumRequested,
                )
            )
            if (cleaned.album.isNotBlank()) {
                runCatching {
                    container.albumLookupService.seedFromAlbum(
                        artist = cleaned.artist,
                        track = cleaned.track,
                        album = cleaned.album,
                        albumArtist = cleaned.albumArtist,
                        source = AlbumCacheEntity.SOURCE_LOCAL_SESSION,
                    )
                }
            }
            if (settings.localLogEnabled) {
                container.database.localScrobbleLogDao().insert(
                    LocalScrobbleLogEntity(
                        listenedAtEpochSec = listenedAtSec,
                        artist = cleaned.artist,
                        track = cleaned.track,
                        album = cleaned.album,
                        albumArtist = cleaned.albumArtist,
                        normalizedArtist = TagRuleEngine.normalizeKeyPart(cleaned.artist),
                        normalizedTrack = TagRuleEngine.normalizeKeyPart(cleaned.track),
                        durationMs = null,
                        sourcePackage = recognized.packageName,
                        mediaPlayer = recognized.appName,
                        visibility = visOverride ?: settings.defaultVisibility,
                    )
                )
            }
            ListenerStateBus.update {
                it.copy(lastSyncSummary = "Recognized \"${cleaned.track}\" via ${recognized.appName}")
            }
            container.enqueueSync()
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) = Unit

    override fun onDestroy() {
        if (::container.isInitialized) {
            container.tracker.onListenerDisconnected()
            val cpJson = container.tracker.exportCheckpoint()
                ?.let { runCatching { Json.encodeToString(it) }.getOrNull() }
            if (cpJson != null) {
                kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
                    runCatching { container.settingsRepository.saveActiveTrackCheckpointJson(cpJson) }
                }
            }
            container.playbackMuteGuard.onListenerDisconnectedOrDestroyed()
            container.ongoingNotificationManager.cancelAsync()
        }
        if (::scope.isInitialized) {
            scope.cancel()
        }
        tickerJob?.cancel()
        tickerJob = null
        clearControllers()
        sessionManager?.removeOnActiveSessionsChangedListener(sessionsListener)
        super.onDestroy()
    }

    private fun persistCheckpointAsync() {
        if (!::container.isInitialized) return
        val cpJson = container.tracker.exportCheckpoint()
            ?.let { runCatching { Json.encodeToString(it) }.getOrNull() }
        val targetScope = if (::scope.isInitialized) scope else CoroutineScope(Dispatchers.IO)
        targetScope.launch(Dispatchers.IO) {
            runCatching { container.settingsRepository.saveActiveTrackCheckpointJson(cpJson) }
        }
    }

    private fun clearControllers() {
        synchronized(callbacksLock) {
            for (entry in callbacks.values) {
                runCatching { entry.controller.unregisterCallback(entry.callback) }
            }
            callbacks.clear()
        }
    }

    internal suspend fun syncControllers(controllers: List<MediaController>) {
        val nextTokens = controllers.map { it.sessionToken }.toSet()
        synchronized(callbacksLock) {
            val removed = callbacks.keys.filter { it !in nextTokens }
            for (tok in removed) {
                callbacks.remove(tok)?.let { entry ->
                    runCatching { entry.controller.unregisterCallback(entry.callback) }
                }
            }
        }

        for (controller in controllers) {
            val shouldRegister = synchronized(callbacksLock) { controller.sessionToken !in callbacks }
            if (shouldRegister) {
                val cb = object : MediaController.Callback() {
                    override fun onPlaybackStateChanged(state: PlaybackState?) {
                        scope.launch { evaluateActiveSessions() }
                    }

                    override fun onMetadataChanged(metadata: MediaMetadata?) {
                        scope.launch { evaluateActiveSessions() }
                    }

                    override fun onExtrasChanged(extras: Bundle?) {
                        scope.launch { evaluateActiveSessions() }
                    }

                    override fun onAudioInfoChanged(info: MediaController.PlaybackInfo) {
                        scope.launch { evaluateActiveSessions() }
                    }

                    override fun onSessionDestroyed() {
                        scope.launch {
                            synchronized(callbacksLock) {
                                callbacks.remove(controller.sessionToken)
                            }
                            evaluateActiveSessions()
                        }
                    }
                }
                controller.registerCallback(cb, mainHandler)
                synchronized(callbacksLock) {
                    callbacks[controller.sessionToken] = RegisteredController(controller, cb)
                }
            }
        }

        evaluateActiveSessions()
    }

    internal suspend fun ensurePlayerRuleRecorded(packageName: String, isPlaying: Boolean = true) {
        if (packageName == this.packageName) return
        playerRuleMutex.withLock {
            val existing = container.database.playerRuleDao().getByPackage(packageName)
            val appName = resolveAppLabel(packageName)
            val settings = container.settingsRepository.current()
            val canPrompt = isPlaying &&
                settings.promptNewMediaApps &&
                settings.isConnected &&
                settings.onboardingCompleted &&
                !settings.scrobblingPaused
            if (existing == null) {
                val isListed = packageName in PlayerCatalog.KNOWN_MUSIC_PACKAGES ||
                    packageName in PlayerCatalog.IGNORED_NON_MUSIC_PACKAGES
                val initialRule = PlayerRuleEntity(
                    packageName = packageName,
                    appName = appName,
                    enabled = PlayerCatalog.isAutoEnabledByDefault(packageName),
                    autoDetected = true,
                    lastSeenAtMs = System.currentTimeMillis(),
                    reviewed = isListed,
                    prompted = false,
                )
                container.database.playerRuleDao().upsert(initialRule)
                if (!isListed && canPrompt) {
                    val posted = container.newAppPromptNotificationManager.showPrompt(packageName, appName)
                    if (posted) {
                        container.database.playerRuleDao().markPrompted(packageName)
                    }
                }
            } else {
                container.database.playerRuleDao().updateSeen(
                    packageName = packageName,
                    appName = appName,
                    lastSeenAtMs = System.currentTimeMillis(),
                )
                if (!existing.reviewed && !existing.prompted && canPrompt) {
                    val posted = container.newAppPromptNotificationManager.showPrompt(packageName, appName)
                    if (posted) {
                        container.database.playerRuleDao().markPrompted(packageName)
                    }
                }
            }
        }
    }

    internal suspend fun evaluateActiveSessions() {
        val activeList = synchronized(callbacksLock) { callbacks.values.map { it.controller } }
        val rulesByPackage = HashMap<String, PlayerRuleEntity?>()
        for (ctrl in activeList) {
            val ctrlPkg = ctrl.packageName
            if (ctrlPkg == packageName) continue
            val rule = rulesByPackage.getOrPut(ctrlPkg) {
                container.database.playerRuleDao().getByPackage(ctrlPkg)
            }
            val ctrlPlaying = isPlayingState(runCatching { ctrl.playbackState?.state }.getOrNull())
            if (rule == null) {
                if (buildSnapshotForController(ctrl) != null) {
                    ensurePlayerRuleRecorded(ctrlPkg, isPlaying = ctrlPlaying)
                    rulesByPackage[ctrlPkg] = container.database.playerRuleDao().getByPackage(ctrlPkg)
                }
            } else if (!rule.enabled && !rule.reviewed && !rule.prompted && ctrlPlaying) {
                if (buildSnapshotForController(ctrl) != null) {
                    ensurePlayerRuleRecorded(ctrlPkg, isPlaying = true)
                    rulesByPackage[ctrlPkg] = container.database.playerRuleDao().getByPackage(ctrlPkg)
                }
            }
        }

        val playingControllers = activeList.filter { isPlayingState(runCatching { it.playbackState?.state }.getOrNull()) }
        val candidates = playingControllers.ifEmpty { activeList }

        var chosen: MediaController? = null
        var chosenEnabled = false
        for (ctrl in candidates) {
            if (ctrl.packageName == packageName) continue
            val rule = rulesByPackage.getOrPut(ctrl.packageName) {
                container.database.playerRuleDao().getByPackage(ctrl.packageName)
            }
            val enabled = rule?.enabled ?: PlayerCatalog.isAutoEnabledByDefault(ctrl.packageName)
            if (!enabled) continue
            if (MediaSessionFilter.shouldSkipController(
                    controller = ctrl,
                    scrobbleSpotifyNonMusic = latestSettings.scrobbleSpotifyNonMusic,
                    scrobbleRemotePlayback = latestSettings.scrobbleRemotePlayback,
                )
            ) {
                continue
            }
            chosen = ctrl
            chosenEnabled = true
            break
        }

        val config = currentTrackerConfig()

        if (chosen == null || !chosenEnabled) {
            ListenerStateBus.update { it.copy(activePackage = null, activeAppName = null) }
            val effects = container.tracker.updatePlayback(null, false, 0L, config)
            handleEffects(effects)
            container.playbackMuteGuard.onPlaybackEvaluated(null, isPlaying = false, shouldMute = false)
            if (lastTrackedIdentityForLove != null) {
                container.setNowPlayingLoved(false)
                lastTrackedIdentityForLove = null
            }
            lastSkippedIdentity = null
            updateOngoingNotification()
            stopTicker()
            return
        }

        val appLabel = resolveAppLabel(chosen.packageName)
        ListenerStateBus.update {
            it.copy(activePackage = chosen.packageName, activeAppName = appLabel)
        }

        val meta = runCatching { chosen.metadata }.getOrNull()
        val state = runCatching { chosen.playbackState }.getOrNull()
        val chosenExtras = runCatching { chosen.extras }.getOrNull()
        val isPlaying = isPlayingState(state?.state)
        val extras = MetadataExtrasExtractor.extract(meta, chosenExtras)
        val positionMs = extrapolatePositionMs(state)
        val snapshot = buildSnapshotForController(
            controller = chosen,
            appName = appLabel,
            metadata = meta,
            playbackState = state,
            controllerExtras = chosenExtras,
            extractedExtras = extras,
        )

        val effects = container.tracker.updatePlayback(snapshot, isPlaying, positionMs, config)
        handleEffects(effects)

        val active = container.tracker.activeState.value
        val trackIdentity = active?.let { "${it.packageName}::${it.rawArtist.lowercase()}::${it.rawTrack.lowercase()}" }
        if (trackIdentity != lastTrackedIdentityForLove) {
            lastTrackedIdentityForLove = trackIdentity
            container.setNowPlayingLoved(false)
        }

        // Enforce blocklist playback actions (auto-mute or auto-skip)
        val shouldMute = active?.blockedByRule == true && active.blockAction == BlocklistEngine.ACTION_MUTE_PLAYBACK
        container.playbackMuteGuard.onPlaybackEvaluated(
            trackIdentity = trackIdentity,
            isPlaying = isPlaying && !latestSettings.scrobblingPaused,
            shouldMute = shouldMute,
        )

        if (active?.blockedByRule == true &&
            active.blockAction == BlocklistEngine.ACTION_SKIP_TRACK &&
            isPlaying &&
            trackIdentity != null &&
            trackIdentity != lastSkippedIdentity
        ) {
            lastSkippedIdentity = trackIdentity
            runCatching { chosen.transportControls.skipToNext() }
        } else if (active?.blockedByRule != true) {
            lastSkippedIdentity = null
        }

        // Sync player userRating -> FediScrobble love/unlove
        if (latestSettings.syncPlayerRatingToLove &&
            latestSettings.isConnected &&
            !latestSettings.authExpired &&
            active != null &&
            trackIdentity != null
        ) {
            val ratingLoved = extras.userRatingLoved
            val candidate = trackIdentity to ratingLoved
            if (ratingLoved != null && candidate != lastSyncedRating && candidate != inFlightSyncedRating) {
                if (ratingLoved || latestSettings.syncPlayerUnlove) {
                    syncPlayerRating(trackIdentity, active.artist, active.track, active.album, ratingLoved)
                }
            }
        }

        updateOngoingNotification()
        syncTickerState(active)
    }

    internal fun syncPlayerRating(
        trackIdentity: String,
        artist: String,
        track: String,
        album: String,
        loved: Boolean,
    ) {
        val previousLoved = container.nowPlayingLoved.value
        val activeMatch = container.tracker.activeState.value
            ?.takeIf { it.artist == artist && it.track == track }
        val committedScrobbleId = activeMatch?.committedScrobbleId ?: activeMatch?.nowPlayingMsid
        val visOverride = if (activeMatch?.privateOverride == true || latestSettings.privateSession) "followers" else null
        val candidate = trackIdentity to loved
        inFlightSyncedRating = candidate
        container.setNowPlayingLoved(loved)
        scope.launch(workerDispatcherOverride ?: Dispatchers.IO) {
            try {
                val result = container.loveSyncRepository.submitLove(
                    artist = artist,
                    track = track,
                    album = album.takeIf { it.isNotBlank() },
                    recordingMsid = committedScrobbleId,
                    loved = loved,
                    visibilityOverride = visOverride,
                )
                if (result is LoveSyncResult.Synced || result is LoveSyncResult.Queued) {
                    lastSyncedRating = candidate
                } else {
                    if (result is LoveSyncResult.PermanentError) {
                        lastSyncedRating = candidate
                    }
                    val currentActive = container.tracker.activeState.value
                    if (currentActive == null || (currentActive.artist == artist && currentActive.track == track)) {
                        container.setNowPlayingLoved(previousLoved)
                    }
                }
            } finally {
                if (inFlightSyncedRating == candidate) {
                    inFlightSyncedRating = null
                }
            }
        }
    }

    internal fun syncTickerState(active: ActiveTrackUiState? = container.tracker.activeState.value) {
        val desired = tickerIntervalMs(active, latestSettings.scrobblingPaused)
        if (desired == null) {
            stopTicker()
        } else if (tickerJob?.isActive != true || currentTickerIntervalMs != desired) {
            stopTicker()
            startTicker(desired)
        }
    }

    private fun currentTrackerConfig(): TrackerConfig = TrackerConfig(
        paused = latestSettings.scrobblingPaused,
        privateSession = latestSettings.privateSession,
        thresholdPercent = latestSettings.thresholdPercent,
        minDurationSeconds = latestSettings.minDurationSeconds,
        maxDelaySeconds = latestSettings.maxDelaySeconds,
        cleanYouTubeTags = latestSettings.cleanYouTubeTags,
        cleanSpotifySmartShuffle = latestSettings.cleanSpotifySmartShuffle,
        extractFirstArtistPackages = latestSettings.extractFirstArtistPackages,
        firstArtistExceptionHashes = latestFirstArtistExceptionHashes,
        simpleRules = latestSimpleRules,
        regexRules = latestRegexRules,
        blocklistEntries = latestBlocklist,
    )

    private fun startTicker(initialIntervalMs: Long) {
        if (tickerJob?.isActive == true && currentTickerIntervalMs == initialIntervalMs) return
        currentTickerIntervalMs = initialIntervalMs
        tickerJob = scope.launch {
            try {
                while (isActive) {
                    val currentActive = container.tracker.activeState.value
                    val intervalMs = tickerIntervalMs(currentActive, latestSettings.scrobblingPaused)
                        ?: break
                    currentTickerIntervalMs = intervalMs
                    delay(intervalMs)
                    val activeAfterDelay = container.tracker.activeState.value
                    val config = currentTrackerConfig()
                    if (activeAfterDelay?.scrobbled == true) {
                        // Settled repeat watch: poll extrapolated position every 5s when a controller is bound
                        val hasControllers = synchronized(callbacksLock) { callbacks.isNotEmpty() }
                        if (hasControllers) {
                            evaluateActiveSessions()
                        }
                    } else {
                        val effects = container.tracker.tick(config)
                        handleEffects(effects)
                    }
                    updateOngoingNotification()
                    onTickCompleted?.invoke()
                    if (!shouldRunTicker(container.tracker.activeState.value, latestSettings.scrobblingPaused)) {
                        break
                    }
                }
            } finally {
                if (tickerJob === coroutineContext[Job]) {
                    tickerJob = null
                    currentTickerIntervalMs = null
                }
            }
        }
    }

    private fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
        currentTickerIntervalMs = null
    }

    private fun updateOngoingNotification() {
        container.ongoingNotificationManager.update(
            active = container.tracker.activeState.value,
            enabled = latestSettings.showOngoingNotification,
            paused = latestSettings.scrobblingPaused,
            loved = latestLoved,
            thirdAction = latestSettings.notificationThirdAction,
            pendingCount = latestPendingCount,
        )
    }

    private fun handleEffects(effects: List<TrackerEffect>) {
        if (effects.isEmpty()) return
        for (effect in effects) {
            when (effect) {
                is TrackerEffect.SendNowPlaying -> scope.launch(Dispatchers.IO) {
                    if (effect.album.isNotBlank()) {
                        runCatching {
                            container.albumLookupService.seedFromAlbum(
                                artist = effect.artist,
                                track = effect.track,
                                album = effect.album,
                                albumArtist = effect.albumArtist.orEmpty(),
                                releaseMbid = effect.releaseMbid,
                                source = AlbumCacheEntity.SOURCE_LOCAL_SESSION,
                            )
                        }
                    }
                    val token = container.tokenStore.getToken() ?: return@launch
                    val origin = latestSettings.serverOrigin
                    if (origin.isBlank()) return@launch
                    try {
                        val npResp = container.api.submitNowPlaying(
                            origin = origin,
                            token = token,
                            artist = effect.artist,
                            track = effect.track,
                            album = effect.album,
                            durationMs = effect.durationMs,
                            visibilityOverride = effect.visibilityOverride,
                            albumArtist = effect.albumArtist,
                            mediaPlayer = effect.mediaPlayer,
                            recordingMbid = effect.recordingMbid,
                            releaseMbid = effect.releaseMbid,
                            trackMbid = effect.trackMbid,
                            artistMbids = effect.artistMbids.takeIf { it.isNotEmpty() },
                            isrc = effect.isrc,
                            originUrl = effect.originUrl,
                        )
                        npResp?.recordingMsid?.takeIf { it.isNotBlank() }?.let { msid ->
                            container.tracker.markNowPlayingMsid(effect.artist, effect.track, msid)
                        }
                    } catch (err: ApiException) {
                        if (err.isAuthError) {
                            container.settingsRepository.setAuthExpired(true)
                        }
                    } catch (_: Exception) {
                        // Ephemeral playing_now errors do not queue offline
                    }
                }

                is TrackerEffect.CommitScrobble -> scope.launch(Dispatchers.IO) {
                    val artistMbidsJson = effect.artistMbids.takeIf { it.isNotEmpty() }
                        ?.let { Json.encodeToString(it) }
                    container.database.pendingScrobbleDao().insert(
                        PendingScrobbleEntity(
                            artist = effect.artist,
                            track = effect.track,
                            album = effect.album,
                            durationMs = effect.durationMs,
                            listenedAtEpochSec = effect.listenedAtEpochSec,
                            visibilityOverride = effect.visibilityOverride,
                            sourcePackage = effect.sourcePackage,
                            albumArtist = effect.albumArtist,
                            mediaPlayer = effect.mediaPlayer,
                            recordingMbid = effect.recordingMbid,
                            releaseMbid = effect.releaseMbid,
                            trackMbid = effect.trackMbid,
                            artistMbidsJson = artistMbidsJson,
                            isrc = effect.isrc,
                            originUrl = effect.originUrl,
                            fetchAlbum = effect.fetchAlbum,
                        )
                    )
                    if (effect.album.isNotBlank()) {
                        runCatching {
                            container.albumLookupService.seedFromAlbum(
                                artist = effect.artist,
                                track = effect.track,
                                album = effect.album,
                                albumArtist = effect.albumArtist.orEmpty(),
                                releaseMbid = effect.releaseMbid,
                                source = AlbumCacheEntity.SOURCE_LOCAL_SESSION,
                            )
                        }
                    }
                    if (latestSettings.localLogEnabled) {
                        container.database.localScrobbleLogDao().insert(
                            LocalScrobbleLogEntity(
                                listenedAtEpochSec = effect.listenedAtEpochSec,
                                artist = effect.artist,
                                track = effect.track,
                                album = effect.album,
                                albumArtist = effect.albumArtist.orEmpty(),
                                normalizedArtist = TagRuleEngine.normalizeKeyPart(effect.artist),
                                normalizedTrack = TagRuleEngine.normalizeKeyPart(effect.track),
                                durationMs = effect.durationMs,
                                sourcePackage = effect.sourcePackage,
                                mediaPlayer = effect.mediaPlayer.orEmpty(),
                                visibility = effect.visibilityOverride ?: latestSettings.defaultVisibility,
                                recordingMbid = effect.recordingMbid,
                                releaseMbid = effect.releaseMbid,
                                trackMbid = effect.trackMbid,
                                artistMbidsJson = artistMbidsJson,
                                isrc = effect.isrc,
                                originUrl = effect.originUrl,
                            )
                        )
                    }
                    container.enqueueSync()
                }
            }
        }
    }

    private fun buildSnapshotForController(
        controller: MediaController,
        appName: String = resolveAppLabel(controller.packageName),
        metadata: MediaMetadata? = runCatching { controller.metadata }.getOrNull(),
        playbackState: PlaybackState? = runCatching { controller.playbackState }.getOrNull(),
        controllerExtras: Bundle? = runCatching { controller.extras }.getOrNull(),
        extractedExtras: ExtractedMediaExtras = MetadataExtrasExtractor.extract(metadata, controllerExtras),
    ): MediaSnapshot? = buildSnapshotIfAllowed(
        packageName = controller.packageName,
        appName = appName,
        metadata = metadata,
        controllerExtras = controllerExtras,
        playbackStateExtras = runCatching { playbackState?.extras }.getOrNull(),
        controllerTag = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            runCatching { controller.tag }.getOrNull()
        } else {
            null
        },
        playbackType = runCatching { controller.playbackInfo?.playbackType }.getOrNull(),
        settings = latestSettings,
        extractedExtras = extractedExtras,
    )

    private fun isPlayingState(state: Int?): Boolean =
        state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING

    private fun resolveAppLabel(pkg: String): String = try {
        val info = packageManager.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0))
        packageManager.getApplicationLabel(info).toString()
    } catch (_: Throwable) {
        try {
            @Suppress("DEPRECATION")
            val info = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(info).toString()
        } catch (_: Throwable) {
            pkg
        }
    }

    companion object {
        internal fun buildSnapshotIfAllowed(
            packageName: String,
            appName: String,
            metadata: MediaMetadata?,
            controllerExtras: Bundle? = null,
            playbackStateExtras: Bundle? = null,
            controllerTag: String? = null,
            playbackType: Int? = null,
            settings: AppSettings = AppSettings(),
            extractedExtras: ExtractedMediaExtras = MetadataExtrasExtractor.extract(metadata, controllerExtras),
        ): MediaSnapshot? {
            if (MediaSessionFilter.shouldSkipSession(
                    packageName = packageName,
                    metadata = metadata,
                    controllerTag = controllerTag,
                    playbackType = playbackType,
                    controllerExtras = controllerExtras,
                    playbackStateExtras = playbackStateExtras,
                    scrobbleSpotifyNonMusic = settings.scrobbleSpotifyNonMusic,
                    scrobbleRemotePlayback = settings.scrobbleRemotePlayback,
                )
            ) {
                return null
            }
            val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                ?: extractedExtras.albumArtist.takeIf { it.isNotBlank() }
                ?: ""
            val track = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: ""
            val album = metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM) ?: ""
            val durationMs = (metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L).coerceAtLeast(0L)
            if (artist.isBlank() || track.isBlank()) return null
            return MediaSnapshot(
                packageName = packageName,
                appName = appName,
                artist = artist,
                track = track,
                album = album,
                durationMs = durationMs,
                albumArtist = extractedExtras.albumArtist,
                recordingMbid = extractedExtras.recordingMbid,
                releaseMbid = extractedExtras.releaseMbid,
                trackMbid = extractedExtras.trackMbid,
                artistMbids = extractedExtras.artistMbids,
                isrc = extractedExtras.isrc,
                originUrl = extractedExtras.originUrl,
            )
        }

        internal fun extrapolatePositionMs(
            state: PlaybackState?,
            nowElapsedRealtimeMs: Long = SystemClock.elapsedRealtime(),
        ): Long {
            if (state == null) return 0L
            val basePos = state.position.coerceAtLeast(0L)
            if (state.state != PlaybackState.STATE_PLAYING || state.lastPositionUpdateTime <= 0L) {
                return basePos
            }
            val elapsed = (nowElapsedRealtimeMs - state.lastPositionUpdateTime).coerceAtLeast(0L)
            val speed = if (state.playbackSpeed > 0f) state.playbackSpeed else 1f
            return (basePos + (elapsed * speed).toLong()).coerceAtLeast(0L)
        }

        internal fun tickerIntervalMs(
            active: ActiveTrackUiState?,
            scrobblingPaused: Boolean,
        ): Long? {
            if (scrobblingPaused || active == null || !active.isPlaying) return null
            if (active.skipped || active.tooShort) return null
            return if (active.scrobbled) 5_000L else 1_000L
        }

        internal fun shouldRunTicker(
            active: ActiveTrackUiState?,
            scrobblingPaused: Boolean,
        ): Boolean = tickerIntervalMs(active, scrobblingPaused) != null
    }
}
