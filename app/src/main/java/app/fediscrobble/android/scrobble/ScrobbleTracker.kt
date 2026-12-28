package app.fediscrobble.android.scrobble

import app.fediscrobble.android.data.local.RegexTagRuleEntity
import app.fediscrobble.android.data.local.SimpleTagRuleEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class MediaSnapshot(
    val packageName: String,
    val appName: String,
    val artist: String,
    val track: String,
    val album: String,
    val durationMs: Long,
)

data class TrackerConfig(
    val paused: Boolean = false,
    val privateSession: Boolean = false,
    val thresholdPercent: Int = 50,
    val cleanYouTubeTags: Boolean = true,
    val simpleRules: List<SimpleTagRuleEntity> = emptyList(),
    val regexRules: List<RegexTagRuleEntity> = emptyList(),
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
    val skipped: Boolean,
    val privateOverride: Boolean,
)

sealed interface TrackerEffect {
    data class SendNowPlaying(
        val artist: String,
        val track: String,
        val album: String,
        val durationMs: Long?,
        val visibilityOverride: String?,
    ) : TrackerEffect

    data class CommitScrobble(
        val artist: String,
        val track: String,
        val album: String,
        val durationMs: Long?,
        val listenedAtEpochSec: Long,
        val visibilityOverride: String?,
        val sourcePackage: String,
    ) : TrackerEffect
}

