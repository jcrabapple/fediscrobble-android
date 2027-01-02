package app.fediscrobble.android.scrobble

import app.fediscrobble.android.data.local.BlocklistEntryEntity
import app.fediscrobble.android.data.local.RegexTagRuleEntity
import app.fediscrobble.android.data.local.SimpleTagRuleEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable

@Serializable
data class ActiveTrackCheckpoint(
    val packageName: String,
    val appName: String,
    val rawArtist: String,
    val rawTrack: String,
    val rawAlbum: String,
    val rawAlbumArtist: String = "",
    val artist: String,
    val track: String,
    val album: String,
    val albumArtist: String = "",
    val durationMs: Long,
    val activePlayMs: Long,
    val startedAtEpochSec: Long,
    val maxObservedPositionMs: Long,
    val lastPositionMs: Long,
    val nowPlayingSent: Boolean,
    val scrobbled: Boolean,
    val committedScrobbleId: String? = null,
    val nowPlayingMsid: String? = null,
    val skipped: Boolean = false,
    val privateOverride: Boolean = false,
    val savedAtMs: Long,
)

data class MediaSnapshot(
    val packageName: String,
    val appName: String,
    val artist: String,
    val track: String,
    val album: String,
    val durationMs: Long,
    val albumArtist: String = "",
    val recordingMbid: String? = null,
    val releaseMbid: String? = null,
    val trackMbid: String? = null,
    val artistMbids: List<String> = emptyList(),
    val isrc: String? = null,
    val originUrl: String? = null,
)

data class TrackerConfig(
    val paused: Boolean = false,
    val privateSession: Boolean = false,
    val thresholdPercent: Int = 50,
    val minDurationSeconds: Int = ScrobbleTracker.DEFAULT_MIN_DURATION_SECONDS,
    val maxDelaySeconds: Int = ScrobbleTracker.DEFAULT_MAX_DELAY_SECONDS,
    val cleanYouTubeTags: Boolean = true,
    val cleanSpotifySmartShuffle: Boolean = true,
    val extractFirstArtistPackages: Set<String> = emptySet(),
    val firstArtistExceptions: List<String> = emptyList(),
    val firstArtistExceptionHashes: Set<Long>? = null,
    val simpleRules: List<SimpleTagRuleEntity> = emptyList(),
    val regexRules: List<RegexTagRuleEntity> = emptyList(),
    val blocklistEntries: List<BlocklistEntryEntity> = emptyList(),
)

data class ActiveTrackUiState(
    val packageName: String,
    val appName: String,
    val artist: String,
    val track: String,
    val album: String,
    val rawArtist: String = artist,
    val rawTrack: String = track,
    val rawAlbum: String = album,
    val isPlaying: Boolean,
    val activePlayMs: Long,
    val targetScrobbleMs: Long,
    val durationMs: Long,
    val tooShort: Boolean,
    val scrobbled: Boolean,
    val committedScrobbleId: String? = null,
    val nowPlayingMsid: String? = null,
    val skipped: Boolean,
    val privateOverride: Boolean,
    val albumArtist: String = "",
    val rawAlbumArtist: String = albumArtist,
    val blockedByRule: Boolean = false,
    val blockAction: String? = null,
    val startedAtEpochSec: Long = 0L,
)

sealed interface TrackerEffect {
    data class SendNowPlaying(
        val artist: String,
        val track: String,
        val album: String,
        val durationMs: Long?,
        val visibilityOverride: String?,
        val albumArtist: String? = null,
        val mediaPlayer: String? = null,
        val recordingMbid: String? = null,
        val releaseMbid: String? = null,
        val trackMbid: String? = null,
        val artistMbids: List<String> = emptyList(),
        val isrc: String? = null,
        val originUrl: String? = null,
    ) : TrackerEffect

    data class CommitScrobble(
        val artist: String,
        val track: String,
        val album: String,
        val durationMs: Long?,
        val listenedAtEpochSec: Long,
        val visibilityOverride: String?,
        val sourcePackage: String,
        val albumArtist: String? = null,
        val mediaPlayer: String? = null,
        val recordingMbid: String? = null,
        val releaseMbid: String? = null,
        val trackMbid: String? = null,
        val artistMbids: List<String> = emptyList(),
        val isrc: String? = null,
        val originUrl: String? = null,
        val fetchAlbum: Boolean = false,
    ) : TrackerEffect
}

