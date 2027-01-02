package app.fediscrobble.android.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "fediscrobble_settings"
)

data class AppSettings(
    val serverOrigin: String = DEFAULT_ORIGIN,
    val username: String = "",
    val handle: String = "",
    val displayName: String = "",
    val avatarUrl: String? = null,
    val profileUrl: String = "",
    val instanceDomain: String = "",
    val defaultVisibility: String = "public",
    val requireFollowApproval: Boolean = false,
    val totalScrobbles: Int = 0,
    val scrobblingPaused: Boolean = false,
    val privateSession: Boolean = false,
    val thresholdPercent: Int = 50,
    val minDurationSeconds: Int = DEFAULT_MIN_DURATION_SECONDS,
    val maxDelaySeconds: Int = DEFAULT_MAX_DELAY_SECONDS,
    val cleanYouTubeTags: Boolean = true,
    val cleanSpotifySmartShuffle: Boolean = true,
    val extractFirstArtistPackages: Set<String> = emptySet(),
    val scrobbleSpotifyNonMusic: Boolean = false,
    val scrobbleRemotePlayback: Boolean = false,
    val autoFetchMissingAlbum: Boolean = false,
    val albumLookupSource: String = ALBUM_SOURCE_MUSICBRAINZ,
    val onboardingCompleted: Boolean = false,
    val authExpired: Boolean = false,
    val pendingPkceVerifier: String? = null,
    val pendingPkceState: String? = null,
    val pendingAuthOrigin: String? = null,
    // Wave 1 preferences
    val showOngoingNotification: Boolean = false,
    val notificationThirdAction: String = NOTIF_THIRD_ACTION_CANCEL_OR_SHARE,
    val notificationShowBlockAction: Boolean = false,
    val promptNewMediaApps: Boolean = true,
    val recognitionScrobblingEnabled: Boolean = false,
    val recognitionEnabledPackages: Set<String> = emptySet(),
    val recognitionCooldownMinutes: Int = 30,
    val syncPlayerRatingToLove: Boolean = false,
    val syncPlayerUnlove: Boolean = false,
    val blocklistDefaultAction: String = "skip_scrobble",
    val localLogEnabled: Boolean = false,
    val syncEditRulesToServer: Boolean = false,
    // Wave 2 preferences
    val themeMode: String = THEME_NOCTURNAL,
    val dynamicColorEnabled: Boolean = false,
    val surfaceBlurEnabled: Boolean = false,
    val digestWeeklyEnabled: Boolean = false,
    val digestMonthlyEnabled: Boolean = false,
    val digestYearlyEnabled: Boolean = false,
    val digestLastWeeklyRef: String = "",
    val digestLastMonthlyRef: String = "",
    val digestLastYearlyRef: String = "",
    val automationIntentsEnabled: Boolean = false,
    val automationRequireSecret: Boolean = false,
    val proxyType: String = PROXY_NONE,
    val proxyHost: String = "",
    val proxyPort: Int = 0,
    val recentSearches: List<String> = emptyList(),
) {
    val isConnected: Boolean get() = username.isNotBlank() && serverOrigin.isNotBlank()

    companion object {
        const val DEFAULT_ORIGIN = "https://fediscrobble.app"
        const val DEFAULT_MIN_DURATION_SECONDS = 30
        const val MIN_DURATION_MIN_SECONDS = 10
        const val MIN_DURATION_MAX_SECONDS = 120
        const val DEFAULT_MAX_DELAY_SECONDS = 240
        const val MAX_DELAY_MIN_SECONDS = 30
        const val MAX_DELAY_MAX_SECONDS = 480
        const val THEME_NOCTURNAL = "nocturnal"
        const val THEME_DARK = "dark"
        const val THEME_LIGHT = "light"
        const val THEME_SYSTEM = "system"
        const val PROXY_NONE = "none"
        const val PROXY_HTTP = "http"
        const val PROXY_SOCKS = "socks"
        const val ALBUM_SOURCE_LOCAL_ONLY = "local_only"
        const val ALBUM_SOURCE_MUSICBRAINZ = "local_musicbrainz"
        const val ALBUM_SOURCE_MUSICBRAINZ_ITUNES = "local_musicbrainz_itunes"
        const val NOTIF_THIRD_ACTION_CANCEL_OR_SHARE = "cancel_or_share"
        const val NOTIF_THIRD_ACTION_SHARE = "share"
        const val NOTIF_THIRD_ACTION_BLOCK = "block"

        fun normalizeNotificationThirdAction(
            raw: String?,
            legacyShowBlock: Boolean = false,
        ): String = when (raw) {
            NOTIF_THIRD_ACTION_CANCEL_OR_SHARE,
            NOTIF_THIRD_ACTION_SHARE,
            NOTIF_THIRD_ACTION_BLOCK,
            -> raw
            else -> if (legacyShowBlock) NOTIF_THIRD_ACTION_BLOCK else NOTIF_THIRD_ACTION_CANCEL_OR_SHARE
        }
    }
}

