package app.fediscrobble.android.scrobble

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import app.fediscrobble.android.AppContainer
import app.fediscrobble.android.FediScrobbleApplication
import app.fediscrobble.android.data.AppSettings
import app.fediscrobble.android.data.local.PendingScrobbleEntity
import app.fediscrobble.android.data.local.PlayerRuleEntity
import app.fediscrobble.android.data.local.RegexTagRuleEntity
import app.fediscrobble.android.data.local.SimpleTagRuleEntity
import app.fediscrobble.android.data.remote.ApiException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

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

    fun update(transform: (ListenerDiagnostics) -> ListenerDiagnostics) {
        _diagnostics.value = transform(_diagnostics.value)
    }

    fun isNotificationAccessGranted(context: Context): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
}

class FediScrobbleNotificationListener : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var container: AppContainer

    private var sessionManager: MediaSessionManager? = null
    private var latestSettings = AppSettings()
    private var latestSimpleRules: List<SimpleTagRuleEntity> = emptyList()
    private var latestRegexRules: List<RegexTagRuleEntity> = emptyList()
    private val callbacks = LinkedHashMap<MediaSession.Token, RegisteredController>()
    private var tickerJob: Job? = null

    private data class RegisteredController(
        val controller: MediaController,
        val callback: MediaController.Callback,
    )

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { list ->
        scope.launch {
            syncControllers(list.orEmpty())
        }
    }

    override fun onCreate() {
        super.onCreate()
        container = (application as FediScrobbleApplication).container
        scope.launch {
            container.settingsRepository.settingsFlow.collect { settings ->
                latestSettings = settings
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
        clearControllers()
        tickerJob?.cancel()
        tickerJob = null
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) = Unit

    override fun onNotificationRemoved(sbn: StatusBarNotification?) = Unit

    override fun onDestroy() {
        clearControllers()
        tickerJob?.cancel()
        sessionManager?.removeOnActiveSessionsChangedListener(sessionsListener)
        scope.cancel()
        super.onDestroy()
    }

    private fun clearControllers() {
        for (entry in callbacks.values) {
            runCatching { entry.controller.unregisterCallback(entry.callback) }
        }
        callbacks.clear()
    }

    private suspend fun syncControllers(controllers: List<MediaController>) {
        val nextTokens = controllers.map { it.sessionToken }.toSet()
        val removed = callbacks.keys.filter { it !in nextTokens }
        for (tok in removed) {
            callbacks.remove(tok)?.let { entry ->
                runCatching { entry.controller.unregisterCallback(entry.callback) }
            }
        }

        for (controller in controllers) {
            if (controller.sessionToken !in callbacks) {
                val cb = object : MediaController.Callback() {
                    override fun onPlaybackStateChanged(state: PlaybackState?) {
                        scope.launch { evaluateActiveSessions() }
                    }

                    override fun onMetadataChanged(metadata: MediaMetadata?) {
                        scope.launch { evaluateActiveSessions() }
                    }

                    override fun onSessionDestroyed() {
                        scope.launch {
                            callbacks.remove(controller.sessionToken)
                            evaluateActiveSessions()
                        }
                    }
                }
                controller.registerCallback(cb)
                callbacks[controller.sessionToken] = RegisteredController(controller, cb)
                ensurePlayerRuleRecorded(controller.packageName)
            }
        }

        evaluateActiveSessions()
    }

    private suspend fun ensurePlayerRuleRecorded(packageName: String) {
        if (packageName == this.packageName) return
        val existing = container.database.playerRuleDao().getByPackage(packageName)
        val appName = resolveAppLabel(packageName)
        if (existing == null) {
            container.database.playerRuleDao().upsert(
                PlayerRuleEntity(
                    packageName = packageName,
                    appName = appName,
                    enabled = PlayerCatalog.isAutoEnabledByDefault(packageName),
                    autoDetected = true,
                    lastSeenAtMs = System.currentTimeMillis(),
                )
            )
        } else {
            container.database.playerRuleDao().upsert(
                existing.copy(appName = appName, lastSeenAtMs = System.currentTimeMillis())
            )
        }
    }

    private suspend fun evaluateActiveSessions() {
        val activeList = callbacks.values.map { it.controller }
        val playingControllers = activeList.filter { isPlayingState(it.playbackState?.state) }
        val candidates = playingControllers.ifEmpty { activeList }

        var chosen: MediaController? = null
        var chosenEnabled = false
        for (ctrl in candidates) {
            if (ctrl.packageName == packageName) continue
            val rule = container.database.playerRuleDao().getByPackage(ctrl.packageName)
            val enabled = rule?.enabled ?: PlayerCatalog.isAutoEnabledByDefault(ctrl.packageName)
            if (enabled) {
                chosen = ctrl
                chosenEnabled = true
                break
            }
        }

        val config = TrackerConfig(
            paused = latestSettings.scrobblingPaused,
            privateSession = latestSettings.privateSession,
            thresholdPercent = latestSettings.thresholdPercent,
            cleanYouTubeTags = latestSettings.cleanYouTubeTags,
            simpleRules = latestSimpleRules,
            regexRules = latestRegexRules,
        )

        if (chosen == null || !chosenEnabled) {
            ListenerStateBus.update { it.copy(activePackage = null, activeAppName = null) }
            val effects = container.tracker.updatePlayback(null, false, 0L, config)
            handleEffects(effects)
            stopTicker()
            return
        }

        val appLabel = resolveAppLabel(chosen.packageName)
        ListenerStateBus.update {
            it.copy(activePackage = chosen.packageName, activeAppName = appLabel)
        }

        val meta = chosen.metadata
        val state = chosen.playbackState
        val isPlaying = isPlayingState(state?.state)
        val artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: ""
        val track = meta?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: ""
        val album = meta?.getString(MediaMetadata.METADATA_KEY_ALBUM) ?: ""
        val durationMs = (meta?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L).coerceAtLeast(0L)
        val positionMs = (state?.position ?: 0L).coerceAtLeast(0L)

        val snapshot = if (artist.isNotBlank() && track.isNotBlank()) {
            MediaSnapshot(
                packageName = chosen.packageName,
                appName = appLabel,
                artist = artist,
                track = track,
                album = album,
                durationMs = durationMs,
            )
        } else {
            null
        }

        val effects = container.tracker.updatePlayback(snapshot, isPlaying, positionMs, config)
        handleEffects(effects)

        if (snapshot != null && isPlaying && !latestSettings.scrobblingPaused) {
            startTicker()
        } else {
            stopTicker()
        }
    }

    private fun startTicker() {
        if (tickerJob?.isActive == true) return
        tickerJob = scope.launch {
            while (isActive) {
                delay(1_000L)
                val config = TrackerConfig(
                    paused = latestSettings.scrobblingPaused,
                    privateSession = latestSettings.privateSession,
                    thresholdPercent = latestSettings.thresholdPercent,
                    cleanYouTubeTags = latestSettings.cleanYouTubeTags,
                    simpleRules = latestSimpleRules,
                    regexRules = latestRegexRules,
                )
                val effects = container.tracker.tick(config)
                handleEffects(effects)
            }
        }
    }

    private fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
    }

    private fun handleEffects(effects: List<TrackerEffect>) {
        if (effects.isEmpty()) return
        for (effect in effects) {
            when (effect) {
                is TrackerEffect.SendNowPlaying -> scope.launch(Dispatchers.IO) {
                    val token = container.tokenStore.getToken() ?: return@launch
                    val origin = latestSettings.serverOrigin
                    if (origin.isBlank()) return@launch
                    try {
                        container.api.submitNowPlaying(
                            origin = origin,
                            token = token,
                            artist = effect.artist,
                            track = effect.track,
                            album = effect.album,
                            durationMs = effect.durationMs,
                            visibilityOverride = effect.visibilityOverride,
                        )
                    } catch (err: ApiException) {
                        if (err.isAuthError) {
                            container.settingsRepository.setAuthExpired(true)
                        }
                    } catch (_: Exception) {
                        // Ephemeral playing_now errors do not queue offline
                    }
                }

                is TrackerEffect.CommitScrobble -> scope.launch(Dispatchers.IO) {
                    container.database.pendingScrobbleDao().insert(
                        PendingScrobbleEntity(
                            artist = effect.artist,
                            track = effect.track,
                            album = effect.album,
                            durationMs = effect.durationMs,
                            listenedAtEpochSec = effect.listenedAtEpochSec,
                            visibilityOverride = effect.visibilityOverride,
                            sourcePackage = effect.sourcePackage,
                        )
                    )
                    container.enqueueSync()
                }
            }
        }
    }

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
}
