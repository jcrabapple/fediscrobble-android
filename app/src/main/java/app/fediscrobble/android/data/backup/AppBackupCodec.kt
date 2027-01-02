package app.fediscrobble.android.data.backup

import app.fediscrobble.android.BuildConfig
import app.fediscrobble.android.data.AppSettings
import app.fediscrobble.android.data.RestorableSettings
import app.fediscrobble.android.data.SettingsRepository
import app.fediscrobble.android.data.local.BlocklistEntryEntity
import app.fediscrobble.android.data.local.FirstArtistExceptionEntity
import app.fediscrobble.android.data.local.PlayerRuleEntity
import app.fediscrobble.android.data.local.RegexTagRuleEntity
import app.fediscrobble.android.data.local.SimpleTagRuleEntity
import app.fediscrobble.android.data.remote.FediScrobbleApi
import app.fediscrobble.android.scrobble.BlocklistEngine
import app.fediscrobble.android.scrobble.FirstArtistExtractor
import app.fediscrobble.android.scrobble.RecognitionCatalog
import app.fediscrobble.android.scrobble.RegexTagRuleBackup
import app.fediscrobble.android.scrobble.SimpleTagRuleBackup
import app.fediscrobble.android.scrobble.TagRuleEngine
import app.fediscrobble.android.scrobble.TagRulesCodec
import app.fediscrobble.android.scrobble.TagRulesCodec.toBackup
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class AppBackupPayload(
    val version: Int = CURRENT_VERSION,
    @SerialName("exported_at_ms") val exportedAtMs: Long = 0L,
    val settings: BackupSettingsDto = BackupSettingsDto(),
    @SerialName("player_rules") val playerRules: List<PlayerRuleBackup> = emptyList(),
    @SerialName("simple_rules") val simpleRules: List<SimpleTagRuleBackup> = emptyList(),
    @SerialName("regex_rules") val regexRules: List<RegexTagRuleBackup> = emptyList(),
    @SerialName("blocklist_entries") val blocklistEntries: List<BlocklistEntryBackup> = emptyList(),
    @SerialName("first_artist_exceptions") val firstArtistExceptions: List<String> = emptyList(),
) {
    companion object {
        const val CURRENT_VERSION = 1
    }
}

/**
 * Intentionally excludes ALL secrets (auth tokens, PKCE verifiers, proxy passwords,
 * automation secrets). Only non-secret preferences are serialized.
 */
