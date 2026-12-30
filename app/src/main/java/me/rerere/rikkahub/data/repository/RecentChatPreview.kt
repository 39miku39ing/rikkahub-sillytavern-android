package me.rerere.rikkahub.data.repository

import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.model.MessageNode
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.uuid.Uuid

// Scoped to one initializeConversation call. No node/message IDs or mutable session objects escape.
internal class RecentChatPreview(
    val id: Uuid,
    // A full-only open still requires the repository's strict completeness checks.
    val publish: ((List<Line>) -> Unit)? = null,
) : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<RecentChatPreview>

    data class Line(val fromUser: Boolean, val text: String?)
}

internal suspend fun readChatPages(
    total: Int,
    preview: RecentChatPreview?,
    read: suspend (offset: Int, limit: Int) -> List<MessageNode>,
): List<MessageNode> {
    // Read disjoint ranges inside the same transaction. Advance by requested rows even if
    // recovery skipped a corrupt node; the caller still checks the final count.
    val publish = preview?.publish
    val end = if (publish == null) total else (total - 20).coerceAtLeast(0)
    val tail = if (end < total) read(end, total - end) else emptyList()
    if (preview != null) check(tail.size == total - end) { "Incomplete chat preview" }
    if (publish != null && tail.isNotEmpty()) {
        val visible = tail.drop(tail.indexOfLast { it.currentMessage.isContextCheckpoint }.coerceAtLeast(0))
        publish(visible.mapNotNull { node ->
            val message = node.currentMessage
            if (message.role != MessageRole.USER && message.role != MessageRole.ASSISTANT) return@mapNotNull null
            // Leave rich cards, reasoning, attachments and tag-based output as placeholders.
            val text = (message.parts.singleOrNull() as? UIMessagePart.Text)?.text
                ?.takeIf { it.length <= 4096 && '<' !in it && "```" !in it && it.isNotBlank() }
                ?.take(240)
            RecentChatPreview.Line(message.role == MessageRole.USER, text)
        })
    }
    if (end == 0) return tail
    val nodes = mutableListOf<MessageNode>()
    var offset = 0
    while (offset < end) {
        val limit = minOf(64, end - offset)
        nodes.addAll(read(offset, limit))
        offset += limit
    }
    nodes.addAll(tail)
    if (preview != null) check(nodes.size == total) { "Incomplete chat history" }
    return nodes
}
