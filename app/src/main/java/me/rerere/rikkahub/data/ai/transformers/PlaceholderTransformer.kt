package me.rerere.rikkahub.data.ai.transformers

import android.content.Context
import android.os.BatteryManager
import android.os.Build
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import me.rerere.ai.provider.Model
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessageAnnotation
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.st.runtime.TavernVariableStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.rerere.rikkahub.data.datastore.resolveEffectivePersona
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.GenerationType
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.Temporal
import java.util.Locale
import java.util.TimeZone
import kotlinx.datetime.TimeZone as KtzTimeZone
import kotlinx.datetime.toInstant
import kotlin.random.Random
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid
import me.rerere.rikkahub.utils.l10n

// context/settingsStore 允许为 null：仅供纯 JVM 单元测试构造（真实管线始终传入非空值）
data class PlaceholderCtx(
    val context: Context?,
    val settingsStore: SettingsStore?,
    val settings: Settings = Settings(),
    val model: Model,
    val assistant: Assistant,
    val messages: List<UIMessage> = emptyList(),
    val conversationId: Uuid? = null,
    val generationType: GenerationType? = null,
    /** 本轮快照（按用户轮冻结）：agentic 工具循环每步重跑 transformer 时，
     *  时间族/位置族宏若每步重新取值会改写前缀、打断供应商缓存。为 null 表示不冻结。 */
    val turnFrozen: TurnMacroSnapshot? = null,
    /** 变量宏（setvar/incvar 等）是否允许执行副作用：本轮首步为 true，
     *  复用冻结快照的后续步骤为 false（避免每步重复 inc/add 导致 {{getvar}} 逐步漂移） */
    val allowVarMutations: Boolean = true,
)

/**
 * 按用户轮冻结的宏取值快照（首步生成，后续步骤复用）：
 * - frozenTime：时间族宏（{{datetimeformat}}/{{time}}）共用的冻结时间点
 * - frozenLastIndex：{{allchatrange}} 冻结的 lastIndex（每步 +1 会改写前缀）
 * - frozenLastCharText：{{lastMessage}}/{{lastCharMessage}} 冻结值
 *   （第 2 步起 messages 末尾是本轮新生成的 assistant 消息，实时解析会变）
 */
class TurnMacroSnapshot(
    val frozenTime: LocalDateTime,
    val frozenLastIndex: Int,
    val frozenLastCharText: String,
    val frozenIdleDuration: String? = null,
)

interface PlaceholderProvider {
    val placeholders: Map<String, PlaceholderInfo>
}

data class PlaceholderInfo(
    val displayName: @Composable () -> Unit,
    val resolver: (PlaceholderCtx) -> String
)

class PlaceholderBuilder {
    private val placeholders = mutableMapOf<String, PlaceholderInfo>()

    fun placeholder(
        key: String,
        displayName: @Composable () -> Unit,
        resolver: (PlaceholderCtx) -> String
    ) {
        placeholders[key] = PlaceholderInfo(displayName, resolver)
    }

    fun build(): Map<String, PlaceholderInfo> = placeholders.toMap()
}

fun buildPlaceholders(block: PlaceholderBuilder.() -> Unit): Map<String, PlaceholderInfo> {
    return PlaceholderBuilder().apply(block).build()
}

