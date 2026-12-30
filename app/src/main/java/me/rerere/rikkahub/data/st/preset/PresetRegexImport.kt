package me.rerere.rikkahub.data.st.preset

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.model.AssistantRegex
import me.rerere.rikkahub.data.model.RegexGroup
import me.rerere.rikkahub.data.model.RegexGroupSource
import me.rerere.rikkahub.data.model.presetKey

internal data class PresetRegexImport(val raw: JsonArray, val rules: List<AssistantRegex>)

/** 单文件和归档导入共用。未提供正则时保留旧规则及其 ST 元数据。 */
internal fun Settings.withPresetRegexImport(
    key: String,
    update: PresetRegexImport?,
    incomingPreset: JsonObject? = null,
): Settings {
    if (update == null && incomingPreset == null) return this
    val groups = if (update == null) regexGroups else {
        fun RegexGroup.matches() = source == RegexGroupSource.PRESET && presetKey == key
        val first = regexGroups.indexOfFirst { it.matches() }
        when {
            // 旧数据可能有多个同键分组，显式清空时不能留下仍可执行的副本。
            update.raw.isEmpty() -> regexGroups.map { if (it.matches()) it.copy(regexes = emptyList()) else it }
            first >= 0 -> regexGroups.mapIndexed { i, group -> if (i == first) group.copy(regexes = update.rules) else group }
            else -> regexGroups + RegexGroup(
                name = key, presetGroup = key, source = RegexGroupSource.PRESET, enabled = false, regexes = update.rules,
            )
        }
    }

    // 旧预设没有可编辑分组时，运行时会直接使用原始 JSON。同步字段，避免旧规则重新生效。
    val presets = huadengSettings.tavernPresets
    val original = presets[key]
    val previous = when (original) {
        is JsonObject -> original
        is JsonPrimitive -> runCatching { Json.parseToJsonElement(original.content) as? JsonObject }.getOrNull()
        else -> null
    }
    val next = when {
        update != null -> incomingPreset ?: previous?.withRegexScripts(update.raw)
        incomingPreset == null -> null
        else -> {
            val ext = previous?.get("extensions") as? JsonObject
            val scripts = ext?.get("regex_scripts") ?: ext?.get("regexScripts")
            if (scripts is JsonArray) incomingPreset.withRegexScripts(scripts) else incomingPreset
        }
    } ?: return copy(regexGroups = groups)
    val stored = if (incomingPreset == null && original is JsonPrimitive) JsonPrimitive(next.toString()) else next
    return copy(regexGroups = groups, huadengSettings = huadengSettings.copy(tavernPresets = presets + (key to stored)))
}

private fun JsonObject.withRegexScripts(scripts: JsonArray): JsonObject {
    val ext = when (val value = this["extensions"]) {
        null -> if (scripts.isEmpty()) return this else JsonObject(emptyMap())
        is JsonObject -> value
        else -> return this
    }
    val fields = ext - "regexScripts" + ("regex_scripts" to scripts)
    return JsonObject(this + ("extensions" to JsonObject(fields)))
}
