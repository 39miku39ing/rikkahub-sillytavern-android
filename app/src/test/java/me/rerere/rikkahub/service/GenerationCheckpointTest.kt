package me.rerere.rikkahub.service

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import me.rerere.ai.ui.ToolApprovalState
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.GenerationChunk
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.ConversationConfig
import me.rerere.rikkahub.data.model.toMessageNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.uuid.Uuid

class GenerationCheckpointTest {
    private val question = UIMessage.user("question")
    private val source = Conversation.ofId(Uuid.random(), messages = listOf(question.toMessageNode()))
    private val call = UIMessagePart.Tool("one", "example", "{}", approvalState = ToolApprovalState.Approved)
    private val result = call.copy(output = listOf(UIMessagePart.Text("saved result")))
    private val reply = UIMessage.assistant("working").copy(parts = listOf(call), generationInterrupted = true)

    @Test
    fun `trigger and continue prepare the conversation before generation starts`() {
        val code = sequenceOf("", "app/", "../app/").map {
            File("${it}src/main/java/me/rerere/rikkahub/service/ChatService.kt")
        }.first { it.isFile }.readText()
        for (name in listOf("triggerGeneration", "continueGeneration")) {
            val entry = code.substringAfter("fun $name(").substringBefore("\n    }")
            assertTrue(entry.indexOf("ensureInitialized(session)") in 0 until entry.indexOf("handleMessageComplete("))
        }
        val continuation = code.substringAfter("fun continueGeneration(").substringBefore("\n    }")
        assertTrue(continuation.indexOf("prepareGenerationRow(session)") in 0 until continuation.indexOf("generateForAssistant("))
        val generation = code.substringAfter("private suspend fun handleMessageComplete(").substringBefore("\n    }")
        assertTrue(generation.indexOf("prepareGenerationRow(session)") in 0 until generation.indexOf("generationLoop.generateText("))
    }

    @Test
    fun `empty draft is inserted before streaming and first tool checkpoint appends one node`() = runTest {
        for (config in listOf(null, ConversationConfig())) {
            val draft = Conversation.ofId(Uuid.random(), newConversation = true).copy(config = config)
            val session = ConversationSession(draft.id, draft, this, {})
            var row: Conversation? = null
            session.insertGenerationDraftIfMissing({ true }, { row != null }) {
                assertTrue(session.saveMutex.isLocked)
                assertTrue(it.messageNodes.isEmpty())
                it.copy(config = it.config ?: ConversationConfig()).also { saved -> row = saved }
            }
            assertEquals(requireNotNull(row), session.state.value)
            val targets = GenerationTargets(draft, 0)
            session.acceptGenerationChunk(targets, GenerationChunk.Messages(listOf(reply.copy(parts = emptyList())))) {
                error("streaming must not flush")
            }
            assertTrue(session.committedNodes.isEmpty())
            session.acceptGenerationChunk(targets, GenerationChunk.Messages(listOf(reply), checkpoint = true)) {
                val node = requireNotNull(session.checkpointNode(it, reply.id))
                assertEquals(reply, node.currentMessage)
                session.publishCommittedNode(node)
                true
            }
            assertEquals(reply, session.committedNodes.single().currentMessage)
        }
    }

    @Test
    fun `generation preparation skips existing rows and never recreates loaded conversations`() = runTest {
        for (draft in listOf(source.copy(newConversation = true), source)) {
            val session = ConversationSession(draft.id, draft, this, {})
            session.insertGenerationDraftIfMissing({ true }, { draft.newConversation }) {
                error("must not overwrite or recreate")
            }
            assertEquals(draft, session.state.value)
        }
    }

    @Test
    fun `deletion during generation row lookup cancels before insert`() = runTest {
        val session = ConversationSession(source.id, source.copy(newConversation = true), this, {})
        val failure = runCatching {
            session.insertGenerationDraftIfMissing({ true }, { session.markDeleted(); false }) {
                error("deleted draft must not be inserted")
            }
        }.exceptionOrNull()
        assertTrue(failure is kotlinx.coroutines.CancellationException)
    }

    @Test
    fun `each tool round survives reload and the final answer clears recovery`() = runTest {
        val session = ConversationSession(source.id, source, this, {})
        val targets = GenerationTargets(source, 1)
        val persisted = mutableListOf<String>()
        suspend fun deliver(message: UIMessage, checkpoint: Boolean) {
            session.acceptGenerationChunk(targets, GenerationChunk.Messages(listOf(question, message), checkpoint)) {
                assertTrue(session.saveMutex.isLocked)
                assertEquals("edited", it.title)
                persisted += Json.encodeToString(it.currentMessages)
                true
            }
        }
        session.updateConversation(source.copy(title = "edited"))
        deliver(reply, true)
        val first = reply.copy(parts = listOf(result))
        deliver(first, true)
        deliver(first.copy(parts = first.parts + UIMessagePart.Text("stream")), false)
        val second = first.copy(parts = first.parts + result.copy(toolCallId = "two"))
        deliver(second, true)
        assertNull(targets.completionPreview(session.state.value, null))
        assertEquals(3, persisted.size)
        val loaded = Json.decodeFromString<List<UIMessage>>(persisted.last())
        val cold = Conversation.ofId(source.id, messages = loaded.map { it.toMessageNode() })
        val reopened = ConversationSession(cold.id, cold, this, {})
        assertNull(reopened.getJob())
        assertEquals(second, reopened.state.value.interruptedReply)
        assertTrue(second.getTools().none { it.canResumeExecution })
        val final = second.copy(parts = second.parts + UIMessagePart.Text("done"), generationInterrupted = false)
        reopened.acceptGenerationChunk(GenerationTargets(cold, 2), GenerationChunk.Messages(listOf(question, final))) {
            error("streaming updates should not flush")
        }
        reopened.finishGeneration {
            assertNull(it.interruptedReply)
            assertEquals(final, it.currentMessages.last())
        }
        Unit
    }

