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
)

@Serializable
data class RegexTagRuleBackup(
    val name: String,
    val pattern: String,
    val replacement: String = "",
    @SerialName("apply_to_track") val applyToTrack: Boolean = true,
    @SerialName("apply_to_artist") val applyToArtist: Boolean = false,
    @SerialName("apply_to_album") val applyToAlbum: Boolean = false,
    @SerialName("case_sensitive") val caseSensitive: Boolean = false,
    @SerialName("package_filter") val packageFilter: String? = null,
    val enabled: Boolean = true,
    @SerialName("order_index") val orderIndex: Int = 0,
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
            simpleRules = simpleRules.map {
                SimpleTagRuleBackup(
                    origArtist = it.origArtist,
                    origTrack = it.origTrack,
                    origAlbum = it.origAlbum,
                    newArtist = it.newArtist,
                    newTrack = it.newTrack,
                    newAlbum = it.newAlbum,
                    enabled = it.enabled,
                )
            },
            regexRules = regexRules.sortedBy { it.orderIndex }.mapIndexed { idx, it ->
                RegexTagRuleBackup(
                    name = it.name,
                    pattern = it.pattern,
                    replacement = it.replacement,
                    applyToTrack = it.applyToTrack,
                    applyToArtist = it.applyToArtist,
                    applyToAlbum = it.applyToAlbum,
                    caseSensitive = it.caseSensitive,
                    packageFilter = it.packageFilter?.takeIf { pkg -> pkg.isNotBlank() },
                    enabled = it.enabled,
                    orderIndex = idx,
                )
            },
        )
        return json.encodeToString(TagRulesBackup.serializer(), backup)
    }

    fun importFromJson(rawJson: String, nowMs: Long = System.currentTimeMillis()): TagRulesImportResult {
        val backup = json.decodeFromString(TagRulesBackup.serializer(), rawJson)
        var skipped = 0

        val simple = mutableListOf<SimpleTagRuleEntity>()
        for (item in backup.simpleRules) {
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
            )
        }

        val regex = mutableListOf<RegexTagRuleEntity>()
        val orderedBackups = backup.regexRules.sortedBy { it.orderIndex }
        for (item in orderedBackups) {
            val validation = TagRuleEngine.validateRegexRule(
                pattern = item.pattern,
                replacement = item.replacement,
                caseSensitive = item.caseSensitive,
            )
            if (validation is RegexValidationResult.Invalid ||
                (!item.applyToTrack && !item.applyToArtist && !item.applyToAlbum)
            ) {
                skipped++
                continue
            }
            regex += RegexTagRuleEntity(
                name = item.name.trim().ifEmpty { item.pattern.take(40) },
                pattern = item.pattern,
                replacement = item.replacement,
                applyToTrack = item.applyToTrack,
                applyToArtist = item.applyToArtist,
                applyToAlbum = item.applyToAlbum,
                caseSensitive = item.caseSensitive,
                packageFilter = item.packageFilter?.trim()?.takeIf { it.isNotEmpty() },
                enabled = item.enabled,
                orderIndex = regex.size,
                updatedAtMs = nowMs,
            )
        }

        return TagRulesImportResult(
            simpleRules = simple,
            regexRules = regex,
            skippedInvalidCount = skipped,
        )
    }
}
