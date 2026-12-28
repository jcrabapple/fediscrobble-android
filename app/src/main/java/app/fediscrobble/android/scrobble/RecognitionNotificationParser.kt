package app.fediscrobble.android.scrobble

import android.app.Notification
import android.service.notification.StatusBarNotification

data class RecognitionAppSpec(
    val packageName: String,
    val displayName: String,
    val note: String? = null,
)

data class RecognizedTrack(
    val packageName: String,
    val appName: String,
    val artist: String,
    val track: String,
    val album: String = "",
    val detectedAtMs: Long,
)

object RecognitionCatalog {
    const val PKG_SHAZAM = "com.shazam.android"
    const val PKG_SHAZAM_ENCORE = "com.shazam.encore.android"
    const val PKG_AUDILE = "com.mrsep.musicrecognizer"
    const val PKG_AMBIENT_MUSIC_MOD = "com.kieronquinn.app.ambientmusicmod"
    const val PKG_PIXEL_NOW_PLAYING = "com.google.android.as"

    val SUPPORTED_APPS: List<RecognitionAppSpec> = listOf(
        RecognitionAppSpec(
            packageName = PKG_SHAZAM,
            displayName = "Shazam",
        ),
        RecognitionAppSpec(
            packageName = PKG_SHAZAM_ENCORE,
            displayName = "Shazam Encore",
        ),
        RecognitionAppSpec(
            packageName = PKG_AUDILE,
            displayName = "Audile",
            note = "FOSS music recognition",
        ),
        RecognitionAppSpec(
            packageName = PKG_AMBIENT_MUSIC_MOD,
            displayName = "Ambient Music Mod",
        ),
        RecognitionAppSpec(
            packageName = PKG_PIXEL_NOW_PLAYING,
            displayName = "Pixel Now Playing",
            note = "Best-effort notification scrobbling only; lockscreen-only history requires root/Xposed and is unsupported.",
        ),
    )

    val PACKAGE_NAMES: Set<String> = SUPPORTED_APPS.map { it.packageName }.toSet()

    fun displayNameFor(packageName: String): String =
        SUPPORTED_APPS.firstOrNull { it.packageName == packageName }?.displayName ?: packageName
}

class RecognitionDeduplicator(
    private val clockMs: () -> Long = System::currentTimeMillis,
) {
    private val recentByKey = LinkedHashMap<String, Long>()

    @Synchronized
    fun shouldAccept(
        artist: String,
        track: String,
        cooldownMinutes: Int,
        nowMs: Long = clockMs(),
    ): Boolean {
        val normArtist = TagRuleEngine.normalizeKeyPart(artist)
        val normTrack = TagRuleEngine.normalizeKeyPart(track)
        if (normArtist.isEmpty() || normTrack.isEmpty()) return false

        val cooldownMs = cooldownMinutes.coerceIn(5, 120) * 60_000L
        val key = "$normArtist::$normTrack"

        // Prune expired entries
        val iter = recentByKey.entries.iterator()
        while (iter.hasNext()) {
            val entry = iter.next()
            if (nowMs - entry.value >= cooldownMs) {
                iter.remove()
            }
        }

        val lastSeen = recentByKey[key]
        if (lastSeen != null && nowMs - lastSeen < cooldownMs) {
            return false
        }
        recentByKey[key] = nowMs
        return true
    }

    @Synchronized
    fun clear() {
        recentByKey.clear()
    }
}

object RecognitionNotificationParser {
    private val BY_SEPARATOR_RE = Regex("""^(.+?)\s+by\s+(.+)$""", RegexOption.IGNORE_CASE)
    private val DASH_SEPARATOR_RE = Regex("""^(.+?)\s+[-—–•·]\s+(.+)$""")
    private val LEADING_BY_RE = Regex("""^by\s+""", RegexOption.IGNORE_CASE)

    private val STATUS_PROMPT_FRAGMENTS = listOf(
        "listening",
        "recognizing",
        "searching for music",
        "tap to shazam",
        "auto shazam",
        "no match",
        "couldn't recognize",
        "could not recognize",
        "now playing history",
        "recording",
        "identifying",
    )