    @Test
    fun `only the last reply can resume after interruption`() {
        val interrupted = UIMessage.assistant("partial").copy(generationInterrupted = true)
        val chat = source.copy(messageNodes = listOf(interrupted.toMessageNode()))
        assertEquals(interrupted, chat.interruptedReply)
        assertNull(chat.copy(messageNodes = chat.messageNodes + question.toMessageNode()).interruptedReply)
    }

    @Test
    fun `unknown effects never replay and pending approvals keep their existing UI`() {
        val mixed = reply.copy(parts = listOf(result, call.copy(toolCallId = "two")))
        val closed = mixed.closeUnknownToolCalls()
        assertEquals(result, closed.getTools().first())
        assertTrue(closed.getTools().all { it.isExecuted && !it.canResumeExecution })
        assertEquals(closed, closed.closeUnknownToolCalls())
        val pending = reply.copy(parts = listOf(call.copy(approvalState = ToolApprovalState.Pending)))
        assertNull(source.copy(messageNodes = listOf(pending.toMessageNode())).interruptedReply)
        assertNull(source.copy(messageNodes = listOf(UIMessage.assistant("legacy").toMessageNode())).interruptedReply)
    }

    @Test
    fun `deleted session rejects queued checkpoint and a refused write stops generation`() = runTest {
        val session = ConversationSession(source.id, source, this, {})
        val targets = GenerationTargets(source, 1)
        val chunk = GenerationChunk.Messages(listOf(question, reply), checkpoint = true)
        val failure = runCatching { session.acceptGenerationChunk(targets, chunk) { false } }.exceptionOrNull()
        assertTrue(failure is IllegalStateException)
        assertTrue(targets.deferFinalSave)
        session.saveMutex.lock()
        var saved = false
        val waiter = launch(start = CoroutineStart.UNDISPATCHED) {
            session.acceptGenerationChunk(targets, chunk) { saved = true; true }
        }
        session.markDeleted()
        session.saveMutex.unlock()
        waiter.join()
        assertTrue(waiter.isCancelled)
        assertFalse(saved)
        assertTrue(session.state.value.messageNodes.isEmpty())
    }

    @Test
    fun `queued rounds compare with committed state and wait for the prior transaction`() = runTest {
        val session = ConversationSession(source.id, source, this, {})
        val targets = GenerationTargets(source, 1)
        val allowWrite = CompletableDeferred<Unit>()
        val saved = mutableListOf<UIMessage>()
        suspend fun emit(message: UIMessage, wait: Boolean) {
            session.acceptGenerationChunk(targets, GenerationChunk.Messages(listOf(question, message), true)) { latest ->
                val node = checkNotNull(session.checkpointNode(latest, message.id))
                if (wait) allowWrite.await()
                assertEquals(saved.lastOrNull() ?: question, session.committedNodes.last().currentMessage)
                saved.add(node.currentMessage)
                session.publishCommittedNode(node)
                true
            }
        }
        val completed = reply.copy(parts = listOf(result))
        launch(start = CoroutineStart.UNDISPATCHED) { emit(reply, true) }
        launch(start = CoroutineStart.UNDISPATCHED) { emit(completed, false) }
        assertTrue(saved.isEmpty())
        assertEquals(reply, session.state.value.currentMessages.last())
        assertEquals(source.messageNodes, session.committedNodes)
        allowWrite.complete(Unit)
        testScheduler.advanceUntilIdle()
        assertEquals(listOf(reply, completed), saved)
        assertEquals(session.state.value.messageNodes, session.committedNodes)
    }

    @Test
    fun `waiting for approval defers indexing and branch or trust changes reject a checkpoint`() = runTest {
        val previous = UIMessage.assistant("old")
        val base = source.copy(messageNodes = source.messageNodes + previous.toMessageNode())
        val session = ConversationSession(base.id, base, this, {})
        val targets = GenerationTargets(base, 1)
        val pending = reply.copy(parts = listOf(call.copy(approvalState = ToolApprovalState.Pending)), generationInterrupted = false)
        session.acceptGenerationChunk(targets, GenerationChunk.Messages(listOf(question, pending), true)) { latest ->
            val node = checkNotNull(session.checkpointNode(latest, reply.id))
            assertEquals(listOf(previous, pending), node.messages)
            session.publishCommittedNode(node)
            true
        }
        assertTrue(targets.deferFinalSave)
        val current = session.state.value
        val node = current.messageNodes.last()
        val approved = current.upsertMessage(node.id, reply)
        assertEquals(reply, session.checkpointNode(approved, reply.id)?.currentMessage)
        assertNull(session.checkpointNode(approved.copy(messageLoadIncomplete = true), reply.id))
        assertNull(session.checkpointNode(approved.copy(assistantId = Uuid.random()), reply.id))
        assertNull(session.checkpointNode(approved.upsertMessage(node.id, previous.copy(parts = emptyList())), reply.id))
        session.contentTrusted = false
        assertNull(session.checkpointNode(approved, reply.id))
        session.contentTrusted = true
        session.publishCommitted(current.copy(messageNodes = source.messageNodes + node.copy(selectIndex = 0)))
        assertNull(session.checkpointNode(approved, reply.id))
    }
}