object DefaultPlaceholderProvider : PlaceholderProvider {
    override val placeholders: Map<String, PlaceholderInfo> = buildPlaceholders {
        placeholder("cur_date", { Text(stringResource(R.string.placeholder_current_date)) }) {
            LocalDate.now().toDateString()
        }

        placeholder("model_id", { Text(stringResource(R.string.placeholder_model_id)) }) {
            it.model.modelId
        }

        placeholder("model_name", { Text(stringResource(R.string.placeholder_model_name)) }) {
            it.model.displayName
        }

        placeholder("locale", { Text(stringResource(R.string.placeholder_locale)) }) {
            Locale.getDefault().displayName
        }

        placeholder("timezone", { Text(stringResource(R.string.placeholder_timezone)) }) {
            TimeZone.getDefault().displayName
        }

        placeholder("system_version", { Text(stringResource(R.string.placeholder_system_version)) }) {
            "Android SDK v${Build.VERSION.SDK_INT} (${Build.VERSION.RELEASE})"
        }

        placeholder("device_info", { Text(stringResource(R.string.placeholder_device_info)) }) {
            "${Build.BRAND} ${Build.MODEL}"
        }

        placeholder("battery_level", { Text(stringResource(R.string.placeholder_battery_level)) }) {
            (it.context?.batteryLevel() ?: 0).toString()
        }

        placeholder("nickname", { Text(stringResource(R.string.placeholder_nickname)) }) {
            it.userNickname()
        }

        placeholder("char", { Text(stringResource(R.string.placeholder_char)) }) {
            it.assistant.name.ifBlank { "assistant" }
        }

        placeholder("user", { Text(stringResource(R.string.placeholder_user)) }) {
            it.userNickname()
        }

        // 角色卡字段（用于世界书注入内容）
        placeholder("description", { Text(l10n("角色描述", "Character description")) }) {
            it.assistant.tavernData?.description ?: ""
        }
        placeholder("personality", { Text(l10n("角色性格", "Character personality")) }) {
            it.assistant.tavernData?.personality ?: ""
        }
        placeholder("scenario", { Text(l10n("角色场景", "Character scenario")) }) {
            it.assistant.tavernData?.scenario ?: ""
        }

        // 对齐酒馆核心宏
        placeholder("time", { Text(stringResource(R.string.placeholder_time)) }) {
            cacheFriendlyNow(it.assistant.cacheFriendlyTimeMacros).format(
                DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
                    .withLocale(Locale.getDefault())
            )
        }
        placeholder("random", { Text(stringResource(R.string.placeholder_random)) }) {
            Random.nextInt(1, 101).toString()
        }
        placeholder("input", { Text(stringResource(R.string.placeholder_input)) }) {
            it.lastRealMessage(MessageRole.USER)?.let(::textOf) ?: ""
        }
        placeholder("lastMessage", { Text(stringResource(R.string.placeholder_last_message)) }) {
            it.messages.lastOrNull { msg -> !msg.isInjectedBlock() && msg.annotations.none { a -> a is UIMessageAnnotation.ExampleMessage } }
                ?.let(::textOf) ?: ""
        }
        placeholder("firstMessage", { Text(stringResource(R.string.placeholder_first_message)) }) {
            it.assistant.tavernData?.firstMessage ?: ""
        }
        placeholder("creatorNotes", { Text(stringResource(R.string.placeholder_creator_notes)) }) {
            it.assistant.tavernData?.creatorNotes ?: ""
        }
        placeholder("charVersion", { Text(stringResource(R.string.placeholder_char_version)) }) {
            it.assistant.tavernData?.characterVersion ?: ""
        }
        // 官方宏名 {{version}}
        placeholder("version", { Text(stringResource(R.string.placeholder_char_version)) }) {
            it.assistant.tavernData?.characterVersion ?: ""
        }
        placeholder("group", { Text(stringResource(R.string.placeholder_group)) }) {
            it.groupMembers()
        }
        // 官方 macro-env-macros.js：charIfNotGroup 是 group 的别名（单聊=角色名，群聊=成员列表）
        placeholder("charIfNotGroup", { Text(l10n("角色名或群成员(官方别名)", "Character name or group members (official alias)")) }) {
            it.groupMembers()
        }

        // ── 对齐酒馆官方实用宏（第二批）──
        placeholder("persona", { Text(stringResource(R.string.placeholder_persona)) }) {
            it.liveSettings().resolveEffectivePersona(it.assistant.id)?.description.orEmpty()
        }

        placeholder("date", { Text(stringResource(R.string.placeholder_date)) }) {
            LocalDate.now().toDateString()
        }

        placeholder("lastUserMessage", { Text(stringResource(R.string.placeholder_last_user_message)) }) {
            it.lastRealMessage(MessageRole.USER)?.let(::textOf) ?: ""
        }

        placeholder("lastCharMessage", { Text(stringResource(R.string.placeholder_last_char_message)) }) {
            it.lastRealMessage(MessageRole.ASSISTANT)?.let(::textOf) ?: ""
        }

        for (key in listOf("idleDuration", "idle_duration")) {
            placeholder(key, { Text(stringResource(R.string.placeholder_idle_duration)) }, ::idleDuration)
        }

        placeholder("mesExamples", { Text(stringResource(R.string.placeholder_mes_examples)) }) {
            it.assistant.tavernData?.mesExample ?: ""
        }

        placeholder("creator", { Text(stringResource(R.string.placeholder_creator)) }) {
            it.assistant.tavernData?.creator ?: ""
        }

        placeholder("charPrompt", { Text(stringResource(R.string.placeholder_char_prompt)) }) {
            it.assistant.tavernData?.systemPrompt ?: ""
        }

        placeholder("charInstruction", { Text(stringResource(R.string.placeholder_char_instruction)) }) {
            it.assistant.tavernData?.postHistoryInstructions ?: ""
        }
        // 官方新宏名（别名，与上面旧名同值，不替换现有宏）
        placeholder("charDescription", { Text(l10n("角色描述(官方别名)", "Character description (official alias)")) }) {
            it.assistant.tavernData?.description ?: ""
        }
        placeholder("charPersonality", { Text(l10n("角色性格(官方别名)", "Character personality (official alias)")) }) {
            it.assistant.tavernData?.personality ?: ""
        }
        placeholder("charScenario", { Text(l10n("角色场景(官方别名)", "Character scenario (official alias)")) }) {
            it.assistant.tavernData?.scenario ?: ""
        }
        placeholder("charFirstMessage", { Text(l10n("开场白(官方别名)", "First message (official alias)")) }) {
            it.assistant.tavernData?.firstMessage ?: ""
        }
        placeholder("charCreatorNotes", { Text(l10n("作者备注(官方别名)", "Creator notes (official alias)")) }) {
            it.assistant.tavernData?.creatorNotes ?: ""
        }
        placeholder("systemPrompt", { Text(l10n("系统提示词(官方别名)", "System prompt (official alias)")) }) {
            it.assistant.tavernData?.systemPrompt ?: ""
        }
        placeholder("jailbreak", { Text(l10n("历史后指令(官方别名)", "Post-history instructions (official alias)")) }) {
            it.assistant.tavernData?.postHistoryInstructions ?: ""
        }
        placeholder("charDepthPrompt", { Text(l10n("角色深度提示", "Character depth prompt")) }) {
            it.assistant.tavernData?.depthPrompt ?: ""
        }
        placeholder("mesExamplesRaw", { Text(l10n("示例对话原文", "Example messages (raw)")) }) {
            it.assistant.tavernData?.mesExample ?: ""
        }
        placeholder("model", { Text(l10n("当前模型", "Current model")) }) {
            it.model.displayName
        }
        placeholder("weekday", { Text(l10n("星期几", "Weekday")) }) {
            // 官方 macro-time-macros.js：{{weekday}} = moment 'dddd'，跟随应用语言
            DateTimeFormatter.ofPattern("EEEE").withLocale(Locale.getDefault()).format(LocalDate.now())
        }
        placeholder("isodate", { Text(l10n("ISO日期", "ISO date")) }) {
            LocalDate.now().toString()
        }
        placeholder("isotime", { Text(l10n("ISO时间", "ISO time")) }) {
            // 官方 macro-time-macros.js：{{isotime}} = HH:mm
            cacheFriendlyNow(it.assistant.cacheFriendlyTimeMacros).format(DateTimeFormatter.ofPattern("HH:mm"))
        }

        placeholder("original", { Text(stringResource(R.string.placeholder_original)) }) {
            // 官方 macro-env-macros.js：{{original}} = 当前消息的原文（供角色提示词覆盖里引用，避免替换循环）
            it.lastRealMessage(MessageRole.USER)?.let(::textOf) ?: ""
        }

        placeholder("authorNote", { Text(stringResource(R.string.placeholder_author_note)) }) {
            it.liveSettings().authorNote
        }

        // 注意：{{newline}} 由 MacroEngine 处理（支持 {{newline::N}} 重复 N 次）；
        // 这里不再注册旧占位符，避免遮蔽参数语义。

        placeholder("trim", { Text(stringResource(R.string.placeholder_trim)) }) {
            ""
        }
    }

