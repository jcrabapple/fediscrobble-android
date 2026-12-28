package app.fediscrobble.android.ui

import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import app.fediscrobble.android.AppContainer
import app.fediscrobble.android.auth.AuthCallbackResult
import app.fediscrobble.android.auth.PkceHelper
import app.fediscrobble.android.data.AppSettings
import app.fediscrobble.android.data.local.CachedSpinEntity
import app.fediscrobble.android.data.local.PendingScrobbleEntity
import app.fediscrobble.android.data.local.PlayerRuleEntity
import app.fediscrobble.android.data.remote.ApiException
import app.fediscrobble.android.scrobble.ActiveTrackUiState
import app.fediscrobble.android.scrobble.ListenerDiagnostics
import app.fediscrobble.android.scrobble.ListenerStateBus
import app.fediscrobble.android.scrobble.PlayerCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant

data class DiscoveredPlayerUi(
    val packageName: String,
    val appName: String,
    val enabled: Boolean,
    val icon: Drawable?,
    val isActiveNow: Boolean,
)

data class TurntableUiState(
    val refreshing: Boolean = false,
    val bannerMessage: String? = null,
    val bannerIsError: Boolean = false,
    val authBusy: Boolean = false,
    val nowPlayingCoverUrl: String? = null,
    val nowPlayingLoved: Boolean = false,
)

