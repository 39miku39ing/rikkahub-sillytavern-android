package me.rerere.rikkahub.service

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.MessageNode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import kotlin.uuid.Uuid

@OptIn(ExperimentalCoroutinesApi::class)
class ClientConversationReferenceTest {
    private fun TestScope.manager() = ConversationSessionManager(
        scope = backgroundScope,
        createInitialConversation = { Conversation.ofId(it) },
        onGenerationFinished = { _, _ -> },
    )

    private inline fun <T> ConversationSessionManager.client(id: Uuid, block: () -> T) =
        withClientReference(id, { acquire(it) }, ::release, block)

    private fun largeChat(id: Uuid): Conversation {
        val node = MessageNode(messages = listOf(UIMessage.user("synthetic")))
        return Conversation.ofId(id).copy(messageNodes = List(1025) { node })
    }

    @Test
    fun `request reads initialized large history before final release`() = runTest {
        val manager = manager()
        val id = Uuid.random()
        val full = largeChat(id)
        val result = manager.client(id) {
            manager.withSession(id) { it.initialize { full } }
            manager.getConversationFlow(id).value
        }
        assertSame(full, result)
        assertNull(manager.get(id))
    }

    @Test
    fun `stream survives timeout and LRU pressure and releases on disconnect`() = runTest {
        val manager = manager()
        val id = Uuid.random()
        val stream = launch {
            manager.client(id) {
                manager.withSession(id) { it.initialize { Conversation.ofId(id) } }
                awaitCancellation()
            }
        }
        runCurrent()
        val original = checkNotNull(manager.get(id))
        repeat(5) { manager.acquire(Uuid.random()).release() }
        advanceTimeBy(31_000)
        assertSame(original, manager.get(id))
        stream.cancelAndJoin()
        assertFalse(original.hasReferences)
        advanceTimeBy(31_000)
        assertNull(manager.get(id))
    }

    @Test
    fun `generation keeps group history through page disposal and cancellation cleanup`() = runTest {
        val manager = manager()
        val id = Uuid.random()
        val page = manager.acquire(id)
        val full = largeChat(id)
        manager.withSession(id) { it.initialize { full } }
        var finalState: Conversation? = null
        val job = launch {
            manager.client(id) {
                try {
                    awaitCancellation()
                } finally {
                    finalState = manager.getConversationFlow(id).value
                }
            }
        }
        runCurrent()
        manager.release(id)
        assertSame(page, manager.get(id))
        job.cancelAndJoin()
        assertSame(full, finalState)
        assertNull(manager.get(id))
    }

    @Test
    fun `failed initialization releases client and temporary references`() = runTest {
        val manager = manager()
        val id = Uuid.random()
        val failure = IllegalStateException("synthetic failure")
        val caught = runCatching {
            manager.client(id) {
                manager.withSession(id) { it.initialize { throw failure } }
            }
        }.exceptionOrNull()
        assertSame(failure, caught)
        assertNull(manager.get(id))
    }
}