@Serializable
data class BackupSettingsDto(
    @SerialName("server_origin") val serverOrigin: String? = null,
    @SerialName("default_visibility") val defaultVisibility: String? = null,
    @SerialName("scrobbling_paused") val scrobblingPaused: Boolean = false,
    @SerialName("private_session") val privateSession: Boolean = false,
    @SerialName("threshold_percent") val thresholdPercent: Int = 50,
    @SerialName("min_duration_seconds") val minDurationSeconds: Int = AppSettings.DEFAULT_MIN_DURATION_SECONDS,
    @SerialName("max_delay_seconds") val maxDelaySeconds: Int = AppSettings.DEFAULT_MAX_DELAY_SECONDS,
    @SerialName("clean_youtube_tags") val cleanYouTubeTags: Boolean = true,
    @SerialName("clean_spotify_smart_shuffle") val cleanSpotifySmartShuffle: Boolean = true,
    @SerialName("extract_first_artist_packages") val extractFirstArtistPackages: List<String> = emptyList(),
    @SerialName("scrobble_spotify_non_music") val scrobbleSpotifyNonMusic: Boolean = false,
    @SerialName("scrobble_remote_playback") val scrobbleRemotePlayback: Boolean = false,
    @SerialName("auto_fetch_missing_album") val autoFetchMissingAlbum: Boolean = false,
    @SerialName("album_lookup_source") val albumLookupSource: String = AppSettings.ALBUM_SOURCE_MUSICBRAINZ,
    @SerialName("show_ongoing_notification") val showOngoingNotification: Boolean = false,
    @SerialName("notification_third_action") val notificationThirdAction: String? = null,
    @SerialName("notification_show_block_action") val notificationShowBlockAction: Boolean = false,
    @SerialName("prompt_new_media_apps") val promptNewMediaApps: Boolean = true,
    @SerialName("recognition_scrobbling_enabled") val recognitionScrobblingEnabled: Boolean = false,
    @SerialName("recognition_enabled_packages") val recognitionEnabledPackages: List<String> = emptyList(),
    @SerialName("recognition_cooldown_minutes") val recognitionCooldownMinutes: Int = 30,
    @SerialName("sync_player_rating_to_love") val syncPlayerRatingToLove: Boolean = false,
    @SerialName("sync_player_unlove") val syncPlayerUnlove: Boolean = false,
    @SerialName("blocklist_default_action") val blocklistDefaultAction: String = BlocklistEngine.ACTION_SKIP_SCROBBLE,
    @SerialName("local_log_enabled") val localLogEnabled: Boolean = false,
    @SerialName("sync_edit_rules_to_server") val syncEditRulesToServer: Boolean = false,
    @SerialName("theme_mode") val themeMode: String = AppSettings.THEME_NOCTURNAL,
    @SerialName("dynamic_color_enabled") val dynamicColorEnabled: Boolean = false,
    @SerialName("surface_blur_enabled") val surfaceBlurEnabled: Boolean = false,
    @SerialName("digest_weekly_enabled") val digestWeeklyEnabled: Boolean = false,
    @SerialName("digest_monthly_enabled") val digestMonthlyEnabled: Boolean = false,
    @SerialName("digest_yearly_enabled") val digestYearlyEnabled: Boolean = false,
    @SerialName("automation_intents_enabled") val automationIntentsEnabled: Boolean = false,
    @SerialName("automation_require_secret") val automationRequireSecret: Boolean = false,
    @SerialName("proxy_type") val proxyType: String = AppSettings.PROXY_NONE,
    @SerialName("proxy_host") val proxyHost: String = "",
    @SerialName("proxy_port") val proxyPort: Int = 0,
)

@Serializable
data class PlayerRuleBackup(
    @SerialName("package_name") val packageName: String,
    @SerialName("app_name") val appName: String,
    val enabled: Boolean,
    @SerialName("auto_detected") val autoDetected: Boolean = false,
)

@Serializable
data class BlocklistEntryBackup(
    val kind: String,
    val artist: String = "",
    val track: String = "",
    val album: String = "",
    @SerialName("package_name") val packageName: String = "",
    val action: String = BlocklistEngine.ACTION_SKIP_SCROBBLE,
    val enabled: Boolean = true,
)

data class AppBackupImportResult(
    val settings: RestorableSettings,
    val playerRules: List<PlayerRuleEntity>,
    val simpleRules: List<SimpleTagRuleEntity>,
    val regexRules: List<RegexTagRuleEntity>,
    val blocklistEntries: List<BlocklistEntryEntity>,
    val firstArtistExceptions: List<FirstArtistExceptionEntity> = emptyList(),
    val skippedInvalidCount: Int,
)

object AppBackupCodec {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val VALID_VISIBILITIES = setOf("public", "unlisted", "followers")

