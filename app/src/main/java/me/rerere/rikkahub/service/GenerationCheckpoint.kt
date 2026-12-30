package me.rerere.rikkahub.service

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.withLock
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.ai.ui.finishPendingTools
import me.rerere.rikkahub.data.ai.GenerationChunk
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.MessageNode
import me.rerere.rikkahub.data.repository.ConversationRepository
import kotlin.uuid.Uuid

// A bound config does not prove the draft exists in Room. Use plain INSERT so a racing
// writer can only cause a conflict, never a replacement of its metadata or nodes.
internal suspend fun ConversationSession.insertGenerationDraftIfMissing(
    isCurrent: () -> Boolean,
    exists: suspend (Uuid) -> Boolean,
    insert: suspend (Conversation) -> Conversation,
) = saveMutex.withLock {
    fun checkSession() {
        if (deleted || !isCurrent()) throw CancellationException("Conversation no longer active")
        check(contentTrusted && !state.value.messageLoadIncomplete) { "Incomplete generation draft" }
    }
    checkSession()
    if (!state.value.newConversation) return@withLock
    val persisted = exists(id)
    checkSession()
    val draft = state.value
    if (persisted || !draft.newConversation) return@withLock
    val saved = insert(draft)
    checkSession()
    publishCommitted(saved)
}

internal suspend fun ConversationSession.acceptGenerationChunk(
    targets: GenerationTargets,
    chunk: GenerationChunk.Messages,
    saveLocked: suspend (Conversation) -> Boolean,
) = saveMutex.withLock {
    if (deleted) throw CancellationException("Conversation deleted")
    updateDraftState { targets.merge(it, chunk.messages) }
    if (chunk.checkpoint) {
        targets.deferFinalSave = true
        val latest = state.value
        val reply = chunk.messages.last()
        if (latest.getMessageNodeByMessageId(reply.id)?.currentMessage?.id != reply.id) {
            throw CancellationException("Tool reply removed or branch changed")
        }
        check(saveLocked(latest)) { "Could not save tool checkpoint" }
        // Approval pauses the same turn. Only its eventual final answer should refresh search.
        targets.deferFinalSave = reply.getTools().any { it.isPending }
    }
}

/** A checkpoint may update the active branch, add one alternative, or append one new tail. */
internal fun ConversationSession.checkpointNode(updated: Conversation, replyId: Uuid): MessageNode? {
    if (deleted || !contentTrusted || id != updated.id || updated.messageLoadIncomplete ||
        state.value.messageLoadIncomplete || updated.assistantId != state.value.assistantId
    ) return null
    val nodes = committedNodes
    val index = updated.messageNodes.indexOfLast { node -> node.messages.any { it.id == replyId } }
    val node = updated.messageNodes.getOrNull(index) ?: return null
    if (node.messages.getOrNull(node.selectIndex)?.id != replyId || node.currentMessage.role != MessageRole.ASSISTANT) return null
    val previous = nodes.getOrNull(index)
    if (previous == null) {
        if (index != nodes.size || index != updated.messageNodes.lastIndex || node.messages.size != 1) return null
    } else {
        if (previous.id != node.id || nodes.size != updated.messageNodes.size) return null
        val oldIndex = previous.messages.indexOfFirst { it.id == replyId }
        if (oldIndex == -1) {
            if (node.messages.size != previous.messages.size + 1 || node.selectIndex != previous.messages.size) return null
        } else if (previous.selectIndex != oldIndex || node.selectIndex != oldIndex || node.messages.size != previous.messages.size) {
            return null
        }
        if (previous.messages.indices.any { it != oldIndex && previous.messages[it] != node.messages[it] }) return null
    }
    if (nodes.indices.any { it != index && nodes[it].id != updated.messageNodes[it].id }) return null
    return node
}

/** Called under saveMutex, including approvals and closing unknown effects after a restart. */
internal suspend fun ConversationSession.saveCheckpointLocked(
    repo: ConversationRepository,
    updated: Conversation,
    replyId: Uuid,
    isCurrent: () -> Boolean,
): Boolean {
    val node = checkpointNode(updated, replyId) ?: return false
    val base = updated.copy(messageNodes = committedNodes)
    val saved = repo.upsertMessageNode(base, node) {
        val live = state.value
        !deleted && contentTrusted && isCurrent() && !live.messageLoadIncomplete &&
            live.assistantId == base.assistantId && committedNodes === base.messageNodes &&
            live.messageNodes.lastOrNull { it.id == node.id }?.currentMessage?.id == replyId
    }
    if (!saved) return false
    publishCommittedNode(node)
    return true
}

internal val Conversation.interruptedReply: UIMessage?
    get() = messageNodes.lastOrNull()?.currentMessage?.takeIf { reply ->
        reply.role == MessageRole.ASSISTANT && reply.generationInterrupted && reply.getTools().none { it.isPending }
    }

// A crash after an external side effect but before saving its result is indistinguishable
// from a crash before execution. Never replay that call, even if it was previously approved.
internal fun UIMessage.closeUnknownToolCalls(): UIMessage = finishPendingTools { tool ->
    tool.copy(output = listOf(UIMessagePart.Text(
        """{"status":"unknown","error":"Generation interrupted. The tool may have run. Do not repeat it without user confirmation."}"""
    )))
}
