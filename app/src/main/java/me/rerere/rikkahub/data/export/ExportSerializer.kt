package me.rerere.rikkahub.data.export

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.model.AssistantAffectScope
import me.rerere.rikkahub.data.model.AssistantRegex
import me.rerere.rikkahub.data.model.InjectionPosition
import me.rerere.rikkahub.data.model.Lorebook
import me.rerere.rikkahub.data.model.PromptInjection
import me.rerere.rikkahub.data.model.QuickMessage
import me.rerere.rikkahub.data.st.preset.PresetRegexImport
import me.rerere.rikkahub.data.st.preset.withPresetRegexImport
import me.rerere.rikkahub.ui.pages.assistant.detail.parseStandaloneWorldEntries
import me.rerere.rikkahub.utils.toLocalString
import java.time.LocalDateTime
import kotlin.uuid.Uuid
import me.rerere.rikkahub.utils.l10n

@Serializable
data class ExportData(
    val version: Int = 1,
    val type: String,
    val data: JsonElement
)

interface ExportSerializer<T> {
    val type: String

    fun export(data: T): ExportData
    fun import(context: Context, uri: Uri): Result<T>

    // 获取导出文件名
    fun getExportFileName(data: T): String = "${type}.json"

    // 便捷方法：直接导出为 JSON 字符串
    fun exportToJson(data: T, json: Json = DefaultJson): String {
        return json.encodeToString(ExportData.serializer(), export(data))
    }

    // 读取 URI 内容的便捷方法
    fun readUri(context: Context, uri: Uri): String {
        return context.contentResolver.openInputStream(uri)
            ?.bufferedReader()
            ?.use { it.readText() }
            ?: error("Failed to read file")
    }

    fun getUriFileName(context: Context, uri: Uri): String? {
        return context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIndex != -1) cursor.getString(nameIndex) else null
            } else null
        }
    }

    companion object {
        val DefaultJson = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            prettyPrint = false
        }
    }
}

object ModeInjectionSerializer : ExportSerializer<PromptInjection.ModeInjection> {
    override val type = "mode_injection"

    override fun getExportFileName(data: PromptInjection.ModeInjection): String {
        return "${data.name.ifEmpty { type }}.json"
    }

    override fun export(data: PromptInjection.ModeInjection): ExportData {
        return ExportData(
            type = type,
            data = ExportSerializer.DefaultJson.encodeToJsonElement(data)
        )
    }

    override fun import(context: Context, uri: Uri): Result<PromptInjection.ModeInjection> {
        return runCatching {
            val json = readUri(context, uri)
            // 首先尝试解析为自己的格式
            tryImportNative(json)
                ?: throw IllegalArgumentException("Unsupported format")
        }
    }

    private fun tryImportNative(json: String): PromptInjection.ModeInjection? {
        return runCatching {
            val exportData = ExportSerializer.DefaultJson.decodeFromString(
                ExportData.serializer(),
                json
            )
            if (exportData.type != type) return null
            ExportSerializer.DefaultJson
                .decodeFromJsonElement<PromptInjection.ModeInjection>(exportData.data)
                .copy(id = Uuid.random())
        }.getOrNull()
    }
}

internal class LorebookImport(private val book: Lorebook, private val regexes: PresetRegexImport?) {
    fun applyTo(settings: Settings): Settings {
        val next = book.presetGroup?.let { settings.withPresetRegexImport(it, regexes) } ?: settings
        return next.copy(lorebooks = next.lorebooks + book)
    }
}

object LorebookSerializer : ExportSerializer<Lorebook> {
    override val type = "lorebook"

    override fun getExportFileName(data: Lorebook): String {
        return "${data.name.ifEmpty { type }}.json"
    }

    override fun export(data: Lorebook): ExportData {
        return ExportData(
            type = type,
            data = ExportSerializer.DefaultJson.encodeToJsonElement(data)
        )
    }

