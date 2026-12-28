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
    @SerialName("album_artist") val albumArtist: String? = null,
    @SerialName("cover_url") val coverUrl: String? = null,
    @SerialName("duration_ms") val durationMs: Long? = null,
    val visibility: String = "public",
    @SerialName("listened_at") val listenedAt: String,
    val loved: Boolean = false,
    val source: String = "listenbrainz",
    @SerialName("media_player") val mediaPlayer: String? = null,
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
    @SerialName("media_player") val mediaPlayer: String? = null,
    @SerialName("album_artist") val albumArtist: String? = null,
    @SerialName("recording_mbid") val recordingMbid: String? = null,
    @SerialName("release_mbid") val releaseMbid: String? = null,
    @SerialName("track_mbid") val trackMbid: String? = null,
    @SerialName("artist_mbids") val artistMbids: List<String>? = null,
    val isrc: String? = null,
    @SerialName("origin_url") val originUrl: String? = null,
)

data class ScrobbleSubmission(
    val artist: String,
    val track: String,
    val album: String,
    val durationMs: Long?,
    val listenedAtEpochSec: Long,
    val visibilityOverride: String?,
    val albumArtist: String? = null,
    val mediaPlayer: String? = null,
    val recordingMbid: String? = null,
    val releaseMbid: String? = null,
    val trackMbid: String? = null,
    val artistMbids: List<String>? = null,
    val isrc: String? = null,
    val originUrl: String? = null,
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
    @SerialName("album_artist") val albumArtist: String? = null,
    @SerialName("remember_rule") val rememberRule: Boolean? = null,
    @SerialName("apply_to_matching") val applyToMatching: Boolean? = null,
)

@Serializable
data class UpdateScrobbleResponse(
    val id: String,
    val track: String,
    val artist: String,
    val album: String? = null,
    @SerialName("album_artist") val albumArtist: String? = null,
    @SerialName("cover_url") val coverUrl: String? = null,
)

@Serializable
data class RemoteEditRuleDto(
    val id: String,
    val kind: String, // "exact" | "regex"
    val name: String = "",
    val enabled: Boolean = true,
    val priority: Int = 0,
    @SerialName("match_artist") val matchArtist: String? = null,
    @SerialName("match_track") val matchTrack: String? = null,
    @SerialName("match_album") val matchAlbum: String? = null,
    @SerialName("regex_pattern") val regexPattern: String? = null,
    @SerialName("regex_flags") val regexFlags: String = "i",
    @SerialName("regex_fields") val regexFields: List<String> = listOf("track"),
    @SerialName("extract_mode") val extractMode: Boolean = false,
    @SerialName("extract_source_field") val extractSourceField: String = "track",
    @SerialName("stop_after_match") val stopAfterMatch: Boolean = false,
    @SerialName("replace_artist") val replaceArtist: String? = null,
    @SerialName("replace_track") val replaceTrack: String? = null,
    @SerialName("replace_album") val replaceAlbum: String? = null,
    @SerialName("replace_album_artist") val replaceAlbumArtist: String? = null,
)

@Serializable
data class RemoteEditRulesListResponse(
    val rules: List<RemoteEditRuleDto> = emptyList(),
    val total: Int = 0,
)

@Serializable
data class RemoteEditRuleSingleResponse(
    val rule: RemoteEditRuleDto,
)

@Serializable
data class UpsertRemoteEditRuleRequest(
    val kind: String,
    val name: String,
    val enabled: Boolean = true,
    val priority: Int = 0,
    @SerialName("match_artist") val matchArtist: String? = null,
    @SerialName("match_track") val matchTrack: String? = null,
    @SerialName("match_album") val matchAlbum: String? = null,
    @SerialName("regex_pattern") val regexPattern: String? = null,
    @SerialName("regex_flags") val regexFlags: String = "i",
    @SerialName("regex_fields") val regexFields: List<String>? = null,
    @SerialName("extract_mode") val extractMode: Boolean = false,
    @SerialName("extract_source_field") val extractSourceField: String = "track",
    @SerialName("stop_after_match") val stopAfterMatch: Boolean = false,
    @SerialName("replace_artist") val replaceArtist: String? = null,
    @SerialName("replace_track") val replaceTrack: String? = null,
    @SerialName("replace_album") val replaceAlbum: String? = null,
    @SerialName("replace_album_artist") val replaceAlbumArtist: String? = null,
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