class SettingsRepository(private val context: Context) {
    private object Keys {
        val SERVER_ORIGIN = stringPreferencesKey("server_origin")
        val USERNAME = stringPreferencesKey("username")
        val HANDLE = stringPreferencesKey("handle")
        val DISPLAY_NAME = stringPreferencesKey("display_name")
        val AVATAR_URL = stringPreferencesKey("avatar_url")
        val PROFILE_URL = stringPreferencesKey("profile_url")
        val INSTANCE_DOMAIN = stringPreferencesKey("instance_domain")
        val DEFAULT_VISIBILITY = stringPreferencesKey("default_visibility")
        val REQUIRE_FOLLOW_APPROVAL = booleanPreferencesKey("require_follow_approval")
        val TOTAL_SCROBBLES = intPreferencesKey("total_scrobbles")
        val SCROBBLING_PAUSED = booleanPreferencesKey("scrobbling_paused")
        val PRIVATE_SESSION = booleanPreferencesKey("private_session")
        val THRESHOLD_PERCENT = intPreferencesKey("threshold_percent")
        val MIN_DURATION_SECONDS = intPreferencesKey("min_duration_seconds")
        val MAX_DELAY_SECONDS = intPreferencesKey("max_delay_seconds")
        val CLEAN_YOUTUBE_TAGS = booleanPreferencesKey("clean_youtube_tags")
        val CLEAN_SPOTIFY_SMART_SHUFFLE = booleanPreferencesKey("clean_spotify_smart_shuffle")
        val EXTRACT_FIRST_ARTIST_PACKAGES = stringSetPreferencesKey("extract_first_artist_packages")
        val SCROBBLE_SPOTIFY_NON_MUSIC = booleanPreferencesKey("scrobble_spotify_non_music")
        val SCROBBLE_REMOTE_PLAYBACK = booleanPreferencesKey("scrobble_remote_playback")
        val AUTO_FETCH_MISSING_ALBUM = booleanPreferencesKey("auto_fetch_missing_album")
        val ALBUM_LOOKUP_SOURCE = stringPreferencesKey("album_lookup_source")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val AUTH_EXPIRED = booleanPreferencesKey("auth_expired")
        val PENDING_PKCE_VERIFIER = stringPreferencesKey("pending_pkce_verifier")
        val PENDING_PKCE_STATE = stringPreferencesKey("pending_pkce_state")
        val PENDING_AUTH_ORIGIN = stringPreferencesKey("pending_auth_origin")

        // Wave 1
        val SHOW_ONGOING_NOTIFICATION = booleanPreferencesKey("show_ongoing_notification")
        val NOTIFICATION_THIRD_ACTION = stringPreferencesKey("notification_third_action")
        val NOTIFICATION_SHOW_BLOCK_ACTION = booleanPreferencesKey("notification_show_block_action")
        val PROMPT_NEW_MEDIA_APPS = booleanPreferencesKey("prompt_new_media_apps")
        val RECOGNITION_SCROBBLING_ENABLED = booleanPreferencesKey("recognition_scrobbling_enabled")
        val RECOGNITION_ENABLED_PACKAGES = stringSetPreferencesKey("recognition_enabled_packages")
        val RECOGNITION_COOLDOWN_MINUTES = intPreferencesKey("recognition_cooldown_minutes")
        val SYNC_PLAYER_RATING_TO_LOVE = booleanPreferencesKey("sync_player_rating_to_love")
        val SYNC_PLAYER_UNLOVE = booleanPreferencesKey("sync_player_unlove")
        val BLOCKLIST_DEFAULT_ACTION = stringPreferencesKey("blocklist_default_action")
        val LOCAL_LOG_ENABLED = booleanPreferencesKey("local_log_enabled")
        val SYNC_EDIT_RULES_TO_SERVER = booleanPreferencesKey("sync_edit_rules_to_server")

        // Wave 2
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR_ENABLED = booleanPreferencesKey("dynamic_color_enabled")
        val SURFACE_BLUR_ENABLED = booleanPreferencesKey("surface_blur_enabled")
        val DIGEST_WEEKLY_ENABLED = booleanPreferencesKey("digest_weekly_enabled")
        val DIGEST_MONTHLY_ENABLED = booleanPreferencesKey("digest_monthly_enabled")
        val DIGEST_YEARLY_ENABLED = booleanPreferencesKey("digest_yearly_enabled")
        val DIGEST_LAST_WEEKLY_REF = stringPreferencesKey("digest_last_weekly_ref")
        val DIGEST_LAST_MONTHLY_REF = stringPreferencesKey("digest_last_monthly_ref")
        val DIGEST_LAST_YEARLY_REF = stringPreferencesKey("digest_last_yearly_ref")
        val AUTOMATION_INTENTS_ENABLED = booleanPreferencesKey("automation_intents_enabled")
        val AUTOMATION_REQUIRE_SECRET = booleanPreferencesKey("automation_require_secret")
        val PROXY_TYPE = stringPreferencesKey("proxy_type")
        val PROXY_HOST = stringPreferencesKey("proxy_host")
        val PROXY_PORT = intPreferencesKey("proxy_port")
        val RECENT_SEARCHES = stringPreferencesKey("recent_searches")
        val ACTIVE_TRACK_CHECKPOINT = stringPreferencesKey("active_track_checkpoint_v1")
    }

