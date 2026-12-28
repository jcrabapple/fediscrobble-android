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
import app.fediscrobble.android.data.backup.AppBackupCodec
import app.fediscrobble.android.data.backup.LocalLogExporter
import app.fediscrobble.android.data.local.BlocklistEntryEntity
import app.fediscrobble.android.data.local.CachedSpinEntity
import app.fediscrobble.android.data.local.LocalScrobbleLogEntity
import app.fediscrobble.android.data.local.PendingScrobbleEntity
import app.fediscrobble.android.data.local.PlayerRuleEntity
import app.fediscrobble.android.data.local.RegexTagRuleEntity
import app.fediscrobble.android.data.local.SimpleTagRuleEntity
import app.fediscrobble.android.data.remote.ApiException
import app.fediscrobble.android.data.remote.UpsertRemoteEditRuleRequest
import app.fediscrobble.android.scrobble.ActiveTrackUiState
import app.fediscrobble.android.scrobble.BlocklistEngine
import app.fediscrobble.android.scrobble.ListenerDiagnostics
import app.fediscrobble.android.scrobble.ListenerStateBus
import app.fediscrobble.android.scrobble.PlayerCatalog
import app.fediscrobble.android.scrobble.RegexValidationResult
import app.fediscrobble.android.scrobble.TagRuleEngine
import app.fediscrobble.android.scrobble.TagRulesCodec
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

    val simpleTagRules: StateFlow<List<SimpleTagRuleEntity>> = container.database.simpleTagRuleDao()
        .observeAll()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val regexTagRules: StateFlow<List<RegexTagRuleEntity>> = container.database.regexTagRuleDao()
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

    private val _notificationEditRequest = MutableStateFlow<NotificationEditRequest?>(null)
    val notificationEditRequest: StateFlow<NotificationEditRequest?> = _notificationEditRequest.asStateFlow()

    private val _notificationBlockRequest = MutableStateFlow<NotificationBlockRequest?>(null)
    val notificationBlockRequest: StateFlow<NotificationBlockRequest?> = _notificationBlockRequest.asStateFlow()

    init {
        observePlayers()
        viewModelScope.launch {
            container.nowPlayingLoved.collect { loved ->
                _uiState.value = _uiState.value.copy(nowPlayingLoved = loved)
            }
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
        _listenerGranted.value = ListenerStateBus.isNotificationAccessGranted(container.appContext)
    }

    fun clearBanner() {
        _uiState.value = _uiState.value.copy(bannerMessage = null, bannerIsError = false)
    }

    fun setBanner(message: String, isError: Boolean = false) {
        _uiState.value = _uiState.value.copy(bannerMessage = message, bannerIsError = isError)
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
                        albumArtist = s.albumArtist,
                        mediaPlayer = s.mediaPlayer,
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
                val npLoved = home.nowPlaying?.loved ?: false
                container.setNowPlayingLoved(npLoved)
                _uiState.value = _uiState.value.copy(
                    nowPlayingCoverUrl = home.nowPlaying?.coverUrl,
                    nowPlayingLoved = npLoved,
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
                        albumArtist = spin.albumArtist,
                        mediaPlayer = spin.mediaPlayer,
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
        container.setNowPlayingLoved(nextLoved)
        _uiState.value = _uiState.value.copy(nowPlayingLoved = nextLoved)
        viewModelScope.launch {
            val cur = container.settingsRepository.current()
            val token = container.tokenStore.getToken() ?: return@launch
            try {
                container.api.setFeedback(
                    origin = cur.serverOrigin,
                    token = token,
                    recordingMsid = active.committedScrobbleId,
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
                container.setNowPlayingLoved(!nextLoved)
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

    fun editActiveTrack(artist: String, track: String, album: String, rememberRule: Boolean = true) {
        val active = activeTrack.value ?: return
        val cleanArtist = artist.trim()
        val cleanTrack = track.trim()
        val cleanAlbum = album.trim()
        val validationError = validateScrobbleFields(cleanArtist, cleanTrack, cleanAlbum)
        if (validationError != null) {
            _uiState.value = _uiState.value.copy(
                bannerMessage = validationError,
                bannerIsError = true,
            )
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
                _uiState.value = _uiState.value.copy(
                    bannerMessage = if (rememberRule) {
                        "Updated track tags and saved rule for future plays"
                    } else {
                        "Updated track tags before scrobbling"
                    },
                    bannerIsError = false,
                )
                return@launch
            }

            val scrobbleId = active.committedScrobbleId
            if (scrobbleId.isNullOrBlank()) {
                _uiState.value = _uiState.value.copy(
                    bannerMessage = if (rememberRule) {
                        "Saved rule for future plays. Wait for sync to edit this committed spin."
                    } else {
                        "Wait for this spin to finish syncing before editing."
                    },
                    bannerIsError = true,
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
                _uiState.value = _uiState.value.copy(
                    bannerMessage = if (rememberRule) {
                        "Updated scrobble and saved rule for future plays"
                    } else {
                        "Updated scrobble tags"
                    },
                    bannerIsError = false,
                )
            } catch (err: ApiException) {
                if (err.isAuthError) {
                    container.settingsRepository.setAuthExpired(true)
                }
                _uiState.value = _uiState.value.copy(
                    bannerMessage = formatScrobbleEditError(err, rememberRule),
                    bannerIsError = true,
                )
            } catch (err: Exception) {
                _uiState.value = _uiState.value.copy(
                    bannerMessage = err.message ?: "Could not update scrobble",
                    bannerIsError = true,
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
            _uiState.value = _uiState.value.copy(
                bannerMessage = validationError,
                bannerIsError = true,
            )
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
                _uiState.value = _uiState.value.copy(
                    bannerMessage = if (rememberRule) {
                        "Updated spin and saved rule for future plays"
                    } else {
                        "Updated spin tags"
                    },
                    bannerIsError = false,
                )
            } catch (err: ApiException) {
                if (err.isAuthError) {
                    container.settingsRepository.setAuthExpired(true)
                }
                _uiState.value = _uiState.value.copy(
                    bannerMessage = formatScrobbleEditError(err, rememberRule),
                    bannerIsError = true,
                )
            } catch (err: Exception) {
                _uiState.value = _uiState.value.copy(
                    bannerMessage = err.message ?: "Could not update scrobble",
                    bannerIsError = true,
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
            _uiState.value = _uiState.value.copy(bannerMessage = err, bannerIsError = true)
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
            _uiState.value = _uiState.value.copy(
                bannerMessage = "Saved simple edit rule",
                bannerIsError = false,
            )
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
    ) {
        val validation = TagRuleEngine.validateRegexRule(
            pattern = pattern,
            replacement = replacement,
            caseSensitive = caseSensitive,
            extractMode = extractMode,
            extractSourceField = extractSourceField,
        )
        if (validation is RegexValidationResult.Invalid) {
            _uiState.value = _uiState.value.copy(bannerMessage = validation.message, bannerIsError = true)
            return
        }
        if (!extractMode && !applyToTrack && !applyToArtist && !applyToAlbum && !applyToAlbumArtist) {
            _uiState.value = _uiState.value.copy(
                bannerMessage = "Select at least one target field (Track, Artist, Album, or Album artist).",
                bannerIsError = true,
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
                replacement = replacement,
                applyToTrack = applyToTrack,
                applyToArtist = applyToArtist,
                applyToAlbum = applyToAlbum,
                caseSensitive = caseSensitive,
                packageFilter = packageFilter?.trim()?.takeIf { it.isNotEmpty() },
                enabled = enabled,
                orderIndex = nextOrder,
                updatedAtMs = System.currentTimeMillis(),
                applyToAlbumArtist = applyToAlbumArtist,
                extractMode = extractMode,
                extractSourceField = extractSourceField,
                remoteRuleId = existing?.remoteRuleId,
            )
            val savedId = container.database.regexTagRuleDao().upsert(entity)
            val curSettings = container.settingsRepository.current()
            var syncNote = ""
            if (curSettings.syncEditRulesToServer && curSettings.isConnected) {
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
                        if (err.statusCode == 404) {
                            syncNote = " This server does not support synced rules. The rule is saved on this device only."
                        }
                    } catch (_: Exception) {
                        syncNote = " Saved locally; server sync will retry later."
                    }
                }
            }
            _uiState.value = _uiState.value.copy(
                bannerMessage = "Rule saved. It will apply to new plays as they arrive.$syncNote",
                bannerIsError = false,
            )
        }
    }

    fun syncEditRulesWithServer() {
        viewModelScope.launch {
            val cur = container.settingsRepository.current()
            val token = container.tokenStore.getToken()
            if (!cur.isConnected || token.isNullOrBlank()) {
                _uiState.value = _uiState.value.copy(
                    bannerMessage = "Sign in to sync rules with your FediScrobble server.",
                    bannerIsError = true,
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
                _uiState.value = _uiState.value.copy(
                    bannerMessage = if (importedCount > 0) {
                        "Synced $importedCount new rule${if (importedCount == 1) "" else "s"} from server"
                    } else {
                        "Rules are up to date with server (${remoteRules.size} remote)"
                    },
                    bannerIsError = false,
                )
            } catch (err: ApiException) {
                _uiState.value = _uiState.value.copy(
                    bannerMessage = if (err.statusCode == 404) {
                        "This server does not support synced rules. Rules stay saved on this device only."
                    } else {
                        err.message
                    },
                    bannerIsError = err.statusCode != 404,
                )
            } catch (err: Exception) {
                _uiState.value = _uiState.value.copy(
                    bannerMessage = err.message ?: "Could not sync rules",
                    bannerIsError = true,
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
                _uiState.value = _uiState.value.copy(
                    bannerMessage = "Imported ${parsed.simpleRules.size} simple & ${parsed.regexRules.size} regex rules$skippedNote",
                    bannerIsError = false,
                )
            } catch (err: Exception) {
                _uiState.value = _uiState.value.copy(
                    bannerMessage = "Import failed: ${err.message ?: "invalid JSON"}",
                    bannerIsError = true,
                )
            }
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
            _uiState.value = _uiState.value.copy(
                bannerMessage = "Enter a valid target to block.",
                bannerIsError = true,
            )
            return
        }

        viewModelScope.launch {
            container.database.blocklistDao().upsert(entry)
            _uiState.value = _uiState.value.copy(
                bannerMessage = "Added blocklist entry (${BlocklistEngine.describeAction(entry.action)})",
                bannerIsError = false,
            )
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
            _uiState.value = _uiState.value.copy(
                bannerMessage = "Cleared local scrobble log",
                bannerIsError = false,
            )
        }
    }

    suspend fun exportFullBackupJson(): String = withContext(Dispatchers.IO) {
        val cur = container.settingsRepository.current()
        val players = container.database.playerRuleDao().listAll()
        val simple = container.database.simpleTagRuleDao().listAll()
        val regex = container.database.regexTagRuleDao().listAll()
        val blocklist = container.database.blocklistDao().listAll()
        AppBackupCodec.exportToJson(
            settings = cur,
            playerRules = players,
            simpleRules = simple,
            regexRules = regex,
            blocklistEntries = blocklist,
        )
    }

    fun importFullBackupJson(rawJson: String, replaceExisting: Boolean) {
        viewModelScope.launch {
            try {
                val parsed = withContext(Dispatchers.IO) {
                    AppBackupCodec.importFromJson(rawJson)
                }
                container.settingsRepository.applyRestoredPreferences(parsed.settings)
                if (replaceExisting) {
                    container.database.playerRuleDao().replaceAll(parsed.playerRules)
                    container.database.simpleTagRuleDao().replaceAll(parsed.simpleRules)
                    container.database.regexTagRuleDao().replaceAll(parsed.regexRules)
                    container.database.blocklistDao().replaceAll(parsed.blocklistEntries)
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
                }
                val skippedNote = if (parsed.skippedInvalidCount > 0) {
                    " (${parsed.skippedInvalidCount} invalid skipped)"
                } else {
                    ""
                }
                _uiState.value = _uiState.value.copy(
                    bannerMessage = "Restored backup: ${parsed.playerRules.size} players, ${parsed.simpleRules.size} simple, ${parsed.regexRules.size} regex, ${parsed.blocklistEntries.size} blocklist$skippedNote",
                    bannerIsError = false,
                )
            } catch (err: Exception) {
                _uiState.value = _uiState.value.copy(
                    bannerMessage = "Backup restore failed: ${err.message ?: "invalid JSON"}",
                    bannerIsError = true,
                )
            }
        }
    }

    // Wave 1 settings toggles
    fun setShowOngoingNotification(enabled: Boolean) {
        viewModelScope.launch {
            container.settingsRepository.setShowOngoingNotification(enabled)
            if (!enabled) {
                container.ongoingNotificationManager.cancel()
            } else {
                val cur = container.settingsRepository.current()
                container.ongoingNotificationManager.update(
                    active = container.tracker.activeState.value,
                    enabled = true,
                    paused = cur.scrobblingPaused,
                    loved = container.nowPlayingLoved.value,
                    showBlockAction = cur.notificationShowBlockAction,
                    pendingCount = pendingCount.value,
                )
            }
        }
    }

    fun setNotificationShowBlockAction(showBlock: Boolean) {
        viewModelScope.launch {
            container.settingsRepository.setNotificationShowBlockAction(showBlock)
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
            container.playbackMuteGuard.onListenerDisconnectedOrDestroyed()
            container.ongoingNotificationManager.cancel()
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
