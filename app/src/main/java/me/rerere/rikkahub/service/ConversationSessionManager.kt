package me.rerere.rikkahub.service

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import me.rerere.rikkahub.data.model.Conversation
import kotlin.uuid.Uuid

private const val MAX_IDLE_SESSIONS = 3
private const val IDLE_TIMEOUT_MS = 30_000L

/** Owns runtime sessions; loading, persistence and message dispatch belong to ChatService. */
class ConversationSessionManager(
    private val scope: CoroutineScope,
    private val createInitialConversation: (Uuid) -> Conversation,
    private val onGenerationFinished: (ConversationSession, Throwable?) -> Unit,
    // 会话没有页面引用也不在生成，被回收了
    private val onSessionRemoved: (Uuid) -> Unit = {},
) {
    private val lock = Any()
    private val sessions = MutableStateFlow<Map<Uuid, ConversationSession>>(emptyMap())
    // Oldest first. A timer also retries transient work (e.g. a save or a paused queue).
    private val idleChecks = linkedMapOf<ConversationSession, Job>()

    fun get(conversationId: Uuid): ConversationSession? = sessions.value[conversationId]

    fun snapshot(): List<ConversationSession> = sessions.value.values.toList()

    fun getOrCreate(conversationId: Uuid): ConversationSession = obtain(conversationId, false)

    fun acquire(conversationId: Uuid): ConversationSession = obtain(conversationId, true)

    private fun obtain(id: Uuid, acquire: Boolean): ConversationSession {
        val removed = mutableListOf<ConversationSession>()
        val result = synchronized(lock) {
            val existing = get(id)
            if (existing != null && !existing.reusable && !existing.isInUse) {
                detach(existing, removed)
            }
            val session = get(id) ?: create(id)
            idleChecks.remove(session)?.cancel()
            if (acquire) {
                session.acquire()
            } else if (!session.hasReferences) {
                watch(session)
                trim(removed, obtaining = session)
            }
            session
        }
        dispose(removed)
        return result
    }

    private fun create(conversationId: Uuid): ConversationSession {
        lateinit var session: ConversationSession
        session = ConversationSession(
            id = conversationId,
            initial = createInitialConversation(conversationId),
            scope = scope,
            onIdle = { checkIdle(session) },
            onGenerationFinished = { id, cause ->
                if (get(id) === session) onGenerationFinished(session, cause)
            },
        )
        // Publish the actual registry, so collectors never observe a version before insertion.
        sessions.value = sessions.value + (conversationId to session)
        return session
    }

    fun release(conversationId: Uuid) {
        get(conversationId)?.release()
    }

    suspend fun <T> withSession(
        conversationId: Uuid,
        block: suspend (ConversationSession) -> T,
    ): T {
        val session = acquire(conversationId)
        try {
            return block(session)
        } catch (cause: Throwable) {
            session.recordFailure(cause)
            throw cause
        } finally {
            session.release()
        }
    }

    fun launchWithSession(
        conversationId: Uuid,
        block: suspend (ConversationSession) -> Unit,
    ): Job = scope.launch { withSession(conversationId, block) }

    private fun watch(session: ConversationSession) {
        val timer = scope.launch(start = CoroutineStart.LAZY) {
            delay(IDLE_TIMEOUT_MS)
            checkIdle(session, coroutineContext[Job])
        }
        idleChecks[session] = timer
        timer.start()
    }

    private fun checkIdle(session: ConversationSession, expired: Job? = null) {
        val removed = mutableListOf<ConversationSession>()
        synchronized(lock) {
            if (get(session.id) !== session) return
            if (expired != null && idleChecks[session] !== expired) return
            idleChecks.remove(session)?.takeUnless { it === expired }?.cancel()
            if (session.hasReferences) return
            if (!session.isInUse && (expired != null || !session.reusable)) {
                detach(session, removed)
            } else {
                watch(session)
            }
            trim(removed)
        }
        dispose(removed)
    }

    private fun trim(removed: MutableList<ConversationSession>, obtaining: ConversationSession? = null) {
        var remaining = IDLE_BUDGET_BYTES
        var slots = MAX_IDLE_SESSIONS
        for (session in idleChecks.keys.toList().asReversed()) {
            if (session.isInUse) continue
            val bytes = if (session.reusable && slots > 0) session.idleWeight() else null
            if (bytes == null || bytes > remaining) {
                // A non-pinning getOrCreate must never hand out a detached session. Its timer
                // remains armed; release, work completion or the next trim will reconsider it.
                if (session !== obtaining) detach(session, removed)
                if (bytes != null) slots = 0 // evict the entire older suffix in LRU order
            } else {
                remaining -= bytes
                slots--
            }
        }
    }

    private fun detach(session: ConversationSession, removed: MutableList<ConversationSession>) {
        if (session.isInUse || get(session.id) !== session) return
        idleChecks.remove(session)?.cancel()
        sessions.value = sessions.value - session.id
        removed.add(session)
    }

    private fun dispose(removed: List<ConversationSession>) {
        // Job completion can call back into the registry; never hold its lock during cleanup.
        removed.forEach {
            it.cleanup()
            onSessionRemoved(it.id)
        }
    }

    fun cleanup() {
        val removed = synchronized(lock) {
            idleChecks.values.forEach { it.cancel() }
            idleChecks.clear()
            snapshot().also { sessions.value = emptyMap() }
        }
        removed.forEach { it.cleanup() }
    }

    fun getConversationFlow(conversationId: Uuid): StateFlow<Conversation> =
        getOrCreate(conversationId).state

    fun getProcessingStatusFlow(conversationId: Uuid): StateFlow<String?> =
        getOrCreate(conversationId).processingStatus

    fun getMessageQueueFlow(conversationId: Uuid): StateFlow<MessageQueueState> =
        getOrCreate(conversationId).messageQueue.state

    fun getGenerationJobStateFlow(conversationId: Uuid): Flow<Job?> =
        sessions.map { it[conversationId] }.distinctUntilChanged().flatMapLatest { session ->
            session?.generationJob ?: flowOf(null)
        }

    fun getConversationJobs(): Flow<Map<Uuid, Job?>> = sessions.flatMapLatest { current ->
        if (current.isEmpty()) {
            flowOf(emptyMap())
        } else {
            combine(current.values.map { session ->
                session.generationJob.map { session.id to it }
            }) { pairs ->
                pairs.filter { it.second != null }.toMap()
            }
        }
    }
}