class ScrobbleTracker(
    private val clockMs: () -> Long = System::currentTimeMillis,
) {
    private data class InternalTrack(
        val identityKey: String,
        val packageName: String,
        val appName: String,
        val rawArtist: String,
        val rawTrack: String,
        val rawAlbum: String,
        var artist: String,
        var track: String,
        var album: String,
        val durationMs: Long,
        var isPlaying: Boolean,
        var lastClockMs: Long,
        var activePlayMs: Long,
        var startedAtEpochSec: Long,
        var maxObservedPositionMs: Long,
        var lastPositionMs: Long,
        var nowPlayingSent: Boolean,
        var scrobbled: Boolean,
        var committedScrobbleId: String?,
        var skipped: Boolean,
        var privateOverride: Boolean,
    )

    private val _activeState = MutableStateFlow<ActiveTrackUiState?>(null)
    val activeState: StateFlow<ActiveTrackUiState?> = _activeState.asStateFlow()

    private var current: InternalTrack? = null
    private var lastThresholdPercent: Int = 50

    @Synchronized
    fun updatePlayback(
        snapshot: MediaSnapshot?,
        isPlaying: Boolean,
        positionMs: Long,
        config: TrackerConfig,
    ): List<TrackerEffect> {
        lastThresholdPercent = config.thresholdPercent.coerceIn(30, 90)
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

        val baseCleaned = MediaMetadataCleaner.clean(
            artist = snapshot.artist,
            track = snapshot.track,
            album = snapshot.album,
            cleanYouTubeTags = config.cleanYouTubeTags,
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
            val restarted = existing.scrobbled &&
                !existing.skipped &&
                positionMs in 0L..REPEAT_START_WINDOW_MS &&
                existing.lastPositionMs - positionMs >= REPEAT_JUMP_MIN_MS &&
                existing.maxObservedPositionMs >= REPEAT_MIN_PRIOR_POS_MS

            if (restarted) {
                val reapplied = TagRuleEngine.applyPipeline(
                    artist = snapshot.artist,
                    track = snapshot.track,
                    album = snapshot.album,
                    packageName = snapshot.packageName,
                    cleanYouTubeTags = config.cleanYouTubeTags,
                    regexRules = config.regexRules,
                    simpleRules = config.simpleRules,
                )
                existing.artist = reapplied.artist
                existing.track = reapplied.track
                existing.album = reapplied.album
                existing.activePlayMs = 0L
                existing.startedAtEpochSec = now / 1000L
                existing.maxObservedPositionMs = positionMs
                existing.nowPlayingSent = false
                existing.scrobbled = false
                existing.committedScrobbleId = null
                existing.skipped = false
                existing.privateOverride = config.privateSession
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

        val transformed = TagRuleEngine.applyPipeline(
            artist = snapshot.artist,
            track = snapshot.track,
            album = snapshot.album,
            packageName = snapshot.packageName,
            cleanYouTubeTags = config.cleanYouTubeTags,
            regexRules = config.regexRules,
            simpleRules = config.simpleRules,
        )

        val next = InternalTrack(
            identityKey = identityKey,
            packageName = snapshot.packageName,
            appName = snapshot.appName,
            rawArtist = baseCleaned.artist,
            rawTrack = baseCleaned.track,
            rawAlbum = baseCleaned.album,
            artist = transformed.artist,
            track = transformed.track,
            album = transformed.album,
            durationMs = snapshot.durationMs.coerceAtLeast(0L),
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
            privateOverride = config.privateSession,
        )
        current = next
        maybeSendNowPlaying(next, config, effects)
        publish(next, config)
        return effects
    }

    @Synchronized
    fun tick(config: TrackerConfig): List<TrackerEffect> {
        lastThresholdPercent = config.thresholdPercent.coerceIn(30, 90)
        val track = current ?: return emptyList()
        val now = clockMs()
        val effects = mutableListOf<TrackerEffect>()

        accumulateDelta(track, now, config.paused)
        track.lastClockMs = now
        if (config.privateSession) {
            track.privateOverride = true
        }

        maybeSendNowPlaying(track, config, effects)
        maybeCommit(track, config, effects)
        publish(track, config)
        return effects
    }

    @Synchronized
    fun skipCurrent() {
        val track = current ?: return
        track.skipped = true
        publish(track, TrackerConfig(thresholdPercent = lastThresholdPercent))
    }

    @Synchronized
    fun editCurrent(artist: String, trackName: String, album: String) {
        val track = current ?: return
        val cleaned = MediaMetadataCleaner.clean(
            artist = artist,
            track = trackName,
            album = album,
            cleanYouTubeTags = false,
        )
        if (cleaned.artist.isBlank() || cleaned.track.isBlank()) return
        track.artist = cleaned.artist
        track.track = cleaned.track
        track.album = cleaned.album
        publish(track, TrackerConfig(thresholdPercent = lastThresholdPercent))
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
            publish(track, TrackerConfig(thresholdPercent = lastThresholdPercent))
        }
    }

    @Synchronized
    fun reset() {
        current = null
        _activeState.value = null
    }

    private fun accumulateDelta(track: InternalTrack, nowMs: Long, paused: Boolean) {
        if (!paused && track.isPlaying && nowMs > track.lastClockMs) {
            val maxReasonableDelta = if (track.durationMs > 0L) track.durationMs else FALLBACK_DURATION_MS
            val delta = (nowMs - track.lastClockMs).coerceAtMost(maxReasonableDelta)
            track.activePlayMs += delta
        }
        track.lastClockMs = nowMs
    }

    private fun computeTargetMs(durationMs: Long, thresholdPercent: Int): Long {
        if (durationMs in 1L until MIN_SCROBBLE_DURATION_MS) return Long.MAX_VALUE
        val pct = thresholdPercent.coerceIn(30, 90)
        return if (durationMs >= MIN_SCROBBLE_DURATION_MS) {
            minOf((durationMs * pct) / 100L, MAX_THRESHOLD_MS).coerceAtLeast(MIN_THRESHOLD_MS)
        } else {
            UNKNOWN_DURATION_THRESHOLD_MS
        }
    }

    private fun maybeSendNowPlaying(
        track: InternalTrack,
        config: TrackerConfig,
        out: MutableList<TrackerEffect>,
    ) {
        if (config.paused || track.skipped || track.nowPlayingSent) return
        val tooShort = track.durationMs in 1L until MIN_SCROBBLE_DURATION_MS
        if (tooShort || !track.isPlaying) return
        if (track.activePlayMs < NOW_PLAYING_DEBOUNCE_MS) return

        track.nowPlayingSent = true
        val visOverride = if (track.privateOverride || config.privateSession) "followers" else null
        out += TrackerEffect.SendNowPlaying(
            artist = track.artist,
            track = track.track,
            album = track.album,
            durationMs = track.durationMs.takeIf { it > 0L },
            visibilityOverride = visOverride,
        )
    }

    private fun maybeCommit(
        track: InternalTrack,
        config: TrackerConfig,
        out: MutableList<TrackerEffect>,
    ) {
        if (config.paused || track.skipped || track.scrobbled) return
        if (track.durationMs in 1L until MIN_SCROBBLE_DURATION_MS) return
        val targetMs = computeTargetMs(track.durationMs, config.thresholdPercent)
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
            )
        }
    }

    private fun publish(track: InternalTrack, config: TrackerConfig) {
        val tooShort = track.durationMs in 1L until MIN_SCROBBLE_DURATION_MS
        val target = if (tooShort) 0L else computeTargetMs(track.durationMs, config.thresholdPercent)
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
            skipped = track.skipped,
            privateOverride = track.privateOverride || config.privateSession,
        )
    }

    companion object {
        const val MIN_SCROBBLE_DURATION_MS = 30_000L
        const val MIN_THRESHOLD_MS = 30_000L
        const val MAX_THRESHOLD_MS = 240_000L
        const val UNKNOWN_DURATION_THRESHOLD_MS = 120_000L
        const val FALLBACK_DURATION_MS = 300_000L
        const val NOW_PLAYING_DEBOUNCE_MS = 2_000L
        const val REPEAT_START_WINDOW_MS = 10_000L
        const val REPEAT_JUMP_MIN_MS = 15_000L
        const val REPEAT_MIN_PRIOR_POS_MS = 30_000L
    }
}