    fun exportToJson(
        settings: AppSettings,
        playerRules: List<PlayerRuleEntity>,
        simpleRules: List<SimpleTagRuleEntity>,
        regexRules: List<RegexTagRuleEntity>,
        blocklistEntries: List<BlocklistEntryEntity>,
        firstArtistExceptions: List<FirstArtistExceptionEntity> = emptyList(),
        nowMs: Long = System.currentTimeMillis(),
    ): String {
        val payload = AppBackupPayload(
            version = AppBackupPayload.CURRENT_VERSION,
            exportedAtMs = nowMs,
            settings = BackupSettingsDto(
                serverOrigin = settings.serverOrigin.takeIf { it.isNotBlank() },
                defaultVisibility = settings.defaultVisibility.takeIf { it in VALID_VISIBILITIES },
                scrobblingPaused = settings.scrobblingPaused,
                privateSession = settings.privateSession,
                thresholdPercent = settings.thresholdPercent.coerceIn(30, 90),
                minDurationSeconds = settings.minDurationSeconds.coerceIn(
                    AppSettings.MIN_DURATION_MIN_SECONDS,
                    AppSettings.MIN_DURATION_MAX_SECONDS,
                ),
                maxDelaySeconds = settings.maxDelaySeconds.coerceIn(
                    AppSettings.MAX_DELAY_MIN_SECONDS,
                    AppSettings.MAX_DELAY_MAX_SECONDS,
                ),
                cleanYouTubeTags = settings.cleanYouTubeTags,
                cleanSpotifySmartShuffle = settings.cleanSpotifySmartShuffle,
                extractFirstArtistPackages = settings.extractFirstArtistPackages.sorted(),
                scrobbleSpotifyNonMusic = settings.scrobbleSpotifyNonMusic,
                scrobbleRemotePlayback = settings.scrobbleRemotePlayback,
                autoFetchMissingAlbum = settings.autoFetchMissingAlbum,
                albumLookupSource = SettingsRepository.normalizeAlbumLookupSource(settings.albumLookupSource),
                showOngoingNotification = settings.showOngoingNotification,
                notificationThirdAction = AppSettings.normalizeNotificationThirdAction(
                    raw = settings.notificationThirdAction,
                    legacyShowBlock = settings.notificationShowBlockAction,
                ),
                notificationShowBlockAction = AppSettings.normalizeNotificationThirdAction(
                    raw = settings.notificationThirdAction,
                    legacyShowBlock = settings.notificationShowBlockAction,
                ) == AppSettings.NOTIF_THIRD_ACTION_BLOCK,
                promptNewMediaApps = settings.promptNewMediaApps,
                recognitionScrobblingEnabled = settings.recognitionScrobblingEnabled,
                recognitionEnabledPackages = settings.recognitionEnabledPackages.sorted(),
                recognitionCooldownMinutes = settings.recognitionCooldownMinutes.coerceIn(5, 120),
                syncPlayerRatingToLove = settings.syncPlayerRatingToLove,
                syncPlayerUnlove = settings.syncPlayerUnlove,
                blocklistDefaultAction = SettingsRepository.normalizeBlockAction(settings.blocklistDefaultAction),
                localLogEnabled = settings.localLogEnabled,
                syncEditRulesToServer = settings.syncEditRulesToServer,
                themeMode = SettingsRepository.normalizeThemeMode(settings.themeMode),
                dynamicColorEnabled = settings.dynamicColorEnabled,
                surfaceBlurEnabled = settings.surfaceBlurEnabled,
                digestWeeklyEnabled = settings.digestWeeklyEnabled,
                digestMonthlyEnabled = settings.digestMonthlyEnabled,
                digestYearlyEnabled = settings.digestYearlyEnabled,
                automationIntentsEnabled = settings.automationIntentsEnabled,
                automationRequireSecret = settings.automationRequireSecret,
                proxyType = SettingsRepository.normalizeProxyType(settings.proxyType),
                proxyHost = if (settings.proxyType == AppSettings.PROXY_NONE) "" else settings.proxyHost.trim(),
                proxyPort = if (settings.proxyType == AppSettings.PROXY_NONE) 0 else settings.proxyPort.coerceIn(0, 65535),
            ),
            playerRules = playerRules.sortedBy { it.packageName }.map {
                PlayerRuleBackup(
                    packageName = it.packageName,
                    appName = it.appName,
                    enabled = it.enabled,
                    autoDetected = it.autoDetected,
                )
            },
            simpleRules = simpleRules.map { it.toBackup() },
            regexRules = regexRules.sortedBy { it.orderIndex }.mapIndexed { idx, it -> it.toBackup(idx) },
            blocklistEntries = blocklistEntries.map {
                BlocklistEntryBackup(
                    kind = it.kind,
                    artist = it.artist,
                    track = it.track,
                    album = it.album,
                    packageName = it.packageName,
                    action = it.action,
                    enabled = it.enabled,
                )
            },
            firstArtistExceptions = firstArtistExceptions
                .map { it.artist.trim() }
                .filter { it.isNotEmpty() }
                .sortedWith(String.CASE_INSENSITIVE_ORDER),
        )
        return json.encodeToString(AppBackupPayload.serializer(), payload)
    }

