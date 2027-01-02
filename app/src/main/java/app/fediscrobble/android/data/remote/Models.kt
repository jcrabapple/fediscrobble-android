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
    @SerialName("active_obsession") val activeObsession: ObsessionDto? = null,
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
    @SerialName("mastodon_mode") val mastodonMode: String? = null,
)

@Serializable
data class ShareSpinResponse(
    val noteUri: String = "",
    val mastodonUrl: String? = null,
    val mastodonWarning: String? = null,
)

@Serializable
data class FollowTargetRequest(
    val target: String,
)

@Serializable
data class FollowActionResponse(
    val targetHandle: String = "",
    val state: String = "",
)

@Serializable
data class FollowIdRequest(
    @SerialName("follow_id") val followId: String,
)

@Serializable
data class PostCollageRequest(
    val size: Int,
    val period: String,
    @SerialName("show_labels") val showLabels: Boolean = true,
    val caption: String? = null,
    @SerialName("post_to_mastodon") val postToMastodon: Boolean = false,
    @SerialName("mastodon_mode") val mastodonMode: String? = null,
)

@Serializable
data class PostCollageResponse(
    val noteUri: String = "",
    val snapshotUrl: String = "",
    val mastodonUrl: String? = null,
    val mastodonWarning: String? = null,
    @SerialName("alt_text") val altText: String = "",
    @SerialName("album_count") val albumCount: Int = 0,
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
    @SerialName("media_player") val mediaPlayer: String? = null,
)

// ==================== Wave 2 Models ====================

@Serializable
data class EntityMbidsDto(
    @SerialName("artist_mbid") val artistMbid: String? = null,
    @SerialName("release_mbid") val releaseMbid: String? = null,
    @SerialName("release_group_mbid") val releaseGroupMbid: String? = null,
    @SerialName("recording_mbid") val recordingMbid: String? = null,
)

@Serializable
data class EntityBioDto(
    val summary: String = "",
    val source: String? = null,
    val url: String? = null,
)

@Serializable
data class EntityStatsDto(
    @SerialName("total_plays") val totalPlays: Int = 0,
    @SerialName("total_listeners") val totalListeners: Int = 0,
    @SerialName("love_count") val loveCount: Int? = null,
    @SerialName("viewer_plays") val viewerPlays: Int? = null,
    @SerialName("viewer_loved") val viewerLoved: Boolean? = null,
)

@Serializable
data class EntityTagDto(
    val tag: String,
    val count: Int = 1,
    val source: String = "community",
)

@Serializable
data class EntityListenerDto(
    val handle: String,
    val username: String? = null,
    @SerialName("display_name") val displayName: String = "",
    @SerialName("avatar_url") val avatarUrl: String? = null,
    val plays: Int = 0,
)

@Serializable
data class EntityTopAlbumDto(
    @SerialName("release_id") val releaseId: String = "",
    val album: String,
    val artist: String,
    @SerialName("release_year") val releaseYear: Int? = null,
    @SerialName("cover_url") val coverUrl: String? = null,
    val plays: Int = 0,
)

@Serializable
data class EntityTopTrackDto(
    val track: String,
    val artist: String,
    val album: String = "",
    @SerialName("normalized_track_key") val normalizedTrackKey: String = "",
    @SerialName("duration_ms") val durationMs: Long? = null,
    val plays: Int = 0,
)

@Serializable
data class EntityPlayActorDto(
    val handle: String,
    val username: String? = null,
    @SerialName("display_name") val displayName: String = "",
    @SerialName("avatar_url") val avatarUrl: String? = null,
)

@Serializable
data class EntityPlayDto(
    val id: String,
    val track: String,
    val artist: String,
    val album: String = "",
    @SerialName("cover_url") val coverUrl: String? = null,
    @SerialName("listened_at") val listenedAt: String = "",
    @SerialName("listen_url") val listenUrl: String = "",
    val actor: EntityPlayActorDto? = null,
)

