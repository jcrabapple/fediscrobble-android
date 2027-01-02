package app.fediscrobble.android.scrobble

import app.fediscrobble.android.data.local.RegexTagRuleEntity
import app.fediscrobble.android.data.local.SimpleTagRuleEntity
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class TagRulesBackup(
    val version: Int = 1,
    @SerialName("simple_rules") val simpleRules: List<SimpleTagRuleBackup> = emptyList(),
    @SerialName("regex_rules") val regexRules: List<RegexTagRuleBackup> = emptyList(),
)

@Serializable
data class SimpleTagRuleBackup(
    @SerialName("orig_artist") val origArtist: String,
    @SerialName("orig_track") val origTrack: String,
    @SerialName("orig_album") val origAlbum: String = "",
    @SerialName("new_artist") val newArtist: String,
    @SerialName("new_track") val newTrack: String,
    @SerialName("new_album") val newAlbum: String = "",
    val enabled: Boolean = true,
    @SerialName("remote_rule_id") val remoteRuleId: String? = null,
)

@Serializable
data class RegexTagRuleBackup(
    val name: String,
    val pattern: String,
    val replacement: String = "",
    @SerialName("apply_to_track") val applyToTrack: Boolean = true,
    @SerialName("apply_to_artist") val applyToArtist: Boolean = false,
    @SerialName("apply_to_album") val applyToAlbum: Boolean = false,
    @SerialName("apply_to_album_artist") val applyToAlbumArtist: Boolean = false,
    @SerialName("extract_mode") val extractMode: Boolean = false,
    @SerialName("extract_source_field") val extractSourceField: String = TagRuleEngine.SOURCE_TRACK,
    @SerialName("case_sensitive") val caseSensitive: Boolean = false,
    @SerialName("package_filter") val packageFilter: String? = null,
    val enabled: Boolean = true,
    @SerialName("order_index") val orderIndex: Int = 0,
    @SerialName("remote_rule_id") val remoteRuleId: String? = null,
    @SerialName("block_action") val blockAction: String? = null,
    @SerialName("fetch_album") val fetchAlbum: Boolean = false,
)

data class TagRulesImportResult(
    val simpleRules: List<SimpleTagRuleEntity>,
    val regexRules: List<RegexTagRuleEntity>,
    val skippedInvalidCount: Int,
)

object TagRulesCodec {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun exportToJson(
        simpleRules: List<SimpleTagRuleEntity>,
        regexRules: List<RegexTagRuleEntity>,
    ): String {
        val backup = TagRulesBackup(
            version = 1,
            simpleRules = simpleRules.map { it.toBackup() },
            regexRules = regexRules.sortedBy { it.orderIndex }.mapIndexed { idx, it -> it.toBackup(idx) },
        )
        return json.encodeToString(TagRulesBackup.serializer(), backup)
    }

    fun SimpleTagRuleEntity.toBackup(): SimpleTagRuleBackup = SimpleTagRuleBackup(
        origArtist = origArtist,
        origTrack = origTrack,
        origAlbum = origAlbum,
        newArtist = newArtist,
        newTrack = newTrack,
        newAlbum = newAlbum,
        enabled = enabled,
        remoteRuleId = remoteRuleId,
    )

    fun RegexTagRuleEntity.toBackup(indexOverride: Int = orderIndex): RegexTagRuleBackup = RegexTagRuleBackup(
        name = name,
        pattern = pattern,
        replacement = replacement,
        applyToTrack = applyToTrack,
        applyToArtist = applyToArtist,
        applyToAlbum = applyToAlbum,
        applyToAlbumArtist = applyToAlbumArtist,
        extractMode = extractMode,
        extractSourceField = extractSourceField,
        caseSensitive = caseSensitive,
        packageFilter = packageFilter?.takeIf { pkg -> pkg.isNotBlank() },
        enabled = enabled,
        orderIndex = indexOverride,
        remoteRuleId = remoteRuleId,
        blockAction = TagRuleEngine.normalizeBlockAction(blockAction),
        fetchAlbum = TagRuleEngine.normalizeBlockAction(blockAction) == null && fetchAlbum,
    )

    fun importFromJson(rawJson: String, nowMs: Long = System.currentTimeMillis()): TagRulesImportResult {
        val backup = json.decodeFromString(TagRulesBackup.serializer(), rawJson)
        return sanitizeBackupRules(backup.simpleRules, backup.regexRules, nowMs)
    }