class ScrobbleTracker internal constructor(
    private val clockMs: () -> Long = System::currentTimeMillis,
    private val blocklistMatcher: (
        artist: String,
        track: String,
        album: String,
        albumArtist: String,
        packageName: String,
        entries: List<BlocklistEntryEntity>,
        rawArtist: String,
        rawTrack: String,
        rawAlbum: String,
        rawAlbumArtist: String,
    ) -> BlocklistMatch? = BlocklistEngine::findMatch,
) {
    constructor(clockMs: () -> Long = System::currentTimeMillis) : this(
        clockMs = clockMs,
        blocklistMatcher = BlocklistEngine::findMatch,
    )

    private data class InternalTrack(
        val identityKey: String,
        val packageName: String,
        val appName: String,
        val rawArtist: String,
        val rawTrack: String,
        val rawAlbum: String,
        val rawAlbumArtist: String,
        var artist: String,
        var track: String,
        var album: String,
        var albumArtist: String,
        val durationMs: Long,
        val recordingMbid: String?,
        val releaseMbid: String?,
        val trackMbid: String?,
        val artistMbids: List<String>,
        val isrc: String?,
        val originUrl: String?,
        var isPlaying: Boolean,
        var lastClockMs: Long,
        var activePlayMs: Long,
        var startedAtEpochSec: Long,
        var maxObservedPositionMs: Long,
        var lastPositionMs: Long,
        var nowPlayingSent: Boolean,
        var scrobbled: Boolean,
        var committedScrobbleId: String?,
        var nowPlayingMsid: String? = null,
        var skipped: Boolean,
        var blockedByRule: Boolean,
        var blockAction: String?,
        var regexBlockAction: String? = null,
        var privateOverride: Boolean,
        var fetchAlbum: Boolean = false,
        var metadataVersion: Int = 0,
        var lastEvaluatedBlocklist: List<BlocklistEntryEntity>? = null,
        var lastEvaluatedRegexRules: List<RegexTagRuleEntity>? = null,
        var lastEvaluatedMetadataVersion: Int = -1,
        var lastPausedAtMs: Long = 0L,
    )

    private val _activeState = MutableStateFlow<ActiveTrackUiState?>(null)
    val activeState: StateFlow<ActiveTrackUiState?> = _activeState.asStateFlow()

    private var current: InternalTrack? = null
    private var lastThresholdPercent: Int = 50
    private var lastMinDurationSeconds: Int = DEFAULT_MIN_DURATION_SECONDS
    private var lastMaxDelaySeconds: Int = DEFAULT_MAX_DELAY_SECONDS
    private var lastBlocklistEntries: List<BlocklistEntryEntity> = emptyList()
    private var lastRegexRules: List<RegexTagRuleEntity> = emptyList()
    private var lastSimpleRules: List<SimpleTagRuleEntity> = emptyList()

    @Synchronized
    fun updatePlayback(
        snapshot: MediaSnapshot?,
        isPlaying: Boolean,
        positionMs: Long,
        config: TrackerConfig,
    ): List<TrackerEffect> {
        lastThresholdPercent = config.thresholdPercent.coerceIn(30, 90)
        lastMinDurationSeconds = config.minDurationSeconds.coerceIn(MIN_DURATION_MIN_SECONDS, MIN_DURATION_MAX_SECONDS)
        lastMaxDelaySeconds = config.maxDelaySeconds.coerceIn(MAX_DELAY_MIN_SECONDS, MAX_DELAY_MAX_SECONDS)
        lastBlocklistEntries = config.blocklistEntries
        lastRegexRules = config.regexRules
        lastSimpleRules = config.simpleRules
        val now = clockMs()
        val effects = mutableListOf<TrackerEffect>()

        if (snapshot == null) {
            current?.let { prev ->
                accumulateDelta(prev, now, config.paused)
                maybeCommit(prev, config, effects)
            }
            current = null
            _activeState.value = null
            return effects
        }

        val shouldCleanSmartShuffle = config.cleanSpotifySmartShuffle &&
            snapshot.packageName in MediaSessionFilter.SPOTIFY_PACKAGES
        val baseCleaned = MediaMetadataCleaner.clean(
            artist = snapshot.artist,
            track = snapshot.track,
            album = snapshot.album,
            cleanYouTubeTags = config.cleanYouTubeTags,
            albumArtist = snapshot.albumArtist,
            cleanSpotifySmartShuffle = shouldCleanSmartShuffle,
        )
        if (baseCleaned.artist.isBlank() || baseCleaned.track.isBlank()) {
            current?.let { prev ->
                accumulateDelta(prev, now, config.paused)
                maybeCommit(prev, config, effects)
            }
            current = null
            _activeState.value = null
            return effects
        }

        val identityKey = "${snapshot.packageName}::${baseCleaned.artist.lowercase()}::${baseCleaned.track.lowercase()}::${snapshot.durationMs}"
        val existing = current

        if (existing != null && existing.identityKey == identityKey) {
            accumulateDelta(existing, now, config.paused)

            // Same-track repeat detection: after scrobbled, restarting near the beginning starts a fresh spin
            val priorPositionMs = maxOf(existing.maxObservedPositionMs, existing.activePlayMs)
            val jumpFromMs = maxOf(existing.lastPositionMs, existing.activePlayMs)
            val restarted = existing.scrobbled &&
                !existing.skipped &&
                positionMs in 0L..REPEAT_START_WINDOW_MS &&
                jumpFromMs - positionMs >= REPEAT_JUMP_MIN_MS &&
                priorPositionMs >= REPEAT_MIN_PRIOR_POS_MS

            if (restarted) {
                val reappliedResult = TagRuleEngine.applyPipelineWithTrace(
                    artist = snapshot.artist,
                    track = snapshot.track,
                    album = snapshot.album,
                    albumArtist = snapshot.albumArtist,
                    packageName = snapshot.packageName,
                    cleanYouTubeTags = config.cleanYouTubeTags,
                    cleanSpotifySmartShuffle = shouldCleanSmartShuffle,
                    regexRules = config.regexRules,
                    simpleRules = config.simpleRules,
                    extractFirstArtistPackages = config.extractFirstArtistPackages,
                    firstArtistExceptions = config.firstArtistExceptions,
                    firstArtistExceptionHashes = config.firstArtistExceptionHashes,
                )
                val reapplied = reappliedResult.metadata
                existing.artist = reapplied.artist
                existing.track = reapplied.track
                existing.album = reapplied.album
                existing.albumArtist = reapplied.albumArtist
                existing.fetchAlbum = reappliedResult.fetchAlbumRequested
                existing.activePlayMs = 0L
                existing.startedAtEpochSec = now / 1000L
                existing.maxObservedPositionMs = positionMs
                existing.nowPlayingSent = false
                existing.scrobbled = false
                existing.committedScrobbleId = null
                existing.nowPlayingMsid = null
                existing.skipped = false
                existing.blockedByRule = false
                existing.blockAction = null
                existing.regexBlockAction = reappliedResult.blockMatch?.action
                existing.lastEvaluatedRegexRules = config.regexRules
                existing.privateOverride = config.privateSession
                existing.metadataVersion++
            }

            val wasPlaying = existing.isPlaying
            if (isPlaying && !wasPlaying && existing.lastPausedAtMs > 0L && now - existing.lastPausedAtMs > MAX_THRESHOLD_MS) {
                // Re-announce Now Playing after pausing >4 minutes so stale server TTL refreshes
                existing.nowPlayingSent = false
            }
            if (!isPlaying && wasPlaying) {
                existing.lastPausedAtMs = now
            } else if (isPlaying) {
                existing.lastPausedAtMs = 0L
            }
            existing.isPlaying = isPlaying
            existing.lastClockMs = now
            existing.lastPositionMs = positionMs.coerceAtLeast(0L)
            if (positionMs > existing.maxObservedPositionMs) {
                existing.maxObservedPositionMs = positionMs
            }
            if (config.privateSession) {
                existing.privateOverride = true
            }

            applyBlocklistEvaluation(existing, config.blocklistEntries, config.regexRules, config.simpleRules)
            maybeSendNowPlaying(existing, config, effects)
            maybeCommit(existing, config, effects)
            publish(existing, config)
            return effects
        }

        // Track changed — finalize prior track if threshold already reached
        if (existing != null) {
            accumulateDelta(existing, now, config.paused)
            maybeCommit(existing, config, effects)
        }

        val pipelineResult = TagRuleEngine.applyPipelineWithTrace(
            artist = snapshot.artist,
            track = snapshot.track,
            album = snapshot.album,
            albumArtist = snapshot.albumArtist,
            packageName = snapshot.packageName,
            cleanYouTubeTags = config.cleanYouTubeTags,
            cleanSpotifySmartShuffle = shouldCleanSmartShuffle,
            regexRules = config.regexRules,
            simpleRules = config.simpleRules,
            extractFirstArtistPackages = config.extractFirstArtistPackages,
            firstArtistExceptions = config.firstArtistExceptions,
            firstArtistExceptionHashes = config.firstArtistExceptionHashes,
        )
        val transformed = pipelineResult.metadata

        val next = InternalTrack(
            identityKey = identityKey,
            packageName = snapshot.packageName,
            appName = snapshot.appName,
            rawArtist = baseCleaned.artist,
            rawTrack = baseCleaned.track,
            rawAlbum = baseCleaned.album,
            rawAlbumArtist = baseCleaned.albumArtist,
            artist = transformed.artist,
            track = transformed.track,
            album = transformed.album,
            albumArtist = transformed.albumArtist,
            durationMs = snapshot.durationMs.coerceAtLeast(0L),
            recordingMbid = snapshot.recordingMbid,
            releaseMbid = snapshot.releaseMbid,
            trackMbid = snapshot.trackMbid,
            artistMbids = snapshot.artistMbids,
            isrc = snapshot.isrc,
            originUrl = snapshot.originUrl,
            isPlaying = isPlaying,
            lastClockMs = now,
            activePlayMs = 0L,
            startedAtEpochSec = now / 1000L,
            maxObservedPositionMs = positionMs.coerceAtLeast(0L),
            lastPositionMs = positionMs.coerceAtLeast(0L),
            nowPlayingSent = false,
            scrobbled = false,
            committedScrobbleId = null,
            skipped = false,
            blockedByRule = false,
            blockAction = null,
            regexBlockAction = pipelineResult.blockMatch?.action,
            privateOverride = config.privateSession,
            lastEvaluatedRegexRules = config.regexRules,
            fetchAlbum = pipelineResult.fetchAlbumRequested,
        )
        applyBlocklistEvaluation(next, config.blocklistEntries, config.regexRules, config.simpleRules)
        current = next
        maybeSendNowPlaying(next, config, effects)
        publish(next, config)
        return effects
    }

    @Synchronized
    fun tick(config: TrackerConfig): List<TrackerEffect> {
        lastThresholdPercent = config.thresholdPercent.coerceIn(30, 90)
        lastMinDurationSeconds = config.minDurationSeconds.coerceIn(MIN_DURATION_MIN_SECONDS, MIN_DURATION_MAX_SECONDS)
        lastMaxDelaySeconds = config.maxDelaySeconds.coerceIn(MAX_DELAY_MIN_SECONDS, MAX_DELAY_MAX_SECONDS)
        lastBlocklistEntries = config.blocklistEntries
        lastRegexRules = config.regexRules
        lastSimpleRules = config.simpleRules
        val track = current ?: return emptyList()
        val now = clockMs()
        val effects = mutableListOf<TrackerEffect>()

        accumulateDelta(track, now, config.paused)
        track.lastClockMs = now
        if (config.privateSession) {
            track.privateOverride = true
        }

        applyBlocklistEvaluation(track, config.blocklistEntries, config.regexRules, config.simpleRules)
        maybeSendNowPlaying(track, config, effects)
        maybeCommit(track, config, effects)
        publish(track, config)
        return effects
    }

    @Synchronized
    fun skipCurrent() {
        val track = current ?: return
        track.skipped = true
        track.blockedByRule = false
        track.blockAction = null
        publish(track, lastTimingConfig())
    }

    @Synchronized
    fun editCurrent(artist: String, trackName: String, album: String, albumArtist: String = "") {
        val track = current ?: return
        val cleaned = MediaMetadataCleaner.clean(
            artist = artist,
            track = trackName,
            album = album,
            cleanYouTubeTags = false,
            albumArtist = albumArtist,
            cleanSpotifySmartShuffle = false,
        )
        if (cleaned.artist.isBlank() || cleaned.track.isBlank()) return
        track.artist = cleaned.artist
        track.track = cleaned.track
        track.album = cleaned.album
        if (albumArtist.isNotBlank()) {
            track.albumArtist = cleaned.albumArtist
        }
        if (!track.scrobbled) {
            track.nowPlayingSent = false
        }
        track.metadataVersion++
        applyBlocklistEvaluation(track, lastBlocklistEntries, lastRegexRules, lastSimpleRules)
        publish(track, lastTimingConfig())
    }

    @Synchronized
    fun onListenerDisconnected() {
        val track = current ?: return
        val now = clockMs()
        accumulateDelta(track, now, paused = false)
        if (track.isPlaying) {
            track.isPlaying = false
            track.lastPausedAtMs = now
        }
        track.lastClockMs = now
        publish(track, lastTimingConfig())
    }

    @Synchronized
    fun exportCheckpoint(): ActiveTrackCheckpoint? {
        val track = current ?: return null
        return ActiveTrackCheckpoint(
            packageName = track.packageName,
            appName = track.appName,
            rawArtist = track.rawArtist,
            rawTrack = track.rawTrack,
            rawAlbum = track.rawAlbum,
            rawAlbumArtist = track.rawAlbumArtist,
            artist = track.artist,
            track = track.track,
            album = track.album,
            albumArtist = track.albumArtist,
            durationMs = track.durationMs,
            activePlayMs = track.activePlayMs,
            startedAtEpochSec = track.startedAtEpochSec,
            maxObservedPositionMs = track.maxObservedPositionMs,
            lastPositionMs = track.lastPositionMs,
            nowPlayingSent = track.nowPlayingSent,
            scrobbled = track.scrobbled,
            committedScrobbleId = track.committedScrobbleId,
            nowPlayingMsid = track.nowPlayingMsid,
            skipped = track.skipped,
            privateOverride = track.privateOverride,
            savedAtMs = clockMs(),
        )
    }

    @Synchronized
    fun restoreCheckpoint(checkpoint: ActiveTrackCheckpoint, nowMs: Long = clockMs()): Boolean {
        if (current != null) return false
        if (nowMs - checkpoint.savedAtMs > CHECKPOINT_MAX_AGE_MS || checkpoint.savedAtMs > nowMs + 60_000L) {
            return false
        }
        val identityKey = "${checkpoint.packageName}::${checkpoint.rawArtist.lowercase()}::${checkpoint.rawTrack.lowercase()}::${checkpoint.durationMs}"
        val restored = InternalTrack(
            identityKey = identityKey,
            packageName = checkpoint.packageName,
            appName = checkpoint.appName,
            rawArtist = checkpoint.rawArtist,
            rawTrack = checkpoint.rawTrack,
            rawAlbum = checkpoint.rawAlbum,
            rawAlbumArtist = checkpoint.rawAlbumArtist,
            artist = checkpoint.artist,
            track = checkpoint.track,
            album = checkpoint.album,
            albumArtist = checkpoint.albumArtist,
            durationMs = checkpoint.durationMs,
            recordingMbid = null,
            releaseMbid = null,
            trackMbid = null,
            artistMbids = emptyList(),
            isrc = null,
            originUrl = null,
            isPlaying = false,
            lastClockMs = nowMs,
            activePlayMs = checkpoint.activePlayMs,
            startedAtEpochSec = checkpoint.startedAtEpochSec,
            maxObservedPositionMs = checkpoint.maxObservedPositionMs,
            lastPositionMs = checkpoint.lastPositionMs,
            nowPlayingSent = checkpoint.nowPlayingSent,
            scrobbled = checkpoint.scrobbled,
            committedScrobbleId = checkpoint.committedScrobbleId,
            nowPlayingMsid = checkpoint.nowPlayingMsid,
            skipped = checkpoint.skipped,
            blockedByRule = false,
            blockAction = null,
            privateOverride = checkpoint.privateOverride,
            lastPausedAtMs = nowMs,
        )
        current = restored
        publish(restored, lastTimingConfig())
        return true
    }

    @Synchronized
    fun markNowPlayingMsid(artist: String, trackName: String, msid: String) {
        val track = current ?: return
        if (track.artist == artist && track.track == trackName) {
            track.nowPlayingMsid = msid
            publish(track, lastTimingConfig())
        }
    }

    @Synchronized
    fun markCommittedScrobbleId(
        listenedAtEpochSec: Long,
        sourcePackage: String,
        scrobbleId: String,
    ) {
        val track = current ?: return
        if (!track.scrobbled) return
        if (track.startedAtEpochSec == listenedAtEpochSec && track.packageName == sourcePackage) {
            track.committedScrobbleId = scrobbleId
            publish(track, lastTimingConfig())
        }
    }

    private fun lastTimingConfig(): TrackerConfig = TrackerConfig(
        thresholdPercent = lastThresholdPercent,
        minDurationSeconds = lastMinDurationSeconds,
        maxDelaySeconds = lastMaxDelaySeconds,
    )

    @Synchronized
    fun reset() {
        current = null
        _activeState.value = null
    }

    private fun applyBlocklistEvaluation(
        track: InternalTrack,
        entries: List<BlocklistEntryEntity>,
        regexRules: List<RegexTagRuleEntity>,
        simpleRules: List<SimpleTagRuleEntity>,
    ) {
        if (track.lastEvaluatedBlocklist === entries &&
            track.lastEvaluatedRegexRules === regexRules &&
            track.lastEvaluatedMetadataVersion == track.metadataVersion
        ) {
            return
        }
        if (track.lastEvaluatedRegexRules !== regexRules) {
            val reEvaluated = TagRuleEngine.applyPipelineWithTrace(
                artist = track.rawArtist,
                track = track.rawTrack,
                album = track.rawAlbum,
                albumArtist = track.rawAlbumArtist,
                packageName = track.packageName,
                cleanYouTubeTags = false,
                cleanSpotifySmartShuffle = false,
                regexRules = regexRules,
                simpleRules = simpleRules,
            )
            track.regexBlockAction = reEvaluated.blockMatch?.action
            track.lastEvaluatedRegexRules = regexRules
        }
        val regexAction = track.regexBlockAction
        if (regexAction != null) {
            track.lastEvaluatedBlocklist = entries
            track.lastEvaluatedMetadataVersion = track.metadataVersion
            track.blockedByRule = true
            track.blockAction = regexAction
            if (!track.scrobbled) {
                track.skipped = true
            }
            return
        }
        val match = blocklistMatcher(
            track.artist,
            track.track,
            track.album,
            track.albumArtist,
            track.packageName,
            entries,
            track.rawArtist,
            track.rawTrack,
            track.rawAlbum,
            track.rawAlbumArtist,
        )
        track.lastEvaluatedBlocklist = entries
        track.lastEvaluatedMetadataVersion = track.metadataVersion
        if (match != null) {
            track.blockedByRule = true
            track.blockAction = match.action
            if (!track.scrobbled) {
                track.skipped = true
            }
        } else if (track.blockedByRule) {
            track.blockedByRule = false
            track.blockAction = null
            if (!track.scrobbled) {
                track.skipped = false
            }
        }
    }

    private fun accumulateDelta(track: InternalTrack, nowMs: Long, paused: Boolean) {
        if (!paused && track.isPlaying && nowMs > track.lastClockMs) {
            val maxReasonableDelta = if (track.durationMs > 0L) track.durationMs else FALLBACK_DURATION_MS
            val delta = (nowMs - track.lastClockMs).coerceAtMost(maxReasonableDelta)
            track.activePlayMs += delta
        }
        track.lastClockMs = nowMs
    }

    private fun minDurationMs(config: TrackerConfig): Long =
        config.minDurationSeconds.coerceIn(MIN_DURATION_MIN_SECONDS, MIN_DURATION_MAX_SECONDS) * 1_000L

    private fun maxDelayMs(config: TrackerConfig): Long =
        config.maxDelaySeconds.coerceIn(MAX_DELAY_MIN_SECONDS, MAX_DELAY_MAX_SECONDS) * 1_000L

    private fun isTooShort(durationMs: Long, config: TrackerConfig): Boolean =
        durationMs in 1L until minDurationMs(config)

    private fun computeTargetMs(durationMs: Long, config: TrackerConfig): Long {
        val minDurMs = minDurationMs(config)
        val maxDelMs = maxDelayMs(config)
        val floorMs = minOf(minDurMs, MIN_THRESHOLD_MS, maxDelMs)
        if (durationMs in 1L until minDurMs) return Long.MAX_VALUE
        val pct = config.thresholdPercent.coerceIn(30, 90)
        return if (durationMs >= minDurMs) {
            minOf((durationMs * pct) / 100L, maxDelMs).coerceAtLeast(floorMs)
        } else {
            UNKNOWN_DURATION_THRESHOLD_MS.coerceIn(floorMs, maxDelMs)
        }
    }

    private fun maybeSendNowPlaying(
        track: InternalTrack,
        config: TrackerConfig,
        out: MutableList<TrackerEffect>,
    ) {
        if (config.paused || track.skipped || track.nowPlayingSent) return
        if (isTooShort(track.durationMs, config) || !track.isPlaying) return
        if (track.activePlayMs < NOW_PLAYING_DEBOUNCE_MS) return

        track.nowPlayingSent = true
        val visOverride = if (track.privateOverride || config.privateSession) "followers" else null
        out += TrackerEffect.SendNowPlaying(
            artist = track.artist,
            track = track.track,
            album = track.album,
            durationMs = track.durationMs.takeIf { it > 0L },
            visibilityOverride = visOverride,
            albumArtist = track.albumArtist.takeIf { it.isNotBlank() },
            mediaPlayer = track.appName.takeIf { it.isNotBlank() },
            recordingMbid = track.recordingMbid,
            releaseMbid = track.releaseMbid,
            trackMbid = track.trackMbid,
            artistMbids = track.artistMbids,
            isrc = track.isrc,
            originUrl = track.originUrl,
        )
    }

    private fun maybeCommit(
        track: InternalTrack,
        config: TrackerConfig,
        out: MutableList<TrackerEffect>,
    ) {
        if (config.paused || track.skipped || track.scrobbled) return
        if (isTooShort(track.durationMs, config)) return
        val targetMs = computeTargetMs(track.durationMs, config)
        if (track.activePlayMs >= targetMs) {
            track.scrobbled = true
            val visOverride = if (track.privateOverride || config.privateSession) "followers" else null
            out += TrackerEffect.CommitScrobble(
                artist = track.artist,
                track = track.track,
                album = track.album,
                durationMs = track.durationMs.takeIf { it > 0L },
                listenedAtEpochSec = track.startedAtEpochSec,
                visibilityOverride = visOverride,
                sourcePackage = track.packageName,
                albumArtist = track.albumArtist.takeIf { it.isNotBlank() },
                mediaPlayer = track.appName.takeIf { it.isNotBlank() },
                recordingMbid = track.recordingMbid,
                releaseMbid = track.releaseMbid,
                trackMbid = track.trackMbid,
                artistMbids = track.artistMbids,
                isrc = track.isrc,
                originUrl = track.originUrl,
                fetchAlbum = track.fetchAlbum,
            )
        }
    }

    private fun publish(track: InternalTrack, config: TrackerConfig) {
        val tooShort = isTooShort(track.durationMs, config)
        val target = if (tooShort) 0L else computeTargetMs(track.durationMs, config)
        _activeState.value = ActiveTrackUiState(
            packageName = track.packageName,
            appName = track.appName,
            artist = track.artist,
            track = track.track,
            album = track.album,
            rawArtist = track.rawArtist,
            rawTrack = track.rawTrack,
            rawAlbum = track.rawAlbum,
            isPlaying = track.isPlaying && !config.paused,
            activePlayMs = track.activePlayMs,
            targetScrobbleMs = target,
            durationMs = track.durationMs,
            tooShort = tooShort,
            scrobbled = track.scrobbled,
            committedScrobbleId = track.committedScrobbleId,
            nowPlayingMsid = track.nowPlayingMsid,
            skipped = track.skipped,
            privateOverride = track.privateOverride || config.privateSession,
            albumArtist = track.albumArtist,
            rawAlbumArtist = track.rawAlbumArtist,
            blockedByRule = track.blockedByRule,
            blockAction = track.blockAction,
            startedAtEpochSec = track.startedAtEpochSec,
        )
    }

    companion object {
        const val DEFAULT_MIN_DURATION_SECONDS = 30
        const val MIN_DURATION_MIN_SECONDS = 10
        const val MIN_DURATION_MAX_SECONDS = 120
        const val DEFAULT_MAX_DELAY_SECONDS = 240
        const val MAX_DELAY_MIN_SECONDS = 30
        const val MAX_DELAY_MAX_SECONDS = 480
        const val MIN_SCROBBLE_DURATION_MS = 30_000L
        const val MIN_THRESHOLD_MS = 30_000L
        const val MAX_THRESHOLD_MS = 240_000L
        const val UNKNOWN_DURATION_THRESHOLD_MS = 120_000L
        const val FALLBACK_DURATION_MS = 300_000L
        const val NOW_PLAYING_DEBOUNCE_MS = 2_000L
        const val REPEAT_START_WINDOW_MS = 10_000L
        const val REPEAT_JUMP_MIN_MS = 15_000L
        const val REPEAT_MIN_PRIOR_POS_MS = 30_000L
        const val CHECKPOINT_MAX_AGE_MS = 15 * 60 * 1_000L
    }
}