@Serializable
data class EntityInfoDto(
    @SerialName("entity_type") val entityType: String,
    val artist: String,
    val album: String? = null,
    val track: String? = null,
    @SerialName("release_id") val releaseId: String? = null,
    @SerialName("release_year") val releaseYear: Int? = null,
    @SerialName("duration_ms") val durationMs: Long? = null,
    @SerialName("cover_url") val coverUrl: String? = null,
    @SerialName("image_url") val imageUrl: String? = null,
    val mbids: EntityMbidsDto = EntityMbidsDto(),
    val isrc: String? = null,
    val bio: EntityBioDto? = null,
    @SerialName("external_urls") val externalUrls: Map<String, String> = emptyMap(),
    val stats: EntityStatsDto = EntityStatsDto(),
    val tags: List<EntityTagDto> = emptyList(),
    @SerialName("viewer_tags") val viewerTags: List<String>? = null,
    @SerialName("top_listeners") val topListeners: List<EntityListenerDto> = emptyList(),
    @SerialName("top_albums") val topAlbums: List<EntityTopAlbumDto> = emptyList(),
    @SerialName("top_tracks") val topTracks: List<EntityTopTrackDto> = emptyList(),
    @SerialName("recent_plays") val recentPlays: List<EntityPlayDto> = emptyList(),
)

@Serializable
data class MobileEntityTagsResponse(
    val tags: List<String> = emptyList(),
    val visibility: String = "public",
)

@Serializable
data class MobileAddTagsRequest(
    @SerialName("entity_type") val entityType: String,
    val artist: String,
    val album: String? = null,
    val track: String? = null,
    val tags: List<String>,
    val visibility: String = "public",
)

@Serializable
data class MobileDeleteTagRequest(
    @SerialName("entity_type") val entityType: String,
    val artist: String,
    val album: String? = null,
    val track: String? = null,
    val tag: String,
)

@Serializable
data class MobileTagsListResponse(
    val tags: List<String> = emptyList(),
)

@Serializable
data class TagCloudItemDto(
    val tag: String,
    @SerialName("normalized_tag") val normalizedTag: String = "",
    val count: Int = 0,
    val weight: Double = 0.0,
)

@Serializable
data class ActorTagCloudResponse(
    @SerialName("total_tags") val totalTags: Int = 0,
    val tags: List<TagCloudItemDto> = emptyList(),
)

@Serializable
data class TaggedEntityItemDto(
    @SerialName("entity_type") val entityType: String,
    val artist: String,
    val name: String,
    @SerialName("cover_url") val coverUrl: String? = null,
    @SerialName("tag_count") val tagCount: Int = 1,
    val url: String = "",
)

@Serializable
data class TagDetailResponse(
    val tag: String = "",
    @SerialName("normalized_tag") val normalizedTag: String = "",
    @SerialName("total_count") val totalCount: Int = 0,
    val items: List<TaggedEntityItemDto> = emptyList(),
)

@Serializable
data class ObsessionDto(
    val id: String = "",
    val track: String = "",
    val artist: String = "",
    val album: String = "",
    @SerialName("normalized_track_key") val normalizedTrackKey: String = "",
    @SerialName("recording_mbid") val recordingMbid: String? = null,
    val reason: String = "",
    val visibility: String = "public",
    @SerialName("started_at") val startedAt: String = "",
    @SerialName("expires_at") val expiresAt: String = "",
    @SerialName("ended_at") val endedAt: String? = null,
    val active: Boolean = true,
)

@Serializable
data class ObsessionListResponse(
    val active: ObsessionDto? = null,
    val history: List<ObsessionDto> = emptyList(),
)

@Serializable
data class SetObsessionRequest(
    val artist: String,
    val track: String,
    val album: String = "",
    @SerialName("recording_mbid") val recordingMbid: String? = null,
    val reason: String = "",
    val visibility: String = "public",
)

@Serializable
data class SetObsessionResponse(
    val active: ObsessionDto? = null,
)