    fun sanitizeBackupRules(
        simpleBackups: List<SimpleTagRuleBackup>,
        regexBackups: List<RegexTagRuleBackup>,
        nowMs: Long = System.currentTimeMillis(),
    ): TagRulesImportResult {
        var skipped = 0

        val simple = mutableListOf<SimpleTagRuleEntity>()
        for (item in simpleBackups) {
            val origArtist = item.origArtist.trim()
            val origTrack = item.origTrack.trim()
            val origAlbum = item.origAlbum.trim()
            val newArtist = item.newArtist.trim()
            val newTrack = item.newTrack.trim()
            val newAlbum = item.newAlbum.trim()
            if (origArtist.isEmpty() || origTrack.isEmpty() || newArtist.isEmpty() || newTrack.isEmpty()) {
                skipped++
                continue
            }
            if (origArtist.length > TagRuleEngine.MAX_FIELD_LENGTH ||
                origTrack.length > TagRuleEngine.MAX_FIELD_LENGTH ||
                origAlbum.length > TagRuleEngine.MAX_FIELD_LENGTH ||
                newArtist.length > TagRuleEngine.MAX_FIELD_LENGTH ||
                newTrack.length > TagRuleEngine.MAX_FIELD_LENGTH ||
                newAlbum.length > TagRuleEngine.MAX_FIELD_LENGTH
            ) {
                skipped++
                continue
            }
            simple += SimpleTagRuleEntity(
                origArtistNormalized = TagRuleEngine.normalizeKeyPart(origArtist),
                origTrackNormalized = TagRuleEngine.normalizeKeyPart(origTrack),
                origAlbumNormalized = TagRuleEngine.normalizeKeyPart(origAlbum),
                origArtist = origArtist,
                origTrack = origTrack,
                origAlbum = origAlbum,
                newArtist = newArtist,
                newTrack = newTrack,
                newAlbum = newAlbum,
                enabled = item.enabled,
                updatedAtMs = nowMs,
                remoteRuleId = item.remoteRuleId?.takeIf { it.isNotBlank() },
            )
        }

        val regex = mutableListOf<RegexTagRuleEntity>()
        val orderedBackups = regexBackups.sortedBy { it.orderIndex }
        for (item in orderedBackups) {
            val sourceField = item.extractSourceField.takeIf { it in TagRuleEngine.VALID_EXTRACT_SOURCES }
                ?: TagRuleEngine.SOURCE_TRACK
            val normalizedBlockAction = TagRuleEngine.normalizeBlockAction(item.blockAction)
            val isBlockRule = normalizedBlockAction != null
            val effectiveExtractMode = !isBlockRule && item.extractMode
            val validation = TagRuleEngine.validateRegexRule(
                pattern = item.pattern,
                replacement = if (isBlockRule) "" else item.replacement,
                caseSensitive = item.caseSensitive,
                extractMode = effectiveExtractMode,
                extractSourceField = sourceField,
                blockAction = item.blockAction,
            )
            if (validation is RegexValidationResult.Invalid ||
                (!effectiveExtractMode && !item.applyToTrack && !item.applyToArtist && !item.applyToAlbum && !item.applyToAlbumArtist)
            ) {
                skipped++
                continue
            }
            regex += RegexTagRuleEntity(
                name = item.name.trim().ifEmpty { item.pattern.take(40) },
                pattern = item.pattern,
                replacement = if (isBlockRule) "" else item.replacement,
                applyToTrack = item.applyToTrack,
                applyToArtist = item.applyToArtist,
                applyToAlbum = item.applyToAlbum,
                applyToAlbumArtist = item.applyToAlbumArtist,
                extractMode = effectiveExtractMode,
                extractSourceField = sourceField,
                caseSensitive = item.caseSensitive,
                packageFilter = item.packageFilter?.trim()?.takeIf { it.isNotEmpty() },
                enabled = item.enabled,
                orderIndex = regex.size,
                updatedAtMs = nowMs,
                remoteRuleId = item.remoteRuleId?.takeIf { it.isNotBlank() },
                blockAction = normalizedBlockAction,
                fetchAlbum = !isBlockRule && item.fetchAlbum,
            )
        }

        return TagRulesImportResult(
            simpleRules = simple,
            regexRules = regex,
            skippedInvalidCount = skipped,
        )
    }
}