    fun importFromJson(
        rawJson: String,
        nowMs: Long = System.currentTimeMillis(),
        allowCleartextLocalhost: Boolean = BuildConfig.DEBUG,
    ): AppBackupImportResult {
        val payload = json.decodeFromString(AppBackupPayload.serializer(), rawJson)
        require(payload.version == AppBackupPayload.CURRENT_VERSION) {
            "Unsupported backup version: ${payload.version}"
        }

        val sanitizedRules = TagRulesCodec.sanitizeBackupRules(
            simpleBackups = payload.simpleRules,
            regexBackups = payload.regexRules,
            nowMs = nowMs,
        )
        var skipped = sanitizedRules.skippedInvalidCount

        val players = mutableListOf<PlayerRuleEntity>()
        for (p in payload.playerRules) {
            val pkg = p.packageName.trim()
            if (pkg.isEmpty()) {
                skipped++
                continue
            }
            players += PlayerRuleEntity(
                packageName = pkg,
                appName = p.appName.trim().ifEmpty { pkg },
                enabled = p.enabled,
                autoDetected = p.autoDetected,
                lastSeenAtMs = nowMs,
            )
        }

        val blocklist = mutableListOf<BlocklistEntryEntity>()
        for (b in payload.blocklistEntries) {
            if (b.kind !in BlocklistEngine.VALID_KINDS) {
                skipped++
                continue
            }
            val entry = BlocklistEngine.createEntry(
                kind = b.kind,
                artist = b.artist,
                track = b.track,
                album = b.album,
                packageName = b.packageName,
                action = b.action,
                enabled = b.enabled,
                createdAtMs = nowMs,
            )
            val validTarget = when (entry.kind) {
                BlocklistEngine.KIND_APP -> entry.packageName.isNotEmpty()
                BlocklistEngine.KIND_TRACK -> entry.normalizedTrack.isNotEmpty()
                BlocklistEngine.KIND_ALBUM -> entry.normalizedAlbum.isNotEmpty()
                else -> entry.normalizedArtist.isNotEmpty()
            }
            if (!validTarget) {
                skipped++
                continue
            }
            blocklist += entry
        }

        val exceptions = mutableListOf<FirstArtistExceptionEntity>()
        val seenExceptionKeys = HashSet<String>()
        for (rawArtist in payload.firstArtistExceptions) {
            val trimmed = rawArtist.trim()
            if (trimmed.isEmpty() || trimmed.length > TagRuleEngine.MAX_FIELD_LENGTH) {
                skipped++
                continue
            }
            val normalized = FirstArtistExtractor.normalizeForAllowlist(trimmed)
            if (normalized.isEmpty()) {
                skipped++
                continue
            }
            if (seenExceptionKeys.add(normalized)) {
                exceptions += FirstArtistExceptionEntity(
                    artist = trimmed,
                    normalizedArtist = normalized,
                    createdAtMs = nowMs,
                )
            }
        }

        val s = payload.settings
        val normalizedServerOrigin = s.serverOrigin
            ?.trim()
            ?.takeIf {
                it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true)
            }
            ?.let { raw ->
                runCatching {
                    FediScrobbleApi.normalizeServerOrigin(raw, allowCleartextLocalhost = allowCleartextLocalhost)
                }.getOrNull()
            }
        val safeAutomationRequireSecret = s.automationRequireSecret || s.automationIntentsEnabled
        val safeAutomationIntentsEnabled = s.automationIntentsEnabled && s.automationRequireSecret
        val normProxy = SettingsRepository.normalizeProxyType(s.proxyType)
        val restorableSettings = RestorableSettings(
            serverOrigin = normalizedServerOrigin,
            defaultVisibility = s.defaultVisibility?.takeIf { it in VALID_VISIBILITIES },
            scrobblingPaused = s.scrobblingPaused,
            privateSession = s.privateSession,
            thresholdPercent = s.thresholdPercent.coerceIn(30, 90),
            minDurationSeconds = s.minDurationSeconds.coerceIn(
                AppSettings.MIN_DURATION_MIN_SECONDS,
                AppSettings.MIN_DURATION_MAX_SECONDS,
            ),
            maxDelaySeconds = s.maxDelaySeconds.coerceIn(
                AppSettings.MAX_DELAY_MIN_SECONDS,
                AppSettings.MAX_DELAY_MAX_SECONDS,
            ),
            cleanYouTubeTags = s.cleanYouTubeTags,
            cleanSpotifySmartShuffle = s.cleanSpotifySmartShuffle,
            extractFirstArtistPackages = s.extractFirstArtistPackages
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toSet(),
            scrobbleSpotifyNonMusic = s.scrobbleSpotifyNonMusic,
            scrobbleRemotePlayback = s.scrobbleRemotePlayback,
            autoFetchMissingAlbum = s.autoFetchMissingAlbum,
            albumLookupSource = SettingsRepository.normalizeAlbumLookupSource(s.albumLookupSource),
            showOngoingNotification = s.showOngoingNotification,
            notificationThirdAction = AppSettings.normalizeNotificationThirdAction(
                raw = s.notificationThirdAction,
                legacyShowBlock = s.notificationShowBlockAction,
            ),
            notificationShowBlockAction = AppSettings.normalizeNotificationThirdAction(
                raw = s.notificationThirdAction,
                legacyShowBlock = s.notificationShowBlockAction,
            ) == AppSettings.NOTIF_THIRD_ACTION_BLOCK,
            promptNewMediaApps = s.promptNewMediaApps,
            recognitionScrobblingEnabled = s.recognitionScrobblingEnabled,
            recognitionEnabledPackages = s.recognitionEnabledPackages
                .filter { it in RecognitionCatalog.PACKAGE_NAMES }
                .toSet(),
            recognitionCooldownMinutes = s.recognitionCooldownMinutes.coerceIn(5, 120),
            syncPlayerRatingToLove = s.syncPlayerRatingToLove,
            syncPlayerUnlove = s.syncPlayerRatingToLove && s.syncPlayerUnlove,
            blocklistDefaultAction = SettingsRepository.normalizeBlockAction(s.blocklistDefaultAction),
            localLogEnabled = s.localLogEnabled,
            syncEditRulesToServer = s.syncEditRulesToServer,
            themeMode = SettingsRepository.normalizeThemeMode(s.themeMode),
            dynamicColorEnabled = s.dynamicColorEnabled,
            surfaceBlurEnabled = s.surfaceBlurEnabled,
            digestWeeklyEnabled = s.digestWeeklyEnabled,
            digestMonthlyEnabled = s.digestMonthlyEnabled,
            digestYearlyEnabled = s.digestYearlyEnabled,
            automationIntentsEnabled = safeAutomationIntentsEnabled,
            automationRequireSecret = safeAutomationRequireSecret,
            proxyType = normProxy,
            proxyHost = if (normProxy == AppSettings.PROXY_NONE) "" else s.proxyHost.trim(),
            proxyPort = if (normProxy == AppSettings.PROXY_NONE) 0 else s.proxyPort.coerceIn(0, 65535),
        )

        return AppBackupImportResult(
            settings = restorableSettings,
            playerRules = players,
            simpleRules = sanitizedRules.simpleRules,
            regexRules = sanitizedRules.regexRules,
            blocklistEntries = blocklist,
            firstArtistExceptions = exceptions,
            skippedInvalidCount = skipped,
        )
    }
}