    private fun PlaceholderCtx.groupMembers(): String {
        val live = liveSettings()
        val groups = live.groupChats
        val group = groups.firstOrNull { g -> assistant.id in g.memberIds }
        val members = group?.memberIds?.mapNotNull { memberId ->
            live.assistants.firstOrNull { a -> a.id == memberId }?.name
        }?.joinToString(", ")
        // 官方：单聊时 {{group}} / {{charIfNotGroup}} 返回角色名本身
        return members?.takeIf { it.isNotBlank() } ?: assistant.name.ifBlank { "assistant" }
    }

    internal fun computeIdleDuration(ctx: PlaceholderCtx): String {
        // 普通发送和主动消息都会追加一条 USER 输入；重生成、续写的末条 USER 属于历史。
        val dialogue = ctx.messages.asReversed().asSequence().filter {
            (it.role == MessageRole.USER || it.role == MessageRole.ASSISTANT) && it.isRealMessage()
        }
        val history = if (ctx.generationType == GenerationType.NORMAL) dialogue.drop(1) else dialogue
        val lastUser = history.firstOrNull { it.role == MessageRole.USER } ?: return l10n("刚刚", "just now")
        val instant = lastUser.createdAt.toInstant(KtzTimeZone.currentSystemDefault())
        val now = Clock.System.now()
        // 缓存友好模式：取值对齐 5 分钟边界，避免每分钟变化打断前缀缓存
        val end = if (ctx.assistant.cacheFriendlyTimeMacros) now - (now.epochSeconds % 300).seconds else now
        val diff = end - instant
        return when {
            diff < 1.minutes -> l10n("刚刚", "just now")
            diff < 60.minutes -> l10n("${diff.inWholeMinutes} 分钟前", "${diff.inWholeMinutes} minutes ago")
            diff < 24.hours -> l10n("${diff.inWholeHours} 小时前", "${diff.inWholeHours} hours ago")
            else -> l10n("${diff.inWholeDays} 天前", "${diff.inWholeDays} days ago")
        }
    }

