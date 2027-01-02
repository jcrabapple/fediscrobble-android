package app.fediscrobble.android.scrobble

import app.fediscrobble.android.BuildConfig
import app.fediscrobble.android.data.AppSettings
import app.fediscrobble.android.data.local.AlbumCacheDao
import app.fediscrobble.android.data.local.AlbumCacheEntity
import app.fediscrobble.android.data.local.CachedSpinDao
import app.fediscrobble.android.data.local.CachedSpinEntity
import app.fediscrobble.android.data.local.LocalScrobbleLogDao
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

sealed interface AlbumLookupResult {
    data class Found(
        val album: String,
        val albumArtist: String = "",
        val releaseMbid: String? = null,
        val source: String,
    ) : AlbumLookupResult

    data object NotFound : AlbumLookupResult
}

class AlbumLookupService(
    private val albumCacheDao: AlbumCacheDao,
    private val localScrobbleLogDao: LocalScrobbleLogDao,
    private val cachedSpinDao: CachedSpinDao,
    private val clientProvider: () -> OkHttpClient,
    private val musicBrainzBaseUrl: String = DEFAULT_MUSICBRAINZ_BASE_URL,
    private val itunesBaseUrl: String = DEFAULT_ITUNES_BASE_URL,
    private val userAgent: String = DEFAULT_USER_AGENT,
    private val clockMs: () -> Long = System::currentTimeMillis,
    private val delayFn: suspend (Long) -> Unit = { delay(it) },
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val mbRateLimitMutex = Mutex()
    private var lastMbRequestMs: Long = Long.MIN_VALUE

    suspend fun seedFromAlbum(
        artist: String,
        track: String,
        album: String,
        albumArtist: String = "",
        releaseMbid: String? = null,
        source: String = AlbumCacheEntity.SOURCE_LOCAL_SESSION,
    ) {
        val cleanAlbum = album.trim()
        val normArtist = TagRuleEngine.normalizeKeyPart(artist)
        val normTrack = TagRuleEngine.normalizeKeyPart(track)
        if (cleanAlbum.isEmpty() || normArtist.isEmpty() || normTrack.isEmpty()) return
        val now = clockMs()
        albumCacheDao.upsert(
            AlbumCacheEntity(
                normalizedArtist = normArtist,
                normalizedTrack = normTrack,
                album = cleanAlbum,
                albumArtist = albumArtist.trim(),
                releaseMbid = releaseMbid?.trim()?.takeIf { it.isNotEmpty() },
                hit = true,
                source = source,
                updatedAtMs = now,
                expiresAtMs = now + POSITIVE_TTL_MS,
            )
        )
    }

    suspend fun seedFromSpins(spins: List<CachedSpinEntity>) {
        if (spins.isEmpty()) return
        val now = clockMs()
        val entries = LinkedHashMap<Pair<String, String>, AlbumCacheEntity>()
        for (spin in spins) {
            val cleanAlbum = spin.album?.trim().orEmpty()
            if (cleanAlbum.isEmpty()) continue
            val normArtist = TagRuleEngine.normalizeKeyPart(spin.artist)
            val normTrack = TagRuleEngine.normalizeKeyPart(spin.track)
            if (normArtist.isEmpty() || normTrack.isEmpty()) continue
            val key = normArtist to normTrack
            if (key !in entries) {
                entries[key] = AlbumCacheEntity(
                    normalizedArtist = normArtist,
                    normalizedTrack = normTrack,
                    album = cleanAlbum,
                    albumArtist = spin.albumArtist?.trim().orEmpty(),
                    releaseMbid = null,
                    hit = true,
                    source = AlbumCacheEntity.SOURCE_SYNCED_SPIN,
                    updatedAtMs = now,
                    expiresAtMs = now + POSITIVE_TTL_MS,
                )
            }
        }
        if (entries.isNotEmpty()) {
            albumCacheDao.upsertAll(entries.values.toList())
        }
    }

    suspend fun resolveMissingAlbum(
        artist: String,
        track: String,
        sourceMode: String,
    ): AlbumLookupResult {
        val normArtist = TagRuleEngine.normalizeKeyPart(artist)
        val normTrack = TagRuleEngine.normalizeKeyPart(track)
        if (normArtist.isEmpty() || normTrack.isEmpty()) return AlbumLookupResult.NotFound

        val now = clockMs()
        val cached = albumCacheDao.get(normArtist, normTrack)
        var skipMusicBrainzFromNegativeCache = false
        if (cached != null && cached.expiresAtMs > now) {
            if (cached.hit && cached.album.isNotBlank()) {
                return AlbumLookupResult.Found(
                    album = cached.album,
                    albumArtist = cached.albumArtist,
                    releaseMbid = cached.releaseMbid,
                    source = cached.source,
                )
            }
            if (!cached.hit) {
                val canUpgradeToItunes = cached.source == AlbumCacheEntity.SOURCE_MISS_MUSICBRAINZ &&
                    sourceMode == AppSettings.ALBUM_SOURCE_MUSICBRAINZ_ITUNES
                if (!canUpgradeToItunes) {
                    return AlbumLookupResult.NotFound
                }
                skipMusicBrainzFromNegativeCache = true
            }
        }

        // Tier 1b: Check local scrobble log and cached spins before any network call
        val fromLocalHistory = findInLocalHistory(normArtist, normTrack)
        if (fromLocalHistory != null) {
            albumCacheDao.upsert(
                AlbumCacheEntity(
                    normalizedArtist = normArtist,
                    normalizedTrack = normTrack,
                    album = fromLocalHistory.album,
                    albumArtist = fromLocalHistory.albumArtist,
                    releaseMbid = fromLocalHistory.releaseMbid,
                    hit = true,
                    source = fromLocalHistory.source,
                    updatedAtMs = now,
                    expiresAtMs = now + POSITIVE_TTL_MS,
                )
            )
            return fromLocalHistory
        }

        if (sourceMode == AppSettings.ALBUM_SOURCE_LOCAL_ONLY) {
            return AlbumLookupResult.NotFound
        }

        // Tier 2: MusicBrainz recording search (rate-limited <= 1 req/s)
        if (!skipMusicBrainzFromNegativeCache) {
            val mbResult = queryMusicBrainzSafe(artist = artist.trim(), track = track.trim())
            if (mbResult != null) {
                val hitNow = clockMs()
                albumCacheDao.upsert(
                    AlbumCacheEntity(
                        normalizedArtist = normArtist,
                        normalizedTrack = normTrack,
                        album = mbResult.album,
                        albumArtist = mbResult.albumArtist,
                        releaseMbid = mbResult.releaseMbid,
                        hit = true,
                        source = AlbumCacheEntity.SOURCE_MUSICBRAINZ,
                        updatedAtMs = hitNow,
                        expiresAtMs = hitNow + POSITIVE_TTL_MS,
                    )
                )
                return mbResult
            }
        }

        // Tier 3: Optional iTunes Search API fallback
        if (sourceMode == AppSettings.ALBUM_SOURCE_MUSICBRAINZ_ITUNES) {
            val itunesResult = queryItunesSafe(artist = artist.trim(), track = track.trim())
            if (itunesResult != null) {
                val hitNow = clockMs()
                albumCacheDao.upsert(
                    AlbumCacheEntity(
                        normalizedArtist = normArtist,
                        normalizedTrack = normTrack,
                        album = itunesResult.album,
                        albumArtist = itunesResult.albumArtist,
                        releaseMbid = null,
                        hit = true,
                        source = AlbumCacheEntity.SOURCE_ITUNES,
                        updatedAtMs = hitNow,
                        expiresAtMs = hitNow + POSITIVE_TTL_MS,
                    )
                )
                return itunesResult
            }
        }

        // Cache negative miss for 7 days so subsequent syncs skip redundant network traffic
        val missNow = clockMs()
        val missSource = if (sourceMode == AppSettings.ALBUM_SOURCE_MUSICBRAINZ_ITUNES) {
            AlbumCacheEntity.SOURCE_MISS_ALL
        } else {
            AlbumCacheEntity.SOURCE_MISS_MUSICBRAINZ
        }
        albumCacheDao.upsert(
            AlbumCacheEntity(
                normalizedArtist = normArtist,
                normalizedTrack = normTrack,
                album = "",
                albumArtist = "",
                releaseMbid = null,
                hit = false,
                source = missSource,
                updatedAtMs = missNow,
                expiresAtMs = missNow + NEGATIVE_TTL_MS,
            )
        )
        return AlbumLookupResult.NotFound
    }

    private suspend fun findInLocalHistory(
        normArtist: String,
        normTrack: String,
    ): AlbumLookupResult.Found? {
        val logEntry = localScrobbleLogDao.findLatestWithAlbum(normArtist, normTrack)
        if (logEntry != null && logEntry.album.isNotBlank()) {
            return AlbumLookupResult.Found(
                album = logEntry.album.trim(),
                albumArtist = logEntry.albumArtist.trim(),
                releaseMbid = logEntry.releaseMbid?.takeIf { it.isNotBlank() },
                source = AlbumCacheEntity.SOURCE_LOCAL_LOG,
            )
        }
        val spins = cachedSpinDao.listAllOnce()
        val matchedSpin = spins.firstOrNull { spin ->
            !spin.album.isNullOrBlank() &&
                TagRuleEngine.normalizeKeyPart(spin.artist) == normArtist &&
                TagRuleEngine.normalizeKeyPart(spin.track) == normTrack
        }
        if (matchedSpin != null) {
            return AlbumLookupResult.Found(
                album = matchedSpin.album!!.trim(),
                albumArtist = matchedSpin.albumArtist?.trim().orEmpty(),
                releaseMbid = null,
                source = AlbumCacheEntity.SOURCE_SYNCED_SPIN,
            )
        }
        return null
    }

    private suspend fun queryMusicBrainzSafe(
        artist: String,
        track: String,
    ): AlbumLookupResult.Found? {
        return try {
            awaitMusicBrainzRateLimit()
            val base = musicBrainzBaseUrl.trimEnd('/').toHttpUrlOrNull() ?: return null
            val query = """recording:"${escapeLucenePhrase(track)}" AND artist:"${escapeLucenePhrase(artist)}""""
            val url = base.newBuilder()
                .addPathSegments("ws/2/recording/")
                .addQueryParameter("query", query)
                .addQueryParameter("fmt", "json")
                .addQueryParameter("limit", "5")
                .build()
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", userAgent)
                .header("Accept", "application/json")
                .get()
                .build()
            val body = executeRequest(request) ?: return null
            parseMusicBrainzResponse(body, artist)
        } catch (err: CancellationException) {
            throw err
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun queryItunesSafe(
        artist: String,
        track: String,
    ): AlbumLookupResult.Found? {
        return try {
            val base = itunesBaseUrl.trimEnd('/').toHttpUrlOrNull() ?: return null
            val url = base.newBuilder()
                .addPathSegments("search")
                .addQueryParameter("term", "$artist $track")
                .addQueryParameter("entity", "song")
                .addQueryParameter("limit", "5")
                .build()
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .get()
                .build()
            val body = executeRequest(request) ?: return null
            parseItunesResponse(body, artist, track)
        } catch (err: CancellationException) {
            throw err
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun awaitMusicBrainzRateLimit() {
        mbRateLimitMutex.withLock {
            val now = clockMs()
            if (lastMbRequestMs != Long.MIN_VALUE) {
                val elapsed = now - lastMbRequestMs
                if (elapsed in 0L until MUSICBRAINZ_MIN_INTERVAL_MS) {
                    delayFn(MUSICBRAINZ_MIN_INTERVAL_MS - elapsed)
                }
            }
            lastMbRequestMs = clockMs()
        }
    }

    private suspend fun executeRequest(request: Request): String? = withContext(Dispatchers.IO) {
        val lookupClient = clientProvider().newBuilder()
            .connectTimeout(LOOKUP_CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(LOOKUP_READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .callTimeout(LOOKUP_CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()
        lookupClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@withContext null
            response.body?.string()
        }
    }

    internal fun parseMusicBrainzResponse(rawJson: String, fallbackArtist: String): AlbumLookupResult.Found? {
        val root = runCatching { json.parseToJsonElement(rawJson).jsonObject }.getOrNull() ?: return null
        val recordings = root["recordings"]?.jsonArray ?: return null
        for (recElement in recordings) {
            val rec = recElement as? JsonObject ?: continue
            val score = rec["score"]?.jsonPrimitive?.intOrNull ?: 100
            if (score < 70) continue
            val releases = rec["releases"] as? JsonArray ?: continue
            val bestRelease = selectBestMusicBrainzRelease(releases) ?: continue
            val albumTitle = bestRelease["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (albumTitle.isEmpty()) continue
            val releaseMbid = bestRelease["id"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            val albumArtist = extractArtistCredit(bestRelease["artist-credit"] as? JsonArray)
                .ifBlank { extractArtistCredit(rec["artist-credit"] as? JsonArray) }
                .ifBlank { fallbackArtist }
            return AlbumLookupResult.Found(
                album = albumTitle,
                albumArtist = albumArtist,
                releaseMbid = releaseMbid,
                source = AlbumCacheEntity.SOURCE_MUSICBRAINZ,
            )
        }
        return null
    }

    private fun selectBestMusicBrainzRelease(releases: JsonArray): JsonObject? {
        var best: JsonObject? = null
        var bestRank = Int.MIN_VALUE
        for (relEl in releases) {
            val rel = relEl as? JsonObject ?: continue
            val title = rel["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (title.isEmpty()) continue
            var rank = 0
            val status = rel["status"]?.jsonPrimitive?.contentOrNull
            if (status.equals("Official", ignoreCase = true)) rank += 10
            val rg = rel["release-group"] as? JsonObject
            val primaryType = rg?.get("primary-type")?.jsonPrimitive?.contentOrNull
            if (primaryType.equals("Album", ignoreCase = true)) rank += 20
            else if (primaryType.equals("EP", ignoreCase = true)) rank += 10
            val secondaryTypes = rg?.get("secondary-types") as? JsonArray
            if (secondaryTypes == null || secondaryTypes.isEmpty()) rank += 5
            if (rank > bestRank) {
                bestRank = rank
                best = rel
            }
        }
        return best
    }

    private fun extractArtistCredit(credits: JsonArray?): String {
        if (credits == null || credits.isEmpty()) return ""
        val sb = StringBuilder()
        for (item in credits) {
            val obj = item as? JsonObject ?: continue
            val name = obj["name"]?.jsonPrimitive?.contentOrNull
                ?: (obj["artist"] as? JsonObject)?.get("name")?.jsonPrimitive?.contentOrNull
                ?: continue
            sb.append(name)
            val joinPhrase = obj["joinphrase"]?.jsonPrimitive?.contentOrNull
            if (!joinPhrase.isNullOrEmpty()) {
                sb.append(joinPhrase)
            }
        }
        return sb.toString().trim()
    }

    internal fun parseItunesResponse(
        rawJson: String,
        artist: String,
        track: String,
    ): AlbumLookupResult.Found? {
        val root = runCatching { json.parseToJsonElement(rawJson).jsonObject }.getOrNull() ?: return null
        val results = root["results"]?.jsonArray ?: return null
        val normArtist = TagRuleEngine.normalizeKeyPart(artist)
        val normTrack = TagRuleEngine.normalizeKeyPart(track)

        for (el in results) {
            val item = el as? JsonObject ?: continue
            val collection = item["collectionName"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (collection.isEmpty()) continue
            val resultArtist = item["artistName"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val resultTrack = item["trackName"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val normResultArtist = TagRuleEngine.normalizeKeyPart(resultArtist)
            val normResultTrack = TagRuleEngine.normalizeKeyPart(resultTrack)
            val artistMatches = normResultArtist.isNotEmpty() &&
                (normResultArtist.contains(normArtist) || normArtist.contains(normResultArtist))
            val trackMatches = normResultTrack.isNotEmpty() &&
                (normResultTrack.contains(normTrack) || normTrack.contains(normResultTrack))
            if (artistMatches && trackMatches) {
                return AlbumLookupResult.Found(
                    album = collection,
                    albumArtist = resultArtist.ifBlank { artist },
                    releaseMbid = null,
                    source = AlbumCacheEntity.SOURCE_ITUNES,
                )
            }
        }
        return null
    }

    companion object {
        const val DEFAULT_MUSICBRAINZ_BASE_URL = "https://musicbrainz.org"
        const val DEFAULT_ITUNES_BASE_URL = "https://itunes.apple.com"
        val DEFAULT_USER_AGENT = "FediScrobble-Android/${BuildConfig.VERSION_NAME} (https://fediscrobble.app)"
        const val POSITIVE_TTL_MS = 90L * 24L * 60L * 60L * 1000L
        const val NEGATIVE_TTL_MS = 7L * 24L * 60L * 60L * 1000L
        const val MUSICBRAINZ_MIN_INTERVAL_MS = 1_000L
        private const val LOOKUP_CONNECT_TIMEOUT_SECONDS = 5L
        private const val LOOKUP_READ_TIMEOUT_SECONDS = 8L
        private const val LOOKUP_CALL_TIMEOUT_SECONDS = 10L

        internal fun escapeLucenePhrase(input: String): String =
            input.replace("\\", "\\\\").replace("\"", "\\\"")
    }
}