    override fun import(context: Context, uri: Uri): Result<Lorebook> {
        return runCatching {
            importFromJson(readUri(context, uri), getUriFileName(context, uri)?.removeSuffix(".json"))
        }
    }

    internal fun importWithPresetRegexes(json: String, fileName: String?, fallbackName: String): LorebookImport {
        val text = json.removePrefix("\uFEFF")
        val book = importFromJson(text, fileName)
        val update = SillyTavernRegexImporter.parsePresetUpdate(Json.parseToJsonElement(text).jsonObject)
        // 普通世界书也可能带空的扩展数组，不能据此清空同文件名的预设。
        if (update == null || update.raw.isEmpty()) return LorebookImport(book, update)
        val key = fileName?.takeIf { it.isNotBlank() } ?: book.name.ifBlank { fallbackName }
        return LorebookImport(book.copy(presetGroup = key), update)
    }

    /** 从已读取的 JSON 解析世界书/酒馆预设。[fileName] 用于给导入的书命名。 */
    fun importFromJson(json: String, fileName: String?): Lorebook {
        // 首先尝试解析为自己的格式
        return tryImportNative(json)
            // 然后尝试解析为 SillyTavern 世界书
            ?: tryImportSillyTavern(json, fileName)
            // 酒馆 Chat Completion 预设（main_prompt/jailbreak_prompt 等）→ 转成 constant 条目的世界书
            ?: tryImportSillyTavernPreset(json, fileName)
            // 正则脚本不在这里导入，给出明确指引而不是静默生成空世界书
            ?: throwSillyTavernRegexScriptError(json)
            ?: throw IllegalArgumentException("Unsupported format")
    }

    private fun tryImportNative(json: String): Lorebook? {
        return runCatching {
            val exportData = ExportSerializer.DefaultJson.decodeFromString(
                ExportData.serializer(),
                json
            )
            if (exportData.type != type) return null
            ExportSerializer.DefaultJson
                .decodeFromJsonElement<Lorebook>(exportData.data)
                .copy(
                    id = Uuid.random(),
                    entries = ExportSerializer.DefaultJson
                        .decodeFromJsonElement<Lorebook>(exportData.data)
                        .entries.map { it.copy(id = Uuid.random()) }
                )
        }.getOrNull()
    }

