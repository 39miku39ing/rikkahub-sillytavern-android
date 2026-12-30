package me.rerere.rikkahub.service

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.ai.ui.finishReasoning
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.MessageNode
import me.rerere.rikkahub.data.model.withTranslation
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.uuid.Uuid

private const val TAG = "ConversationSession"

class ConversationSession(
    val id: Uuid,
    initial: Conversation,
    private val scope: CoroutineScope,
    private val onIdle: (Uuid) -> Unit,
    private val onGenerationFinished: (Uuid, Throwable?) -> Unit = { _, _ -> },
    /**
     * 初始内容是否可信：false 表示 session 由空 Conversation 兜底建起，
     * state 不代表数据库真实内容，任何保存都被拒绝，直到 rehydrate 恢复。
     */
    @Volatile
    var contentTrusted: Boolean = true,
) {
    // 会话状态
    private val _state = MutableStateFlow(initial)
    // Streaming changes state before Room is written. Keep the last committed node references
    // for conditional single-row writes; never use these as the source for UI edits.
    @Volatile
    internal var committedNodes = initial.messageNodes
        private set

    // newConversation can remain true after the first save. Only initialization of a genuine
    // draft grants permission to insert a translated greeting, and only until the first commit.
    @Volatile
    private var unsavedGreetings = false

    @Synchronized
    internal fun publishCommitted(conversation: Conversation, live: Conversation = conversation) {
        if (deleted) return
        unsavedGreetings = false
        updateConversation(live)
        committedNodes = conversation.messageNodes
    }

    @Synchronized
    internal fun recordCommittedNode(node: MessageNode) {
        if (deleted) return
        val index = committedNodes.indexOfLast { it.id == node.id }
        committedNodes = if (index < 0) committedNodes + node else committedNodes.toMutableList().also { it[index] = node }
    }

    @Synchronized
    internal fun publishCommittedNode(node: MessageNode) {
        if (deleted) return
        recordCommittedNode(node)
        // Preserve unrelated in-memory changes, including unsaved translation drafts.
        val latest = state.value
        val liveIndex = latest.messageNodes.indexOfLast { it.id == node.id }
        if (liveIndex >= 0 && latest.messageNodes[liveIndex] != node) {
            updateConversation(latest.copy(messageNodes = latest.messageNodes.toMutableList().also { it[liveIndex] = node }))
        }
    }
    val state: StateFlow<Conversation> = _state.asStateFlow()
    private val initializationMutex = Mutex()
    @Volatile
    internal var deleted = false
        private set
    private val translations = ConcurrentHashMap<Uuid, Job>()
    @Volatile
    internal var initialized = false
        private set
    val messageQueue = MessageQueue()

    // 会话保存互斥锁：后台触发源与用户操作并发"读-改-存"同一会话时序列化保存动作。
    val saveMutex = Mutex()

    internal suspend fun mutateMessages(
        transform: (Conversation) -> Conversation,
        saveLocked: suspend (Conversation) -> Unit,
    ) = saveMutex.withLock {
        if (deleted) return@withLock
        val current = state.value
        val updated = transform(current)
        if (updated != current) saveLocked(updated)
    }

    @Synchronized
    internal fun trackTranslation(job: Job, messageId: Uuid = Uuid.random()): Boolean {
        if (deleted) return false
        translations.put(messageId, job)?.cancel()
        job.invokeOnCompletion {
            translations.remove(messageId, job)
            scheduleIdleCheck()
        }
        return true
    }

    internal suspend fun writeTranslation(
        messageId: Uuid,
        job: Job,
        writeLocked: suspend (Conversation) -> Unit,
    ) = saveMutex.withLock {
        if (deleted || translations[messageId] !== job || !job.isActive) return@withLock
        val current = state.value
        if (current.getMessageNodeByMessageId(messageId) != null) writeLocked(current)
    }

    internal suspend fun commitTranslation(
        messageId: Uuid,
        job: Job,
        result: String?,
        saveLocked: suspend (updated: Conversation, insertGreeting: Boolean) -> Boolean,
    ) = writeTranslation(messageId, job) { current ->
        val target = current.getMessageNodeByMessageId(messageId) ?: return@writeTranslation
        val insertGreeting = unsavedGreetings && current.newConversation && committedNodes.any { node ->
            node.id == target.id && node.messages.any { it.id == messageId }
        }
        // A concurrent clear waits on saveMutex and must see the actual committed base.
        withContext(NonCancellable) {
            check(saveLocked(current.withTranslation(messageId, result), insertGreeting)) {
                "Could not save message translation"
            }
        }
    }

    internal suspend fun clearTranslation(
        messageId: Uuid,
        exists: suspend (Uuid) -> Boolean,
        saveLocked: suspend (Uuid, (MessageNode) -> MessageNode) -> Unit,
    ) {
        // Invalidate the producer before waiting for a save it may already own.
        synchronized(this) { translations.remove(messageId)?.cancel() }
        saveMutex.withLock {
            if (deleted) return@withLock
            val node = state.value.getMessageNodeByMessageId(messageId) ?: return@withLock
            val change: (MessageNode) -> MessageNode = { latest ->
                latest.copy(messages = latest.messages.map {
                    if (it.id == messageId) it.copy(translation = null) else it
                })
            }
            val persisted = committedNodes.any { stored ->
                stored.id == node.id && stored.messages.any { it.id == messageId }
            }
            if (!persisted || (state.value.newConversation && !exists(id))) {
                updateLiveNode(node.id, change)
            } else {
                saveLocked(node.id, change)
            }
        }
    }

    internal suspend fun commitContinuation(
        target: MessageNode,
        text: String,
        finishReason: String?,
        saveLocked: suspend (Conversation) -> Boolean,
    ): Boolean = saveMutex.withLock {
        currentCoroutineContext().ensureActive()
        val latest = state.value
        val tail = latest.messageNodes.lastOrNull() ?: return@withLock false
        val message = tail.messages.getOrNull(tail.selectIndex) ?: return@withLock false
        if (deleted || !contentTrusted || latest.messageLoadIncomplete || tail.id != target.id ||
            message.role != MessageRole.ASSISTANT || message.id != target.currentMessage.id ||
            message.parts != target.currentMessage.parts
        ) return@withLock false
        val continued = message.copy(
            parts = message.parts + UIMessagePart.Text("\n\n$text"),
            finishReason = finishReason,
        )
        withContext(NonCancellable) {
            saveLocked(latest.upsertMessage(tail.id, continued).copy(updateAt = Instant.now()))
        }
    }

    // Called under saveMutex after deletion succeeds. Do not join jobs while holding it.
    @Synchronized
    internal fun markDeleted() {
        deleted = true
        unsavedGreetings = false
        messageQueue.pause()
        messageQueue.state.value.messages.forEach { messageQueue.remove(it.id) }
        translations.values.toList().forEach { it.cancel() }
        cancelJobs()
        _state.value = Conversation.ofId(id, assistantId = state.value.assistantId)
        committedNodes = emptyList()
    }

    // 页面切换和 SSE 重连只加载一次；活跃 session 的内存状态始终优先。
    suspend fun initialize(load: suspend () -> Conversation) {
        initializationMutex.withLock {
            if (initialized) return
            val conversation = load()
            synchronized(this) {
                // 加载挂起期间可能已经通过保存或编辑写入了更新的状态。
                if (!initialized && !deleted) {
                    unsavedGreetings = conversation.newConversation
                    committedNodes = conversation.messageNodes
                    updateConversation(conversation)
                }
            }
        }
    }

    /** 用数据库里的真实内容重新填充，并恢复可信标记。 */
    @Synchronized
    fun rehydrate(conversation: Conversation) {
        if (deleted) return
        unsavedGreetings = false
        _state.value = conversation
        committedNodes = conversation.messageNodes
        contentTrusted = true
    }

    @Synchronized
    fun updateConversation(conversation: Conversation) {
        if (deleted) return
        require(conversation.id == id)
        _state.value = conversation
        initialized = true
    }

    private var greetingChosen = false

    private fun canSelectGreeting(expectedNodes: List<MessageNode>): Boolean {
        val latest = state.value
        return !deleted && initialized && contentTrusted && !greetingChosen && latest.newConversation &&
            latest.messageNodes == expectedNodes && unsavedGreetings
    }

    // Check before executing macros. Saves, translations, edits and deletion use this same mutex.
    internal suspend fun resolveDraftGreeting(expectedNodes: List<MessageNode>, render: suspend () -> UIMessage) {
        saveMutex.withLock {
            if (!synchronized(this) { canSelectGreeting(expectedNodes) }) return
            withContext(NonCancellable) { selectDraftGreeting(expectedNodes, render()) }
        }
    }

    @Synchronized
    internal fun selectDraftGreeting(expectedNodes: List<MessageNode>, greeting: UIMessage) {
        if (!canSelectGreeting(expectedNodes)) return
        val nodes = if (expectedNodes.any { node -> node.messages.any { it.id == greeting.id } }) {
            expectedNodes.map { node ->
                val index = node.messages.indexOfFirst { it.id == greeting.id }
                if (index < 0) node else node.copy(
                    messages = node.messages.toMutableList().also { it[index] = greeting }, selectIndex = index,
                )
            }
        } else {
            // 未合并的备选开场白没有预设 ID，只替换默认助手消息，保留其他预设轮次。
            val opening = expectedNodes.indexOfFirst { it.role == MessageRole.ASSISTANT }
            expectedNodes.toMutableList().apply {
                if (opening < 0) {
                    add(MessageNode.of(greeting))
                } else {
                    val node = this[opening]
                    this[opening] = node.copy(messages = node.messages.toMutableList().also { it[node.selectIndex] = greeting })
                }
            }
        }
        greetingChosen = true
        unsavedGreetings = true
        committedNodes = nodes
        updateConversation(state.value.copy(messageNodes = nodes))
    }

    // 未初始化时只改内存不置初始化标记，否则 initialize 整段跳过、开场白插不进来
    fun updateDraftState(transform: (Conversation) -> Conversation) {
        synchronized(this) {
            if (deleted) return
            if (initialized) updateConversation(transform(_state.value))
            else _state.value = transform(_state.value)
        }
    }

    // 元数据先应用到最新内存状态；落库只更新对应列，不能用旧消息快照覆盖流式输出。
    internal suspend fun updateMetadata(
        update: (Conversation) -> Conversation,
        persist: suspend (Conversation) -> Unit,
    ) {
        saveMutex.withLock {
            if (deleted) return@withLock
            val updated = synchronized(this) {
                update(state.value).also(::updateConversation)
            }
            persist(updated)
        }
    }

    // 先等编辑落盘，再取最新状态。save 已在锁内，不能再调用会获取 saveMutex 的入口。
    suspend fun finishGeneration(save: suspend (Conversation) -> Unit): Conversation =
        withContext(NonCancellable) {
            saveMutex.withLock {
                val conversation = synchronized(this@ConversationSession) {
                    val current = state.value
                    current.copy(
                        messageNodes = current.messageNodes.map { node ->
                            node.copy(messages = node.messages.map { it.finishReasoning() })
                        },
                        updateAt = Instant.now(),
                    ).also(::updateConversation)
                }
                save(conversation)
                state.value
            }
        }

    // 从队列取出到写入会话历史之间，附件仍需作为有效引用保留。
    @Volatile
    var submittingMessage: QueuedMessage? = null
        internal set

    // 原子引用计数
    private val refCount = AtomicInteger(0)

    // 处理状态（如 OCR 识别中）
    val processingStatus = MutableStateFlow<String?>(null)

    // 生成任务（内聚在 session 中）
    private val _generationJob = MutableStateFlow<Job?>(null)
    // Keep insertion order for cancelJobs; the registry must not take the session monitor.
    private val activeJobs = mutableSetOf<Job>()
    @Volatile
    private var hasGenerationWork = false
    @Volatile
    private var failed = false
    internal val reusable: Boolean get() = !deleted && contentTrusted && !failed

    internal fun recordFailure(cause: Throwable) {
        if (cause !is CancellationException) failed = true
    }

    val generationJob: StateFlow<Job?> = _generationJob.asStateFlow()
    val isGenerating: Boolean get() = _generationJob.value?.isActive == true
    val isInUse: Boolean
        get() = refCount.get() > 0 || _generationJob.value != null ||
                hasGenerationWork || translations.isNotEmpty() || submittingMessage != null ||
                processingStatus.value != null || initializationMutex.isLocked || saveMutex.isLocked ||
                messageQueue.state.value.messages.isNotEmpty()

    internal val hasReferences: Boolean get() = refCount.get() > 0

    fun acquire(): Int = refCount.incrementAndGet()

    fun release(): Int = refCount.updateAndGet { (it - 1).coerceAtLeast(0) }.also {
        if (it == 0) onIdle(id)
    }

    @Synchronized
    fun setJob(job: Job?, cancelPrevious: Boolean = true) {
        val previous = _generationJob.value
        _generationJob.value = job
        if (cancelPrevious) previous?.cancel()
        if (job != null) activeJobs.add(job)
        hasGenerationWork = activeJobs.isNotEmpty()
        job?.invokeOnCompletion { cause ->
            synchronized(this) {
                activeJobs.remove(job)
                // Also propagate cancellation when a queued coroutine never entered its body.
                if (!cancelPrevious && cause is CancellationException) previous?.cancel()
                // A replaced job must not clear or advance its successor.
                try {
                    if (_generationJob.compareAndSet(job, null)) {
                        if (cause != null) recordFailure(cause)
                        onGenerationFinished(id, cause)
                    }
                } finally {
                    hasGenerationWork = activeJobs.isNotEmpty()
                    if (!hasGenerationWork) scheduleIdleCheck()
                }
            }
        }
        job?.start()
    }

    fun getJob(): Job? = _generationJob.value

    @Synchronized
    fun cancelJobs(): List<Job> = activeJobs.toList().also { jobs ->
        // Cancel waiters first so a predecessor finishing cannot start the next approval.
        jobs.asReversed().forEach { it.cancel() }
    }

    private fun scheduleIdleCheck() {
        if (!hasReferences) scope.launch { onIdle(id) }
    }

    @Synchronized
    fun cleanup() {
        translations.values.toList().forEach { it.cancel() }
        _generationJob.value = null
        cancelJobs()
    }
}