@Serializable
data class MobileListenDto(
    val id: String,
    val track: String,
    val artist: String,
    val album: String? = null,
    @SerialName("album_artist") val albumArtist: String? = null,
    @SerialName("duration_ms") val durationMs: Long? = null,
    val visibility: String = "public",
    val source: String = "listenbrainz",
    @SerialName("listened_at") val listenedAt: String,
    @SerialName("cover_url") val coverUrl: String? = null,
    val loved: Boolean = false,
    @SerialName("recording_mbid") val recordingMbid: String? = null,
    @SerialName("track_mbid") val trackMbid: String? = null,
    @SerialName("release_mbid") val releaseMbid: String? = null,
    val isrc: String? = null,
    @SerialName("media_player") val mediaPlayer: String? = null,
)

@Serializable
data class MobileListensResponse(
    val total: Int = 0,
    val limit: Int = 50,
    val offset: Int = 0,
    val listens: List<MobileListenDto> = emptyList(),
)

data class HistoryPageResult(
    val items: List<MobileListenDto>,
    val total: Int?,
    val hasMore: Boolean,
    val nextOffset: Int,
    val nextMaxTs: Long?,
)

@Serializable
data class SearchActorDto(
    val username: String? = null,
    val handle: String,
    @SerialName("display_name") val displayName: String = "",
    @SerialName("avatar_url") val avatarUrl: String? = null,
    val url: String = "",
)

@Serializable
data class SearchArtistDto(
    val artist: String,
    val plays: Int = 0,
    val url: String = "",
)

@Serializable
data class SearchAlbumDto(
    val artist: String,
    val album: String,
    @SerialName("release_id") val releaseId: String = "",
    @SerialName("cover_url") val coverUrl: String? = null,
    val plays: Int = 0,
    val url: String = "",
)

@Serializable
data class SearchTrackDto(
    val artist: String,
    val track: String,
    val album: String = "",
    val plays: Int = 0,
    val url: String = "",
)

@Serializable
data class SearchTagDto(
    val tag: String,
    val count: Int = 0,
    val url: String = "",
)

@Serializable
data class SearchResultsDto(
    val query: String = "",
    val scope: String = "global",
    val actors: List<SearchActorDto> = emptyList(),
    val artists: List<SearchArtistDto> = emptyList(),
    val albums: List<SearchAlbumDto> = emptyList(),
    val tracks: List<SearchTrackDto> = emptyList(),
    val tags: List<SearchTagDto> = emptyList(),
)

@Serializable
data class RandomPickDto(
    val type: String,
    val artist: String,
    val track: String? = null,
    val album: String? = null,
    @SerialName("release_id") val releaseId: String? = null,
    @SerialName("cover_url") val coverUrl: String? = null,
    val plays: Int = 0,
    @SerialName("last_listened_at") val lastListenedAt: String = "",
    @SerialName("entity_url") val entityUrl: String = "",
)

@Serializable
data class ChartActorHeaderDto(
    val handle: String = "",
    val username: String? = null,
    @SerialName("display_name") val displayName: String = "",
)

@Serializable
data class ChartEntryDto(
    val rank: Int = 0,
    val artistName: String = "",
    val albumName: String? = null,
    val trackName: String? = null,
    val releaseId: String? = null,
    val coverUrl: String? = null,
    val normalizedTrackKey: String? = null,
    val playCount: Int = 0,
    @SerialName("prev_rank") val prevRank: Int? = null,
    @SerialName("rank_delta") val rankDelta: Int? = null,
    @SerialName("prev_plays") val prevPlays: Int = 0,
    @SerialName("play_delta") val playDelta: Int = 0,
    @SerialName("is_new") val isNew: Boolean = false,
)

@Serializable
data class ActorChartsResponse(
    val actor: ChartActorHeaderDto? = null,
    val category: String = "artists",
    val period: String = "7d",
    val page: Int = 1,
    val pageSize: Int = 25,
    val totalCount: Int = 0,
    val cappedTotalCount: Int = 0,
    val totalPages: Int = 1,
    val maxPlayCount: Int = 0,
    val items: List<ChartEntryDto> = emptyList(),
)

