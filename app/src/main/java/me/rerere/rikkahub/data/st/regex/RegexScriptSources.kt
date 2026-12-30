package me.rerere.rikkahub.data.st.regex

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlin.uuid.Uuid
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.activeRegexPresetGroups
import me.rerere.rikkahub.data.datastore.globalRegexesOf
import me.rerere.rikkahub.data.datastore.regexGroupActive
import me.rerere.rikkahub.data.datastore.toRegexScript
import me.rerere.rikkahub.data.model.presetKey
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.AssistantAffectScope
import me.rerere.rikkahub.data.model.AssistantRegex
import me.rerere.rikkahub.data.model.RegexGroupSource
import me.rerere.rikkahub.data.model.replaceRegexes

// 合并全局 → 已启用预设内嵌 → 角色卡内嵌三源正则（对齐 ST getRegexScripts({allowedOnly:true})）
fun mergeActiveRegexScripts(
    settings: Settings,
    assistant: Assistant?,
    extraModeInjectionIds: Set<kotlin.uuid.Uuid> = emptySet(),
    global: List<RegexScript>? = null,
    conversationLorebookIds: Set<Uuid> = emptySet(),
): List<RegexScript> {
    val activeGroups = settings.activeRegexPresetGroups(assistant, extraModeInjectionIds, conversationLorebookIds)
    val presetScriptsByGroup = LinkedHashMap<String, List<RegexScript>>()
    for (group in activeGroups) {
        val folders = settings.regexGroups.filter { it.source == RegexGroupSource.PRESET && it.presetKey == group }
        val enabled = folders.filter { settings.regexGroupActive(it, activeGroups) }
        if (folders.isNotEmpty() && enabled.isEmpty()) continue
        val rawPreset = when (val el = settings.huadengSettings.tavernPresets[group]) {
            is JsonPrimitive -> el.contentOrNull
            is JsonObject -> el.toString()
            else -> null
        }
        val scripts = if (rawPreset.isNullOrBlank()) {
            emptyList()
        } else {
            // 只有未建组的旧预设才直接执行 JSON。已建组时，未配对的编辑规则由全局规则路径执行。
            val raw = parsePresetRegexScripts(rawPreset, group)
            if (folders.isEmpty()) raw else reconcileScripts(raw, enabled.flatMap { it.regexes }, keepUnmatched = false)
        }
        if (scripts.isNotEmpty()) {
            presetScriptsByGroup[group] = scripts
        }
    }
    val card = if (assistant?.regexesEnabled == true) {
        reconcileScripts(parseCardRegexScripts(cardExtensionsObject(assistant)), assistant.effectiveRegexes, keepUnmatched = true)
    } else emptyList()
    val globals = global ?: run {
        val mirrored = presetScriptsByGroup.values.flatten().editableIds()
        settings.globalRegexesOf(assistant, extraModeInjectionIds, conversationLorebookIds)
            .filterNot { it.id.toString() in mirrored }.map { it.toRegexScript() }
    }
    return mergeRegexScripts(
        global = globals,
        card = card,
        presetByGroup = presetScriptsByGroup,
    )
}

// 删除最后一个预设分组时同步移除内嵌正则，否则下次加载会被当作未建组的旧预设。
internal fun Settings.deleteRegexGroup(id: Uuid): Settings {
    val target = regexGroups.firstOrNull { it.id == id } ?: return this
    val remaining = copy(regexGroups = regexGroups.filterNot { it.id == id })
    if (target.source != RegexGroupSource.PRESET) return remaining
    val key = target.presetKey
    if (remaining.regexGroups.any { it.source == RegexGroupSource.PRESET && it.presetKey == key }) return remaining

    val presets = huadengSettings.tavernPresets
    val original = presets[key] ?: return remaining
    val root = when (original) {
        is JsonObject -> original
        is JsonPrimitive -> runCatching { Json.parseToJsonElement(original.content) as? JsonObject }.getOrNull()
        else -> null
    } ?: return remaining
    val extensions = root["extensions"] as? JsonObject ?: return remaining
    if ("regex_scripts" !in extensions && "regexScripts" !in extensions) return remaining
    val cleaned = JsonObject(root + ("extensions" to JsonObject(extensions - "regex_scripts" - "regexScripts")))
    val updated = if (original is JsonPrimitive) JsonPrimitive(cleaned.toString()) else cleaned
    return remaining.copy(huadengSettings = huadengSettings.copy(tavernPresets = presets + (key to updated)))
}

// 外部脚本 ID 不参与本地 UUID 去重，避免误删其他来源恰好同 ID 的规则。
private const val EDITABLE_PREFIX = "editable:"

