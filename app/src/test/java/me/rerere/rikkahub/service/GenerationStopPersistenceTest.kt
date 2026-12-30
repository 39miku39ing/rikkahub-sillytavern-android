package me.rerere.rikkahub.service

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.deleteMessage
import me.rerere.rikkahub.data.model.editMessage
import me.rerere.rikkahub.data.model.toMessageNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.uuid.Uuid

class GenerationStopPersistenceTest {
    private val question = UIMessage.user("question")
    private val original = UIMessage.assistant("original")
    private val partial = UIMessage.assistant("partial")
    private val complete = partial.copy(parts = UIMessage.assistant("complete").parts)
    private val source = Conversation.ofId(
        Uuid.random(),
        messages = listOf(question.toMessageNode(), original.toMessageNode(), UIMessage.user("later").toMessageNode()),
    )

    @Test
    fun `only accepted assistant output from a successful turn has a completion preview`() {
        val targets = GenerationTargets(source, 1)
        assertNull(targets.completionPreview(source, null))
        val first = targets.merge(source, listOf(question, partial))
        assertNull(targets.completionPreview(first, CancellationException("stopped")))
        assertNull(targets.completionPreview(first, IllegalStateException("provider failed")))
        val final = targets.merge(first, listOf(question, complete))
        assertEquals("complete", targets.completionPreview(final, null))
        assertNull(targets.completionPreview(source, null))
        val old = GenerationTargets(source, 1)
        assertNull(old.completionPreview(old.merge(source, listOf(question, original)), null))
        val userOnly = GenerationTargets(source, 3)
        val user = userOnly.merge(source, source.currentMessages + UIMessage.user("later input"))
        assertNull(userOnly.completionPreview(user, null))
    }

    @Test
    fun `queued edits and deletes read the result of the preceding save`() = runTest {
        val session = ConversationSession(source.id, source, this, {})
        val saved = mutableListOf<Conversation>()
        suspend fun persist(updated: Conversation) {
            assertTrue(session.saveMutex.isLocked)
            kotlinx.coroutines.yield()
            session.updateConversation(updated)
            saved += updated
        }
        val last = source.currentMessages.last().id
        launch { session.mutateMessages({ checkNotNull(it.deleteMessage(question.id)) }, ::persist) }
        launch { session.mutateMessages({ it.editMessage(original.id, complete.parts) }, ::persist) }
        launch { session.mutateMessages({ checkNotNull(it.deleteMessage(last)) }, ::persist) }
        testScheduler.advanceUntilIdle()
        assertEquals(listOf(2, 2, 1), saved.map { it.messageNodes.size })
        assertEquals("complete", saved.last().currentMessages.single().toText())
        assertEquals(original, saved.last().messageNodes.single().messages.first())
    }

    @Test
    fun `deletion cancels translations and rejects late writes`() = runTest {
        val session = ConversationSession(source.id, source, this, {})
        val job = launch { awaitCancellation() }
        assertTrue(session.trackTranslation(job))
        session.saveMutex.lock()
        val waiter = launch(start = CoroutineStart.UNDISPATCHED) {
            session.mutateMessages({ it.copy(title = "stale") }) { error("deleted conversation saved") }
        }
        session.markDeleted()
        session.saveMutex.unlock()
        waiter.join()
        assertTrue(job.isCancelled)
        assertFalse(session.trackTranslation(Job().also { it.cancel() }))
        session.updateConversation(source)
        assertTrue(session.state.value.messageNodes.isEmpty())
    }

    @Test
    fun `metadata updates preserve a streaming reply across finish`() = runTest {
        val targets = GenerationTargets(source, 3)
        val session = ConversationSession(source.id, source, this, {})
        session.updateConversation(targets.merge(source, source.currentMessages + partial))
        session.updateMetadata({ it.copy(title = "new", isPinned = true) }) {
            assertEquals(partial, it.currentMessages.last())
        }
        session.updateDraftState { targets.merge(it, source.currentMessages + complete) }
        session.finishGeneration {
            assertEquals("new", it.title)
            assertTrue(it.isPinned)
            assertEquals(complete, it.currentMessages.last())
        }
        Unit
    }

    @Test
    fun `regeneration stays on its original node after switching branches`() {
        val targets = GenerationTargets(source, 1)
        val first = targets.merge(source, listOf(question, partial))
        assertEquals(3, first.messageNodes.size)
        assertEquals(partial, first.currentMessages[1])
        val switched = first.copy(messageNodes = first.messageNodes.map { it.copy(selectIndex = 0) })
        val final = targets.merge(switched, listOf(question, complete))
        assertEquals(source.currentMessages, final.currentMessages)
        assertEquals(listOf(original, complete), final.messageNodes[1].messages)
        assertEquals(source.messageNodes.map { it.id }, final.messageNodes.map { it.id })
        assertSame(source, targets.merge(source, listOf(question, complete)))
    }

    @Test
    fun `repeated chunks do not append duplicates or restore deleted replies`() {
        val targets = GenerationTargets(source, 3)
        val first = targets.merge(source, source.currentMessages + partial)
        val final = targets.merge(first, source.currentMessages + complete)
        assertEquals(source.currentMessages + complete, final.currentMessages)
        assertSame(source, targets.merge(source, source.currentMessages + complete))
    }

    @Test
    fun `cancelled generation waits for edit and saves latest state exactly once`() = runTest {
        val session = ConversationSession(source.id, source, this, {})
        val saved = mutableListOf<Conversation>()
        session.saveMutex.lock()
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                session.finishGeneration { saved.add(it) }
            }
        }
        job.cancel()
        testScheduler.runCurrent()
        assertFalse(job.isCompleted)
        val edited = source.copy(messageNodes = source.messageNodes.dropLast(1))
        session.updateConversation(edited)
        session.saveMutex.unlock()
        job.join()
        assertEquals(edited.messageNodes, saved.single().messageNodes)
        assertFalse(session.saveMutex.isLocked)
    }

    @Test
    fun `completion and pending tool cleanup never insert a deleted conversation`() {
        val code = sequenceOf("", "app/", "../app/").map {
            File("${it}src/main/java/me/rerere/rikkahub/service/ChatService.kt")
        }.first { it.isFile }.readText()
        val completion = code.substringAfter("session.finishGeneration {").substringBefore("private fun checkInvalidMessages")
        assertTrue(completion.contains("saveConversationLocked(conversationId, completed, session, existingOnly = true)"))
        assertFalse(completion.contains("saveConversation("))
        val cleanup = code.substringAfter("private suspend fun finishInterruptedPendingToolsLocked(").substringBefore("\n    }")
        assertTrue(cleanup.contains("session.saveCheckpointLocked("))
        assertTrue(cleanup.contains("sessionManager.get(session.id) === session"))
        val translation = code.substringAfter("fun translateMessage(").substringBefore("private suspend fun mutateMessages(")
        assertTrue(translation.contains("existingOnly = true"))
        assertFalse(translation.contains("saveConversation("))
        val write = code.substringAfter("private suspend fun saveConversationLocked(")
        assertTrue(write.indexOf("if (!exists && existingOnly) return") in 0 until write.indexOf("conversationRepo.insertConversation("))
    }
}
