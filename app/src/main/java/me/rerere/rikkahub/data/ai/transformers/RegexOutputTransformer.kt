package me.rerere.rikkahub.data.ai.transformers

import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.datastore.globalRegexesOf
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.AssistantAffectScope
import me.rerere.rikkahub.data.model.AssistantRegex
import me.rerere.rikkahub.data.model.replaceRegexes
import me.rerere.rikkahub.data.st.regex.RegexPlacement
import me.rerere.rikkahub.data.st.regex.RegexScript
import me.rerere.rikkahub.data.st.regex.mergeActiveRegexScripts
import me.rerere.rikkahub.data.st.regex.renderRegexText
import kotlin.uuid.Uuid

// 生成循环每步重跑，带 depth 条件的正则会因为 depth 逐轮变化而翻转判定，故按用户轮冻结
// key = assistantId:conversationId:lastUserMsgId → (messageId → depth)
private val depthMemo = java.util.concurrent.ConcurrentHashMap<String, MutableMap<String, Int>>()

internal fun List<UIMessage>.replaceRegexesForDisplay(
    assistant: Assistant,
    conversationId: Uuid?,
    visual: Boolean,
    globalRegexes: List<AssistantRegex> = emptyList(),
    displayScripts: List<RegexScript>? = null,
    skipLastAssistant: Boolean = false,
): List<UIMessage> {
    val regexes = (assistant.effectiveRegexes + globalRegexes).filterNot { it.promptOnly }
    if (regexes.isEmpty() && displayScripts.isNullOrEmpty()) return this
    val userDisplay = if (visual) regexes.filter { it.visualOnly } else emptyList()
    val lastUserMsgId = lastOrNull { it.role == MessageRole.USER }?.id?.toString()
    val memo = if (lastUserMsgId != null) {
        val memoKey = "${assistant.id}:${conversationId ?: "no-conversation"}:$lastUserMsgId"
        depthMemo.getOrPut(memoKey) {
            if (depthMemo.size >= 64) depthMemo.clear()
            java.util.concurrent.ConcurrentHashMap()
        }
    } else {
        null
    }
    return mapIndexed { index, message ->
        if (skipLastAssistant && index == lastIndex && message.role == MessageRole.ASSISTANT) {
            return@mapIndexed message
        }
        // 官方深度语义：1 = 最新一条消息
        val depth = memo?.getOrPut(message.id.toString()) { size - index } ?: (size - index)
        val scope = when {
            message.role == MessageRole.ASSISTANT -> AssistantAffectScope.ASSISTANT
            // 用户输入已在发送时处理；Web 展示副本仍需运行用户作用域的显示规则。
            visual && message.role == MessageRole.USER -> AssistantAffectScope.USER
            else -> return@mapIndexed message
        }
        fun apply(text: String, reasoning: Boolean = false): String {
            if (visual && displayScripts != null && !reasoning) {
                val placement = if (scope == AssistantAffectScope.USER) RegexPlacement.USER_INPUT else RegexPlacement.AI_OUTPUT
                return text.renderRegexText(assistant, displayScripts, scope, placement, depth - 1)
            }
            val rules = if (scope == AssistantAffectScope.USER) userDisplay else regexes
            return text.replaceRegexes(rules, scope, visual, depth)
        }
        message.copy(
            parts = message.parts.map { part ->
                when (part) {
                    is UIMessagePart.Text -> part.copy(
                        text = apply(part.text),
                    )

                    is UIMessagePart.Reasoning -> part.copy(
                        reasoning = apply(part.reasoning, reasoning = true),
                    )

                    else -> part
                }
            }
        )
    }
}

// 仅用于 Web 流式预览。生成循环的每个 chunk 都可能被持久化，不能在那里应用正则。
internal fun List<UIMessage>.applyStreamingRegexTail(
    assistant: Assistant,
    conversationId: Uuid?,
    globalRegexes: List<AssistantRegex> = emptyList(),
): List<UIMessage> {
    val last = lastOrNull()?.takeIf { it.role == MessageRole.ASSISTANT } ?: return this
    return dropLast(1) + listOf(last).replaceRegexesForDisplay(assistant, conversationId, visual = false, globalRegexes)
}

// 纯显示层：结果只进渲染

object RegexVisualTransformer : OutputMessageTransformer {
    override suspend fun visualTransform(
        ctx: TransformerContext,
        messages: List<UIMessage>,
    ): List<UIMessage> = messages.replaceRegexesForDisplay(
        ctx.assistant, ctx.conversationId, visual = true,
        globalRegexes = ctx.settings.globalRegexesOf(ctx.assistant, ctx.conversationModeInjectionIds, ctx.conversationLorebookIds),
        displayScripts = mergeActiveRegexScripts(ctx.settings, ctx.assistant, ctx.conversationModeInjectionIds,
            conversationLorebookIds = ctx.conversationLorebookIds),
    )
}

/**
 * 整页 WebView 流式生成期间使用：基于完整消息列表计算精确 depth（避免 dropLast 导致深度整体偏小 1 级），
 * 仅跳过末尾正在生成的助手消息，保留全部已完成历史楼层的正则视觉样式不闪烁。
 */
object RegexVisualCompletedOnlyTransformer : OutputMessageTransformer {
    override suspend fun visualTransform(
        ctx: TransformerContext,
        messages: List<UIMessage>,
    ): List<UIMessage> {
        val rules = ctx.settings.globalRegexesOf(ctx.assistant, ctx.conversationModeInjectionIds, ctx.conversationLorebookIds)
        return messages.replaceRegexesForDisplay(
            ctx.assistant, ctx.conversationId, visual = true, globalRegexes = rules,
            displayScripts = mergeActiveRegexScripts(ctx.settings, ctx.assistant, ctx.conversationModeInjectionIds,
                conversationLorebookIds = ctx.conversationLorebookIds),
            skipLastAssistant = true,
        ).applyStreamingRegexTail(ctx.assistant, ctx.conversationId, rules)
    }
}