    val settingsFlow: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        val notificationThirdAction = AppSettings.normalizeNotificationThirdAction(
            raw = prefs[Keys.NOTIFICATION_THIRD_ACTION],
            legacyShowBlock = prefs[Keys.NOTIFICATION_SHOW_BLOCK_ACTION] ?: false,
        )
        AppSettings(
            serverOrigin = prefs[Keys.SERVER_ORIGIN] ?: AppSettings.DEFAULT_ORIGIN,
            username = prefs[Keys.USERNAME].orEmpty(),
            handle = prefs[Keys.HANDLE].orEmpty(),
            displayName = prefs[Keys.DISPLAY_NAME].orEmpty(),
            avatarUrl = prefs[Keys.AVATAR_URL]?.takeIf { it.isNotBlank() },
            profileUrl = prefs[Keys.PROFILE_URL].orEmpty(),
            instanceDomain = prefs[Keys.INSTANCE_DOMAIN].orEmpty(),
            defaultVisibility = prefs[Keys.DEFAULT_VISIBILITY] ?: "public",
            requireFollowApproval = prefs[Keys.REQUIRE_FOLLOW_APPROVAL] ?: false,
            totalScrobbles = prefs[Keys.TOTAL_SCROBBLES] ?: 0,
            scrobblingPaused = prefs[Keys.SCROBBLING_PAUSED] ?: false,
            privateSession = prefs[Keys.PRIVATE_SESSION] ?: false,
            thresholdPercent = (prefs[Keys.THRESHOLD_PERCENT] ?: 50).coerceIn(30, 90),
            minDurationSeconds = (prefs[Keys.MIN_DURATION_SECONDS] ?: AppSettings.DEFAULT_MIN_DURATION_SECONDS)
                .coerceIn(AppSettings.MIN_DURATION_MIN_SECONDS, AppSettings.MIN_DURATION_MAX_SECONDS),
            maxDelaySeconds = (prefs[Keys.MAX_DELAY_SECONDS] ?: AppSettings.DEFAULT_MAX_DELAY_SECONDS)
                .coerceIn(AppSettings.MAX_DELAY_MIN_SECONDS, AppSettings.MAX_DELAY_MAX_SECONDS),
            cleanYouTubeTags = prefs[Keys.CLEAN_YOUTUBE_TAGS] ?: true,
            cleanSpotifySmartShuffle = prefs[Keys.CLEAN_SPOTIFY_SMART_SHUFFLE] ?: true,
            extractFirstArtistPackages = prefs[Keys.EXTRACT_FIRST_ARTIST_PACKAGES] ?: emptySet(),
            scrobbleSpotifyNonMusic = prefs[Keys.SCROBBLE_SPOTIFY_NON_MUSIC] ?: false,
            scrobbleRemotePlayback = prefs[Keys.SCROBBLE_REMOTE_PLAYBACK] ?: false,
            autoFetchMissingAlbum = prefs[Keys.AUTO_FETCH_MISSING_ALBUM] ?: false,
            albumLookupSource = normalizeAlbumLookupSource(prefs[Keys.ALBUM_LOOKUP_SOURCE]),
            onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
            authExpired = prefs[Keys.AUTH_EXPIRED] ?: false,
            pendingPkceVerifier = prefs[Keys.PENDING_PKCE_VERIFIER],
            pendingPkceState = prefs[Keys.PENDING_PKCE_STATE],
            pendingAuthOrigin = prefs[Keys.PENDING_AUTH_ORIGIN],
            showOngoingNotification = prefs[Keys.SHOW_ONGOING_NOTIFICATION] ?: false,
            notificationThirdAction = notificationThirdAction,
            notificationShowBlockAction = notificationThirdAction == AppSettings.NOTIF_THIRD_ACTION_BLOCK,
            promptNewMediaApps = prefs[Keys.PROMPT_NEW_MEDIA_APPS] ?: true,
            recognitionScrobblingEnabled = prefs[Keys.RECOGNITION_SCROBBLING_ENABLED] ?: false,
            recognitionEnabledPackages = prefs[Keys.RECOGNITION_ENABLED_PACKAGES] ?: emptySet(),
            recognitionCooldownMinutes = (prefs[Keys.RECOGNITION_COOLDOWN_MINUTES] ?: 30).coerceIn(5, 120),
            syncPlayerRatingToLove = prefs[Keys.SYNC_PLAYER_RATING_TO_LOVE] ?: false,
            syncPlayerUnlove = prefs[Keys.SYNC_PLAYER_UNLOVE] ?: false,
            blocklistDefaultAction = normalizeBlockAction(prefs[Keys.BLOCKLIST_DEFAULT_ACTION]),
            localLogEnabled = prefs[Keys.LOCAL_LOG_ENABLED] ?: false,
            syncEditRulesToServer = prefs[Keys.SYNC_EDIT_RULES_TO_SERVER] ?: false,
            themeMode = normalizeThemeMode(prefs[Keys.THEME_MODE]),
            dynamicColorEnabled = prefs[Keys.DYNAMIC_COLOR_ENABLED] ?: false,
            surfaceBlurEnabled = prefs[Keys.SURFACE_BLUR_ENABLED] ?: false,
            digestWeeklyEnabled = prefs[Keys.DIGEST_WEEKLY_ENABLED] ?: false,
            digestMonthlyEnabled = prefs[Keys.DIGEST_MONTHLY_ENABLED] ?: false,
            digestYearlyEnabled = prefs[Keys.DIGEST_YEARLY_ENABLED] ?: false,
            digestLastWeeklyRef = prefs[Keys.DIGEST_LAST_WEEKLY_REF].orEmpty(),
            digestLastMonthlyRef = prefs[Keys.DIGEST_LAST_MONTHLY_REF].orEmpty(),
            digestLastYearlyRef = prefs[Keys.DIGEST_LAST_YEARLY_REF].orEmpty(),
            automationIntentsEnabled = prefs[Keys.AUTOMATION_INTENTS_ENABLED] ?: false,
            automationRequireSecret = prefs[Keys.AUTOMATION_REQUIRE_SECRET] ?: false,
            proxyType = normalizeProxyType(prefs[Keys.PROXY_TYPE]),
            proxyHost = prefs[Keys.PROXY_HOST].orEmpty(),
            proxyPort = (prefs[Keys.PROXY_PORT] ?: 0).coerceIn(0, 65535),
            recentSearches = decodeRecentSearches(prefs[Keys.RECENT_SEARCHES]),
        )
    }

    suspend fun current(): AppSettings = settingsFlow.first()

    suspend fun savePendingPkce(origin: String, verifier: String, state: String) {
        // Keep legacy plaintext slot empty; callers persist verifier in SecureTokenStore.
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.PENDING_AUTH_ORIGIN] = origin
            prefs.remove(Keys.PENDING_PKCE_VERIFIER)
            prefs[Keys.PENDING_PKCE_STATE] = state
        }
    }

    suspend fun savePendingPkceStateOnly(origin: String, state: String) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.PENDING_AUTH_ORIGIN] = origin
            prefs.remove(Keys.PENDING_PKCE_VERIFIER)
            prefs[Keys.PENDING_PKCE_STATE] = state
        }
    }

    suspend fun getActiveTrackCheckpointJson(): String? =
        context.settingsDataStore.data.first()[Keys.ACTIVE_TRACK_CHECKPOINT]

    suspend fun saveActiveTrackCheckpointJson(json: String?) {
        context.settingsDataStore.edit { prefs ->
            if (json.isNullOrBlank()) {
                prefs.remove(Keys.ACTIVE_TRACK_CHECKPOINT)
            } else {
                prefs[Keys.ACTIVE_TRACK_CHECKPOINT] = json
            }
        }
    }

    suspend fun clearPendingPkce() {
        context.settingsDataStore.edit { prefs ->
            prefs.remove(Keys.PENDING_AUTH_ORIGIN)
            prefs.remove(Keys.PENDING_PKCE_VERIFIER)
            prefs.remove(Keys.PENDING_PKCE_STATE)
        }
    }

    suspend fun saveConnectedAccount(
        origin: String,
        username: String,
        handle: String,
        displayName: String,
        avatarUrl: String?,
        profileUrl: String,
        instanceDomain: String,
        defaultVisibility: String,
        requireFollowApproval: Boolean,
        totalScrobbles: Int? = null,
    ) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.SERVER_ORIGIN] = origin
            prefs[Keys.USERNAME] = username
            prefs[Keys.HANDLE] = handle
            prefs[Keys.DISPLAY_NAME] = displayName
            if (avatarUrl.isNullOrBlank()) {
                prefs.remove(Keys.AVATAR_URL)
            } else {
                prefs[Keys.AVATAR_URL] = avatarUrl
            }
            prefs[Keys.PROFILE_URL] = profileUrl
            prefs[Keys.INSTANCE_DOMAIN] = instanceDomain
            prefs[Keys.DEFAULT_VISIBILITY] = defaultVisibility
            prefs[Keys.REQUIRE_FOLLOW_APPROVAL] = requireFollowApproval
            if (totalScrobbles != null) {
                prefs[Keys.TOTAL_SCROBBLES] = totalScrobbles
            }
            prefs[Keys.AUTH_EXPIRED] = false
        }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.ONBOARDING_COMPLETED] = completed
        }
    }

    suspend fun setAuthExpired(expired: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.AUTH_EXPIRED] = expired
        }
    }

    suspend fun setVisibilityState(defaultVisibility: String, requireFollowApproval: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.DEFAULT_VISIBILITY] = defaultVisibility
            prefs[Keys.REQUIRE_FOLLOW_APPROVAL] = requireFollowApproval
        }
    }

    suspend fun setScrobblingPaused(paused: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.SCROBBLING_PAUSED] = paused
        }
    }

    suspend fun setPrivateSession(enabled: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.PRIVATE_SESSION] = enabled
        }
    }

    suspend fun setThresholdPercent(percent: Int) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.THRESHOLD_PERCENT] = percent.coerceIn(30, 90)
        }
    }

    suspend fun setMinDurationSeconds(seconds: Int) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.MIN_DURATION_SECONDS] = seconds.coerceIn(
                AppSettings.MIN_DURATION_MIN_SECONDS,
                AppSettings.MIN_DURATION_MAX_SECONDS,
            )
        }
    }

    suspend fun setMaxDelaySeconds(seconds: Int) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.MAX_DELAY_SECONDS] = seconds.coerceIn(
                AppSettings.MAX_DELAY_MIN_SECONDS,
                AppSettings.MAX_DELAY_MAX_SECONDS,
            )
        }
    }

    suspend fun setCleanYouTubeTags(clean: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.CLEAN_YOUTUBE_TAGS] = clean
        }
    }

    suspend fun setCleanSpotifySmartShuffle(clean: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.CLEAN_SPOTIFY_SMART_SHUFFLE] = clean
        }
    }

    suspend fun setExtractFirstArtistPackageEnabled(packageName: String, enabled: Boolean) {
        val clean = packageName.trim()
        if (clean.isEmpty()) return
        context.settingsDataStore.edit { prefs ->
            val current = prefs[Keys.EXTRACT_FIRST_ARTIST_PACKAGES].orEmpty().toMutableSet()
            if (enabled) current.add(clean) else current.remove(clean)
            prefs[Keys.EXTRACT_FIRST_ARTIST_PACKAGES] = current
        }
    }

    suspend fun setExtractFirstArtistPackages(packages: Set<String>) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.EXTRACT_FIRST_ARTIST_PACKAGES] = packages
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toSet()
        }
    }

    suspend fun setScrobbleSpotifyNonMusic(enabled: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.SCROBBLE_SPOTIFY_NON_MUSIC] = enabled
        }
    }

    suspend fun setScrobbleRemotePlayback(enabled: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.SCROBBLE_REMOTE_PLAYBACK] = enabled
        }
    }

    suspend fun setAutoFetchMissingAlbum(enabled: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.AUTO_FETCH_MISSING_ALBUM] = enabled
        }
    }

    suspend fun setAlbumLookupSource(source: String) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.ALBUM_LOOKUP_SOURCE] = normalizeAlbumLookupSource(source)
        }
    }

    suspend fun setShowOngoingNotification(enabled: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.SHOW_ONGOING_NOTIFICATION] = enabled
        }
    }

    suspend fun setNotificationThirdAction(mode: String) {
        val normalized = AppSettings.normalizeNotificationThirdAction(mode)
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.NOTIFICATION_THIRD_ACTION] = normalized
            prefs[Keys.NOTIFICATION_SHOW_BLOCK_ACTION] = normalized == AppSettings.NOTIF_THIRD_ACTION_BLOCK
        }
    }

    suspend fun setNotificationShowBlockAction(showBlock: Boolean) {
        setNotificationThirdAction(
            if (showBlock) AppSettings.NOTIF_THIRD_ACTION_BLOCK
            else AppSettings.NOTIF_THIRD_ACTION_CANCEL_OR_SHARE
        )
    }

    suspend fun setPromptNewMediaApps(enabled: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.PROMPT_NEW_MEDIA_APPS] = enabled
        }
    }

    suspend fun setRecognitionScrobblingEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.RECOGNITION_SCROBBLING_ENABLED] = enabled
        }
    }

    suspend fun setRecognitionPackageEnabled(packageName: String, enabled: Boolean) {
        context.settingsDataStore.edit { prefs ->
            val current = prefs[Keys.RECOGNITION_ENABLED_PACKAGES].orEmpty().toMutableSet()
            if (enabled) current.add(packageName) else current.remove(packageName)
            prefs[Keys.RECOGNITION_ENABLED_PACKAGES] = current
        }
    }

    suspend fun setRecognitionCooldownMinutes(minutes: Int) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.RECOGNITION_COOLDOWN_MINUTES] = minutes.coerceIn(5, 120)
        }
    }

    suspend fun setSyncPlayerRatingToLove(enabled: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.SYNC_PLAYER_RATING_TO_LOVE] = enabled
            if (!enabled) {
                prefs[Keys.SYNC_PLAYER_UNLOVE] = false
            }
        }
    }

    suspend fun setSyncPlayerUnlove(enabled: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.SYNC_PLAYER_UNLOVE] = enabled
        }
    }

    suspend fun setBlocklistDefaultAction(action: String) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.BLOCKLIST_DEFAULT_ACTION] = normalizeBlockAction(action)
        }
    }

    suspend fun setLocalLogEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.LOCAL_LOG_ENABLED] = enabled
        }
    }

    suspend fun setSyncEditRulesToServer(enabled: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.SYNC_EDIT_RULES_TO_SERVER] = enabled
        }
    }

    suspend fun setThemeMode(mode: String) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = normalizeThemeMode(mode)
        }
    }

    suspend fun setDynamicColorEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.DYNAMIC_COLOR_ENABLED] = enabled
        }
    }

    suspend fun setSurfaceBlurEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.SURFACE_BLUR_ENABLED] = enabled
        }
    }

    suspend fun setDigestWeeklyEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.DIGEST_WEEKLY_ENABLED] = enabled
        }
    }

    suspend fun setDigestMonthlyEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.DIGEST_MONTHLY_ENABLED] = enabled
        }
    }

    suspend fun setDigestYearlyEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.DIGEST_YEARLY_ENABLED] = enabled
        }
    }

    suspend fun markDigestSent(period: String, ref: String) {
        context.settingsDataStore.edit { prefs ->
            when (period) {
                "week" -> prefs[Keys.DIGEST_LAST_WEEKLY_REF] = ref
                "month" -> prefs[Keys.DIGEST_LAST_MONTHLY_REF] = ref
                "year" -> prefs[Keys.DIGEST_LAST_YEARLY_REF] = ref
            }
        }
    }

    suspend fun setAutomationIntentsEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.AUTOMATION_INTENTS_ENABLED] = enabled
        }
    }

    suspend fun setAutomationRequireSecret(require: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.AUTOMATION_REQUIRE_SECRET] = require
        }
    }

    suspend fun setProxyConfig(type: String, host: String, port: Int) {
        context.settingsDataStore.edit { prefs ->
            val normType = normalizeProxyType(type)
            prefs[Keys.PROXY_TYPE] = normType
            prefs[Keys.PROXY_HOST] = if (normType == AppSettings.PROXY_NONE) "" else host.trim()
            prefs[Keys.PROXY_PORT] = if (normType == AppSettings.PROXY_NONE) 0 else port.coerceIn(0, 65535)
        }
    }

    suspend fun addRecentSearch(query: String) {
        val clean = query.trim().take(100)
        if (clean.isEmpty()) return
        context.settingsDataStore.edit { prefs ->
            val current = decodeRecentSearches(prefs[Keys.RECENT_SEARCHES])
            val next = (listOf(clean) + current.filterNot { it.equals(clean, ignoreCase = true) }).take(10)
            prefs[Keys.RECENT_SEARCHES] = next.joinToString("\n")
        }
    }

    suspend fun clearRecentSearches() {
        context.settingsDataStore.edit { prefs ->
            prefs.remove(Keys.RECENT_SEARCHES)
        }
    }

    suspend fun applyRestoredPreferences(restored: RestorableSettings) {
        context.settingsDataStore.edit { prefs ->
            if (!restored.serverOrigin.isNullOrBlank()) {
                prefs[Keys.SERVER_ORIGIN] = restored.serverOrigin
            }
            if (!restored.defaultVisibility.isNullOrBlank()) {
                prefs[Keys.DEFAULT_VISIBILITY] = restored.defaultVisibility
            }
            prefs[Keys.SCROBBLING_PAUSED] = restored.scrobblingPaused
            prefs[Keys.PRIVATE_SESSION] = restored.privateSession
            prefs[Keys.THRESHOLD_PERCENT] = restored.thresholdPercent.coerceIn(30, 90)
            prefs[Keys.MIN_DURATION_SECONDS] = restored.minDurationSeconds.coerceIn(
                AppSettings.MIN_DURATION_MIN_SECONDS,
                AppSettings.MIN_DURATION_MAX_SECONDS,
            )
            prefs[Keys.MAX_DELAY_SECONDS] = restored.maxDelaySeconds.coerceIn(
                AppSettings.MAX_DELAY_MIN_SECONDS,
                AppSettings.MAX_DELAY_MAX_SECONDS,
            )
            prefs[Keys.CLEAN_YOUTUBE_TAGS] = restored.cleanYouTubeTags
            prefs[Keys.CLEAN_SPOTIFY_SMART_SHUFFLE] = restored.cleanSpotifySmartShuffle
            prefs[Keys.EXTRACT_FIRST_ARTIST_PACKAGES] = restored.extractFirstArtistPackages
            prefs[Keys.SCROBBLE_SPOTIFY_NON_MUSIC] = restored.scrobbleSpotifyNonMusic
            prefs[Keys.SCROBBLE_REMOTE_PLAYBACK] = restored.scrobbleRemotePlayback
            prefs[Keys.AUTO_FETCH_MISSING_ALBUM] = restored.autoFetchMissingAlbum
            prefs[Keys.ALBUM_LOOKUP_SOURCE] = normalizeAlbumLookupSource(restored.albumLookupSource)
            prefs[Keys.SHOW_ONGOING_NOTIFICATION] = restored.showOngoingNotification
            val normalizedThirdAction = AppSettings.normalizeNotificationThirdAction(
                raw = restored.notificationThirdAction,
                legacyShowBlock = restored.notificationShowBlockAction,
            )
            prefs[Keys.NOTIFICATION_THIRD_ACTION] = normalizedThirdAction
            prefs[Keys.NOTIFICATION_SHOW_BLOCK_ACTION] =
                normalizedThirdAction == AppSettings.NOTIF_THIRD_ACTION_BLOCK
            prefs[Keys.PROMPT_NEW_MEDIA_APPS] = restored.promptNewMediaApps
            prefs[Keys.RECOGNITION_SCROBBLING_ENABLED] = restored.recognitionScrobblingEnabled
            prefs[Keys.RECOGNITION_ENABLED_PACKAGES] = restored.recognitionEnabledPackages
            prefs[Keys.RECOGNITION_COOLDOWN_MINUTES] = restored.recognitionCooldownMinutes.coerceIn(5, 120)
            prefs[Keys.SYNC_PLAYER_RATING_TO_LOVE] = restored.syncPlayerRatingToLove
            prefs[Keys.SYNC_PLAYER_UNLOVE] = restored.syncPlayerRatingToLove && restored.syncPlayerUnlove
            prefs[Keys.BLOCKLIST_DEFAULT_ACTION] = normalizeBlockAction(restored.blocklistDefaultAction)
            prefs[Keys.LOCAL_LOG_ENABLED] = restored.localLogEnabled
            prefs[Keys.SYNC_EDIT_RULES_TO_SERVER] = restored.syncEditRulesToServer
            prefs[Keys.THEME_MODE] = normalizeThemeMode(restored.themeMode)
            prefs[Keys.DYNAMIC_COLOR_ENABLED] = restored.dynamicColorEnabled
            prefs[Keys.SURFACE_BLUR_ENABLED] = restored.surfaceBlurEnabled
            prefs[Keys.DIGEST_WEEKLY_ENABLED] = restored.digestWeeklyEnabled
            prefs[Keys.DIGEST_MONTHLY_ENABLED] = restored.digestMonthlyEnabled
            prefs[Keys.DIGEST_YEARLY_ENABLED] = restored.digestYearlyEnabled
            val currentAutomationEnabled = prefs[Keys.AUTOMATION_INTENTS_ENABLED] ?: false
            val currentAutomationRequireSecret = prefs[Keys.AUTOMATION_REQUIRE_SECRET] ?: false
            val nextAutomationRequireSecret = currentAutomationRequireSecret ||
                restored.automationRequireSecret ||
                restored.automationIntentsEnabled
            prefs[Keys.AUTOMATION_REQUIRE_SECRET] = nextAutomationRequireSecret
            prefs[Keys.AUTOMATION_INTENTS_ENABLED] =
                currentAutomationEnabled && restored.automationIntentsEnabled && nextAutomationRequireSecret
            val normProxy = normalizeProxyType(restored.proxyType)
            prefs[Keys.PROXY_TYPE] = normProxy
            prefs[Keys.PROXY_HOST] = if (normProxy == AppSettings.PROXY_NONE) "" else restored.proxyHost.trim()
            prefs[Keys.PROXY_PORT] = if (normProxy == AppSettings.PROXY_NONE) 0 else restored.proxyPort.coerceIn(0, 65535)
        }
    }

    suspend fun cycleQuickTileState() {
        context.settingsDataStore.edit { prefs ->
            val paused = prefs[Keys.SCROBBLING_PAUSED] ?: false
            val priv = prefs[Keys.PRIVATE_SESSION] ?: false
            when {
                !paused && !priv -> {
                    prefs[Keys.PRIVATE_SESSION] = true
                    prefs[Keys.SCROBBLING_PAUSED] = false
                }
                !paused && priv -> {
                    prefs[Keys.PRIVATE_SESSION] = false
                    prefs[Keys.SCROBBLING_PAUSED] = true
                }
                else -> {
                    prefs[Keys.PRIVATE_SESSION] = false
                    prefs[Keys.SCROBBLING_PAUSED] = false
                }
            }
        }
    }

    suspend fun clearAccountSession() {
        context.settingsDataStore.edit { prefs ->
            prefs.remove(Keys.USERNAME)
            prefs.remove(Keys.HANDLE)
            prefs.remove(Keys.DISPLAY_NAME)
            prefs.remove(Keys.AVATAR_URL)
            prefs.remove(Keys.PROFILE_URL)
            prefs.remove(Keys.INSTANCE_DOMAIN)
            prefs.remove(Keys.DEFAULT_VISIBILITY)
            prefs.remove(Keys.REQUIRE_FOLLOW_APPROVAL)
            prefs.remove(Keys.TOTAL_SCROBBLES)
            prefs[Keys.ONBOARDING_COMPLETED] = false
            prefs[Keys.AUTH_EXPIRED] = false
            prefs[Keys.PRIVATE_SESSION] = false
            prefs.remove(Keys.PENDING_AUTH_ORIGIN)
            prefs.remove(Keys.PENDING_PKCE_VERIFIER)
            prefs.remove(Keys.PENDING_PKCE_STATE)
        }
    }

    companion object {
        fun normalizeBlockAction(raw: String?): String = when (raw) {
            "skip_track", "mute_playback", "skip_scrobble" -> raw
            else -> "skip_scrobble"
        }

        fun normalizeThemeMode(raw: String?): String = when (raw) {
            AppSettings.THEME_DARK, AppSettings.THEME_LIGHT, AppSettings.THEME_SYSTEM, AppSettings.THEME_NOCTURNAL -> raw
            else -> AppSettings.THEME_NOCTURNAL
        }

        fun normalizeProxyType(raw: String?): String = when (raw) {
            AppSettings.PROXY_HTTP, AppSettings.PROXY_SOCKS, AppSettings.PROXY_NONE -> raw
            else -> AppSettings.PROXY_NONE
        }

        fun normalizeAlbumLookupSource(raw: String?): String = when (raw) {
            AppSettings.ALBUM_SOURCE_LOCAL_ONLY,
            AppSettings.ALBUM_SOURCE_MUSICBRAINZ,
            AppSettings.ALBUM_SOURCE_MUSICBRAINZ_ITUNES,
            -> raw
            else -> AppSettings.ALBUM_SOURCE_MUSICBRAINZ
        }

        private fun decodeRecentSearches(raw: String?): List<String> {
            if (raw.isNullOrBlank()) return emptyList()
            return raw.split('\n').map { it.trim() }.filter { it.isNotEmpty() }.take(10)
        }
    }
}

