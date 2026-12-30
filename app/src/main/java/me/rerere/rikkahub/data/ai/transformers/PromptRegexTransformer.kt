package me.rerere.rikkahub.data.ai.transformers

import kotlin.uuid.Uuid
import me.rerere.ai.core.MessageRole
import me.rerere.ai.provider.Model
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessageAnnotation
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.globalRegexesOf
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.AssistantAffectScope
import me.rerere.rikkahub.data.model.GenerationType
import me.rerere.rikkahub.data.model.replaceRegexes
import me.rerere.rikkahub.data.st.regex.RegexPlacement
import me.rerere.rikkahub.data.st.regex.editableIds
import me.rerere.rikkahub.data.st.regex.getStRegexed
import me.rerere.rikkahub.data.st.regex.mergeActiveRegexScripts
import me.rerere.rikkahub.data.st.runtime.TavernVariableStore

// 每条历史消息和每步工具调用都会重新匹配，查找式只能读取请求快照，不能累加或改写变量。
private class RegexMacroVars(private val settings: Settings) : MacroVars {
    override fun get(chatKey: String?, name: String): String? {
        if (TavernVariableStore.macroHas(chatKey, name)) return TavernVariableStore.macroGet(chatKey, name)
        if (TavernVariableStore.isDeleted(chatKey, name)) return null
        return if (chatKey == null) {
            if (TavernVariableStore.isGlobalInitialized()) null else settings.macroGlobalVariables[name]
        } else {
            if (TavernVariableStore.isChatInitialized(chatKey)) null else settings.macroChatVariables[chatKey]?.get(name)
        }
    }

    override fun has(chatKey: String?, name: String) = TavernVariableStore.macroHas(chatKey, name) || get(chatKey, name) != null
    override fun inc(chatKey: String?, name: String) = get(chatKey, name).orEmpty()
    override fun dec(chatKey: String?, name: String) = get(chatKey, name).orEmpty()
    override fun set(chatKey: String?, name: String, value: String) = Unit
    override fun add(chatKey: String?, name: String, value: String) = Unit
    override fun delete(chatKey: String?, name: String) = Unit
}

/** 每次请求从历史原文生成副本。普通用户规则已在发送时处理，助手规则在这里执行一次。 */
internal fun List<UIMessage>.applyPromptOnlyRegexes(
    settings: Settings,
    assistant: Assistant,
    conversationIds: Set<Uuid> = emptySet(),
    conversationLorebookIds: Set<Uuid> = emptySet(),
    ctx: TransformerContext? = null,
): List<UIMessage> {
    val scripts = mergeActiveRegexScripts(settings, assistant, conversationIds,
        global = emptyList(), conversationLorebookIds = conversationLorebookIds)
        .filter { !it.disabled && (it.promptOnly || !it.markdownOnly) }
    val mirrored = scripts.editableIds()
    val native = (assistant.effectiveRegexes + settings.globalRegexesOf(assistant, conversationIds, conversationLorebookIds))
        .filter { it.enabled && (it.promptOnly || !it.visualOnly) && it.id.toString() !in mirrored }
    if (native.isEmpty() && scripts.isEmpty()) return this
    val userScripts = scripts.filter { it.promptOnly }
    val userRules = native.filter { it.promptOnly }

    // 只展开查找式；替换结果中的宏留给后续 PlaceholderTransformer 处理一次。
    val engine by lazy(LazyThreadSafetyMode.NONE) {
        ctx?.let { TavernVariableStore.ensureInitialized(it.context) }
        MacroEngine(DefaultPlaceholderProvider.placeholders, RegexMacroVars(settings))
    }
    val macroContext by lazy(LazyThreadSafetyMode.NONE) {
        PlaceholderCtx(
            context = ctx?.context,
            settingsStore = null,
            settings = settings,
            model = ctx?.model ?: Model(),
            assistant = assistant,
            messages = this,
            conversationId = ctx?.conversationId,
            generationType = ctx?.generationType ?: GenerationType.NORMAL,
            allowVarMutations = false,
        )
    }
    val substituteFind: (String) -> String = { pattern ->
        if ("{{" in pattern) engine.substitute(pattern, macroContext) else pattern
    }

    fun UIMessage.isDialogueMessage(): Boolean =
        !isSynthetic &&
            !isInjectedBlock() &&
            annotations.none { it is UIMessageAnnotation.ExampleMessage } &&
            (role == MessageRole.USER || role == MessageRole.ASSISTANT)

    // 仅按真实对话消息计算深度，避免末尾追加的 SYSTEM/人设/作者注释注入块让深度整体偏移。
    val dialogueIndices = buildList<Int> {
        this@applyPromptOnlyRegexes.forEachIndexed { idx, msg -> if (msg.isDialogueMessage()) add(idx) }
    }
    val depthByIndex = HashMap<Int, Int>(dialogueIndices.size).apply {
        val total = dialogueIndices.size
        dialogueIndices.forEachIndexed { order, msgIndex ->
            put(msgIndex, total - order)
        }
    }

    return mapIndexed { index, message ->
        val depth = depthByIndex[index] ?: return@mapIndexed message
        val scope = if (message.role == MessageRole.USER) AssistantAffectScope.USER else AssistantAffectScope.ASSISTANT
        val placement = if (scope == AssistantAffectScope.USER) RegexPlacement.USER_INPUT else RegexPlacement.AI_OUTPUT
        fun transformText(text: String): String = text
            .replaceRegexes(if (message.role == MessageRole.USER) userRules else native, scope, visual = false, depth = depth)
            .getStRegexed(
                if (message.role == MessageRole.USER) userScripts else scripts,
                placement, isPrompt = true, depth = depth - 1, substituteFind = substituteFind,
            )

        message.copy(parts = message.parts.map { part ->
            when (part) {
                is UIMessagePart.Text -> part.copy(text = transformText(part.text))
                // 带签名/元数据的思维链（Claude thinking、OpenAI/Google 推理签名）不可改写，否则触发上游 400。
                is UIMessagePart.Reasoning -> if (part.metadata != null) {
                    part
                } else {
                    part.copy(
                        reasoning = part.reasoning.getStRegexed(
                            scripts, RegexPlacement.REASONING, isPrompt = true, depth = depth - 1,
                            substituteFind = substituteFind,
                        ),
                    )
                }
                else -> part
            }
        })
    }
}
