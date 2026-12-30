package me.rerere.rikkahub.service

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import me.rerere.ai.ui.ToolApprovalState
import me.rerere.ai.ui.UIMessageAnnotation
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.model.MessageNode

internal const val IDLE_BUDGET_BYTES = 4L * 1024 * 1024
private const val MAX_SESSION_BYTES = IDLE_BUDGET_BYTES / 2
private const val MAX_NODES = 1024

// Estimate retained heap from lengths and object allowances. Never serialize, flatten messages,
// or retain a second snapshot. Bound traversal too, since admission runs under the registry lock.
internal fun ConversationSession.idleWeight(): Long? {
    val live = state.value
    val committed = committedNodes
    if (live.messageLoadIncomplete || live.messageNodes.size > MAX_NODES || committed.size > MAX_NODES) return null
    val weight = Weight()
    with(weight) {
        text(live.title)
        text(live.customSystemPrompt)
        text(live.workspaceCwd)
        bytes += 128L * live.speakerMap.size + 96L * live.modeInjectionIds.size + 96L * live.lorebookIds.size
        live.rollingContextSummary?.let {
            text(it.content)
            bytes += 64L * it.sourceMessageIds.size
        }
        live.config?.let {
            bytes += 96L * it.mcpServers.size
            for (skill in it.enabledSkills) if (!text(skill)) return null
        }
        for (suggestion in live.chatSuggestions) if (!text(suggestion)) return null
        for (node in live.messageNodes) if (!nodeWeight(node)) return null
        if (committed !== live.messageNodes) {
            for ((index, node) in committed.withIndex()) {
                if (live.messageNodes.getOrNull(index) !== node && !nodeWeight(node)) return null
            }
        }
    }
    return weight.bytes.takeIf { it <= MAX_SESSION_BYTES }
}

private class Weight {
    var bytes = 4096L
    private var remainingObjects = 8192

    fun text(value: String?): Boolean {
        if (value != null) bytes += 96L + 2L * value.length
        return bytes <= MAX_SESSION_BYTES
    }

    fun nodeWeight(node: MessageNode): Boolean {
        bytes += 256
        for (message in node.messages) {
            bytes += 768
            text(message.name)
            text(message.translation)
            text(message.mvuData)
            text(message.finishReason)
            text(message.modelSnapshot?.modelId)
            text(message.modelSnapshot?.displayName)
            if (bytes > MAX_SESSION_BYTES) return false
            for (annotation in message.annotations) {
                if (--remainingObjects < 0) return false
                bytes += 128
                if (annotation is UIMessageAnnotation.UrlCitation) {
                    text(annotation.title)
                    text(annotation.url)
                }
            }
            for (part in message.parts) if (!partWeight(part, 0)) return false
        }
        return bytes <= MAX_SESSION_BYTES
    }

    private fun json(value: JsonElement?, depth: Int): Boolean {
        if (value == null) return true
        if (depth > 32 || --remainingObjects < 0) return false
        bytes += 192
        return when (value) {
            is JsonPrimitive -> text(value.content)
            is JsonArray -> value.all { json(it, depth + 1) }
            is JsonObject -> value.all { (key, item) -> text(key) && json(item, depth + 1) }
        }
    }

    private fun approval(state: ToolApprovalState) = when (state) {
        is ToolApprovalState.Answered -> text(state.answer)
        is ToolApprovalState.Denied -> text(state.reason)
        else -> true
    }

    @Suppress("DEPRECATION")
    private fun partWeight(part: UIMessagePart, depth: Int): Boolean {
        if (depth > 16 || --remainingObjects < 0 || !json(part.metadata, 0)) return false
        bytes += 192
        return when (part) {
            is UIMessagePart.Text -> text(part.text)
            is UIMessagePart.Reasoning -> text(part.reasoning)
            is UIMessagePart.Image -> text(part.url)
            is UIMessagePart.Audio -> text(part.url)
            is UIMessagePart.Video -> text(part.url)
            is UIMessagePart.Document -> text(part.url) && text(part.fileName) && text(part.mime)
            is UIMessagePart.Tool -> text(part.toolCallId) && text(part.toolName) && text(part.input) &&
                approval(part.approvalState) && part.output.all { partWeight(it, depth + 1) }
            is UIMessagePart.ServerTool -> text(part.toolCallId) && text(part.toolName) &&
                json(part.input, 0) && json(part.output, 0)
            is UIMessagePart.ToolCall -> text(part.toolCallId) && text(part.toolName) &&
                text(part.arguments) && approval(part.approvalState)
            is UIMessagePart.ToolResult -> text(part.toolCallId) && text(part.toolName) &&
                json(part.arguments, 0) && json(part.content, 0)
            UIMessagePart.Search -> true
        }
    }
}
