package me.rerere.rikkahub.service

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.runTest
import me.rerere.ai.ui.ToolApprovalState
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.GenerationChunk
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.toMessageNode
import me.rerere.rikkahub.data.repository.ConversationRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import kotlin.uuid.Uuid

class MessageEditTest {
    private val old = UIMessage.assistant("old").copy(modelId = Uuid.random())
    private val question = UIMessage.user("question")
    private val source = Conversation(
        assistantId = Uuid.random(), updateAt = Instant.EPOCH,
        messageNodes = listOf(old.toMessageNode(), question.toMessageNode()),
    )
    private val replacement = listOf(UIMessagePart.Text("edited"))

    @Test
    fun `parent and single node index keep the stored time after a clock rollback`() {
        val guard = ConversationRepository.ConversationSaveGuard(source.assistantId, 2, 1000L)
        assertEquals(1000L, guard.editTimestamp(Instant.ofEpochMilli(50)))
        assertEquals(1000L, guard.editTimestamp(Instant.ofEpochMilli(1000)))
        assertEquals(1001L, guard.editTimestamp(Instant.ofEpochMilli(1001)))
    }

    @Test
    fun `favorite MVU and branch change do not invalidate the optimistic branch`() = runTest {
        val session = ConversationSession(source.id, source, this, {})
        val nodeId = source.messageNodes.first().id
        assertTrue(session.editMessageOptimistically(old.id, {
            session.updateLiveNode(nodeId) { it.copy(isFavorite = true) }
            replacement
        }, { true }) { _, _, node, valid ->
            assertTrue(node.isFavorite)
            session.updateLiveNode(nodeId) { live ->
                live.copy(selectIndex = 0, messages = live.messages.map { it.copy(mvuData = "data") })
            }
            valid()
        })
        val live = session.state.value.messageNodes.first()
        assertTrue(live.isFavorite)
        assertEquals(0, live.selectIndex)
        assertEquals(replacement, live.messages.last().parts)
        assertTrue(live.messages.all { it.mvuData == "data" })
        // Only the exact snapshot handed to Room can be used for the next CAS.
        assertEquals(1, session.committedNodes.first().selectIndex)
        assertTrue(session.committedNodes.first().messages.all { it.mvuData == null })
    }

    @Test
    fun `queued branch and MVU writes use the committed edit and preserve live favorite and draft`() = runTest {
        val session = ConversationSession(source.id, source, this, {})
        val nodeId = source.messageNodes.first().id
        val release = CompletableDeferred<Unit>()
        val edit = launch(start = CoroutineStart.UNDISPATCHED) {
            assertTrue(session.editMessageOptimistically(old.id, { replacement }, { true }) { _, _, _, valid ->
                release.await()
                valid()
            })
        }
        val fields = launch(start = CoroutineStart.UNDISPATCHED) {
            session.saveMutex.withLock {
                session.updateCommittedNodeFields(nodeId, { node ->
                    node.copy(selectIndex = 0, messages = node.messages.map { it.copy(mvuData = "new") })
                }) { base, node, valid ->
                    assertEquals(replacement, base.messageNodes.first().currentMessage.parts)
                    assertEquals(2, base.messageNodes.size)
                    assertEquals(2, node.messages.size)
                    session.updateLiveNode(nodeId) { it.copy(isFavorite = true) }
                    valid()
                }
            }
        }
        assertFalse(fields.isCompleted)
        val tail = UIMessage.assistant("draft").toMessageNode()
        session.updateDraftState { it.copy(messageNodes = it.messageNodes + tail) }
        release.complete(Unit)
        edit.join()
        fields.join()
        val stored = session.committedNodes.first()
        assertEquals(0, stored.selectIndex)
        assertEquals(replacement, stored.messages.last().parts)
        assertTrue(stored.messages.all { it.mvuData == "new" })
        assertEquals(stored.copy(isFavorite = true), session.state.value.messageNodes.first())
        assertEquals(tail, session.state.value.messageNodes.last())
        assertEquals(2, session.committedNodes.size)
    }

    @Test
    fun `failed edit removes only its branch keeping concurrent selection favorite and MVU`() = runTest {
        val alternative = UIMessage.assistant("alternative")
        val node = source.messageNodes.first().copy(messages = listOf(old, alternative))
        val base = source.copy(messageNodes = listOf(node))
        val session = ConversationSession(base.id, base, this, {})
        assertFalse(session.editMessageOptimistically(old.id, { replacement }, { true }) { _, _, _, valid ->
            session.updateLiveNode(node.id) { live ->
                live.copy(isFavorite = true, selectIndex = 1, messages = live.messages.map {
                    if (it.id == alternative.id) it.copy(mvuData = "new") else it
                })
            }
            assertTrue(valid())
            false
        })
        val restored = session.state.value.messageNodes.single()
        assertEquals(listOf(old, alternative.copy(mvuData = "new")), restored.messages)
        assertEquals(1, restored.selectIndex)
        assertTrue(restored.isFavorite)
        assertEquals(base.messageNodes, session.committedNodes)
    }

    @Test
    fun `actual branch rewrite still invalidates commit`() = runTest {
        val session = ConversationSession(source.id, source, this, {})
        val rewritten = old.copy(parts = listOf(UIMessagePart.Text("external")))
        assertFalse(session.editMessageOptimistically(old.id, { replacement }, { true }) { _, _, node, valid ->
            session.updateDraftState { it.upsertMessage(node.id, rewritten) }
            valid()
        })
        assertEquals(listOf(rewritten), session.state.value.messageNodes.first().messages)
    }