    fun parseStatusBarNotification(sbn: StatusBarNotification?): RecognizedTrack? {
        if (sbn == null) return null
        val pkg = sbn.packageName ?: return null
        if (pkg !in RecognitionCatalog.PACKAGE_NAMES) return null

        val notification = sbn.notification ?: return null
        val extras = notification.extras ?: return null
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
        val isOngoing = (notification.flags and Notification.FLAG_ONGOING_EVENT) != 0
        val hasProgress = extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0) > 0

        return parseFields(
            packageName = pkg,
            title = title,
            text = text,
            subText = subText,
            bigText = bigText,
            isOngoing = isOngoing,
            hasProgress = hasProgress,
            postTimeMs = sbn.postTime,
        )
    }

    fun parseFields(
        packageName: String,
        title: String?,
        text: String?,
        subText: String? = null,
        bigText: String? = null,
        isOngoing: Boolean = false,
        hasProgress: Boolean = false,
        postTimeMs: Long = System.currentTimeMillis(),
    ): RecognizedTrack? {
        if (packageName !in RecognitionCatalog.PACKAGE_NAMES) return null
        if (hasProgress) return null
        // Shazam Auto Shazam / Audile active listening notifications are ongoing status prompts,
        // whereas Ambient Music Mod / Pixel Now Playing sometimes post recognized songs in ongoing
        // ambient notifications when music is detected — so only reject ongoing if it's a status prompt.
        val rawTitle = title?.trim().orEmpty()
        val rawText = (text ?: bigText)?.trim().orEmpty()
        if (rawTitle.isEmpty()) return null

        val combinedLower = "$rawTitle $rawText ${subText.orEmpty()}".lowercase()
        if (STATUS_PROMPT_FRAGMENTS.any { it in combinedLower }) {
            return null
        }

        // Ignore generic service/history headers when there's no secondary text or separator
        if (isOngoing && packageName != RecognitionCatalog.PKG_AMBIENT_MUSIC_MOD &&
            packageName != RecognitionCatalog.PKG_PIXEL_NOW_PLAYING
        ) {
            return null
        }

        val appName = RecognitionCatalog.displayNameFor(packageName)

        return when (packageName) {
            RecognitionCatalog.PKG_SHAZAM, RecognitionCatalog.PKG_SHAZAM_ENCORE ->
                parseShazam(packageName, appName, rawTitle, rawText, postTimeMs)
            RecognitionCatalog.PKG_AUDILE ->
                parseAudile(packageName, appName, rawTitle, rawText, postTimeMs)
            RecognitionCatalog.PKG_AMBIENT_MUSIC_MOD, RecognitionCatalog.PKG_PIXEL_NOW_PLAYING ->
                parseAmbientOrNowPlaying(packageName, appName, rawTitle, rawText, postTimeMs)
            else -> null
        }
    }

    private fun parseShazam(
        pkg: String,
        appName: String,
        title: String,
        text: String,
        postTimeMs: Long,
    ): RecognizedTrack? {
        // Common Shazam notification: title = "Track", text = "Artist" or "by Artist" or "Artist • Album"
        if (text.isNotEmpty()) {
            val cleanedText = LEADING_BY_RE.replace(text, "").trim()
            val dashParts = DASH_SEPARATOR_RE.matchEntire(cleanedText)
            val artist = if (dashParts != null && "•" in cleanedText) {
                dashParts.groupValues[1].trim()
            } else {
                cleanedText.substringBefore(" • ").trim()
            }
            val album = if (" • " in cleanedText) cleanedText.substringAfter(" • ").trim() else ""
            if (artist.isNotBlank() && title.isNotBlank()) {
                return RecognizedTrack(
                    packageName = pkg,
                    appName = appName,
                    artist = artist.take(TagRuleEngine.MAX_FIELD_LENGTH),
                    track = title.take(TagRuleEngine.MAX_FIELD_LENGTH),
                    album = album.take(TagRuleEngine.MAX_FIELD_LENGTH),
                    detectedAtMs = postTimeMs,
                )
            }
        }
        val byMatch = BY_SEPARATOR_RE.matchEntire(title)
        if (byMatch != null) {
            return RecognizedTrack(
                packageName = pkg,
                appName = appName,
                artist = byMatch.groupValues[2].trim().take(TagRuleEngine.MAX_FIELD_LENGTH),
                track = byMatch.groupValues[1].trim().take(TagRuleEngine.MAX_FIELD_LENGTH),
                detectedAtMs = postTimeMs,
            )
        }
        return null
    }

    private fun parseAudile(
        pkg: String,
        appName: String,
        title: String,
        text: String,
        postTimeMs: Long,
    ): RecognizedTrack? {
        if (text.isNotEmpty()) {
            val cleanArtist = LEADING_BY_RE.replace(text, "").substringBefore(" • ").trim()
            val album = if (" • " in text) text.substringAfter(" • ").trim() else ""
            if (cleanArtist.isNotBlank() && title.isNotBlank()) {
                return RecognizedTrack(
                    packageName = pkg,
                    appName = appName,
                    artist = cleanArtist.take(TagRuleEngine.MAX_FIELD_LENGTH),
                    track = title.take(TagRuleEngine.MAX_FIELD_LENGTH),
                    album = album.take(TagRuleEngine.MAX_FIELD_LENGTH),
                    detectedAtMs = postTimeMs,
                )
            }
        }
        val dash = DASH_SEPARATOR_RE.matchEntire(title)
        if (dash != null) {
            return RecognizedTrack(
                packageName = pkg,
                appName = appName,
                artist = dash.groupValues[1].trim().take(TagRuleEngine.MAX_FIELD_LENGTH),
                track = dash.groupValues[2].trim().take(TagRuleEngine.MAX_FIELD_LENGTH),
                detectedAtMs = postTimeMs,
            )
        }
        return null
    }

    private fun parseAmbientOrNowPlaying(
        pkg: String,
        appName: String,
        title: String,
        text: String,
        postTimeMs: Long,
    ): RecognizedTrack? {
        // Format 1: title = "Track by Artist"
        val byMatch = BY_SEPARATOR_RE.matchEntire(title)
        if (byMatch != null) {
            val track = byMatch.groupValues[1].trim()
            val artist = byMatch.groupValues[2].trim()
            if (track.isNotBlank() && artist.isNotBlank()) {
                return RecognizedTrack(
                    packageName = pkg,
                    appName = appName,
                    artist = artist.take(TagRuleEngine.MAX_FIELD_LENGTH),
                    track = track.take(TagRuleEngine.MAX_FIELD_LENGTH),
                    detectedAtMs = postTimeMs,
                )
            }
        }

        // Format 2: title = "Track", text = "Artist" or "by Artist" (ignore generic prompt text)
        if (text.isNotEmpty() &&
            !text.equals("Tap to see song history", ignoreCase = true) &&
            !text.equals("Song history", ignoreCase = true)
        ) {
            val artist = LEADING_BY_RE.replace(text, "").substringBefore(" • ").trim()
            if (artist.isNotBlank() && title.isNotBlank()) {
                return RecognizedTrack(
                    packageName = pkg,
                    appName = appName,
                    artist = artist.take(TagRuleEngine.MAX_FIELD_LENGTH),
                    track = title.take(TagRuleEngine.MAX_FIELD_LENGTH),
                    detectedAtMs = postTimeMs,
                )
            }
        }

        // Format 3: title = "Track — Artist" or "Track · Artist"
        val dash = DASH_SEPARATOR_RE.matchEntire(title)
        if (dash != null) {
            return RecognizedTrack(
                packageName = pkg,
                appName = appName,
                artist = dash.groupValues[2].trim().take(TagRuleEngine.MAX_FIELD_LENGTH),
                track = dash.groupValues[1].trim().take(TagRuleEngine.MAX_FIELD_LENGTH),
                detectedAtMs = postTimeMs,
            )
        }

        return null
    }
}