    private fun idleDuration(ctx: PlaceholderCtx): String =
        ctx.turnFrozen?.frozenIdleDuration ?: computeIdleDuration(ctx)

    private fun UIMessage.isRealMessage(): Boolean =
        !isInjectedBlock() && annotations.none { it is UIMessageAnnotation.ExampleMessage }

    /** 从消息列表末尾找真正的用户/角色消息，跳过注入块（作者注释、人设） */
    private fun PlaceholderCtx.lastRealMessage(role: MessageRole): UIMessage? =
        messages.lastOrNull { it.role == role && it.isRealMessage() }

    /** 骰子表达式：支持 NdM±K，例如 1d20 / 2d6+3 / 3d6+1d4-2 */
    internal fun rollDice(expr: String): String? {
        val text = expr.trim().replace(" ", "")
        if (text.isEmpty()) return null
        val tokens = Regex("([+-]?\\d*d\\d+|[+-]?\\d+)", RegexOption.IGNORE_CASE).findAll(text).toList()
        if (tokens.isEmpty() || tokens.joinToString("") { it.value } != text) return null

        var total = 0
        for (token in tokens) {
            val raw = token.value
            val sign = if (raw.startsWith("-")) -1 else 1
            val body = raw.drop(1).takeIf { raw.startsWith("+") || raw.startsWith("-") } ?: raw
            if ('d' in body.lowercase()) {
                val parts = body.split(Regex("[dD]"))
                val count = parts.getOrNull(0)?.toIntOrNull() ?: 1
                val sides = parts.getOrNull(1)?.toIntOrNull() ?: return null
                if (count <= 0 || sides <= 0 || count > 1000 || sides > 100000) return null
                repeat(count) { total += sign * (Random.nextInt(sides) + 1) }
            } else {
                val num = body.toIntOrNull() ?: return null
                total += sign * num
            }
        }
        return total.toString()
    }

    private fun Temporal.toDateString() = DateTimeFormatter
        .ofLocalizedDate(FormatStyle.MEDIUM)
        .withLocale(Locale.getDefault())
        .format(this)

