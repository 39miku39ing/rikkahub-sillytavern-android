package me.rerere.rikkahub.service

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.MessageNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.uuid.Uuid

@OptIn(ExperimentalCoroutinesApi::class)
class ConversationSessionIdleTest {
    private fun TestScope.manager(removed: MutableList<Uuid> = mutableListOf()) = ConversationSessionManager(
        scope = backgroundScope,
        createInitialConversation = { Conversation.ofId(it) },
        onGenerationFinished = { _, _ -> },
        onSessionRemoved = { removed.add(it) },
    )

    @Test
    fun `combined byte budget evicts least recently used before count limit`() = runTest {
        val manager = manager()
        fun open() = manager.acquire(Uuid.random()).also { session ->
            val node = MessageNode(messages = listOf(UIMessage.user("x".repeat(800_000))))
            session.publishCommitted(session.state.value.copy(messageNodes = listOf(node)))
            session.release()
        }
        val first = open()
        val second = open()
        assertSame(first, manager.acquire(first.id))
        first.release()
        val third = open()
        assertNull(manager.get(second.id))
        assertSame(first, manager.get(first.id))
        assertSame(third, manager.get(third.id))
        manager.cleanup()
    }

    @Test
    fun `large imports hidden branches and incomplete histories bypass retention without displacing small chats`() = runTest {
        val manager = manager()
        val recent = List(3) { manager.acquire(Uuid.random()).also { it.release() } }
        val small = UIMessage.user("visible")
        val large = "x".repeat(1_100_000)
        val node = MessageNode(messages = listOf(small))
        val tool = UIMessagePart.Tool("id", "lookup", "{}", output = listOf(UIMessagePart.Text(large)))
        for (nodes in listOf(
            List(1025) { node },
            listOf(node.copy(messages = listOf(small, small.copy(mvuData = large)))),
            listOf(node.copy(messages = listOf(small.copy(parts = listOf(tool))))),
            emptyList(),
        )) {
            val session = manager.acquire(Uuid.random())
            session.publishCommitted(session.state.value.copy(messageNodes = nodes, messageLoadIncomplete = nodes.isEmpty()))
            manager.acquire(session.id)
            session.release()
            assertSame(session, manager.get(session.id))
            session.release()
            assertNull(manager.get(session.id))
        }
        recent.forEach { assertSame(it, manager.get(it.id)) }
        manager.cleanup()
    }

    @Test
    fun `concurrent cold opens share one load and publish only the complete conversation`() = runTest {
        val manager = manager()
        val id = Uuid.random()
        val gate = CompletableDeferred<Unit>()
        val full = Conversation.ofId(id).copy(messageNodes = listOf(MessageNode(messages = listOf(UIMessage.user("full")))))
        var loads = 0
        val readers = List(2) {
            async {
                manager.withSession(id) { session ->
                    session.initialize {
                        loads++
                        gate.await()
                        full
                    }
                    session
                }
            }
        }
        runCurrent()
        repeat(4) { manager.acquire(Uuid.random()).release() }
        val active = checkNotNull(manager.get(id))
        assertTrue(active.state.value.messageNodes.isEmpty())
        gate.complete(Unit)
        readers.forEach { assertSame(active, it.await()) }
        manager.withSession(id) { warm ->
            assertSame(active, warm)
            warm.initialize { error("unexpected reload") }
            assertSame(full, warm.state.value)
        }
        assertEquals(1, loads)
        manager.cleanup()
    }

    @Test
    fun `reopening promotes a session and the fourth idle session evicts the oldest`() = runTest {
        val removed = mutableListOf<Uuid>()
        val manager = manager(removed)
        val sessions = List(3) { manager.acquire(Uuid.random()).also { it.release() } }
        assertSame(sessions[0], manager.getOrCreate(sessions[0].id))
        manager.acquire(Uuid.random()).release()
        assertEquals(listOf(sessions[1].id), removed)
        assertEquals(3, manager.snapshot().size)
        assertNull(manager.get(sessions[1].id))
        manager.cleanup()
        advanceTimeBy(31_000)
        assertEquals(1, removed.size)
    }

    @Test
    fun `reacquiring cancels the old deadline and release grants a full idle window`() = runTest {
        val manager = manager()
        val session = manager.acquire(Uuid.random())
        session.release()
        advanceTimeBy(20_000)
        assertSame(session, manager.acquire(session.id))
        advanceTimeBy(31_000)
        assertSame(session, manager.get(session.id))
        session.release()
        advanceTimeBy(30_000)
        assertSame(session, manager.get(session.id))
        runCurrent()
        assertNull(manager.get(session.id))
    }

    @Test
    fun `capacity and timeout protect unfinished work even after the generation slot clears`() = runTest {
        val manager = manager()
        val generation = Job()
        val translation = Job()
        val busy = List(4) { manager.acquire(Uuid.random()) }
        busy[0].setJob(generation)
        busy[0].setJob(null, cancelPrevious = false)
        busy[1].trackTranslation(translation)
        busy[2].messageQueue.enqueue(listOf(UIMessagePart.Text("pending")))
        busy[2].messageQueue.pause()
        busy[3].saveMutex.lock()
        busy.forEach { it.release() }
        repeat(4) { manager.acquire(Uuid.random()).release() }
        assertEquals(7, manager.snapshot().size)
        advanceTimeBy(31_000)
        busy.forEach { assertSame(it, manager.get(it.id)) }
        assertTrue(generation.isActive && translation.isActive)
        generation.complete()
        translation.complete()
        busy[2].messageQueue.remove(busy[2].messageQueue.state.value.messages.single().id)
        busy[3].saveMutex.unlock()
        advanceTimeBy(31_000)
        assertTrue(manager.snapshot().isEmpty())
    }

    @Test
    fun `failed operation propagates and releases the invalid session`() = runTest {
        val manager = manager()
        val id = Uuid.random()
        val failure = IllegalStateException("load failed")
        val result = runCatching { manager.withSession<Unit>(id) { throw failure } }
        assertSame(failure, result.exceptionOrNull())
        assertNull(manager.get(id))
    }

    @Test
    fun `deleted untrusted and failed sessions cannot be reused after release`() = runTest {
        val manager = manager()
        val sessions = List(3) { manager.acquire(Uuid.random()) }
        sessions[0].markDeleted()
        sessions[1].contentTrusted = false
        val job = Job()
        sessions[2].setJob(job)
        job.completeExceptionally(IllegalStateException("generation failed"))
        sessions.forEach {
            it.release()
            assertNull(manager.get(it.id))
            assertNotSame(it, manager.getOrCreate(it.id))
        }
        manager.cleanup()
    }
}
