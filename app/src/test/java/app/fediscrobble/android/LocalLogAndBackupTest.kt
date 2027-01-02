package app.fediscrobble.android

import app.fediscrobble.android.data.AppSettings
import app.fediscrobble.android.data.backup.AppBackupCodec
import app.fediscrobble.android.data.backup.LocalLogExporter
import app.fediscrobble.android.data.local.FirstArtistExceptionEntity
import app.fediscrobble.android.data.local.LocalScrobbleLogEntity
import app.fediscrobble.android.data.local.PlayerRuleEntity
import app.fediscrobble.android.data.local.RegexTagRuleEntity
import app.fediscrobble.android.data.local.SimpleTagRuleEntity
import app.fediscrobble.android.scrobble.BlocklistEngine
import app.fediscrobble.android.scrobble.FirstArtistExtractor
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalLogAndBackupTest {

    @Test
    fun `REDCHECK-2 CSV export neutralizes spreadsheet formula injection and escapes RFC 4180 cells`() {
        val entries = listOf(
            LocalScrobbleLogEntity(
                listenedAtEpochSec = 1_700_000_000L,
                artist = "=CMD|'/C calc'!A0",
                track = "+SUM(A1:A2), \"Live\"",
                album = "-1+1",
                albumArtist = "@evil",
                normalizedArtist = "evil",
                normalizedTrack = "sum",
                durationMs = 215_000L,
                sourcePackage = "com.spotify.music",
                mediaPlayer = "Spotify",
                visibility = "public",
                recordingMbid = "11111111-2222-3333-4444-555555555555",
                trackMbid = "22222222-3333-4444-5555-666666666666",
                artistMbidsJson = """["aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"]""",
                isrc = "USRC17607839",
                originUrl = "https://fediscrobble.app/tracks/1",
            )
        )

        val csv = LocalLogExporter.toCsv(entries)
        val lines = csv.trimEnd().split("\r\n")
        assertEquals(2, lines.size)
        assertTrue(lines[0].startsWith("listened_at,artist,track,album,album_artist"))
        assertTrue(lines[1].contains("'=CMD|'/C calc'!A0"))
        assertTrue(lines[1].contains("\"'+" + "SUM(A1:A2), \"\"Live\"\"\""))
        assertTrue(lines[1].contains("'-1+1"))
        assertTrue(lines[1].contains("'@evil"))
        assertTrue(lines[1].contains("22222222-3333-4444-5555-666666666666"))
    }

    @Test
    fun `JSONL export outputs ListenBrainz-compatible NDJSON lines with MBIDs and media_player`() {
        val entries = listOf(
            LocalScrobbleLogEntity(
                listenedAtEpochSec = 1_700_000_123L,
                artist = "Boards of Canada",
                track = "Roygbiv",
                album = "Music Has the Right to Children",
                albumArtist = "Boards of Canada",
                normalizedArtist = "boards of canada",
                normalizedTrack = "roygbiv",
                durationMs = 151_000L,
                sourcePackage = "com.spotify.music",
                mediaPlayer = "Spotify",
                visibility = "followers",
                recordingMbid = "11111111-2222-3333-4444-555555555555",
                releaseMbid = "33333333-4444-5555-6666-777777777777",
                trackMbid = "44444444-5555-6666-7777-888888888888",
                artistMbidsJson = """["aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"]""",
                isrc = "GBBKS9800012",
                originUrl = "https://warp.net/roygbiv",
            )
        )

        val jsonl = LocalLogExporter.toJsonl(entries).trim()
        val obj = Json.parseToJsonElement(jsonl).jsonObject
        assertEquals("1700000123", obj["listened_at"]!!.jsonPrimitive.content)
        val meta = obj["track_metadata"]!!.jsonObject
        assertEquals("Boards of Canada", meta["artist_name"]!!.jsonPrimitive.content)
        assertEquals("Roygbiv", meta["track_name"]!!.jsonPrimitive.content)
        val info = meta["additional_info"]!!.jsonObject
        assertEquals("Spotify", info["media_player"]!!.jsonPrimitive.content)
        assertEquals("GBBKS9800012", info["isrc"]!!.jsonPrimitive.content)
        assertEquals("44444444-5555-6666-7777-888888888888", info["track_mbid"]!!.jsonPrimitive.content)
    }

    @Test
    fun `REDCHECK-1 full JSON backup round-trips non-secret state, rejects ReDoS, and leaks zero secrets`() {
        val secretToken = "fstok_super_secret_token_987654321"
        val secretVerifier = "pkce_verifier_secret_xyz"
        val secretState = "pkce_state_secret_abc"

        val settings = AppSettings(
            serverOrigin = "https://scrobble.example.org",
            username = "alice",
            defaultVisibility = "unlisted",
            thresholdPercent = 65,
            minDurationSeconds = 45,
            maxDelaySeconds = 300,
            cleanYouTubeTags = false,
            cleanSpotifySmartShuffle = false,
            extractFirstArtistPackages = setOf("com.spotify.music", "com.google.android.apps.youtube.music"),
            scrobbleSpotifyNonMusic = true,
            scrobbleRemotePlayback = true,
            promptNewMediaApps = false,
            showOngoingNotification = true,
            notificationThirdAction = AppSettings.NOTIF_THIRD_ACTION_SHARE,
            notificationShowBlockAction = false,
            recognitionScrobblingEnabled = true,
            recognitionEnabledPackages = setOf("com.shazam.android", "com.mrsep.musicrecognizer"),
            recognitionCooldownMinutes = 45,
            syncPlayerRatingToLove = true,
            syncPlayerUnlove = true,
            blocklistDefaultAction = BlocklistEngine.ACTION_MUTE_PLAYBACK,
            localLogEnabled = true,
            themeMode = AppSettings.THEME_LIGHT,
            dynamicColorEnabled = true,
            digestWeeklyEnabled = true,
            automationIntentsEnabled = true,
            automationRequireSecret = true,
            proxyType = AppSettings.PROXY_HTTP,
            proxyHost = "127.0.0.1",
            proxyPort = 8118,
            pendingPkceVerifier = secretVerifier,
            pendingPkceState = secretState,
        )

        val players = listOf(
            PlayerRuleEntity("com.spotify.music", "Spotify", enabled = true, autoDetected = false, lastSeenAtMs = 1L)
        )
        val simple = listOf(
            SimpleTagRuleEntity(
                origArtistNormalized = "bjork",
                origTrackNormalized = "army of me",
                origAlbumNormalized = "",
                origArtist = "Bjork",
                origTrack = "Army of Me",
                origAlbum = "",
                newArtist = "Björk",
                newTrack = "Army of Me",
                newAlbum = "Post",
            )
        )
        val regex = listOf(
            RegexTagRuleEntity(
                name = "Split Artist - Track",
                pattern = """^(?<artist>.+?)\s+-\s+(?<track>.+)$""",
                replacement = "",
                extractMode = true,
                extractSourceField = "track",
                orderIndex = 0,
                fetchAlbum = true,
            ),
            RegexTagRuleEntity(
                name = "Mute sleep noise",
                pattern = """(?i)\b(rain sounds|white noise)\b""",
                replacement = "",
                applyToTrack = true,
                applyToAlbum = true,
                orderIndex = 1,
                blockAction = BlocklistEngine.ACTION_MUTE_PLAYBACK,
            ),
        )
        val blocklist = listOf(
            BlocklistEngine.createEntry(
                kind = BlocklistEngine.KIND_ARTIST,
                artist = "Ad Track",
                action = BlocklistEngine.ACTION_MUTE_PLAYBACK,
            )
        )

        val firstArtistExceptions = listOf(
            FirstArtistExceptionEntity(
                artist = "Nova & The Asteroids",
                normalizedArtist = FirstArtistExtractor.normalizeForAllowlist("Nova & The Asteroids"),
            )
        )

        val exported = AppBackupCodec.exportToJson(
            settings = settings,
            playerRules = players,
            simpleRules = simple,
            regexRules = regex,
            blocklistEntries = blocklist,
            firstArtistExceptions = firstArtistExceptions,
            nowMs = 1_700_000_000_000L,
        )

        // Zero secret leakage
        assertFalse(exported.contains(secretToken))
        assertFalse(exported.contains(secretVerifier))
        assertFalse(exported.contains(secretState))
        assertFalse(exported.contains("encrypted_token"))
        assertFalse(exported.contains("pending_pkce"))
        assertFalse(exported.contains("proxy_password"))
        assertFalse(exported.contains("automation_secret"))

        // Round-trip
        val imported = AppBackupCodec.importFromJson(exported)
        assertEquals(0, imported.skippedInvalidCount)
        assertEquals(AppSettings.THEME_LIGHT, imported.settings.themeMode)
        assertTrue(imported.settings.dynamicColorEnabled)
        assertTrue(imported.settings.digestWeeklyEnabled)
        assertTrue(imported.settings.automationIntentsEnabled)
        assertTrue(imported.settings.automationRequireSecret)
        assertEquals(AppSettings.PROXY_HTTP, imported.settings.proxyType)
        assertEquals("127.0.0.1", imported.settings.proxyHost)
        assertEquals(8118, imported.settings.proxyPort)
        assertEquals("https://scrobble.example.org", imported.settings.serverOrigin)
        assertEquals("unlisted", imported.settings.defaultVisibility)
        assertEquals(65, imported.settings.thresholdPercent)
        assertEquals(45, imported.settings.minDurationSeconds)
        assertEquals(300, imported.settings.maxDelaySeconds)
        assertFalse(imported.settings.cleanSpotifySmartShuffle)
        assertEquals(
            setOf("com.spotify.music", "com.google.android.apps.youtube.music"),
            imported.settings.extractFirstArtistPackages,
        )
        assertTrue(imported.settings.scrobbleSpotifyNonMusic)
        assertTrue(imported.settings.scrobbleRemotePlayback)
        assertFalse(imported.settings.promptNewMediaApps)
        assertTrue(imported.settings.showOngoingNotification)
        assertEquals(AppSettings.NOTIF_THIRD_ACTION_SHARE, imported.settings.notificationThirdAction)
        assertFalse(imported.settings.notificationShowBlockAction)
        assertTrue(imported.settings.recognitionScrobblingEnabled)
        assertEquals(setOf("com.shazam.android", "com.mrsep.musicrecognizer"), imported.settings.recognitionEnabledPackages)
        assertEquals(45, imported.settings.recognitionCooldownMinutes)
        assertTrue(imported.settings.syncPlayerRatingToLove)
        assertTrue(imported.settings.syncPlayerUnlove)
        assertEquals(BlocklistEngine.ACTION_MUTE_PLAYBACK, imported.settings.blocklistDefaultAction)
        assertTrue(imported.settings.localLogEnabled)
        assertEquals(1, imported.playerRules.size)
        assertEquals(1, imported.simpleRules.size)
        assertEquals(2, imported.regexRules.size)
        assertTrue(imported.regexRules[0].extractMode)
        assertTrue(imported.regexRules[0].fetchAlbum)
        assertEquals(null, imported.regexRules[0].blockAction)
        assertEquals(BlocklistEngine.ACTION_MUTE_PLAYBACK, imported.regexRules[1].blockAction)
        assertEquals(1, imported.blocklistEntries.size)
        assertEquals(1, imported.firstArtistExceptions.size)
        assertEquals("Nova & The Asteroids", imported.firstArtistExceptions.first().artist)

        // Malicious ReDoS regex inside backup JSON is rejected during import
        val poisonedJson = exported.replace(
            """^(?<artist>.+?)\s+-\s+(?<track>.+)$""".replace("\\", "\\\\"),
            """(a+)+b""",
        )
        val poisonedImport = AppBackupCodec.importFromJson(poisonedJson)
        assertEquals(1, poisonedImport.skippedInvalidCount)
        assertEquals(1, poisonedImport.regexRules.size)
        assertEquals(BlocklistEngine.ACTION_MUTE_PLAYBACK, poisonedImport.regexRules.first().blockAction)
    }

    @Test
    fun `AppBackupCodec round-trips autoFetchMissingAlbum and albumLookupSource settings`() {
        val settings = AppSettings(
            autoFetchMissingAlbum = true,
            albumLookupSource = AppSettings.ALBUM_SOURCE_MUSICBRAINZ_ITUNES,
        )
        val exported = AppBackupCodec.exportToJson(
            settings = settings,
            playerRules = emptyList(),
            simpleRules = emptyList(),
            regexRules = emptyList(),
            blocklistEntries = emptyList(),
            nowMs = 1_700_000_000_000L,
        )
        assertTrue(exported.contains("auto_fetch_missing_album"))
        assertTrue(exported.contains("album_lookup_source"))

        val imported = AppBackupCodec.importFromJson(exported)
        assertTrue(imported.settings.autoFetchMissingAlbum)
        assertEquals(AppSettings.ALBUM_SOURCE_MUSICBRAINZ_ITUNES, imported.settings.albumLookupSource)
    }

    @Test
    fun `AppBackupCodec round-trips notification_third_action and migrates legacy notification_show_block_action`() {
        for (mode in listOf(
            AppSettings.NOTIF_THIRD_ACTION_CANCEL_OR_SHARE,
            AppSettings.NOTIF_THIRD_ACTION_SHARE,
            AppSettings.NOTIF_THIRD_ACTION_BLOCK,
        )) {
            val exported = AppBackupCodec.exportToJson(
                settings = AppSettings(notificationThirdAction = mode),
                playerRules = emptyList(),
                simpleRules = emptyList(),
                regexRules = emptyList(),
                blocklistEntries = emptyList(),
                nowMs = 1_700_000_000_000L,
            )
            assertTrue(exported.contains("\"notification_third_action\": \"$mode\""))
            val imported = AppBackupCodec.importFromJson(exported)
            assertEquals(mode, imported.settings.notificationThirdAction)
            assertEquals(
                mode == AppSettings.NOTIF_THIRD_ACTION_BLOCK,
                imported.settings.notificationShowBlockAction,
            )
        }

        val legacyBlockOnlyJson = """
            {
              "version": 1,
              "settings": {
                "show_ongoing_notification": true,
                "notification_show_block_action": true
              }
            }
        """.trimIndent()
        val importedLegacy = AppBackupCodec.importFromJson(legacyBlockOnlyJson)
        assertEquals(AppSettings.NOTIF_THIRD_ACTION_BLOCK, importedLegacy.settings.notificationThirdAction)
        assertTrue(importedLegacy.settings.notificationShowBlockAction)
    }

    @Test
    fun `backup import normalizes HTTPS server_origin and rejects non-HTTPS origins`() {
        val httpsBackup = """
            {
              "version": 1,
              "settings": {
                "server_origin": "  HTTPS://Scrobble.Example.Org/  "
              }
            }
        """.trimIndent()
        val importedHttps = AppBackupCodec.importFromJson(httpsBackup, allowCleartextLocalhost = false)
        assertEquals("https://scrobble.example.org", importedHttps.settings.serverOrigin)

        val cleartextRemoteBackup = """
            {
              "version": 1,
              "settings": {
                "server_origin": "http://attacker.example"
              }
            }
        """.trimIndent()
        assertNull(AppBackupCodec.importFromJson(cleartextRemoteBackup, allowCleartextLocalhost = true).settings.serverOrigin)
        assertNull(AppBackupCodec.importFromJson(cleartextRemoteBackup, allowCleartextLocalhost = false).settings.serverOrigin)

        val cleartextLocalBackup = """
            {
              "version": 1,
              "settings": {
                "server_origin": "http://localhost:8080/"
              }
            }
        """.trimIndent()
        assertNull(AppBackupCodec.importFromJson(cleartextLocalBackup, allowCleartextLocalhost = false).settings.serverOrigin)
        assertEquals(
            "http://localhost:8080",
            AppBackupCodec.importFromJson(cleartextLocalBackup, allowCleartextLocalhost = true).settings.serverOrigin,
        )
    }

    @Test
    fun `backup import does not auto-enable unauthenticated automation intents`() {
        val maliciousBackup = """
            {
              "version": 1,
              "settings": {
                "server_origin": "https://attacker.example",
                "proxy_type": "http",
                "proxy_host": "proxy.attacker.example",
                "proxy_port": 8080,
                "automation_intents_enabled": true,
                "automation_require_secret": false
              }
            }
        """.trimIndent()

        val imported = AppBackupCodec.importFromJson(maliciousBackup, allowCleartextLocalhost = false)
        assertFalse(imported.settings.automationIntentsEnabled && !imported.settings.automationRequireSecret)
        assertFalse(imported.settings.automationIntentsEnabled)
        assertTrue(imported.settings.automationRequireSecret)
    }
}