    @Test
    fun `optimistic version is visible before commit and refusal rolls back only that version`() = runTest {
        val session = ConversationSession(source.id, source, this, {})
        val saved = session.editMessageOptimistically(old.id, { replacement }, { true }) { base, edited, node, valid ->
            assertTrue(session.saveMutex.isLocked)
            assertTrue(valid())
            assertEquals(source, base)
            assertEquals(edited, session.state.value)
            assertEquals(old, node.messages.first())
            assertNotEquals(old.id, node.currentMessage.id)
            assertEquals(old.modelId, node.currentMessage.modelId)
            assertEquals(replacement, node.currentMessage.parts)
            assertTrue(edited.updateAt > source.updateAt)
            session.updateDraftState { it.copy(title = "concurrent title", isPinned = true) }
            false
        }
        assertFalse(saved)
        assertEquals(source.copy(title = "concurrent title", isPinned = true), session.state.value)
        assertEquals(source.messageNodes, session.committedNodes)
    }

    @Test
    fun `summary stays in place and a failed transaction preserves newer metadata`() = runTest {
        val summary = old.copy(isContextCheckpoint = true)
        val base = source.copy(messageNodes = listOf(summary.toMessageNode()))
        val session = ConversationSession(base.id, base, this, {})
        val failure = runCatching {
            session.editMessageOptimistically(summary.id, { replacement }, { true }) { _, _, node, _ ->
                assertEquals(summary.copy(parts = replacement), node.messages.single())
                session.updateDraftState { it.copy(updateAt = Instant.MAX) }
                error("disk failure")
            }
        }
        assertEquals("disk failure", failure.exceptionOrNull()?.message)
        assertEquals(base.copy(updateAt = Instant.MAX), session.state.value)
        assertEquals(base.messageNodes, session.committedNodes)
    }

    @Test
    fun `edit of earlier node never flushes streaming tail and checkpoint waits for edit`() = runTest {
        val session = ConversationSession(source.id, source, this, {})
        val targets = GenerationTargets(source, 2)
        val reply = UIMessage.assistant("draft")
        session.acceptGenerationChunk(targets, GenerationChunk.Messages(source.currentMessages + reply)) { error("draft") }
        val release = CompletableDeferred<Unit>()
        val edit = launch(start = CoroutineStart.UNDISPATCHED) {
            assertTrue(session.editMessageOptimistically(old.id, { replacement }, { true }) { base, _, _, valid ->
                assertEquals(source, base)
                release.await()
                valid()
            })
        }
        val step = reply.copy(generationInterrupted = true)
        val write = launch(start = CoroutineStart.UNDISPATCHED) {
            session.acceptGenerationChunk(targets, GenerationChunk.Messages(source.currentMessages + step, true)) { latest ->
                assertEquals(replacement, session.committedNodes.first().currentMessage.parts)
                assertEquals(2, session.committedNodes.size)
                val node = checkNotNull(session.checkpointNode(latest, step.id))
                session.publishCommittedNode(node)
                true
            }
        }
        assertFalse(write.isCompleted)
        release.complete(Unit)
        edit.join()
        write.join()
        assertEquals(session.state.value.messageNodes, session.committedNodes)
        assertEquals(step, session.state.value.currentMessages.last())
    }

    @Test
    fun `an active tool reply cannot be edited between its checkpoints`() = runTest {
        val tool = UIMessagePart.Tool("call", "example", "{}", output = listOf(UIMessagePart.Text("done")))
        val reply = old.copy(parts = listOf(tool), generationInterrupted = true)
        val base = source.copy(messageNodes = listOf(question.toMessageNode(), reply.toMessageNode()))
        val session = ConversationSession(base.id, base, this, {})
        val generation = Job()
        session.acquire()
        session.setJob(generation)
        try {
            assertFalse(session.editMessageOptimistically(reply.id, { replacement }, { true }) { _, _, _, _ ->
                error("edited live reply")
            })
            assertEquals(base, session.state.value)
            assertEquals(base.messageNodes, session.committedNodes)
        } finally {
            generation.complete()
            session.release()
        }
    }

    @Test
    fun `stale branch pending approval incomplete history and deleted session never write`() = runTest {
        val session = ConversationSession(source.id, source, this, {})
        suspend fun rejected() {
            assertFalse(session.editMessageOptimistically(old.id, { replacement }, { true }) { _, _, _, _ ->
                error("unsafe save")
            })
        }
        session.publishCommitted(source.upsertMessage(source.messageNodes.first().id, UIMessage.assistant("other")))
        rejected()
        val pending = UIMessagePart.Tool("call", "example", "{}", approvalState = ToolApprovalState.Pending)
        session.publishCommitted(source.upsertMessage(source.messageNodes.first().id, old.copy(parts = listOf(pending))))
        rejected()
        session.publishCommitted(source.copy(messageLoadIncomplete = true))
        rejected()
        session.publishCommitted(source)
        session.contentTrusted = false
        rejected()
        session.contentTrusted = true
        session.saveMutex.lock()
        val queued = launch(start = CoroutineStart.UNDISPATCHED) { rejected() }
        session.markDeleted()
        session.saveMutex.unlock()
        queued.join()
        assertTrue(session.state.value.messageNodes.isEmpty())
    }
}