    /**
     * 提示词缓存优化：时间宏取值对齐 5 分钟边界。
     * {{time}}/{{isotime}} 若按实时取值，每分钟都会改写提示词前缀，打断 LLM 供应商的
     * 前缀缓存；对齐到 5 分钟窗口后，同一窗口内的请求共享同一取值，只在窗口翻转时失效。
     * 关闭（cacheFriendlyTimeMacros=false）时保持实时精度。
     */
    private fun cacheFriendlyNow(cacheFriendly: Boolean): LocalTime {
        if (!cacheFriendly) return LocalTime.now()
        val now = LocalTime.now()
        return now.minusMinutes((now.minute % 5).toLong()).withSecond(0).withNano(0)
    }

    private fun Context.batteryLevel(): Int {
        val batteryManager = getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        return batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
    }

    private fun textOf(message: UIMessage): String =
        message.parts.filterIsInstance<UIMessagePart.Text>().joinToString("") { it.text }
}

/** 注入块使用内部标记避免被当作真实消息，发给模型前移除标记（顶层函数，供两个对象共用） */
private fun stripInjectedMarker(text: String): String =
    text.removePrefix("[Author's Note]\n").removePrefix("[User Persona]\n")

/**
 * {{user}} / {{nickname}} 的取值。
 *
 * 优先实时 flow（加载完成后是最新值），但它读盘前是 Settings.dummy——此时必须让位给
 * 调用方带进来的快照（生成管线与开场白插入都先拿 settingsStore.awaitLoaded()）。
 * 此前只读 flow，于是开场白插入时把 {{user}} 兜底成 "user" 并**写进消息文本**，
 * 界面上再也回不到真名。
 */
private fun PlaceholderCtx.userNickname(): String = liveSettings().let { live ->
    live.resolveEffectivePersona(assistant.id)?.name?.takeIf { it.isNotBlank() }
        ?: live.displaySetting.userNickname.ifBlank { "user" }
}

/**
 * 读设置的最新副本。
 *
 * settingsFlow 在读盘完成前是占位实例 Settings.dummy()（init=true）；此时若直接取值，
 * 拿到的是空昵称/空人设/空分组，再被兜底写进消息就再也回不去。调用方（生成管线、
 * 开场白插入）都带着已就绪的快照，故占位时让位给快照。
 */
private fun PlaceholderCtx.liveSettings(): Settings =
    settingsStore?.settingsFlow?.value?.takeIf { !it.init } ?: settings

object PlaceholderTransformer : InputMessageTransformer, KoinComponent {
    private val defaultProvider = DefaultPlaceholderProvider

    /**
     * 按用户轮冻结的宏快照缓存：key = assistantId:conversationId，value = (lastUserMsgId, 快照)。
     * agentic 工具循环每步重跑本 transformer，时间/位置敏感宏（{{datetimeformat}}、
     * {{allchatrange}}、{{lastMessage}}、{{lastCharMessage}}）若每步重新取值，
     * 会改写前缀稳定区、打断供应商前缀缓存。首步冻结、整轮复用。
     */
    private val frozenTurnMacros =
        java.util.concurrent.ConcurrentHashMap<String, Pair<String, TurnMacroSnapshot>>()

    /**
     * 按会话冻结历史消息，按用户轮和位置冻结每次组装时重新创建的注入块。
     * 比较完整文本，避免字符串哈希碰撞导致编辑后返回旧内容。
     * 只缓存含花括号的消息（见 transform 内注释），上限超出整体清空。
     */
    private val frozenMessageRenders =
        java.util.concurrent.ConcurrentHashMap<String, Pair<List<String?>, List<String?>>>()

    /** 冻结缓存上限：超出时淘汰最早写入的会话（防长期驻留内存） */
    private const val MAX_FROZEN_TURNS = 64

    /** 按消息冻结的渲染缓存上限（含宏的消息才占位） */
    private const val MAX_FROZEN_MESSAGES = 128

