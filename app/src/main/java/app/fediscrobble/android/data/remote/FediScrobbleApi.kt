package app.fediscrobble.android.data.remote

import app.fediscrobble.android.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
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
import java.util.concurrent.atomic.AtomicBoolean

class ApiException(
    val statusCode: Int?,
    override val message: String,
    val isAuthError: Boolean = statusCode == 401,
) : Exception(message)

class FediScrobbleApi(
    @Volatile private var client: OkHttpClient = defaultOkHttpClient(),
    val allowCleartextLocalhost: Boolean = false,
) {
    @Volatile
    private var awaitReadyFn: suspend () -> Unit = {}

    internal fun setAwaitReady(fn: suspend () -> Unit) {
        awaitReadyFn = fn
    }
    fun updateClient(newClient: OkHttpClient) {
        client = newClient
    }

    private fun encodePathSegment(raw: String): String =
        URLEncoder.encode(raw, StandardCharsets.UTF_8.name()).replace("+", "%20")

    private fun encodeQueryParam(raw: String): String =
        URLEncoder.encode(raw, StandardCharsets.UTF_8.name())
    @OptIn(ExperimentalSerializationApi::class)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    fun normalizeServerOrigin(rawOrigin: String): String =
        Companion.normalizeServerOrigin(rawOrigin, allowCleartextLocalhost)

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
    ): SubmitListensResponse? {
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
        val respText = executeJsonMutation("POST", "$cleanOrigin/1/submit-listens", token, body)
        return runCatching {
            json.decodeFromString(SubmitListensResponse.serializer(), respText)
        }.getOrNull()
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
        visibilityOverride: String? = null,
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
                    additionalInfo = visibilityOverride?.takeIf { it.isNotBlank() }?.let {
                        AdditionalInfoDto(fediscrobbleVisibility = it)
                    },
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
        mastodonMode: String? = null,
    ): ShareSpinResponse {
        val cleanOrigin = normalizeServerOrigin(origin)
        val body = json.encodeToString(
            ShareSpinRequest.serializer(),
            ShareSpinRequest(
                scrobbleId = scrobbleId,
                useNowPlaying = useNowPlaying,
                comment = comment?.trim()?.takeIf { it.isNotEmpty() },
                postToMastodon = postToMastodon,
                mastodonMode = mastodonMode?.takeIf { postToMastodon && (it == "boost" || it == "native") },
            )
        )
        val respText = executeJsonMutation("POST", "$cleanOrigin/api/v1/mobile/share-spin", token, body)
        return json.decodeFromString(ShareSpinResponse.serializer(), respText)
    }

    suspend fun postCollage(
        origin: String,
        token: String,
        size: Int,
        period: String,
        showLabels: Boolean = true,
        caption: String? = null,
        postToMastodon: Boolean = false,
        mastodonMode: String? = null,
    ): PostCollageResponse {
        val cleanOrigin = normalizeServerOrigin(origin)
        val body = json.encodeToString(
            PostCollageRequest.serializer(),
            PostCollageRequest(
                size = size.coerceIn(3, 5),
                period = period,
                showLabels = showLabels,
                caption = caption?.trim()?.takeIf { it.isNotEmpty() },
                postToMastodon = postToMastodon,
                mastodonMode = mastodonMode?.takeIf { postToMastodon && (it == "boost" || it == "native") },
            )
        )
        val respText = executeJsonMutation("POST", "$cleanOrigin/api/v1/mobile/collage/post", token, body)
        return json.decodeFromString(PostCollageResponse.serializer(), respText)
    }

    suspend fun followActor(origin: String, token: String, target: String): FollowActionResponse {
        val cleanOrigin = normalizeServerOrigin(origin)
        val body = json.encodeToString(FollowTargetRequest.serializer(), FollowTargetRequest(target.trim()))
        val respText = executeJsonMutation("POST", "$cleanOrigin/api/v1/mobile/follows", token, body)
        return json.decodeFromString(FollowActionResponse.serializer(), respText)
    }

    suspend fun unfollowActor(origin: String, token: String, followId: String) {
        val cleanOrigin = normalizeServerOrigin(origin)
        val body = json.encodeToString(FollowIdRequest.serializer(), FollowIdRequest(followId.trim()))
        executeJsonMutation("DELETE", "$cleanOrigin/api/v1/mobile/follows", token, body)
    }

    suspend fun approveFollowRequest(origin: String, token: String, followId: String) {
        val cleanOrigin = normalizeServerOrigin(origin)
        val body = json.encodeToString(FollowIdRequest.serializer(), FollowIdRequest(followId.trim()))
        executeJsonMutation("POST", "$cleanOrigin/api/v1/mobile/follows/requests", token, body)
    }

    suspend fun rejectFollowRequest(origin: String, token: String, followId: String) {
        val cleanOrigin = normalizeServerOrigin(origin)
        val body = json.encodeToString(FollowIdRequest.serializer(), FollowIdRequest(followId.trim()))
        executeJsonMutation("DELETE", "$cleanOrigin/api/v1/mobile/follows/requests", token, body)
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
        val encodedId = encodePathSegment(ruleId)
        executeJsonMutation("DELETE", "$cleanOrigin/api/v1/mobile/edit-rules/$encodedId", token, "{}")
    }

    // ==================== Wave 2 Endpoints ====================

    suspend fun testConnection(origin: String): Long {
        val start = System.currentTimeMillis()
        discoverServer(origin)
        return (System.currentTimeMillis() - start).coerceAtLeast(1L)
    }

    suspend fun fetchArtistInfo(
        origin: String,
        token: String?,
        artist: String,
        period: String = "all",
    ): EntityInfoDto {
        val cleanOrigin = normalizeServerOrigin(origin)
        val encArtist = encodePathSegment(artist)
        val body = executeGet(
            "$cleanOrigin/api/v1/entities/artist/$encArtist?period=${encodeQueryParam(period)}",
            token,
        )
        return json.decodeFromString(EntityInfoDto.serializer(), body)
    }

    suspend fun fetchAlbumInfo(
        origin: String,
        token: String?,
        artist: String,
        album: String,
        period: String = "all",
    ): EntityInfoDto {
        val cleanOrigin = normalizeServerOrigin(origin)
        val encArtist = encodePathSegment(artist)
        val encAlbum = encodePathSegment(album)
        val body = executeGet(
            "$cleanOrigin/api/v1/entities/album/$encArtist/$encAlbum?period=${encodeQueryParam(period)}",
            token,
        )
        return json.decodeFromString(EntityInfoDto.serializer(), body)
    }

    suspend fun fetchTrackInfo(
        origin: String,
        token: String?,
        artist: String,
        track: String,
        period: String = "all",
    ): EntityInfoDto {
        val cleanOrigin = normalizeServerOrigin(origin)
        val encArtist = encodePathSegment(artist)
        val encTrack = encodePathSegment(track)
        val body = executeGet(
            "$cleanOrigin/api/v1/entities/track/$encArtist/$encTrack?period=${encodeQueryParam(period)}",
            token,
        )
        return json.decodeFromString(EntityInfoDto.serializer(), body)
    }

    suspend fun fetchEntityPersonalTags(
        origin: String,
        token: String,
        entityType: String,
        artist: String,
        album: String? = null,
        track: String? = null,
    ): MobileEntityTagsResponse {
        val cleanOrigin = normalizeServerOrigin(origin)
        val params = buildList {
            add("entity_type=${encodeQueryParam(entityType)}")
            add("artist=${encodeQueryParam(artist)}")
            if (!album.isNullOrBlank()) add("album=${encodeQueryParam(album)}")
            if (!track.isNullOrBlank()) add("track=${encodeQueryParam(track)}")
        }.joinToString("&")
        val body = executeGet("$cleanOrigin/api/v1/mobile/tags?$params", token)
        return json.decodeFromString(MobileEntityTagsResponse.serializer(), body)
    }

    suspend fun addEntityPersonalTags(
        origin: String,
        token: String,
        entityType: String,
        artist: String,
        album: String? = null,
        track: String? = null,
        tags: List<String>,
        visibility: String = "public",
    ): List<String> {
        val cleanOrigin = normalizeServerOrigin(origin)
        val payload = json.encodeToString(
            MobileAddTagsRequest.serializer(),
            MobileAddTagsRequest(
                entityType = entityType,
                artist = artist,
                album = album,
                track = track,
                tags = tags,
                visibility = visibility,
            ),
        )
        val respText = executeJsonMutation("POST", "$cleanOrigin/api/v1/mobile/tags", token, payload)
        return json.decodeFromString(MobileTagsListResponse.serializer(), respText).tags
    }

    suspend fun removeEntityPersonalTag(
        origin: String,
        token: String,
        entityType: String,
        artist: String,
        album: String? = null,
        track: String? = null,
        tag: String,
    ): List<String> {
        val cleanOrigin = normalizeServerOrigin(origin)
        val payload = json.encodeToString(
            MobileDeleteTagRequest.serializer(),
            MobileDeleteTagRequest(
                entityType = entityType,
                artist = artist,
                album = album,
                track = track,
                tag = tag,
            ),
        )
        val respText = executeJsonMutation("DELETE", "$cleanOrigin/api/v1/mobile/tags", token, payload)
        return json.decodeFromString(MobileTagsListResponse.serializer(), respText).tags
    }

    suspend fun fetchActorTagCloud(
        origin: String,
        token: String?,
        handle: String,
        limit: Int = 50,
    ): ActorTagCloudResponse {
        val cleanOrigin = normalizeServerOrigin(origin)
        val encHandle = encodePathSegment(handle)
        val body = executeGet("$cleanOrigin/api/v1/actors/$encHandle/tags?limit=$limit", token)
        return json.decodeFromString(ActorTagCloudResponse.serializer(), body)
    }

    suspend fun fetchTagDetail(
        origin: String,
        token: String?,
        tag: String,
        entityType: String = "all",
        limit: Int = 30,
        offset: Int = 0,
    ): TagDetailResponse {
        val cleanOrigin = normalizeServerOrigin(origin)
        val encTag = encodePathSegment(tag)
        val body = executeGet(
            "$cleanOrigin/api/v1/tags/$encTag?entity_type=${encodeQueryParam(entityType)}&limit=$limit&offset=$offset",
            token,
        )
        return json.decodeFromString(TagDetailResponse.serializer(), body)
    }

    suspend fun fetchObsessions(origin: String, token: String): ObsessionListResponse {
        val cleanOrigin = normalizeServerOrigin(origin)
        val body = executeGet("$cleanOrigin/api/v1/mobile/obsession", token)
        return json.decodeFromString(ObsessionListResponse.serializer(), body)
    }

    suspend fun setObsession(
        origin: String,
        token: String,
        artist: String,
        track: String,
        album: String = "",
        recordingMbid: String? = null,
        reason: String = "",
        visibility: String = "public",
    ): ObsessionDto? {
        val cleanOrigin = normalizeServerOrigin(origin)
        val payload = json.encodeToString(
            SetObsessionRequest.serializer(),
            SetObsessionRequest(
                artist = artist,
                track = track,
                album = album,
                recordingMbid = recordingMbid,
                reason = reason,
                visibility = visibility,
            ),
        )
        val respText = executeJsonMutation("PUT", "$cleanOrigin/api/v1/mobile/obsession", token, payload)
        return json.decodeFromString(SetObsessionResponse.serializer(), respText).active
    }

    suspend fun clearObsession(origin: String, token: String) {
        val cleanOrigin = normalizeServerOrigin(origin)
        executeJsonMutation("DELETE", "$cleanOrigin/api/v1/mobile/obsession", token, "{}")
    }

    suspend fun fetchListensPage(
        origin: String,
        token: String,
        username: String,
        limit: Int = 50,
        offset: Int = 0,
        maxTs: Long? = null,
        minTs: Long? = null,
        query: String? = null,
    ): HistoryPageResult {
        val cleanOrigin = normalizeServerOrigin(origin)
        val params = buildList {
            add("limit=$limit")
            add("offset=$offset")
            if (maxTs != null && maxTs > 0) add("max_ts=$maxTs")
            if (minTs != null && minTs > 0) add("min_ts=$minTs")
            val trimmedQ = query?.trim().orEmpty()
            if (trimmedQ.isNotEmpty()) add("q=${encodeQueryParam(trimmedQ)}")
        }.joinToString("&")
        return try {
            val body = executeGet("$cleanOrigin/api/v1/mobile/listens?$params", token)
            val parsed = json.decodeFromString(MobileListensResponse.serializer(), body)
            val nextOffset = parsed.offset + parsed.listens.size
            val oldestSec = parsed.listens.lastOrNull()?.listenedAt?.let {
                runCatching { Instant.parse(it).epochSecond }.getOrNull()
            }
            HistoryPageResult(
                items = parsed.listens,
                total = parsed.total,
                hasMore = nextOffset < parsed.total && parsed.listens.isNotEmpty(),
                nextOffset = nextOffset,
                nextMaxTs = oldestSec,
            )
        } catch (err: ApiException) {
            if (err.statusCode != 404) throw err
            fetchListensViaListenBrainz(cleanOrigin, token, username, limit, maxTs, minTs)
        }
    }

    private suspend fun fetchListensViaListenBrainz(
        cleanOrigin: String,
        token: String,
        username: String,
        count: Int,
        maxTs: Long?,
        minTs: Long?,
    ): HistoryPageResult {
        val encUser = encodePathSegment(username)
        val params = buildList {
            add("count=${count.coerceIn(1, 100)}")
            if (maxTs != null && maxTs > 0) add("max_ts=$maxTs")
            if (minTs != null && minTs > 0) add("min_ts=$minTs")
        }.joinToString("&")
        val body = executeGet("$cleanOrigin/1/user/$encUser/listens?$params", token)
        val rows = json.decodeFromString(LbListensEnvelope.serializer(), body).payload.listens
        val items = rows.mapIndexedNotNull { idx, row ->
            val sec = row.listenedAt ?: return@mapIndexedNotNull null
            MobileListenDto(
                id = row.recordingMsid ?: "lb-$sec-$idx",
                track = row.trackMetadata.trackName,
                artist = row.trackMetadata.artistName,
                album = row.trackMetadata.releaseName,
                durationMs = row.trackMetadata.additionalInfo?.durationMs,
                listenedAt = Instant.ofEpochSecond(sec).toString(),
                source = row.trackMetadata.additionalInfo?.submissionClient ?: "listenbrainz",
                mediaPlayer = row.trackMetadata.additionalInfo?.mediaPlayer,
            )
        }
        val oldestSec = rows.lastOrNull()?.listenedAt
        return HistoryPageResult(
            items = items,
            total = null,
            hasMore = items.size >= count,
            nextOffset = 0,
            nextMaxTs = oldestSec,
        )
    }

    suspend fun search(
        origin: String,
        token: String?,
        query: String,
        type: String = "all",
        scope: String = "global",
        limit: Int = 15,
    ): SearchResultsDto {
        val cleanOrigin = normalizeServerOrigin(origin)
        val url = "$cleanOrigin/api/v1/search?q=${encodeQueryParam(query)}&type=${encodeQueryParam(type)}&scope=${encodeQueryParam(scope)}&limit=$limit"
        val body = executeGet(url, token)
        return json.decodeFromString(SearchResultsDto.serializer(), body)
    }

    suspend fun pickRandom(
        origin: String,
        token: String,
        type: String = "track",
        period: String = "all",
        tag: String? = null,
    ): RandomPickDto {
        val cleanOrigin = normalizeServerOrigin(origin)
        val params = buildList {
            add("type=${encodeQueryParam(type)}")
            add("period=${encodeQueryParam(period)}")
            if (!tag.isNullOrBlank()) add("tag=${encodeQueryParam(tag)}")
        }.joinToString("&")
        val body = executeGet("$cleanOrigin/api/v1/mobile/random?$params", token)
        return json.decodeFromString(RandomPickDto.serializer(), body)
    }

    suspend fun fetchActorCharts(
        origin: String,
        token: String?,
        handle: String,
        category: String = "artists",
        period: String = "7d",
        page: Int = 1,
        limit: Int = 25,
        includeDeltas: Boolean = true,
    ): ActorChartsResponse {
        val cleanOrigin = normalizeServerOrigin(origin)
        val encHandle = encodePathSegment(handle)
        val deltaFlag = if (includeDeltas) "1" else "0"
        val body = executeGet(
            "$cleanOrigin/api/v1/actors/$encHandle/charts?category=${encodeQueryParam(category)}&period=${encodeQueryParam(period)}&page=$page&limit=$limit&include_deltas=$deltaFlag",
            token,
        )
        return json.decodeFromString(ActorChartsResponse.serializer(), body)
    }

    suspend fun fetchActorActivity(
        origin: String,
        token: String?,
        handle: String,
        period: String = "30d",
        tzOffsetMinutes: Int = 0,
    ): ActorActivityResponse {
        val cleanOrigin = normalizeServerOrigin(origin)
        val encHandle = encodePathSegment(handle)
        val body = executeGet(
            "$cleanOrigin/api/v1/actors/$encHandle/activity?period=${encodeQueryParam(period)}&tz_offset=$tzOffsetMinutes",
            token,
        )
        return json.decodeFromString(ActorActivityResponse.serializer(), body)
    }

    suspend fun fetchActorReport(
        origin: String,
        token: String?,
        handle: String,
        period: String = "week",
        ref: String? = null,
        tzOffsetMinutes: Int = 0,
    ): ActorReportResponse {
        val cleanOrigin = normalizeServerOrigin(origin)
        val encHandle = encodePathSegment(handle)
        val params = buildList {
            add("period=${encodeQueryParam(period)}")
            if (!ref.isNullOrBlank()) add("ref=${encodeQueryParam(ref)}")
            add("tz_offset=$tzOffsetMinutes")
        }.joinToString("&")
        val body = executeGet("$cleanOrigin/api/v1/actors/$encHandle/report?$params", token)
        return json.decodeFromString(ActorReportResponse.serializer(), body)
    }

    suspend fun fetchFriends(origin: String, token: String): FriendsFeedResponse {
        val cleanOrigin = normalizeServerOrigin(origin)
        val body = executeGet("$cleanOrigin/api/v1/mobile/friends", token)
        return json.decodeFromString(FriendsFeedResponse.serializer(), body)
    }

    suspend fun fetchTasteCompare(
        origin: String,
        token: String?,
        handleA: String,
        handleB: String,
        period: String = "30d",
    ): TasteComparisonDto {
        val cleanOrigin = normalizeServerOrigin(origin)
        val body = executeGet(
            "$cleanOrigin/api/v1/taste/compare?a=${encodeQueryParam(handleA)}&b=${encodeQueryParam(handleB)}&period=${encodeQueryParam(period)}",
            token,
        )
        return json.decodeFromString(TasteComparisonDto.serializer(), body)
    }

    suspend fun fetchNeighbors(
        origin: String,
        token: String?,
        handle: String,
        period: String = "30d",
        limit: Int = 10,
    ): NeighborsResponse {
        val cleanOrigin = normalizeServerOrigin(origin)
        val encHandle = encodePathSegment(handle)
        val body = executeGet(
            "$cleanOrigin/api/v1/actors/$encHandle/neighbors?period=${encodeQueryParam(period)}&limit=$limit",
            token,
        )
        return json.decodeFromString(NeighborsResponse.serializer(), body)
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

    private suspend fun executeCall(request: Request): String = coroutineScope {
        awaitReadyFn()
        val call = client.newCall(request)
        val completed = AtomicBoolean(false)
        val cancelWatcher = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                if (!completed.get()) {
                    call.cancel()
                }
            }
        }
        try {
            currentCoroutineContext().ensureActive()
            call.execute().use { response ->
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
                text
            }
        } catch (ce: CancellationException) {
            call.cancel()
            throw ce
        } catch (err: ApiException) {
            throw err
        } catch (err: IOException) {
            currentCoroutineContext().ensureActive()
            throw ApiException(null, err.message ?: "Network error")
        } finally {
            completed.set(true)
            cancelWatcher.cancel()
        }
    }

    companion object {
        const val MAX_IMPORT_BATCH_SIZE = 100

        fun normalizeServerOrigin(rawOrigin: String, allowCleartextLocalhost: Boolean = false): String {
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
            val isLocalDebugHost =
                host == "localhost" || host == "127.0.0.1" || host == "10.0.2.2" || host == "::1" || host == "[::1]"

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

        fun defaultOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val req = chain.request().newBuilder()
                    .header("User-Agent", "FediScrobble-Android/${BuildConfig.VERSION_NAME}")
                    .build()
                chain.proceed(req)
            }
            .build()
    }
}