@Serializable
data class TimelineBucketDto(
    val key: String,
    val label: String,
    val from: String = "",
    val to: String = "",
    val count: Int = 0,
)

@Serializable
data class DiscoveryStatsDto(
    @SerialName("new_artists") val newArtists: Int = 0,
    @SerialName("total_artists") val totalArtists: Int = 0,
    @SerialName("new_albums") val newAlbums: Int = 0,
    @SerialName("total_albums") val totalAlbums: Int = 0,
    @SerialName("new_tracks") val newTracks: Int = 0,
    @SerialName("total_tracks") val totalTracks: Int = 0,
    @SerialName("artist_discovery_pct") val artistDiscoveryPct: Int = 0,
)

@Serializable
data class CalendarMonthDto(
    val year: Int,
    val month: Int,
    val count: Int = 0,
)

@Serializable
data class ActorActivityResponse(
    val period: String = "30d",
    @SerialName("tz_offset_minutes") val tzOffsetMinutes: Int = 0,
    @SerialName("total_scrobbles") val totalScrobbles: Int = 0,
    val timeline: List<TimelineBucketDto> = emptyList(),
    @SerialName("hour_of_day") val hourOfDay: List<Int> = emptyList(),
    @SerialName("day_of_week") val dayOfWeek: List<Int> = emptyList(),
    val discovery: DiscoveryStatsDto = DiscoveryStatsDto(),
    @SerialName("calendar_months") val calendarMonths: List<CalendarMonthDto> = emptyList(),
)

@Serializable
data class ReportTopArtistDto(
    val artist: String,
    val plays: Int = 0,
    val url: String = "",
)

@Serializable
data class ReportTopAlbumDto(
    @SerialName("release_id") val releaseId: String = "",
    val artist: String,
    val album: String,
    @SerialName("cover_url") val coverUrl: String? = null,
    val plays: Int = 0,
    val url: String = "",
)

@Serializable
data class ReportTopTrackDto(
    val artist: String,
    val track: String,
    val album: String = "",
    val plays: Int = 0,
    val url: String = "",
)

@Serializable
data class ReportTopTagDto(
    val tag: String,
    val count: Int = 0,
)

@Serializable
data class ActorReportResponse(
    val actor: ChartActorHeaderDto? = null,
    val period: String = "week",
    val ref: String = "",
    @SerialName("from_iso") val fromIso: String = "",
    @SerialName("to_iso") val toIso: String = "",
    @SerialName("tz_offset_minutes") val tzOffsetMinutes: Int = 0,
    @SerialName("total_scrobbles") val totalScrobbles: Int = 0,
    @SerialName("prev_total_scrobbles") val prevTotalScrobbles: Int = 0,
    @SerialName("total_duration_ms") val totalDurationMs: Long = 0L,
    @SerialName("active_days") val activeDays: Int = 0,
    @SerialName("longest_streak_days") val longestStreakDays: Int = 0,
    @SerialName("peak_hour_utc") val peakHourUtc: Int? = null,
    @SerialName("peak_day_of_week") val peakDayOfWeek: Int? = null,
    @SerialName("peak_hour_local") val peakHourLocal: Int? = null,
    @SerialName("peak_day_of_week_local") val peakDayOfWeekLocal: Int? = null,
    @SerialName("hour_of_day") val hourOfDay: List<Int> = emptyList(),
    @SerialName("day_of_week") val dayOfWeek: List<Int> = emptyList(),
    val discovery: DiscoveryStatsDto = DiscoveryStatsDto(),
    @SerialName("top_artists") val topArtists: List<ReportTopArtistDto> = emptyList(),
    @SerialName("top_albums") val topAlbums: List<ReportTopAlbumDto> = emptyList(),
    @SerialName("top_tracks") val topTracks: List<ReportTopTrackDto> = emptyList(),
    @SerialName("top_tags") val topTags: List<ReportTopTagDto> = emptyList(),
    val timeline: List<TimelineBucketDto> = emptyList(),
)

