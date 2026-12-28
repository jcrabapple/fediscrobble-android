package app.fediscrobble.android.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class WellKnownManifest(
    val version: String = "1.0",
    val software: String = "",
    val endpoint: String = "",
    @SerialName("mobile_auth") val mobileAuth: String? = null,
    @SerialName("mobile_api") val mobileApi: String? = null,
)

@Serializable
data class MobileTokenExchangeRequest(
    val code: String,
    @SerialName("code_verifier") val codeVerifier: String,
    @SerialName("device_name") val deviceName: String = "FediScrobble Android",
)

@Serializable
data class MobileActorDto(
    val username: String,
    val handle: String,
    @SerialName("display_name") val displayName: String,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("profile_url") val profileUrl: String,
    @SerialName("instance_domain") val instanceDomain: String,
    @SerialName("default_visibility") val defaultVisibility: String = "public",
    @SerialName("require_follow_approval") val requireFollowApproval: Boolean = false,
)

@Serializable
data class MobileTokenExchangeResponse(
    val token: String,
    val actor: MobileActorDto,
)

@Serializable
data class MobileHomeAccountDto(
    val username: String,
    val handle: String,
    @SerialName("display_name") val displayName: String,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("profile_url") val profileUrl: String,
    @SerialName("instance_domain") val instanceDomain: String,
    @SerialName("default_visibility") val defaultVisibility: String = "public",
    @SerialName("require_follow_approval") val requireFollowApproval: Boolean = false,
    @SerialName("total_scrobbles") val totalScrobbles: Int = 0,
)

@Serializable
data class MobileNowPlayingDto(
    val track: String,
    val artist: String,
    val album: String? = null,
    @SerialName("cover_url") val coverUrl: String? = null,
    val visibility: String = "public",
    @SerialName("expires_at") val expiresAt: String = "",
    val loved: Boolean = false,
)

@Serializable
data class MobileRecentSpinDto(
    val id: String,
    val track: String,
    val artist: String,
    val album: String? = null,
    @SerialName("cover_url") val coverUrl: String? = null,
    @SerialName("duration_ms") val durationMs: Long? = null,
    val visibility: String = "public",
    @SerialName("listened_at") val listenedAt: String,
    val loved: Boolean = false,
    val source: String = "listenbrainz",
)

@Serializable
data class MobileHomeResponse(
    val account: MobileHomeAccountDto,
    @SerialName("now_playing") val nowPlaying: MobileNowPlayingDto? = null,
    @SerialName("recent_spins") val recentSpins: List<MobileRecentSpinDto> = emptyList(),
)

@Serializable
data class ValidateTokenResponse(
    val valid: Boolean = false,
    @SerialName("user_name") val userName: String? = null,
    val message: String? = null,
)

@Serializable
data class SubmitListensRequest(
    @SerialName("listen_type") val listenType: String,
    val payload: List<SubmitListenItemDto>,
)

@Serializable
data class SubmitListenItemDto(
    @SerialName("listened_at") val listenedAt: Long? = null,
    @SerialName("track_metadata") val trackMetadata: TrackMetadataDto,
)

@Serializable
data class TrackMetadataDto(
    @SerialName("artist_name") val artistName: String,
    @SerialName("track_name") val trackName: String,
    @SerialName("release_name") val releaseName: String? = null,
    @SerialName("additional_info") val additionalInfo: AdditionalInfoDto? = null,
)

@Serializable
data class AdditionalInfoDto(
    @SerialName("duration_ms") val durationMs: Long? = null,
    @SerialName("submission_client") val submissionClient: String? = null,
    @SerialName("fediscrobble_visibility") val fediscrobbleVisibility: String? = null,
)

data class ScrobbleSubmission(
    val artist: String,
    val track: String,
    val album: String,
    val durationMs: Long?,
    val listenedAtEpochSec: Long,
    val visibilityOverride: String?,
)

@Serializable
data class SubmitListensResponse(
    val status: String = "",
    val accepted: Int? = null,
    val skipped: Int? = null,
    @SerialName("recording_msid") val recordingMsid: String? = null,
)

@Serializable
data class RecordingFeedbackRequest(
    @SerialName("recording_msid") val recordingMsid: String,
    val score: Int,
    @SerialName("track_metadata") val trackMetadata: TrackMetadataDto? = null,
)

@Serializable
data class DeleteListenRequest(
    @SerialName("recording_msid") val recordingMsid: String,
    @SerialName("listened_at") val listenedAt: Long? = null,
)

@Serializable
data class UpdateVisibilityRequest(
    val visibility: String,
    @SerialName("require_follow_approval") val requireFollowApproval: Boolean? = null,
)

@Serializable
data class UpdateVisibilityResponse(
    @SerialName("default_visibility") val defaultVisibility: String,
    @SerialName("require_follow_approval") val requireFollowApproval: Boolean,
)

@Serializable
data class ShareSpinRequest(
    @SerialName("scrobble_id") val scrobbleId: String? = null,
    @SerialName("use_now_playing") val useNowPlaying: Boolean? = null,
    val comment: String? = null,
    @SerialName("post_to_mastodon") val postToMastodon: Boolean = false,
)

@Serializable
data class ShareSpinResponse(
    val noteUri: String = "",
    val mastodonUrl: String? = null,
)

@Serializable
data class UpdateScrobbleRequest(
    val track: String,
    val artist: String,
    val album: String = "",
)

@Serializable
data class UpdateScrobbleResponse(
    val id: String,
    val track: String,
    val artist: String,
    val album: String? = null,
    @SerialName("cover_url") val coverUrl: String? = null,
)

@Serializable
internal data class ApiErrorEnvelope(
    val error: String? = null,
    val message: String? = null,
)

@Serializable
internal data class LbListensEnvelope(
    val payload: LbListensPayload = LbListensPayload(),
)

@Serializable
internal data class LbListensPayload(
    val listens: List<LbListenRow> = emptyList(),
)

@Serializable
internal data class LbListenRow(
    @SerialName("listened_at") val listenedAt: Long? = null,
    @SerialName("recording_msid") val recordingMsid: String? = null,
    @SerialName("track_metadata") val trackMetadata: LbTrackMetadata = LbTrackMetadata(),
)

@Serializable
internal data class LbTrackMetadata(
    @SerialName("artist_name") val artistName: String = "",
    @SerialName("release_name") val releaseName: String? = null,
    @SerialName("track_name") val trackName: String = "",
    @SerialName("additional_info") val additionalInfo: LbAdditionalInfo? = null,
)

@Serializable
internal data class LbAdditionalInfo(
    @SerialName("duration_ms") val durationMs: Long? = null,
    @SerialName("submission_client") val submissionClient: String? = null,
)