internal fun List<RegexScript>.editableIds(): Set<String> = mapNotNullTo(hashSetOf()) {
    if (it.id.startsWith(EDITABLE_PREFIX)) it.id.removePrefix(EDITABLE_PREFIX) else null
}

// 导入器为编辑副本重新分配 UUID。仅在同一来源内逐条配对，保留手动追加的同名规则。
private fun reconcileScripts(
    raw: List<RegexScript>, editable: List<AssistantRegex>, keepUnmatched: Boolean,
): List<RegexScript> {
    if (editable.isEmpty()) return if (keepUnmatched) raw else emptyList()
    val available = editable.toMutableList()
    return raw.mapNotNull { script ->
        val rule = available.firstOrNull {
            it.name == script.scriptName && it.findRegex == script.findRegex && it.replaceString == script.replaceString
        } ?: available.singleOrNull {
            script.scriptName.isNotBlank() && it.name == script.scriptName && it.findRegex == script.findRegex
        } ?: return@mapNotNull script.takeIf { keepUnmatched }
        available.remove(rule)
        val placements = script.placement.filterNot { it == RegexPlacement.USER_INPUT || it == RegexPlacement.AI_OUTPUT }.toMutableList()
        // 普通用户规则已由 ChatService 的旧引擎写入消息。这里只补显示、提示词及 ST 专有位置。
        if (AssistantAffectScope.USER in rule.affectingScope && (rule.visualOnly || rule.promptOnly)) {
            placements.add(RegexPlacement.USER_INPUT)
        }
        if (AssistantAffectScope.ASSISTANT in rule.affectingScope) placements.add(RegexPlacement.AI_OUTPUT)
        script.copy(
            id = "$EDITABLE_PREFIX${rule.id}", disabled = !rule.enabled, replaceString = rule.replaceString,
            placement = placements, markdownOnly = rule.visualOnly, promptOnly = rule.promptOnly,
            minDepth = if (rule.minDepth == (script.minDepth ?: 0)) script.minDepth else rule.minDepth.takeIf { it > 0 },
            maxDepth = if (rule.maxDepth == (script.maxDepth ?: 0)) script.maxDepth else rule.maxDepth.takeIf { it > 0 },
        )
    }
}

/** 原生气泡和 Web 使用相同的显示规则；普通用户规则已写入消息。 */
internal fun String.renderRegexText(
    assistant: Assistant?, scripts: List<RegexScript>, scope: AssistantAffectScope,
    placement: Int, depth: Int?, substitute: (String) -> String = { it },
): String {
    val active = scripts.filter { script ->
        (scope != AssistantAffectScope.USER || script.markdownOnly) &&
            (assistant?.regexesEnabled != false || script.usesNativeDepth || script.sourcePresetGroup != null)
    }
    val mirrored = active.filter { it.sourcePresetGroup == null }.editableIds()
    val manual = assistant?.effectiveRegexes.orEmpty().filter { rule ->
        (scope != AssistantAffectScope.USER || rule.visualOnly) && rule.id.toString() !in mirrored
    }
    val text = replaceRegexes(manual, scope, visual = true, depth = depth?.plus(1) ?: 0)
    return RegexScriptEngine.getRegexedString(substitute(text), active, placement, isMarkdown = true, depth = depth, substitute = substitute)
}

// 全局 → 预设 → 角色卡，按来源标记隔离去重
fun mergeRegexScripts(
    global: List<RegexScript>,
    card: List<RegexScript>?,
    preset: List<RegexScript> = emptyList(),
    presetByGroup: Map<String, List<RegexScript>> = emptyMap(),
): List<RegexScript> {
    val cardList = card.orEmpty()
    if (cardList.isEmpty() && preset.isEmpty() && presetByGroup.isEmpty()) return global
    val seenKeys = HashSet<String>(global.size + preset.size + cardList.size)
    return buildList(global.size + preset.size + cardList.size) {
        for (script in global) {
            if (seenKeys.add(dedupKey("global", script))) {
                add(script)
            }
        }
        if (presetByGroup.isNotEmpty()) {
            for ((group, scripts) in presetByGroup) {
                val tag = "preset:$group"
                for (script in scripts) {
                    if (seenKeys.add(dedupKey(tag, script))) {
                        add(script)
                    }
                }
            }
        } else {
            for (script in preset) {
                if (seenKeys.add(dedupKey("preset", script))) {
                    add(script)
                }
            }
        }
        for (script in cardList) {
            if (seenKeys.add(dedupKey("card", script))) {
                add(script)
            }
        }
    }
}