    override suspend fun transform(
        ctx: TransformerContext,
        messages: List<UIMessage>,
    ): List<UIMessage> {
        if (messages.none { msg -> msg.parts.any { it is UIMessagePart.Text && '{' in it.text } }) {
            return messages.map { msg ->
                if (!msg.isInjectedBlock()) msg else msg.copy(parts = msg.parts.map {
                    if (it is UIMessagePart.Text) it.copy(text = stripInjectedMarker(it.text)) else it
                })
            }
        }
        prepareVariables(ctx.context, ctx.settings)
        return renderPrompt(ctx, messages, get<SettingsStore>())
    }

    private suspend fun prepareVariables(context: Context, settings: Settings) = withContext(Dispatchers.IO) {
        TavernVariableStore.ensureInitialized(context)
        if (!settings.init) TavernVariableStore.importLegacy(settings.macroGlobalVariables, settings.macroChatVariables)
    }

    internal suspend fun renderPrompt(
        ctx: TransformerContext,
        messages: List<UIMessage>,
        settingsStore: SettingsStore?,
    ): List<UIMessage> {
        val history = ctx.generationHistory.orEmpty()
        val historyIds = history.mapTo(hashSetOf()) { it.id }
        val user = history.lastOrNull { msg ->
            msg.role == MessageRole.USER && !msg.isSynthetic && !msg.isContextCheckpoint &&
                !msg.isInjectedBlock() && msg.annotations.none { it is UIMessageAnnotation.ExampleMessage }
        }

        // 按用户轮冻结：首步建快照，后续步骤复用（见 frozenTurnMacros 注释）
        val turnKey = "${ctx.assistant.id}:${ctx.conversationId ?: "no-conversation"}"
        val lastUserMsgId = user?.let {
            val text = it.parts.filterIsInstance<UIMessagePart.Text>().joinToString("\u0000") { part -> part.text }
            "${it.id}:${java.util.UUID.nameUUIDFromBytes(text.toByteArray())}"
        }
        val cached = frozenTurnMacros[turnKey]?.takeIf { it.first == lastUserMsgId }?.second
        val reusedFrozen = cached != null
        val frozen = cached ?: run {
            val now = java.time.LocalDateTime.now()
            val aligned = if (ctx.assistant.cacheFriendlyTimeMacros) {
                now.minusMinutes((now.minute % 5).toLong()).withSecond(0).withNano(0)
            } else now
            TurnMacroSnapshot(
                frozenTime = aligned,
                frozenLastIndex = messages.lastIndex,
                frozenLastCharText = messages.lastOrNull { msg ->
                    msg.role == MessageRole.ASSISTANT && !msg.isInjectedBlock() &&
                        msg.annotations.none { it is UIMessageAnnotation.ExampleMessage }
                }?.let { msg ->
                    msg.parts.filterIsInstance<UIMessagePart.Text>().joinToString("") { it.text }
                } ?: "",
                frozenIdleDuration = DefaultPlaceholderProvider.computeIdleDuration(
                    PlaceholderCtx(
                        context = ctx.context,
                        settingsStore = settingsStore,
                        settings = ctx.settings,
                        model = ctx.model,
                        assistant = ctx.assistant,
                        messages = messages,
                        generationType = ctx.generationType,
                    )
                ),
            )
        }

        // All macro positions in this turn commit as one unit. A stale draft is re-evaluated,
        // including its output, so two concurrent increments cannot both render the old sum.
        val receipt = lastUserMsgId?.takeUnless { reusedFrozen }?.let { "${ctx.assistant.id}:$it" }
        repeat(16) {
            val vars = TavernVariableStore.beginPrompt(ctx.conversationId?.toString(), receipt)
            val engine = MacroEngine(defaultProvider.placeholders, vars)
            val renders = mutableMapOf<String, Pair<List<String?>, List<String?>>>()
            val result = messages.mapIndexed { index, msg ->
                val textParts = msg.parts.map { (it as? UIMessagePart.Text)?.text }
                val historical = msg.id in historyIds
                val canWrite = vars.writable && (!historical || msg.id == user?.id) && !msg.isContextCheckpoint &&
                    msg.annotations.none { it is UIMessageAnnotation.ExampleMessage }
                val renderKey = if (historical) "$turnKey:${msg.id}" else "$turnKey:$lastUserMsgId:$index:${msg.role}"
                val cacheable = lastUserMsgId != null && ctx.conversationId != null && textParts.any { it?.contains('{') == true }
                // A message first seen as history can later become the active branch's user turn.
                val cachedRender = if (cacheable && !canWrite) {
                    frozenMessageRenders[renderKey]?.takeIf { it.first == textParts }?.second
                } else null
                val rendered = cachedRender ?: textParts.map { text ->
                    text?.let {
                        stripInjectedMarker(replacePlaceholders(it, ctx, engine, settingsStore, messages, frozen, canWrite))
                    }
                }.also { if (cacheable) renders[renderKey] = textParts to it }
                msg.copy(parts = msg.parts.mapIndexed { i, part ->
                    if (part is UIMessagePart.Text) part.copy(text = rendered[i].orEmpty()) else part
                })
            }
            if (TavernVariableStore.commitPrompt(vars)) {
                if (lastUserMsgId != null && ctx.conversationId != null) {
                    if (frozenTurnMacros.size >= MAX_FROZEN_TURNS) frozenTurnMacros.clear()
                    frozenTurnMacros[turnKey] = lastUserMsgId to frozen
                    if (frozenMessageRenders.size + renders.size > MAX_FROZEN_MESSAGES) frozenMessageRenders.clear()
                    if (renders.size <= MAX_FROZEN_MESSAGES) frozenMessageRenders.putAll(renders)
                }
                return result
            }
        }
        error("Tavern variables changed repeatedly during prompt evaluation")
    }

