package me.rerere.rikkahub.data.st.import

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.Lorebook
import me.rerere.rikkahub.data.model.PromptInjection
import me.rerere.rikkahub.data.st.preset.PresetRegexImport
import me.rerere.rikkahub.data.st.preset.StCardParseCompat
import me.rerere.rikkahub.data.st.preset.parseStPresetBundleCompat
import me.rerere.rikkahub.data.st.preset.withPresetRegexImport

/** 参考 data.export.PresetImportBundle 的最小等价物：宿主没有 presetScripts / unsupportedExtensions 落点。 */
internal data class PresetImportBundle(
    val presetGroup: String,
    val injections: List<PromptInjection.ModeInjection>,
    val rawPreset: JsonObject?,
    val regexScripts: PresetRegexImport?,
)

/** 一次性解析预设文件：注入 + 原始 JSON + 内嵌正则（宿主无 Settings.regexScripts，正则改走 PRESET 分组）。 */
internal fun importPresetBundleFromString(json: String, fileName: String?): Result<PresetImportBundle> =
    runCatching {
        val parsed = parseStPresetBundleCompat(json, fileName)
            ?: error("Unsupported preset format")
        PresetImportBundle(
            presetGroup = parsed.name,
            injections = parsed.injections,
            rawPreset = parsed.rawPreset,
            regexScripts = parsed.regexScripts,
        )
    }

/** 原子合并：注入按名字复用旧 id，正则进同名 PRESET 分组，原始预设写回 tavernPresets。 */
internal fun applyPresetBundleToSettings(
    current: Settings,
    bundle: PresetImportBundle,
): Pair<Settings, Int> {
    val bundleNames = bundle.injections.map { it.name }.toSet()
    val oldEntries = current.modeInjections.filter { it.presetGroup == bundle.presetGroup && it.name in bundleNames }
    val oldIdByName = oldEntries.associate { it.name to it.id }
    val oldIds = oldEntries.map { it.id }.toSet()
    val reconciled = bundle.injections.map { injection ->
        val existingId = oldIdByName[injection.name]
        injection.copy(id = existingId ?: injection.id, presetGroup = bundle.presetGroup)
    }
    val newIds = reconciled.map { it.id }.toSet()
    val nextInjections = current.modeInjections.filterNot { it.id in oldIds } + reconciled
    val nextAssistants = if (oldIds.isEmpty()) {
        current.assistants
    } else {
        current.assistants.map { assistant ->
            if (assistant.modeInjectionIds.any { it in oldIds }) {
                assistant.copy(
                    modeInjectionIds = (assistant.modeInjectionIds - oldIds) + newIds,
                )
            } else {
                assistant
            }
        }
    }
    val next = current.copy(
        modeInjections = nextInjections,
        assistants = nextAssistants,
    ).withPresetRegexImport(bundle.presetGroup, bundle.regexScripts, bundle.rawPreset)
    return next to bundle.regexScripts?.rules.orEmpty().size
}

/** 参考 ui.pages.assistant.detail.parseCardFromUri 的薄包装：IO 线程读 Uri 后走纯解析。 */
internal suspend fun parseCardFromUri(
    context: Context,
    uri: Uri,
): Pair<Assistant, List<Lorebook>>? = withContext(Dispatchers.IO) {
    StCardParseCompat.parseCardFromUri(context, uri)
}
