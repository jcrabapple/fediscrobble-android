package app.fediscrobble.android.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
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
    val cleanYouTubeTags: Boolean = true,
    val onboardingCompleted: Boolean = false,
    val authExpired: Boolean = false,
    val pendingPkceVerifier: String? = null,
    val pendingPkceState: String? = null,
    val pendingAuthOrigin: String? = null,
) {
    val isConnected: Boolean get() = username.isNotBlank() && serverOrigin.isNotBlank()

    companion object {
        const val DEFAULT_ORIGIN = "https://fediscrobble.app"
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
        val CLEAN_YOUTUBE_TAGS = booleanPreferencesKey("clean_youtube_tags")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val AUTH_EXPIRED = booleanPreferencesKey("auth_expired")
        val PENDING_PKCE_VERIFIER = stringPreferencesKey("pending_pkce_verifier")
        val PENDING_PKCE_STATE = stringPreferencesKey("pending_pkce_state")
        val PENDING_AUTH_ORIGIN = stringPreferencesKey("pending_auth_origin")
    }

    val settingsFlow: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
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
            cleanYouTubeTags = prefs[Keys.CLEAN_YOUTUBE_TAGS] ?: true,
            onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
            authExpired = prefs[Keys.AUTH_EXPIRED] ?: false,
            pendingPkceVerifier = prefs[Keys.PENDING_PKCE_VERIFIER],
            pendingPkceState = prefs[Keys.PENDING_PKCE_STATE],
            pendingAuthOrigin = prefs[Keys.PENDING_AUTH_ORIGIN],
        )
    }

    suspend fun current(): AppSettings = settingsFlow.first()

    suspend fun savePendingPkce(origin: String, verifier: String, state: String) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.PENDING_AUTH_ORIGIN] = origin
            prefs[Keys.PENDING_PKCE_VERIFIER] = verifier
            prefs[Keys.PENDING_PKCE_STATE] = state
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

    suspend fun setCleanYouTubeTags(clean: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.CLEAN_YOUTUBE_TAGS] = clean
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
}