private fun dedupKey(sourceTag: String, script: RegexScript): String {
    val normalizedId = script.id.trim()
    return if (normalizedId.isNotEmpty()) {
        "$sourceTag#id:$normalizedId#${script.findRegex.hashCode()}#${script.replaceString.hashCode()}"
    } else {
        "$sourceTag#sig:${script.scriptName}#${script.findRegex}#${script.replaceString}#${script.placement.joinToString(",")}"
    }
}

// 角色卡内嵌正则：从 tavernData.extensionsRaw 的 regex_scripts 解析
fun cardExtensionsObject(assistant: Assistant?): JsonObject? {
    val raw = assistant?.tavernData?.extensionsRaw
    if (raw.isNullOrBlank()) return null
    return runCatching { Json.parseToJsonElement(raw) as? JsonObject }.getOrNull()
}

// 预设内嵌正则：解析后打上 sourcePresetGroup 标记
fun parsePresetRegexScripts(rawPreset: String, group: String): List<RegexScript> {
    val root = runCatching {
        (Json.parseToJsonElement(rawPreset) as? JsonObject)
            ?.get("extensions") as? JsonObject
    }.getOrNull() ?: return emptyList()
    return parseCardRegexScripts(root)
        .map { it.copy(sourcePresetGroup = group) }
}

// 宽容解析角色卡 data.extensions.regex_scripts（id 数字、placement 单值、布尔 0/1 等历史形态）
fun parseCardRegexScripts(extensionsObj: JsonObject?): List<RegexScript> {
    val raw = extensionsObj?.get("regex_scripts")
        ?: extensionsObj?.get("regexScripts")
        ?: return emptyList()
    val arr = raw as? JsonArray ?: return emptyList()
    return arr.mapNotNull { parseRegexScript(it) }
        .map { if (it.id.isBlank()) it.copy(id = Uuid.random().toString()) else it }
        .filter { it.findRegex.isNotEmpty() }
}

// 单条内嵌正则的宽容解析；解析失败返回 null
internal fun parseRegexScript(element: JsonElement): RegexScript? {
    val obj = element as? JsonObject ?: return null

    fun raw(key: String, alt: String? = null): JsonElement? = obj[key] ?: alt?.let { obj[it] }

    fun primitive(key: String, alt: String? = null): JsonPrimitive? = raw(key, alt) as? JsonPrimitive

    fun stringOf(key: String, alt: String? = null, default: String = ""): String =
        primitive(key, alt)?.contentOrNull ?: default

    fun intOf(key: String, alt: String? = null): Int? {
        val text = primitive(key, alt)?.contentOrNull?.trim() ?: return null
        if (text.isEmpty()) return null
        return text.toIntOrNull() ?: text.toDoubleOrNull()?.toInt()
    }

    fun intOrBoolOf(key: String, alt: String? = null): Int? {
        intOf(key, alt)?.let { return it }
        return when (primitive(key, alt)?.contentOrNull?.trim()?.lowercase()) {
            "true" -> 1
            "false" -> 0
            else -> null
        }
    }

    fun boolOf(key: String, alt: String? = null, default: Boolean = false): Boolean {
        val text = primitive(key, alt)?.contentOrNull?.trim()?.lowercase() ?: return default
        return text == "true" || text == "1" || text == "yes" || text == "on"
    }

    fun intListOf(key: String): List<Int> = when (val el = obj[key]) {
        is JsonArray -> el.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.toIntOrNull() }
        is JsonPrimitive -> listOfNotNull(el.contentOrNull?.trim()?.toIntOrNull())
        else -> emptyList()
    }

    fun stringListOf(key: String, alt: String? = null): List<String> = when (val el = raw(key, alt)) {
        is JsonArray -> el.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        is JsonPrimitive -> listOfNotNull(el.contentOrNull?.takeIf { it.isNotEmpty() })
        else -> emptyList()
    }

    val disabled = when {
        primitive("disabled") != null -> boolOf("disabled")
        primitive("enabled") != null -> !boolOf("enabled", default = true)
        else -> false
    }

    return RegexScript(
        id = stringOf("id"),
        scriptName = stringOf("scriptName", "script_name", "name"),
        findRegex = stringOf("findRegex", "find_regex"),
        replaceString = stringOf("replaceString", "replace_string"),
        trimStrings = stringListOf("trimStrings", "trim_strings"),
        placement = intListOf("placement"),
        disabled = disabled,
        markdownOnly = boolOf("markdownOnly", "markdown_only"),
        promptOnly = boolOf("promptOnly", "prompt_only"),
        runOnEdit = boolOf("runOnEdit", "run_on_edit"),
        substituteRegex = intOrBoolOf("substituteRegex", "substitute_regex") ?: 0,
        minDepth = intOf("minDepth", "min_depth"),
        maxDepth = intOf("maxDepth", "max_depth"),
    )
}