data class RestorableSettings(
    val serverOrigin: String? = null,
    val defaultVisibility: String? = null,
    val scrobblingPaused: Boolean = false,
    val privateSession: Boolean = false,
    val thresholdPercent: Int = 50,
    val minDurationSeconds: Int = AppSettings.DEFAULT_MIN_DURATION_SECONDS,
    val maxDelaySeconds: Int = AppSettings.DEFAULT_MAX_DELAY_SECONDS,
    val cleanYouTubeTags: Boolean = true,
    val cleanSpotifySmartShuffle: Boolean = true,
    val extractFirstArtistPackages: Set<String> = emptySet(),
    val scrobbleSpotifyNonMusic: Boolean = false,
    val scrobbleRemotePlayback: Boolean = false,
    val autoFetchMissingAlbum: Boolean = false,
    val albumLookupSource: String = AppSettings.ALBUM_SOURCE_MUSICBRAINZ,
    val showOngoingNotification: Boolean = false,
    val notificationThirdAction: String? = null,
    val notificationShowBlockAction: Boolean = false,
    val promptNewMediaApps: Boolean = true,
    val recognitionScrobblingEnabled: Boolean = false,
    val recognitionEnabledPackages: Set<String> = emptySet(),
    val recognitionCooldownMinutes: Int = 30,
    val syncPlayerRatingToLove: Boolean = false,
    val syncPlayerUnlove: Boolean = false,
    val blocklistDefaultAction: String = "skip_scrobble",
    val localLogEnabled: Boolean = false,
    val syncEditRulesToServer: Boolean = false,
    val themeMode: String = AppSettings.THEME_NOCTURNAL,
    val dynamicColorEnabled: Boolean = false,
    val surfaceBlurEnabled: Boolean = false,
    val digestWeeklyEnabled: Boolean = false,
    val digestMonthlyEnabled: Boolean = false,
    val digestYearlyEnabled: Boolean = false,
    val automationIntentsEnabled: Boolean = false,
    val automationRequireSecret: Boolean = false,
    val proxyType: String = AppSettings.PROXY_NONE,
    val proxyHost: String = "",
    val proxyPort: Int = 0,
)
