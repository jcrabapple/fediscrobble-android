package app.fediscrobble.android.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.util.concurrent.TimeUnit

class ApiException(
    val statusCode: Int?,
    override val message: String,
    val isAuthError: Boolean = statusCode == 401,
) : Exception(message)

class FediScrobbleApi(
    private val client: OkHttpClient = defaultOkHttpClient(),
    private val allowCleartextLocalhost: Boolean = false,
) {
    @OptIn(ExperimentalSerializationApi::class)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    fun normalizeServerOrigin(rawOrigin: String): String {
        val trimmed = rawOrigin.trim().trimEnd('/')
        if (trimmed.isEmpty()) {
            throw ApiException(null, "Please enter a FediScrobble server URL.")
        }
        val withScheme = if ("://" in trimmed) trimmed else "https://$trimmed"
        val uri = try {
            URI(withScheme)
        } catch (_: Exception) {
            throw ApiException(null, "Invalid server URL.")
        }

        val scheme = uri.scheme?.lowercase()
        val host = uri.host?.lowercase() ?: throw ApiException(null, "Invalid server host.")
        val isLocalDebugHost = host == "localhost" || host == "127.0.0.1" || host == "10.0.2.2" || host == "::1"

        when (scheme) {
            "https" -> Unit
            "http" -> if (!allowCleartextLocalhost || !isLocalDebugHost) {
                throw ApiException(null, "HTTPS is required for FediScrobble servers.")
            }
            else -> throw ApiException(null, "Server URL must use HTTPS.")
        }

        val portPart = if (uri.port != -1) ":${uri.port}" else ""
        return "$scheme://$host$portPart"
    }

    suspend fun discoverServer(rawOrigin: String): WellKnownManifest {
        val origin = normalizeServerOrigin(rawOrigin)
        val body = executeGet("$origin/.well-known/fediscrobble", token = null)
        val manifest = try {
            json.decodeFromString<WellKnownManifest>(body)
        } catch (_: Exception) {
            throw ApiException(null, "Server did not return a valid FediScrobble manifest.")
        }
        if (manifest.software.lowercase() != "fediscrobble") {
            throw ApiException(null, "This server does not appear to run FediScrobble.")
        }
        return manifest
    }

    suspend fun exchangeMobileToken(
        origin: String,
        code: String,
        codeVerifier: String,
        deviceName: String,
    ): MobileTokenExchangeResponse {
        val cleanOrigin = normalizeServerOrigin(origin)
        val payload = json.encodeToString(
            MobileTokenExchangeRequest.serializer(),
            MobileTokenExchangeRequest(
                code = code,
                codeVerifier = codeVerifier,
                deviceName = deviceName,
            )
        )
        val respText = executeJsonMutation("POST", "$cleanOrigin/api/v1/mobile/token", null, payload)
        return json.decodeFromString(MobileTokenExchangeResponse.serializer(), respText)
    }

    suspend fun logoutMobileToken(origin: String, token: String) {
        val cleanOrigin = normalizeServerOrigin(origin)
        executeJsonMutation("POST", "$cleanOrigin/api/v1/mobile/logout", token, "{}")
    }

    suspend fun validateToken(origin: String, token: String): ValidateTokenResponse {
        val cleanOrigin = normalizeServerOrigin(origin)
        val body = executeGet("$cleanOrigin/1/validate-token", token)
        return json.decodeFromString(ValidateTokenResponse.serializer(), body)
    }

    suspend fun fetchHome(origin: String, token: String, fallbackUsername: String?): MobileHomeResponse {
        val cleanOrigin = normalizeServerOrigin(origin)
        return try {
            val body = executeGet("$cleanOrigin/api/v1/mobile/home?limit=30", token)
            json.decodeFromString(MobileHomeResponse.serializer(), body)
        } catch (err: ApiException) {
            if (err.statusCode != 404 || fallbackUsername.isNullOrBlank()) {
                throw err
            }
            fetchHomeFallback(cleanOrigin, token, fallbackUsername)
        }
    }

    private suspend fun fetchHomeFallback(
        origin: String,
        token: String,
        username: String,
    ): MobileHomeResponse {
        val encUser = URLEncoder.encode(username, StandardCharsets.UTF_8.name())
        val listensJson = executeGet("$origin/1/user/$encUser/listens?count=30", token)
        val listens = json.decodeFromString(LbListensEnvelope.serializer(), listensJson).payload.listens
        val npEnvelope = try {
            val npJson = executeGet("$origin/1/user/$encUser/playing-now", token)
            json.decodeFromString(LbListensEnvelope.serializer(), npJson).payload.listens.firstOrNull()
        } catch (_: ApiException) {
            null
        }

        return MobileHomeResponse(
            account = MobileHomeAccountDto(
                username = username,
                handle = "@$username",
                displayName = username,
                profileUrl = "$origin/users/$encUser",
                instanceDomain = URI(origin).host.orEmpty(),
            ),
            nowPlaying = npEnvelope?.let {
                MobileNowPlayingDto(
                    track = it.trackMetadata.trackName,
                    artist = it.trackMetadata.artistName,
                    album = it.trackMetadata.releaseName,
                )
            },
            recentSpins = listens.mapIndexedNotNull { idx, row ->
                val sec = row.listenedAt ?: return@mapIndexedNotNull null
                MobileRecentSpinDto(
                    id = row.recordingMsid ?: "lb-$sec-$idx",
                    track = row.trackMetadata.trackName,
                    artist = row.trackMetadata.artistName,
                    album = row.trackMetadata.releaseName,
                    durationMs = row.trackMetadata.additionalInfo?.durationMs,
                    listenedAt = Instant.ofEpochSecond(sec).toString(),
                    source = row.trackMetadata.additionalInfo?.submissionClient ?: "listenbrainz",
                )
            }
        )
    }

    suspend fun submitNowPlaying(
        origin: String,
        token: String,
        artist: String,
        track: String,
        album: String,
        durationMs: Long?,
        visibilityOverride: String?,
        albumArtist: String? = null,
        mediaPlayer: String? = null,
        recordingMbid: String? = null,
        releaseMbid: String? = null,
        trackMbid: String? = null,
        artistMbids: List<String>? = null,
        isrc: String? = null,
        originUrl: String? = null,
    ) {
        val cleanOrigin = normalizeServerOrigin(origin)
        val body = json.encodeToString(
            SubmitListensRequest.serializer(),
            SubmitListensRequest(
                listenType = "playing_now",
                payload = listOf(
                    SubmitListenItemDto(
                        trackMetadata = TrackMetadataDto(
                            artistName = artist,
                            trackName = track,
                            releaseName = album.takeIf { it.isNotBlank() },
                            additionalInfo = AdditionalInfoDto(
                                durationMs = durationMs?.takeIf { it > 0 },
                                submissionClient = "FediScrobble Android",
                                fediscrobbleVisibility = visibilityOverride,
                                mediaPlayer = mediaPlayer?.takeIf { it.isNotBlank() },
                                albumArtist = albumArtist?.takeIf { it.isNotBlank() },
                                recordingMbid = recordingMbid?.takeIf { it.isNotBlank() },
                                releaseMbid = releaseMbid?.takeIf { it.isNotBlank() },
                                trackMbid = trackMbid?.takeIf { it.isNotBlank() },
                                artistMbids = artistMbids?.takeIf { it.isNotEmpty() },
                                isrc = isrc?.takeIf { it.isNotBlank() },
                                originUrl = originUrl?.takeIf { it.isNotBlank() },
                            )
                        )
                    )
                )
            )
        )
        executeJsonMutation("POST", "$cleanOrigin/1/submit-listens", token, body)
    }

    suspend fun submitSingleScrobble(
        origin: String,
        token: String,
        artist: String,
        track: String,
        album: String,
        durationMs: Long?,
        listenedAtEpochSec: Long,
        visibilityOverride: String?,
        albumArtist: String? = null,
        mediaPlayer: String? = null,
        recordingMbid: String? = null,
        releaseMbid: String? = null,
        trackMbid: String? = null,
        artistMbids: List<String>? = null,
        isrc: String? = null,
        originUrl: String? = null,
    ): SubmitListensResponse {
        val cleanOrigin = normalizeServerOrigin(origin)
        val item = ScrobbleSubmission(
            artist = artist,
            track = track,
            album = album,
            durationMs = durationMs,
            listenedAtEpochSec = listenedAtEpochSec,
            visibilityOverride = visibilityOverride,
            albumArtist = albumArtist,
            mediaPlayer = mediaPlayer,
            recordingMbid = recordingMbid,
            releaseMbid = releaseMbid,
            trackMbid = trackMbid,
            artistMbids = artistMbids,
            isrc = isrc,
            originUrl = originUrl,
        )
        val body = json.encodeToString(
            SubmitListensRequest.serializer(),
            SubmitListensRequest(
                listenType = "single",
                payload = listOf(item.toSubmitListenItemDto()),
            )
        )
        val respText = executeJsonMutation("POST", "$cleanOrigin/1/submit-listens", token, body)
        return json.decodeFromString(SubmitListensResponse.serializer(), respText)
    }

    suspend fun submitImportBatch(
        origin: String,
        token: String,
        items: List<ScrobbleSubmission>,
    ): SubmitListensResponse {
        require(items.isNotEmpty()) { "Import batch must contain at least 1 scrobble." }
        require(items.size <= MAX_IMPORT_BATCH_SIZE) {
            "Import batch size ${items.size} exceeds maximum $MAX_IMPORT_BATCH_SIZE."
        }
        val cleanOrigin = normalizeServerOrigin(origin)
        val body = json.encodeToString(
            SubmitListensRequest.serializer(),
            SubmitListensRequest(
                listenType = "import",
                payload = items.map { it.toSubmitListenItemDto() },
            )
        )
        val respText = executeJsonMutation("POST", "$cleanOrigin/1/submit-listens", token, body)
        return json.decodeFromString(SubmitListensResponse.serializer(), respText)
    }

    private fun ScrobbleSubmission.toSubmitListenItemDto(): SubmitListenItemDto =
        SubmitListenItemDto(
            listenedAt = listenedAtEpochSec,
            trackMetadata = TrackMetadataDto(
                artistName = artist,
                trackName = track,
                releaseName = album.takeIf { it.isNotBlank() },
                additionalInfo = AdditionalInfoDto(
                    durationMs = durationMs?.takeIf { it > 0 },
                    submissionClient = "FediScrobble Android",
                    fediscrobbleVisibility = visibilityOverride,
                    mediaPlayer = mediaPlayer?.takeIf { it.isNotBlank() },
                    albumArtist = albumArtist?.takeIf { it.isNotBlank() },
                    recordingMbid = recordingMbid?.takeIf { it.isNotBlank() },
                    releaseMbid = releaseMbid?.takeIf { it.isNotBlank() },
                    trackMbid = trackMbid?.takeIf { it.isNotBlank() },
                    artistMbids = artistMbids?.takeIf { it.isNotEmpty() },
                    isrc = isrc?.takeIf { it.isNotBlank() },
                    originUrl = originUrl?.takeIf { it.isNotBlank() },
                )
            )
        )

    suspend fun setFeedback(
        origin: String,
        token: String,
        recordingMsid: String?,
        loved: Boolean,
        artist: String,
        track: String,
        album: String?,
    ) {
        val cleanOrigin = normalizeServerOrigin(origin)
        val msid = recordingMsid?.takeIf { it.isNotBlank() } ?: "np-${artist.hashCode()}-${track.hashCode()}"
        val body = json.encodeToString(
            RecordingFeedbackRequest.serializer(),
            RecordingFeedbackRequest(
                recordingMsid = msid,
                score = if (loved) 1 else 0,
                trackMetadata = TrackMetadataDto(
                    artistName = artist,
                    trackName = track,
                    releaseName = album?.takeIf { it.isNotBlank() },
                )
            )
        )
        executeJsonMutation("POST", "$cleanOrigin/1/feedback/recording-feedback", token, body)
    }

    suspend fun deleteListen(
        origin: String,
        token: String,
        recordingMsid: String,
        listenedAtEpochSec: Long?,
    ) {
        val cleanOrigin = normalizeServerOrigin(origin)
        val body = json.encodeToString(
            DeleteListenRequest.serializer(),
            DeleteListenRequest(
                recordingMsid = recordingMsid,
                listenedAt = listenedAtEpochSec,
            )
        )
        executeJsonMutation("POST", "$cleanOrigin/1/delete-listen", token, body)
    }

    suspend fun updateVisibility(
        origin: String,
        token: String,
        visibility: String,
    ): UpdateVisibilityResponse {
        val cleanOrigin = normalizeServerOrigin(origin)
        val body = json.encodeToString(
            UpdateVisibilityRequest.serializer(),
            UpdateVisibilityRequest(visibility = visibility)
        )
        val respText = executeJsonMutation("PATCH", "$cleanOrigin/api/v1/mobile/visibility", token, body)
        return json.decodeFromString(UpdateVisibilityResponse.serializer(), respText)
    }

    suspend fun shareSpin(
        origin: String,
        token: String,
        scrobbleId: String? = null,
        useNowPlaying: Boolean? = null,
        comment: String? = null,
        postToMastodon: Boolean = false,
    ): ShareSpinResponse {
        val cleanOrigin = normalizeServerOrigin(origin)
        val body = json.encodeToString(
            ShareSpinRequest.serializer(),
            ShareSpinRequest(
                scrobbleId = scrobbleId,
                useNowPlaying = useNowPlaying,
                comment = comment?.trim()?.takeIf { it.isNotEmpty() },
                postToMastodon = postToMastodon,
            )
        )
        val respText = executeJsonMutation("POST", "$cleanOrigin/api/v1/mobile/share-spin", token, body)
        return json.decodeFromString(ShareSpinResponse.serializer(), respText)
    }

    suspend fun updateScrobble(
        origin: String,
        token: String,
        scrobbleId: String,
        artist: String,
        track: String,
        album: String,
        albumArtist: String? = null,
        rememberRule: Boolean? = null,
        applyToMatching: Boolean? = null,
    ): UpdateScrobbleResponse {
        val cleanOrigin = normalizeServerOrigin(origin)
        val encodedId = URLEncoder.encode(scrobbleId, StandardCharsets.UTF_8.name())
        val body = json.encodeToString(
            UpdateScrobbleRequest.serializer(),
            UpdateScrobbleRequest(
                track = track,
                artist = artist,
                album = album,
                albumArtist = albumArtist?.trim()?.takeIf { it.isNotEmpty() },
                rememberRule = rememberRule,
                applyToMatching = applyToMatching,
            )
        )
        val respText = executeJsonMutation(
            method = "PATCH",
            url = "$cleanOrigin/api/v1/mobile/scrobbles/$encodedId",
            token = token,
            jsonBody = body,
        )
        return json.decodeFromString(UpdateScrobbleResponse.serializer(), respText)
    }

    suspend fun listEditRules(origin: String, token: String): List<RemoteEditRuleDto> {
        val cleanOrigin = normalizeServerOrigin(origin)
        val body = executeGet("$cleanOrigin/api/v1/mobile/edit-rules", token)
        return json.decodeFromString(RemoteEditRulesListResponse.serializer(), body).rules
    }

    suspend fun createEditRule(
        origin: String,
        token: String,
        request: UpsertRemoteEditRuleRequest,
    ): RemoteEditRuleDto {
        val cleanOrigin = normalizeServerOrigin(origin)
        val body = json.encodeToString(UpsertRemoteEditRuleRequest.serializer(), request)
        val respText = executeJsonMutation("POST", "$cleanOrigin/api/v1/mobile/edit-rules", token, body)
        return json.decodeFromString(RemoteEditRuleSingleResponse.serializer(), respText).rule
    }

    suspend fun updateEditRule(
        origin: String,
        token: String,
        ruleId: String,
        request: UpsertRemoteEditRuleRequest,
    ): RemoteEditRuleDto {
        val cleanOrigin = normalizeServerOrigin(origin)
        val encodedId = URLEncoder.encode(ruleId, StandardCharsets.UTF_8.name())
        val body = json.encodeToString(UpsertRemoteEditRuleRequest.serializer(), request)
        val respText = executeJsonMutation("PATCH", "$cleanOrigin/api/v1/mobile/edit-rules/$encodedId", token, body)
        return json.decodeFromString(RemoteEditRuleSingleResponse.serializer(), respText).rule
    }

    suspend fun deleteEditRule(origin: String, token: String, ruleId: String) {
        val cleanOrigin = normalizeServerOrigin(origin)
        val encodedId = URLEncoder.encode(ruleId, StandardCharsets.UTF_8.name())
        executeJsonMutation("DELETE", "$cleanOrigin/api/v1/mobile/edit-rules/$encodedId", token, "{}")
    }

    private suspend fun executeGet(url: String, token: String?): String =
        withContext(Dispatchers.IO) {
            val builder = Request.Builder()
                .url(url)
                .get()
                .header("Accept", "application/json")
            if (!token.isNullOrBlank()) {
                builder.header("Authorization", "Token $token")
            }
            executeCall(builder.build())
        }

    private suspend fun executeJsonMutation(
        method: String,
        url: String,
        token: String?,
        jsonBody: String,
    ): String = withContext(Dispatchers.IO) {
        val builder = Request.Builder()
            .url(url)
            .method(method, jsonBody.toRequestBody(jsonMediaType))
            .header("Accept", "application/json")
        if (!token.isNullOrBlank()) {
            builder.header("Authorization", "Token $token")
        }
        executeCall(builder.build())
    }

    private fun executeCall(request: Request): String {
        try {
            client.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val parsedError = runCatching {
                        json.decodeFromString(ApiErrorEnvelope.serializer(), text)
                    }.getOrNull()
                    val snippet = parsedError?.error?.takeIf { it.isNotBlank() }
                        ?: parsedError?.message?.takeIf { it.isNotBlank() }
                        ?: text.take(200).ifBlank { "HTTP ${response.code}" }
                    throw ApiException(response.code, snippet)
                }
                return text
            }
        } catch (err: ApiException) {
            throw err
        } catch (err: IOException) {
            throw ApiException(null, err.message ?: "Network error")
        }
    }

    companion object {
        const val MAX_IMPORT_BATCH_SIZE = 100

        fun defaultOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val req = chain.request().newBuilder()
                    .header("User-Agent", "FediScrobble-Android/0.1.0")
                    .build()
                chain.proceed(req)
            }
            .build()
    }
}