class MainViewModel(
    private val container: AppContainer,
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

    val failedCount: StateFlow<Int> = container.database.pendingScrobbleDao()
        .observeFailedCount()
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    val pendingScrobbles: StateFlow<List<PendingScrobbleEntity>> = container.database.pendingScrobbleDao()
        .observeAll()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val diagnostics: StateFlow<ListenerDiagnostics> = ListenerStateBus.diagnostics

    private val _uiState = MutableStateFlow(TurntableUiState())
    val uiState: StateFlow<TurntableUiState> = _uiState.asStateFlow()

    private val _players = MutableStateFlow<List<DiscoveredPlayerUi>>(emptyList())
    val players: StateFlow<List<DiscoveredPlayerUi>> = _players.asStateFlow()

    private val _listenerGranted = MutableStateFlow(
        ListenerStateBus.isNotificationAccessGranted(container.appContext)
    )
    val listenerGranted: StateFlow<Boolean> = _listenerGranted.asStateFlow()

    private val _launchBrowserEvents = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val launchBrowserEvents: SharedFlow<String> = _launchBrowserEvents.asSharedFlow()

    init {
        observePlayers()
        viewModelScope.launch {
            val current = container.settingsRepository.current()
            if (current.isConnected && container.tokenStore.getToken() != null) {
                refreshHome()
                container.enqueueSync()
            }
        }
    }

    fun recheckPermissions() {
        _listenerGranted.value = ListenerStateBus.isNotificationAccessGranted(container.appContext)
    }

    fun clearBanner() {
        _uiState.value = _uiState.value.copy(bannerMessage = null, bannerIsError = false)
    }

    fun startOneTapSignIn(serverInput: String, handleInput: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(authBusy = true, bannerMessage = null, bannerIsError = false)
            try {
                container.api.discoverServer(serverInput)
                val normalizedOrigin = container.api.normalizeServerOrigin(serverInput)
                val pkce = PkceHelper.startSession(normalizedOrigin)
                container.settingsRepository.savePendingPkce(
                    origin = normalizedOrigin,
                    verifier = pkce.verifier,
                    state = pkce.state,
                )
                val url = PkceHelper.buildAuthorizationUrl(pkce, handleInput)
                _launchBrowserEvents.emit(url)
            } catch (err: Exception) {
                _uiState.value = _uiState.value.copy(
                    bannerMessage = err.message ?: "Could not reach FediScrobble server.",
                    bannerIsError = true,
                )
            } finally {
                _uiState.value = _uiState.value.copy(authBusy = false)
            }
        }
    }

    fun handleAuthCallbackUri(uriString: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(authBusy = true, bannerMessage = null, bannerIsError = false)
            try {
                val cur = container.settingsRepository.current()
                val verifier = cur.pendingPkceVerifier
                val expectedState = cur.pendingPkceState
                val origin = cur.pendingAuthOrigin

                if (verifier.isNullOrBlank() || expectedState.isNullOrBlank() || origin.isNullOrBlank()) {
                    _uiState.value = _uiState.value.copy(
                        bannerMessage = "Sign-in session expired — please tap Sign in again.",
                        bannerIsError = true,
                    )
                    return@launch
                }

                when (val parsed = PkceHelper.parseCallbackUri(uriString, expectedState)) {
                    is AuthCallbackResult.Failure -> {
                        container.settingsRepository.clearPendingPkce()
                        _uiState.value = _uiState.value.copy(
                            bannerMessage = parsed.reason,
                            bannerIsError = true,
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
                        container.tokenStore.saveToken(res.token)
                        container.settingsRepository.clearPendingPkce()
                        container.settingsRepository.saveConnectedAccount(
                            origin = origin,
                            username = res.actor.username,
                            handle = res.actor.handle,
                            displayName = res.actor.displayName,
                            avatarUrl = res.actor.avatarUrl,
                            profileUrl = res.actor.profileUrl,
                            instanceDomain = res.actor.instanceDomain,
                            defaultVisibility = res.actor.defaultVisibility,
                            requireFollowApproval = res.actor.requireFollowApproval,
                        )
                        recheckPermissions()
                        if (_listenerGranted.value) {
                            container.settingsRepository.setOnboardingCompleted(true)
                        }
                        refreshHome()
                    }
                }
            } catch (err: Exception) {
                _uiState.value = _uiState.value.copy(
                    bannerMessage = err.message ?: "Sign-in exchange failed.",
                    bannerIsError = true,
                )
            } finally {
                _uiState.value = _uiState.value.copy(authBusy = false)
            }
        }
    }

    fun connectWithManualToken(serverInput: String, rawToken: String) {
        val cleanToken = rawToken.trim()
        if (cleanToken.isEmpty()) {
            _uiState.value = _uiState.value.copy(
                bannerMessage = "Please paste your personal scrobble token.",
                bannerIsError = true,
            )
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(authBusy = true, bannerMessage = null, bannerIsError = false)
            try {
                container.api.discoverServer(serverInput)
                val origin = container.api.normalizeServerOrigin(skipBlank(serverInput))
                val check = container.api.validateToken(origin, cleanToken)
                if (!check.valid || check.userName.isNullOrBlank()) {
                    _uiState.value = _uiState.value.copy(
                        bannerMessage = check.message ?: "Invalid scrobble token.",
                        bannerIsError = true,
                    )
                    return@launch
                }
                container.tokenStore.saveToken(cleanToken)
                val home = container.api.fetchHome(origin, cleanToken, check.userName)
                container.settingsRepository.saveConnectedAccount(
                    origin = origin,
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
                cacheRecentSpins(home.recentSpins.mapIndexed { idx, s ->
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
                    )
                })
                recheckPermissions()
                if (_listenerGranted.value) {
                    container.settingsRepository.setOnboardingCompleted(true)
                }
            } catch (err: Exception) {
                _uiState.value = _uiState.value.copy(
                    bannerMessage = err.message ?: "Connection failed.",
                    bannerIsError = true,
                )
            } finally {
                _uiState.value = _uiState.value.copy(authBusy = false)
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
        viewModelScope.launch {
            val cur = container.settingsRepository.current()
            val token = container.tokenStore.getToken() ?: return@launch
            if (!cur.isConnected) return@launch
            container.enqueueSync()
            _uiState.value = _uiState.value.copy(refreshing = true)
            try {
                val home = container.api.fetchHome(cur.serverOrigin, token, cur.username)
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
                _uiState.value = _uiState.value.copy(
                    nowPlayingCoverUrl = home.nowPlaying?.coverUrl,
                    nowPlayingLoved = home.nowPlaying?.loved ?: false,
                )
                cacheRecentSpins(home.recentSpins.mapIndexed { idx, spin ->
                    CachedSpinEntity(
                        id = spin.id,
                        track = spin.track,
                        artist = spin.artist,
                        album = spin.album,
                        coverUrl = spin.coverUrl,
                        durationMs = spin.durationMs,
                        visibility = spin.visibility,
                        listenedAtIso = spin.listenedAt,
                        loved = spin.loved,
                        source = spin.source,
                        orderIndex = idx,
                    )
                })
            } catch (err: ApiException) {
                if (err.isAuthError) {
                    container.settingsRepository.setAuthExpired(true)
                }
            } catch (_: Exception) {
                // Keep cached spins when offline
            } finally {
                _uiState.value = _uiState.value.copy(refreshing = false)
            }
        }
    }

    fun toggleNowPlayingLove() {
        val active = activeTrack.value ?: return
        val nextLoved = !_uiState.value.nowPlayingLoved
        _uiState.value = _uiState.value.copy(nowPlayingLoved = nextLoved)
        viewModelScope.launch {
            val cur = container.settingsRepository.current()
            val token = container.tokenStore.getToken() ?: return@launch
            try {
                container.api.setFeedback(
                    origin = cur.serverOrigin,
                    token = token,
                    recordingMsid = null,
                    loved = nextLoved,
                    artist = active.artist,
                    track = active.track,
                    album = active.album,
                )
                _uiState.value = _uiState.value.copy(
                    bannerMessage = if (nextLoved) "Loved \"${active.track}\"" else "Removed love for \"${active.track}\"",
                    bannerIsError = false,
                )
            } catch (err: Exception) {
                _uiState.value = _uiState.value.copy(
                    nowPlayingLoved = !nextLoved,
                    bannerMessage = err.message ?: "Failed to update love state",
                    bannerIsError = true,
                )
            }
        }
    }

    fun skipActiveTrack() {
        container.tracker.skipCurrent()
        _uiState.value = _uiState.value.copy(
            bannerMessage = "Skipped this spin",
            bannerIsError = false,
        )
    }

    fun editActiveTrack(artist: String, track: String, album: String) {
        container.tracker.editCurrent(artist, track, album)
        _uiState.value = _uiState.value.copy(
            bannerMessage = "Updated track tags before scrobbling",
            bannerIsError = false,
        )
    }

    fun shareActiveSpin(comment: String, postToMastodon: Boolean) {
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
                )
                _uiState.value = _uiState.value.copy(
                    bannerMessage = if (res.mastodonUrl != null) "Shared spin & posted to ${cur.instanceDomain}" else "Shared spin to followers",
                    bannerIsError = false,
                )
            } catch (err: Exception) {
                _uiState.value = _uiState.value.copy(
                    bannerMessage = err.message ?: "Could not share spin",
                    bannerIsError = true,
                )
            }
        }
    }

    fun shareRecentSpin(spinId: String, comment: String, postToMastodon: Boolean) {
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
                )
                _uiState.value = _uiState.value.copy(
                    bannerMessage = if (res.mastodonUrl != null) "Shared spin & posted to ${cur.instanceDomain}" else "Shared spin to followers",
                    bannerIsError = false,
                )
            } catch (err: Exception) {
                _uiState.value = _uiState.value.copy(
                    bannerMessage = err.message ?: "Could not share spin",
                    bannerIsError = true,
                )
            }
        }
    }

    fun toggleSpinLove(spin: CachedSpinEntity) {
        val nextLoved = !spin.loved
        viewModelScope.launch {
            container.database.cachedSpinDao().setLoved(spin.id, nextLoved)
            val cur = container.settingsRepository.current()
            val token = container.tokenStore.getToken() ?: return@launch
            try {
                container.api.setFeedback(
                    origin = cur.serverOrigin,
                    token = token,
                    recordingMsid = spin.id,
                    loved = nextLoved,
                    artist = spin.artist,
                    track = spin.track,
                    album = spin.album,
                )
            } catch (err: Exception) {
                container.database.cachedSpinDao().setLoved(spin.id, !nextLoved)
                _uiState.value = _uiState.value.copy(
                    bannerMessage = err.message ?: "Could not update love",
                    bannerIsError = true,
                )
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
                _uiState.value = _uiState.value.copy(
                    bannerMessage = "Deleted \"${spin.track}\"",
                    bannerIsError = false,
                )
            } catch (err: Exception) {
                _uiState.value = _uiState.value.copy(
                    bannerMessage = err.message ?: "Delete failed",
                    bannerIsError = true,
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

    fun setCleanYouTubeTags(clean: Boolean) {
        viewModelScope.launch {
            container.settingsRepository.setCleanYouTubeTags(clean)
        }
    }

    fun updateDefaultVisibility(visibility: String) {
        viewModelScope.launch {
            val cur = container.settingsRepository.current()
            val token = container.tokenStore.getToken() ?: return@launch
            try {
                val res = container.api.updateVisibility(cur.serverOrigin, token, visibility)
                container.settingsRepository.setVisibilityState(res.defaultVisibility, res.requireFollowApproval)
                _uiState.value = _uiState.value.copy(
                    bannerMessage = "Default scope updated to ${res.defaultVisibility}",
                    bannerIsError = false,
                )
            } catch (err: Exception) {
                _uiState.value = _uiState.value.copy(
                    bannerMessage = err.message ?: "Failed to update visibility",
                    bannerIsError = true,
                )
            }
        }
    }

    fun syncNow() {
        container.enqueueSync()
        _uiState.value = _uiState.value.copy(
            bannerMessage = "Queued offline sync",
            bannerIsError = false,
        )
    }

    fun retryPendingItem(id: Long) {
        viewModelScope.launch {
            container.database.pendingScrobbleDao().resetAttempts(id)
            container.enqueueSync()
            _uiState.value = _uiState.value.copy(
                bannerMessage = "Retrying queued spin",
                bannerIsError = false,
            )
        }
    }

    fun retryAllFailed() {
        viewModelScope.launch {
            container.database.pendingScrobbleDao().resetAllFailed()
            container.enqueueSync()
            _uiState.value = _uiState.value.copy(
                bannerMessage = "Retrying failed spins",
                bannerIsError = false,
            )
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
            _uiState.value = _uiState.value.copy(
                bannerMessage = "Updated tags and queued retry",
                bannerIsError = false,
            )
        }
    }

    fun deletePendingItem(id: Long) {
        viewModelScope.launch {
            container.database.pendingScrobbleDao().deleteById(id)
        }
    }

    fun clearFailedQueue() {
        viewModelScope.launch {
            container.database.pendingScrobbleDao().clearFailed()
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
                )
            )
        }
    }

    fun signOut() {
        viewModelScope.launch {
            val cur = container.settingsRepository.current()
            val token = container.tokenStore.getToken()
            if (!token.isNullOrBlank() && cur.isConnected) {
                runCatching { container.api.logoutMobileToken(cur.serverOrigin, token) }
            }
            container.tokenStore.clearToken()
            container.settingsRepository.clearAccountSession()
            container.database.cachedSpinDao().clearAll()
            container.database.pendingScrobbleDao().clearAll()
            container.tracker.reset()
        }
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
            compareByDescending<DiscoveredPlayerUi> { it.enabled }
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
    }

    private fun skipBlank(s: String): String = s.trim().ifEmpty { AppSettings.DEFAULT_ORIGIN }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(container) as T
        }
    }
}