    private fun tryImportSillyTavern(json: String, fileName: String?): Lorebook? {
        return runCatching {
            val root = ExportSerializer.DefaultJson.parseToJsonElement(json.removePrefix("\uFEFF")) as? JsonObject
                ?: return null
            val book = when {
                (root["spec"] as? JsonPrimitive)?.contentOrNull == "lorebook_v3" -> root["data"]
                "entries" in root -> root
                else -> (root["data"] as? JsonObject)?.get("character_book") ?: root["character_book"]
            } as? JsonObject ?: return null
            val entries = parseStandaloneWorldEntries(book)
            if (entries.isEmpty()) return null
            Lorebook(
                name = fileName?.takeIf { it.isNotBlank() }
                    ?: (book["name"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
                    ?: LocalDateTime.now().toLocalString(),
                description = (book["description"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
                entries = entries,
            )
        }.getOrNull()
    }

    /**
     * 酒馆 Chat Completion 预设 → constant 条目的世界书。
     * 两种格式：
     * - 新版：prompts 数组 + prompt_order（character_id 100001 是当前生效顺序），
     *   自定义条目 injection_position=0 为相对深度注入 → AT_DEPTH 条目
     * - 旧版：main_prompt/nsfw_prompt/jailbreak_prompt 平铺字段
     * 采样参数（temperature 等）本地由模型设置管理，忽略。
     */
    private fun tryImportSillyTavernPreset(json: String, fileName: String?): Lorebook? {
        return runCatching {
            val entries = tryImportPresetOrdered(json) ?: tryImportPresetFlat(json)
            if (entries == null || entries.isEmpty()) return null
            val group = fileName?.takeIf { it.isNotBlank() } ?: LocalDateTime.now().toLocalString()
            Lorebook(
                id = Uuid.random(),
                name = group,
                presetGroup = group,
                description = l10n("SillyTavern 预设导入", "SillyTavern preset import"),
                enabled = true,
                entries = entries,
            )
        }.getOrNull()
    }

    /** 新版预设（prompts + prompt_order）解析 */
    /**
     * 新版预设（prompts + prompt_order）解析。
     * internal 供单测直接跑真实解析流程（issue #5 的回归覆盖：未启用条目要保留）。
     */
    internal fun tryImportPresetOrdered(json: String): List<PromptInjection.RegexInjection>? {
        val obj = runCatching { ExportSerializer.DefaultJson.parseToJsonElement(json) }.getOrNull() as? JsonObject
        val promptsArray = obj?.get("prompts") as? kotlinx.serialization.json.JsonArray ?: return null
        if (promptsArray.isEmpty()) return null
        val preset = ExportSerializer.DefaultJson.decodeFromJsonElement(SillyTavernPresetOrdered.serializer(), obj)
        val promptsById = preset.prompts.associateBy { it.identifier }
        // 官方用 dummy character 100001 的顺序作为当前生效列表；缺失时取条目最多的
        val order = preset.promptOrder.firstOrNull { it.characterId == 100001L }?.order
            ?: preset.promptOrder.maxByOrNull { it.order.size }?.order
            ?: return null

        // chatHistory 标记位置：绝对定位条目在它之前/之后决定落点
        val chatHistoryIndex = order.indexOfFirst { promptsById[it.identifier]?.marker == true && it.identifier == "chatHistory" }

        val ordered = order.mapIndexedNotNull { index, entry ->
            val prompt = promptsById[entry.identifier] ?: return@mapIndexedNotNull null
            if (prompt.marker) return@mapIndexedNotNull null
            // 未启用条目要保留，只是导入为禁用状态。此前这里直接 return null，
            // 结果是「多选一」的备选项（备用越狱词、临时关掉的条目）整个消失，
            // 用户再也找不回来——只能回去翻原始预设。酒馆自己的行为是把条目
            // 留在列表里、保持关闭，本地注入逻辑同样尊重 enabled
            // （PromptInjectionTransformer 有 `if (!entry.enabled) continue`），
            // 所以保留是安全的：关着就不会被注入。
            if (prompt.content.isBlank() && entry.enabled) return@mapIndexedNotNull null
            val role = when (prompt.role?.lowercase()) {
                "user", "1" -> me.rerere.ai.core.MessageRole.USER
                "assistant", "2" -> me.rerere.ai.core.MessageRole.ASSISTANT
                else -> me.rerere.ai.core.MessageRole.SYSTEM
            }
            val position = when {
                prompt.identifier == "main" -> InjectionPosition.BEFORE_SYSTEM_PROMPT
                prompt.identifier == "nsfw" -> InjectionPosition.AFTER_SYSTEM_PROMPT
                prompt.identifier == "jailbreak" -> InjectionPosition.BOTTOM_OF_CHAT
                // 相对深度注入：injection_depth=0 表示聊天最末尾，与本地 AT_DEPTH 语义一致
                prompt.injectionPosition == 0 -> InjectionPosition.AT_DEPTH
                // 绝对定位：chatHistory 之前 → 角色卡区，之后 → 聊天末尾
                chatHistoryIndex < 0 || index < chatHistoryIndex -> InjectionPosition.AFTER_SYSTEM_PROMPT
                else -> InjectionPosition.BOTTOM_OF_CHAT
            }
            PromptInjection.RegexInjection(
                id = Uuid.random(),
                name = prompt.name.ifBlank { prompt.identifier },
                // 透传原状态：order 与 prompts 条目两处开关任一关即视为未激活，
                // 写死 true 会让预设里明确关掉的条目直接开始注入
                enabled = entry.enabled && prompt.enabled,
                position = position,
                injectDepth = prompt.injectionDepth ?: 4,
                content = prompt.content,
                role = role,
                constantActive = true, // 预设条目无条件注入
            )
        }
        // prompts 里存在但未列进 prompt_order 的条目（酒馆的"未加入顺序"区）。
        // 二创预设常把大量备选条目留在这里，只按 order 导入会让它们整批消失。
        // 位置统一给角色卡区，状态沿用条目自身开关。
        val orderedIds = order.map { it.identifier }.toSet()
        val extra = preset.prompts.mapNotNull { prompt ->
            if (prompt.identifier in orderedIds) return@mapNotNull null
            if (prompt.marker) return@mapNotNull null
            if (prompt.content.isBlank() && prompt.enabled) return@mapNotNull null
            val role = when (prompt.role?.lowercase()) {
                "user", "1" -> me.rerere.ai.core.MessageRole.USER
                "assistant", "2" -> me.rerere.ai.core.MessageRole.ASSISTANT
                else -> me.rerere.ai.core.MessageRole.SYSTEM
            }
            PromptInjection.RegexInjection(
                id = Uuid.random(),
                name = prompt.name.ifBlank { prompt.identifier },
                enabled = prompt.enabled,
                position = if (prompt.injectionPosition == 0) InjectionPosition.AT_DEPTH else InjectionPosition.AFTER_SYSTEM_PROMPT,
                injectDepth = prompt.injectionDepth ?: 4,
                content = prompt.content,
                role = role,
                constantActive = true,
            )
        }
        return ordered + extra
    }

    /** 旧版预设（main_prompt 平铺字段）解析 */
    private fun tryImportPresetFlat(json: String): List<PromptInjection.RegexInjection>? {
        val preset = runCatching {
            ExportSerializer.DefaultJson.decodeFromString(SillyTavernPresetFlat.serializer(), json)
        }.getOrNull() ?: return null
        if (preset.mainPrompt.isBlank() && preset.nsfwPrompt.isBlank() && preset.jailbreakPrompt.isBlank()) return null
        fun presetEntry(
            name: String,
            content: String,
            position: InjectionPosition,
            role: me.rerere.ai.core.MessageRole,
            enabled: Boolean = true,
        ) = PromptInjection.RegexInjection(
            id = Uuid.random(),
            name = name,
            enabled = enabled,
            position = position,
            content = content,
            role = role,
            constantActive = true,
        )
        return buildList {
                preset.mainPrompt.takeIf { it.isNotBlank() }?.let {
                    add(presetEntry("Main Prompt", it, InjectionPosition.BEFORE_SYSTEM_PROMPT, me.rerere.ai.core.MessageRole.SYSTEM))
                }
                preset.nsfwPrompt.takeIf { it.isNotBlank() }?.let {
                    // nsfw_toggle=false 时导入但默认关闭，用户可手动开
                    add(
                        presetEntry(
                            "NSFW Prompt",
                            it,
                            if (preset.nsfwFirst) InjectionPosition.BEFORE_SYSTEM_PROMPT else InjectionPosition.AFTER_SYSTEM_PROMPT,
                            me.rerere.ai.core.MessageRole.SYSTEM,
                            enabled = preset.nsfwToggle,
                        )
                    )
                }
                preset.jailbreakPrompt.takeIf { it.isNotBlank() }?.let {
                    add(
                        presetEntry(
                            "Jailbreak",
                            it,
                            InjectionPosition.BOTTOM_OF_CHAT, // 官方 post-history：聊天末尾
                            if (preset.jailbreakSystem) me.rerere.ai.core.MessageRole.SYSTEM else me.rerere.ai.core.MessageRole.USER,
                        )
                    )
                }
        }
    }

    /** 酒馆正则脚本走助手详情-消息正则导入，这里明确报错而不是生成空世界书 */
    private fun throwSillyTavernRegexScriptError(json: String): Lorebook? {
        val obj = runCatching { ExportSerializer.DefaultJson.parseToJsonElement(json) }.getOrNull() as? JsonObject
        if (obj != null && obj.containsKey("scriptName") && obj.containsKey("findRegex")) {
            throw IllegalArgumentException(l10n("检测到酒馆正则脚本，请在 角色卡详情 → 消息正则 区域导入", "SillyTavern regex scripts detected. Import them from Character Card Details → Message Regex."))
        }
        return null
    }
}

/** 酒馆新版 Chat Completion 预设（prompts 数组 + prompt_order） */
@Serializable
private data class SillyTavernPresetOrdered(
    val prompts: List<StPresetPrompt> = emptyList(),
    @SerialName("prompt_order") val promptOrder: List<StPromptOrder> = emptyList(),
)

@Serializable
private data class StPresetPrompt(
    val identifier: String = "",
    val name: String = "",
    val content: String = "",
    val marker: Boolean = false,
    // 部分二创预设把激活状态标在 prompts 条目上；order 缺省时以它为准
    val enabled: Boolean = true,
    val role: String? = null,
    @SerialName("injection_position") val injectionPosition: Int? = null,
    @SerialName("injection_depth") val injectionDepth: Int? = null,
)

@Serializable
private data class StPromptOrder(
    @SerialName("character_id") val characterId: Long = 0,
    val order: List<StOrderEntry> = emptyList(),
)

@Serializable
private data class StOrderEntry(
    val identifier: String = "",
    // 酒馆语义：prompt_order 项缺 enabled 字段视为启用。
    // 默认 false 会把没写该字段的正常预设整条判为禁用。
    val enabled: Boolean = true,
)

/** 酒馆旧版 Chat Completion 预设（main_prompt 平铺字段） */
@Serializable
private data class SillyTavernPresetFlat(
    @SerialName("main_prompt") val mainPrompt: String = "",
    @SerialName("nsfw_prompt") val nsfwPrompt: String = "",
    @SerialName("nsfw_toggle") val nsfwToggle: Boolean = false,
    @SerialName("nsfw_first") val nsfwFirst: Boolean = false,
    @SerialName("jailbreak_prompt") val jailbreakPrompt: String = "",
    @SerialName("jailbreak_system") val jailbreakSystem: Boolean = true,
)

/**
 * 酒馆正则脚本（Regex Script）解析：
 * 单对象或数组（酒馆"导出全部"为数组），映射为 AssistantRegex。
 * placement：1=用户输入 2=AI输出 3=Slash命令 4=世界信息 5=推理（3-5 本地不适用，忽略）；
 * markdownOnly=仅影响显示 → visualOnly；promptOnly=仅影响发送给 AI 的提示 → promptOnly；
 * 两者都未勾选（酒馆默认）= 显示与提示词两层都生效。
 */
object SillyTavernRegexImporter {
    fun parse(json: String): List<AssistantRegex> = runCatching {
        when (val element = kotlinx.serialization.json.Json.parseToJsonElement(json)) {
            is kotlinx.serialization.json.JsonArray -> element.filterIsInstance<JsonObject>()
            is JsonObject -> listOf(element)
            else -> emptyList()
        }.mapNotNull(::parseRegex)
    }.getOrDefault(emptyList())

    /**
     * 酒馆预设（Chat Completion preset）把脚本挂在 extensions.regex_scripts 下。
     * 直接导入整份预设时用这个抽取，避免用户再单独导一次正则文件。
     */
    fun parseFromPreset(json: String): List<AssistantRegex> =
        parsePresetUpdate(Json.parseToJsonElement(json).jsonObject)?.rules.orEmpty()

    // 缺字段不更新；只有显式 [] 能清空。格式错误在写入设置前报错，不能用过滤后的空列表覆盖旧组。
    internal fun parsePresetUpdate(root: JsonObject): PresetRegexImport? {
        val extensions = root["extensions"] as? JsonObject ?: return null
        val value = extensions["regex_scripts"] ?: extensions["regexScripts"] ?: return null
        require(value is JsonArray) { l10n("预设正则必须是数组", "Preset regex scripts must be an array") }
        val rules = value.mapIndexed { index, item ->
            requireNotNull((item as? JsonObject)?.let(::parseRegex)) {
                l10n("预设正则第 ${index + 1} 项无效", "Invalid preset regex script at index $index")
            }
        }
        return PresetRegexImport(value, rules)
    }

    private fun parseRegex(obj: JsonObject): AssistantRegex? {
        val name = obj["scriptName"]?.jsonPrimitive?.contentOrNull ?: return null
        val findRegex = obj["findRegex"]?.jsonPrimitive?.contentOrNull ?: return null
        if (findRegex.isBlank()) return null
        val placement = obj["placement"]?.let {
            (it as? kotlinx.serialization.json.JsonArray)
                ?.mapNotNull { p -> (p as? kotlinx.serialization.json.JsonPrimitive)?.intOrNull }
                .orEmpty()
        }.orEmpty()
        // 官方未勾选任何位置时不生效；导入时保守地映射为两者，用户可在 UI 里再收窄
        val scopes = buildSet {
            if (placement.isEmpty() || 1 in placement) add(AssistantAffectScope.USER)
            if (placement.isEmpty() || 2 in placement) add(AssistantAffectScope.ASSISTANT)
        }
        // 官方语义三态：(F,F)=两层都生效（最常见）；(T,F)=仅显示；(F,T)=仅提示词。
        // promptOnly 必须单独记录：前端卡常在显示脚本之前放一条 promptOnly 的
        // 「对 AI 隐藏状态栏」，若也作用到显示层，占位标签会被提前清掉，卡片不渲染。
        val markdownOnly = obj["markdownOnly"]?.jsonPrimitive?.booleanOrNull ?: false
        val promptOnly = obj["promptOnly"]?.jsonPrimitive?.booleanOrNull ?: false
        val visualOnly = markdownOnly && !promptOnly
        // 官方深度过滤：minDepth/maxDepth 为 null 时不限制（本地 0 表示不限制）
        val minDepth = obj["minDepth"]?.jsonPrimitive?.intOrNull ?: 0
        val maxDepth = obj["maxDepth"]?.jsonPrimitive?.intOrNull ?: 0
        return AssistantRegex(
            id = Uuid.random(),
            name = name,
            enabled = !(obj["disabled"]?.jsonPrimitive?.booleanOrNull ?: false),
            findRegex = findRegex,
            replaceString = obj["replaceString"]?.jsonPrimitive?.contentOrNull ?: "",
            affectingScope = scopes,
            visualOnly = visualOnly,
            promptOnly = promptOnly,
            minDepth = minDepth,
            maxDepth = maxDepth,
        )
    }
}

/**
 * 酒馆快速回复（Quick Replies）导入：
 * - v2 格式：{"version":2,"name":"...","qrList":[{"label":"...","message":"...",...}]}
 * - v1 格式：{"name":"...","quickReplies":[...]} 或直接 [{"label":"...","message":"..."}]
 * 占位符参数（{{arg:1}} 等）由宏引擎在发送时处理，导入不展开。
 */
object SillyTavernQuickRepliesImporter {
    fun parse(json: String): List<QuickMessage> = runCatching {
        val element = Json.parseToJsonElement(json)
        val qrArray: JsonArray = when (element) {
            is JsonArray -> element
            is JsonObject -> (element["qrList"] ?: element["quickReplies"]) as? JsonArray ?: return emptyList()
            else -> return emptyList()
        }
        qrArray.mapNotNull { item ->
            val obj = item as? JsonObject ?: return@mapNotNull null
            val message = obj["message"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            if (message.isBlank()) return@mapNotNull null
            QuickMessage(
                title = obj["label"]?.jsonPrimitive?.contentOrNull ?: "",
                content = message,
            )
        }
    }.getOrDefault(emptyList())
}
