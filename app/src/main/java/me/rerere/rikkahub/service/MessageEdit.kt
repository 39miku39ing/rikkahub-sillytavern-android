package me.rerere.rikkahub.service

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.MessageNode
import me.rerere.rikkahub.data.model.editMessage
import java.time.Instant
import kotlin.uuid.Uuid

/** The live conversation may already contain a streaming tail absent from Room. */
internal suspend fun ConversationSession.editMessageOptimistically(
    messageId: Uuid,
    prepare: (Conversation) -> List<UIMessagePart>,
    isCurrent: () -> Boolean,
    save: suspend (base: Conversation, edited: Conversation, node: MessageNode, canCommit: () -> Boolean) -> Boolean,
): Boolean = saveMutex.withLock {
    val current = state.value
    if (deleted || !contentTrusted || !isCurrent() || current.messageLoadIncomplete) return@withLock false
    val index = current.messageNodes.indexOfFirst { it.messages.getOrNull(it.selectIndex)?.id == messageId }
    val original = current.messageNodes.getOrNull(index) ?: return@withLock false
    val base = current.copy(messageNodes = committedNodes)
    val stored = base.messageNodes.getOrNull(index) ?: return@withLock false
    if (stored.id != original.id || stored.selectIndex != original.selectIndex ||
        stored.messages.map { it.id } != original.messages.map { it.id }
    ) return@withLock false
    val message = original.currentMessage
    if (message.getTools().any { it.isPending || it.canResumeExecution }) return@withLock false
    if (getJob() != null && message.role == MessageRole.ASSISTANT &&
        (message.generationInterrupted || original.messages != stored.messages || index == current.messageNodes.lastIndex)
    ) return@withLock false

    val parts = prepare(current)
    // Once visible, finish the write or the rollback even if the editor leaves the screen.
    withContext(NonCancellable) {
        val before: Conversation
        val edited: Conversation
        synchronized(this@editMessageOptimistically) {
            before = state.value
            val target = before.messageNodes.getOrNull(index)
            if (deleted || !contentTrusted || before.messageLoadIncomplete || before.assistantId != current.assistantId ||
                committedNodes !== base.messageNodes || target == null || target.selectIndex != original.selectIndex ||
                !target.sameEditContent(original)
            ) return@withContext false
            edited = before.editMessage(messageId, parts).copy(
                updateAt = Instant.ofEpochMilli(maxOf(System.currentTimeMillis(), before.updateAt.toEpochMilli())),
            )
            if (edited.messageNodes[index] == target) return@withContext true
            updateConversation(edited)
        }
        val node = edited.messageNodes[index]
        var committed = false
        try {
            committed = save(base, edited, node) {
                val live = state.value
                !deleted && contentTrusted && isCurrent() && !live.messageLoadIncomplete &&
                    live.assistantId == base.assistantId && base.messageNodes === committedNodes &&
                    live.messageNodes.getOrNull(index)?.sameEditContent(node) == true
            }
            if (committed && committedNodes === base.messageNodes) recordCommittedNode(node)
            committed
        } finally {
            if (!committed) updateDraftState { latest -> latest.rollbackEdit(before, original, edited, node) }
        }
    }
}

// Selection, favorite and per-branch MVU have independent writers. Still reject a removed,
// reordered or rewritten branch, including changes to tool approval and generation state.
private fun MessageNode.sameEditContent(expected: MessageNode): Boolean =
    id == expected.id && selectIndex in messages.indices && messages.size == expected.messages.size &&
        messages.indices.all { i ->
            val live = messages[i]
            val saved = expected.messages[i]
            live === saved || live.copy(mvuData = saved.mvuData) == saved
        }

internal fun ConversationSession.updateLiveNode(nodeId: Uuid, change: (MessageNode) -> MessageNode) {
    updateDraftState { latest ->
        latest.copy(messageNodes = latest.messageNodes.map { if (it.id == nodeId) change(it) else it })
    }
}

/** Caller holds saveMutex. Apply only the requested field to each snapshot, never a streaming draft to Room. */
internal suspend fun ConversationSession.updateCommittedNodeFields(
    nodeId: Uuid,
    change: (MessageNode) -> MessageNode,
    save: suspend (Conversation, MessageNode, () -> Boolean) -> Boolean,
) {
    val base = state.value.copy(messageNodes = committedNodes)
    val stored = base.messageNodes.first { it.id == nodeId }
    val changed = change(stored)
    fun valid(): Boolean {
        val live = state.value
        return !deleted && contentTrusted && !live.messageLoadIncomplete && live.assistantId == base.assistantId &&
            committedNodes === base.messageNodes && live.messageNodes.any { it.id == nodeId }
    }
    check(valid())
    if (changed != stored) {
        check(save(base, changed, ::valid)) { "Message branch changed" }
        recordCommittedNode(changed)
    }
    updateLiveNode(nodeId, change)
}

/** Undo only this branch or summary text. Never restore a deleted node or replace newer metadata. */
private fun Conversation.rollbackEdit(
    before: Conversation,
    original: MessageNode,
    edited: Conversation,
    optimistic: MessageNode,
): Conversation {
    val index = messageNodes.indexOfFirst { it.id == original.id }
    val live = messageNodes.getOrNull(index) ?: return this
    val changed = optimistic.currentMessage
    val branch = live.messages.indexOfFirst { it.id == changed.id }
    if (branch == -1) return this
    val restored = if (original.currentMessage.isContextCheckpoint) {
        if (live.messages[branch].parts != changed.parts) return this
        live.copy(messages = live.messages.toMutableList().also {
            it[branch] = it[branch].copy(parts = original.currentMessage.parts)
        })
    } else {
        val remaining = live.messages.toMutableList().also { it.removeAt(branch) }
        val selected = if (live.selectIndex == branch) original.currentMessage.id else live.currentMessage.id
        val selection = remaining.indexOfFirst { it.id == selected }
        if (selection == -1) return this
        live.copy(messages = remaining, selectIndex = selection)
    }
    return copy(
        messageNodes = messageNodes.toMutableList().also { it[index] = restored },
        updateAt = if (updateAt == edited.updateAt) before.updateAt else updateAt,
    )
}
