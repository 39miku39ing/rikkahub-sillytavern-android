package me.rerere.rikkahub.service

import androidx.room.withTransaction
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import me.rerere.ai.ui.UIMessagePart
import me.rerere.ai.ui.isEmptyInputMessage
import me.rerere.rikkahub.data.db.AppDatabase
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.localFileUrls
import me.rerere.rikkahub.data.repository.ConversationRepository
import kotlin.uuid.Uuid

data class QueuedMessage(
    val id: Uuid = Uuid.random(),
    val parts: List<UIMessagePart>,
    val answer: Boolean = true,
    val isEditing: Boolean = false,
    // Optional in-memory observer; null result means the queued message was withdrawn.
    val reply: CompletableDeferred<String?>? = null,
)

data class MessageQueueState(
    val messages: List<QueuedMessage> = emptyList(),
    val paused: Boolean = false,
)

/** Caller holds saveMutex. An existing history only needs one guarded append, never a rewrite of live drafts. */
internal suspend fun AppDatabase.appendQueuedMessage(
    repo: ConversationRepository,
    committed: Conversation,
    exists: Boolean,
    canCommit: () -> Boolean,
) = withTransaction {
    require(committed.messageNodes.isNotEmpty() && !committed.messageLoadIncomplete)
    val entity = repo.conversationToConversationEntity(committed)
    if (!exists) {
        check(committed.newConversation && canCommit()) { "Conversation no longer exists" }
        conversationDao().insert(entity)
    }
    // A first send may include one or more preset greetings. Commit them and the input together.
    val nodes = committed.messageNodes
    val start = if (exists) nodes.lastIndex else 0
    for (index in start..nodes.lastIndex) {
        val base = committed.copy(messageNodes = nodes.subList(0, index))
        check(repo.upsertMessageNode(base, nodes[index], canCommit = canCommit)) { "Conversation changed during send" }
    }
    if (exists) conversationDao().update(entity)
}

internal suspend fun ConversationSession.commitSubmission(
    queued: QueuedMessage,
    updated: Conversation,
    exists: Boolean,
    persist: suspend (Conversation) -> Unit,
    index: suspend (Conversation) -> Unit,
) {
    val nodes = committedNodes
    if (exists) {
        check(nodes.size == updated.messageNodes.lastIndex && nodes.indices.all { nodes[it].id == updated.messageNodes[it].id }) {
            "Conversation changed during send"
        }
    }
    val committed = if (exists) updated.copy(messageNodes = nodes + updated.messageNodes.last()) else updated
    currentCoroutineContext().ensureActive()
    // Room may resume on another dispatcher after COMMIT. Keep its acknowledgement in the same
    // cancellation boundary; a stopped index refresh must never turn this back into pending input.
    withContext(NonCancellable) {
        persist(committed)
        synchronized(this@commitSubmission) {
            publishCommitted(committed, live = updated)
            if (submittingMessage?.id == queued.id) submittingMessage = null
        }
    }
    currentCoroutineContext().ensureActive()
    index(committed)
}

internal fun ConversationSession.finishSubmission(queued: QueuedMessage) = synchronized(this) {
    if (submittingMessage?.id != queued.id) return@synchronized
    if (!deleted) messageQueue.restoreFailed(queued)
    submittingMessage = null
}

internal fun unreferencedQueuedAttachmentUrls(
    previous: QueuedMessage,
    conversations: List<Conversation>,
    pendingMessages: List<QueuedMessage>,
): Set<String> {
    val retainedParts = conversations.flatMap { conversation ->
        conversation.messageNodes.flatMap { node -> node.messages.flatMap { it.parts } }
    } + pendingMessages.flatMap { it.parts }
    return previous.parts.localFileUrls() - retainedParts.localFileUrls()
}

/** Pending input is kept outside conversation history until dispatched. */
class MessageQueuePausedException : IllegalStateException()

class MessageQueue {
    private val mutableState = MutableStateFlow(MessageQueueState())
    val state = mutableState.asStateFlow()

    @Synchronized
    fun enqueue(parts: List<UIMessagePart>, answer: Boolean = true, reply: CompletableDeferred<String?>? = null) {
        if (parts.isEmptyInputMessage()) {
            reply?.complete(null)
            return
        }
        mutableState.value = state.value.copy(
            messages = state.value.messages + QueuedMessage(
                parts = parts.toList(),
                answer = answer,
                reply = reply,
            ),
        )
    }

    @Synchronized
    fun takeNext(): QueuedMessage? {
        val current = state.value
        if (current.paused) return null
        val next = current.messages.firstOrNull()?.takeUnless { it.isEditing } ?: return null
        mutableState.value = current.copy(messages = current.messages.drop(1))
        return next
    }

    @Synchronized
    fun remove(id: Uuid): QueuedMessage? {
        val removed = state.value.messages.find { it.id == id } ?: return null
        mutableState.value =
            state.value.copy(messages = state.value.messages.filterNot { it.id == id })
        removed.reply?.complete(null)
        return removed
    }

    @Synchronized
    fun beginEdit(id: Uuid): QueuedMessage? {
        val message = state.value.messages.find { it.id == id && !it.isEditing } ?: return null
        mutableState.value = state.value.copy(
            messages = state.value.messages.map { if (it.id == id) it.copy(isEditing = true) else it },
        )
        return message
    }

    @Synchronized
    fun finishEdit(id: Uuid, parts: List<UIMessagePart>? = null): QueuedMessage? {
        if (parts != null && parts.isEmptyInputMessage()) return null
        val previous = state.value.messages.find { it.id == id } ?: return null
        mutableState.value = state.value.copy(
            messages = state.value.messages.map {
                if (it.id == id) it.copy(
                    parts = parts?.toList() ?: it.parts,
                    isEditing = false
                ) else it
            },
        )
        // 取消编辑只释放占位，不能清理原附件。
        return previous.takeIf { parts != null }
    }

    @Synchronized
    fun restoreFailed(message: QueuedMessage) {
        val pending = state.value.messages.filterNot { it.id == message.id }
        mutableState.value = MessageQueueState(listOf(message) + pending, paused = true)
        failReplyWaitersAfterPause()
    }

    @Synchronized
    fun pause() {
        mutableState.value = state.value.copy(paused = true)
        failReplyWaitersAfterPause()
    }

    private fun failReplyWaitersAfterPause() {
        state.value.messages.forEach { it.reply?.completeExceptionally(MessageQueuePausedException()) }
    }

    fun failReplyWaiters(message: String) {
        state.value.messages.forEach {
            it.reply?.completeExceptionally(IllegalStateException(message))
        }
    }

    @Synchronized
    fun resume() {
        mutableState.value = state.value.copy(paused = false)
    }
}