/** Bind each streamed reply once. A removed message must never become a new branch on the next chunk. */
internal class GenerationTargets(private val source: Conversation, private val inputSize: Int) {
    // A refused checkpoint must never fall back to a whole-history write in onCompletion.
    @Volatile
    var deferFinalSave = false
    private val reply = source.messageNodes.getOrNull(inputSize)
    private val tail = source.messageNodes.getOrNull(inputSize - 1)
    private val targets = mutableMapOf<Uuid, Uuid>()
    private var lastReplyId: Uuid? = null

    fun completionPreview(current: Conversation, cause: Throwable?): String? {
        if (cause != null) return null
        val id = lastReplyId ?: return null
        if (source.getMessageNodeByMessageId(id) != null) return null
        val message = current.getMessageNodeByMessageId(id)?.currentMessage ?: return null
        if (message.id != id || message.role != MessageRole.ASSISTANT || message.generationInterrupted) return null
        return message.toText().trim().take(50).takeIf { it.isNotBlank() }
    }

    fun merge(current: Conversation, messages: List<UIMessage>): Conversation {
        if (messages.isEmpty() || messages.size < inputSize) return current
        var result = current
        for (index in minOf(inputSize, messages.lastIndex)..messages.lastIndex) {
            val message = messages[index]
            val bound = targets[message.id]
            val nodeId = when {
                bound != null -> {
                    val node = result.messageNodes.lastOrNull { it.id == bound } ?: break
                    if (node.messages.none { it.id == message.id }) break
                    bound
                }
                index < inputSize -> {
                    // Tool results may update the last input in place.
                    if (tail == null || tail.currentMessage.id != message.id) break
                    if (result.getMessageNodeByMessageId(message.id)?.id != tail.id) break
                    tail.id
                }
                index == inputSize && reply != null -> {
                    if (tail != null && result.messageNodes.firstOrNull { it.id == tail.id }?.currentMessage?.id != tail.currentMessage.id) break
                    val node = result.messageNodes.firstOrNull { it.id == reply.id } ?: break
                    if (node.currentMessage.id != reply.currentMessage.id) break
                    reply.id
                }
                else -> {
                    val previous = messages.getOrNull(index - 1)
                    if (result.messageNodes.lastOrNull()?.currentMessage?.id != previous?.id) break
                    Uuid.random()
                }
            }
            targets[message.id] = nodeId
            result = result.upsertMessage(nodeId, message)
            if (index >= inputSize && message.role == MessageRole.ASSISTANT) lastReplyId = message.id
        }
        return result
    }
}

/** Serialize approval saves without cancelling earlier decisions; stopping cancels the whole chain. */
internal suspend fun afterPreviousGeneration(previous: Job?, block: suspend () -> Unit) {
    try {
        previous?.join()
        block()
    } catch (e: CancellationException) {
        previous?.cancel()
        withContext(NonCancellable) { previous?.join() }
        throw e
    }
}