    /**
     * 开场白等直接写入对话的消息不经过生成管线（PlaceholderTransformer.transform），
     * {{user}} / {{char}} / 变量宏等不会被替换，界面上会显示原文。
     * 在插入对话前调用本函数完成宏替换（宏引擎与生成管线完全一致）。
     */
    suspend fun substituteGreetingMacros(
        context: Context,
        settings: Settings,
        assistant: Assistant,
        text: String,
        conversationId: Uuid? = null,
        greetingId: String? = null,
    ): String {
        if (!text.contains("{{")) return text
        prepareVariables(context, settings)
        return renderGreeting(
            PlaceholderCtx(context, get<SettingsStore>(), settings, Model(), assistant, conversationId = conversationId),
            text, greetingId,
        )
    }

    internal suspend fun renderGreeting(base: PlaceholderCtx, text: String, greetingId: String?): String {
        repeat(16) {
            val vars = TavernVariableStore.beginPrompt(
                base.conversationId?.toString(), greetingId?.let { "greeting:${base.assistant.id}:$it" },
            )
            val ctx = base.copy(allowVarMutations = vars.writable)
            val engine = MacroEngine(defaultProvider.placeholders, vars)
            // 非作用域 {{trim}} 后处理与旧单花括号兼容均由引擎内部完成，与生成管线保持一致
            val rendered = engine.substitute(text, ctx)
            if (TavernVariableStore.commitPrompt(vars)) return rendered
        }
        error("Tavern variables changed repeatedly during greeting evaluation")
    }

    private fun replacePlaceholders(
        text: String,
        ctx: TransformerContext,
        engine: MacroEngine,
        settingsStore: SettingsStore?,
        messages: List<UIMessage>,
        frozen: TurnMacroSnapshot,
        allowWrites: Boolean,
    ): String {
        var result = text

        val placeholderCtx = PlaceholderCtx(
            context = ctx.context,
            settingsStore = settingsStore,
            settings = ctx.settings,
            model = ctx.model,
            assistant = ctx.assistant,
            messages = messages,
            conversationId = ctx.conversationId,
            generationType = ctx.generationType,
            turnFrozen = frozen,
            // 复用冻结快照的后续步骤不允许再执行变量副作用（首步已执行并 flush）
            allowVarMutations = allowWrites,
        )
        result = engine.substitute(result, placeholderCtx)

        // 旧单花括号兼容（{cur_date} {char} 等）由引擎在 substitute 内单遍完成；
        // 切勿在这里对替换结果再逐 key replace——宏的值可能包含整段原文
        // （把宏文档粘贴进消息时 {{lastUserMessage}}/{{original}} 即自引用），
        // 重复扫描会把原文指数级复制后发给模型。

        return result
    }

}