@Serializable
data class ListeningRoomItemDto(
    val actorId: String = "",
    val handle: String,
    val displayName: String = "",
    val avatarUrl: String? = null,
    val uri: String = "",
    val isLocal: Boolean = true,
    val trackName: String,
    val artistName: String,
    val albumName: String? = null,
    val coverUrl: String? = null,
    val expiresAt: String = "",
)

@Serializable
data class FollowingActorDto(
    val followId: String = "",
    val state: String = "accepted",
    val actorId: String = "",
    val handle: String,
    val displayName: String = "",
    val avatarUrl: String? = null,
    val uri: String = "",
    val isLocal: Boolean = true,
)

@Serializable
data class FriendRecentPlayDto(
    val id: String,
    val trackName: String,
    val artistName: String,
    val albumName: String? = null,
    val visibility: String = "public",
    val listenedAt: String = "",
    val atprotoUri: String? = null,
    val actorHandle: String = "",
    val actorDisplayName: String = "",
    val actorAvatarUrl: String? = null,
    val actorUri: String = "",
    val actorUsername: String? = null,
    val isLocal: Boolean = true,
    val coverUrl: String? = null,
)

@Serializable
data class FriendsFeedResponse(
    @SerialName("listening_room") val listeningRoom: List<ListeningRoomItemDto> = emptyList(),
    val following: List<FollowingActorDto> = emptyList(),
    @SerialName("recent_plays") val recentPlays: List<FriendRecentPlayDto> = emptyList(),
    @SerialName("pending_requests") val pendingRequests: List<FollowingActorDto> = emptyList(),
    @SerialName("pending_requests_count") val pendingRequestsCount: Int = 0,
)

@Serializable
data class TasteActorSummaryDto(
    val id: String = "",
    val handle: String,
    val displayName: String = "",
    val totalScrobbles: Int = 0,
)

@Serializable
data class SharedArtistDto(
    val artistName: String,
    val playsA: Int = 0,
    val playsB: Int = 0,
)

@Serializable
data class SharedAlbumDto(
    val artistName: String,
    val albumName: String,
    val playsA: Int = 0,
    val playsB: Int = 0,
    val coverUrl: String? = null,
)

@Serializable
data class TasteRecommendationDto(
    val artistName: String,
    val playsB: Int = 0,
    val sampleAlbum: String? = null,
    val coverUrl: String? = null,
)

@Serializable
data class TasteComparisonDto(
    val period: String = "30d",
    val score: Int = 0,
    val label: String = "",
    val actorA: TasteActorSummaryDto? = null,
    val actorB: TasteActorSummaryDto? = null,
    val sharedArtists: List<SharedArtistDto> = emptyList(),
    val sharedAlbums: List<SharedAlbumDto> = emptyList(),
    val recommendationsForA: List<TasteRecommendationDto> = emptyList(),
)

@Serializable
data class NeighborEntryDto(
    val handle: String,
    val username: String? = null,
    @SerialName("display_name") val displayName: String = "",
    @SerialName("avatar_url") val avatarUrl: String? = null,
    val score: Int = 0,
    val label: String = "",
    @SerialName("shared_artists") val sharedArtists: List<String> = emptyList(),
)

@Serializable
data class NeighborRecommendationDto(
    val artist: String,
    @SerialName("sample_album") val sampleAlbum: String? = null,
    @SerialName("cover_url") val coverUrl: String? = null,
    @SerialName("neighbor_count") val neighborCount: Int = 0,
    @SerialName("neighbor_handles") val neighborHandles: List<String> = emptyList(),
)

@Serializable
data class NeighborsResponse(
    val actor: ChartActorHeaderDto? = null,
    val period: String = "30d",
    val neighbors: List<NeighborEntryDto> = emptyList(),
    val recommendations: List<NeighborRecommendationDto> = emptyList(),
)
