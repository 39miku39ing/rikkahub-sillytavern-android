package me.rerere.rikkahub.service

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.toMessageNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.uuid.Uuid

@OptIn(ExperimentalCoroutinesApi::class)
class ConversationSessionEditCacheTest {
    @Test
    fun `edit and queued favorite write survive eviction pressure then reopen warm and expire once`() = runTest {
        val removed = mutableListOf<Uuid>()
        val manager = ConversationSessionManager(
            scope = backgroundScope,
            createInitialConversation = { Conversation.ofId(it) },
            onGenerationFinished = { _, _ -> },
            onSessionRemoved = { removed.add(it) },
        )
        val id = Uuid.random()
        val session = manager.acquire(id)
        val original = UIMessage.user("before").toMessageNode()
        val replacement = listOf(UIMessagePart.Text("after"))
        session.initialize { session.state.value.copy(messageNodes = listOf(original)) }

        fun applyPressure() {
            val idle = List(4) { manager.acquire(Uuid.random()).also { it.release() } }
            assertNull(manager.get(idle.first().id))
            idle.drop(1).forEach { assertSame(it, manager.get(it.id)) }
            assertSame(session, manager.get(id))
            assertFalse(id in removed)
        }

        val edit = async {
            session.editMessageOptimistically(
                messageId = original.currentMessage.id,
                prepare = { replacement },
                isCurrent = { manager.get(id) === session },
            ) { _, _, _, valid ->
                delay(31_000)
                valid()
            }
        }
        runCurrent()
        var favoriteStarted = false
        val favorite = async {
            session.saveMutex.withLock {
                session.updateCommittedNodeFields(original.id, { it.copy(isFavorite = true) }) { base, _, valid ->
                    favoriteStarted = true
                    assertEquals(replacement, base.messageNodes.single().currentMessage.parts)
                    delay(31_000)
                    valid()
                }
            }
        }
        runCurrent()
        // Leave the page: only the in-flight save protects the session from trimming.
        manager.release(id)
        assertFalse(session.hasReferences)
        applyPressure()
        advanceTimeBy(30_000)
        runCurrent()
        assertSame(session, manager.get(id))
        assertFalse(favoriteStarted)
        assertEquals(original, session.committedNodes.single())
        assertEquals(replacement, session.state.value.messageNodes.single().currentMessage.parts)

        advanceTimeBy(1_000)
        runCurrent()
        assertTrue(edit.await())
        assertTrue(favoriteStarted)
        applyPressure()
        advanceTimeBy(30_000)
        runCurrent()
        assertFalse(favorite.isCompleted)
        assertSame(session, manager.get(id))
        assertFalse(session.committedNodes.single().isFavorite)

        favorite.await()
        assertFalse(session.isInUse)
        manager.withSession(id) { warm ->
            assertSame(session, warm)
            warm.initialize { error("Unexpected reload after save") }
            val saved = warm.committedNodes.single()
            assertTrue(saved.isFavorite)
            assertEquals(replacement, saved.currentMessage.parts)
            assertEquals(saved, warm.state.value.messageNodes.single())
        }
        advanceTimeBy(30_000)
        assertSame(session, manager.get(id))
        runCurrent()
        assertNull(manager.get(id))
        assertEquals(1, removed.count { it == id })
    }
}
