package me.rerere.rikkahub.service

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.runTest
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.ToolApprovalState
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.tools.SubAgentHub
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.MessageNode
import me.rerere.rikkahub.data.model.toMessageNode
import me.rerere.rikkahub.data.model.withTranslation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.uuid.Uuid

class ConversationCommitRaceTest {
    private val first = UIMessage.assistant("one").copy(translation = "old")
    private val other = UIMessage.assistant("two").copy(translation = "keep")
    private val target = MessageNode(messages = listOf(first, other))
    private val source = Conversation.ofId(Uuid.random(), messages = listOf(target))

    @Test
    fun continuationRevalidatesTailBranchAndContentAfterLock() = runTest {
        val session = ConversationSession(source.id, source, this, {})
        for (nodes in listOf(
            emptyList(), listOf(target.copy(id = Uuid.random())), listOf(target.copy(selectIndex = 1)),
            listOf(target.copy(messages = listOf(first.copy(parts = other.parts)))),
            listOf(target, UIMessage.user("later").toMessageNode()),
        )) {
            session.updateConversation(source)
            session.saveMutex.lock()
            val job = launch(start = CoroutineStart.UNDISPATCHED) {
                assertFalse(session.commitContinuation(target, "late", null) { error("stale target") })
            }
            session.updateConversation(source.copy(messageNodes = nodes))
            session.saveMutex.unlock()
            job.join()
        }
        session.updateConversation(source.copy(title = "latest"))
        assertFalse(session.commitContinuation(target, "rejected", null) { false })
        assertEquals(first, session.state.value.currentMessages.single())
        assertTrue(session.commitContinuation(target, "accepted", "stop") { updated ->
            assertTrue(session.saveMutex.isLocked)
            assertEquals("latest", updated.title)
            assertEquals(other, updated.messageNodes.single().messages.last())
            assertEquals("stop", updated.currentMessages.single().finishReason)
            assertEquals(UIMessagePart.Text("\n\naccepted"), updated.currentMessages.single().parts.last())
            session.publishCommitted(updated)
            true
        })
    }

    @Test
    fun cancelledIndexCannotRestoreCommittedQueueItem() = runTest {
        val session = ConversationSession(source.id, source, this, {})
        val input = UIMessage.user("one copy")
        session.messageQueue.enqueue(input.parts)
        val queued = checkNotNull(session.messageQueue.takeNext())
        session.submittingMessage = queued
        val indexing = CompletableDeferred<Unit>()
        var stored = source
        val job = launch {
            session.saveMutex.withLock {
                val updated = source.copy(messageNodes = source.messageNodes + input.toMessageNode())
                session.commitSubmission(queued, updated, true, persist = { stored = it }) {
                    indexing.complete(Unit)
                    awaitCancellation()
                }
            }
        }
        job.invokeOnCompletion { session.finishSubmission(queued) }
        indexing.await()
        assertNull(session.submittingMessage)
        session.messageQueue.pause()
        job.cancelAndJoin()
        assertEquals(1, stored.currentMessages.count { it.id == input.id })
        assertEquals(stored, session.state.value)
        assertEquals(stored.messageNodes, session.committedNodes)
        assertTrue(session.messageQueue.state.value.messages.isEmpty())
    }

    @Test
    fun failedTransactionRestoresOnlyItsOwnQueueItem() = runTest {
        val session = ConversationSession(source.id, source, this, {})
        val input = UIMessage.user("retry")
        val queued = QueuedMessage(parts = input.parts)
        session.submittingMessage = queued
        val updated = source.copy(messageNodes = source.messageNodes + input.toMessageNode())
        val failure = runCatching {
            session.saveMutex.withLock {
                session.commitSubmission(queued, updated, true, { error("rollback") }, { error("indexed") })
            }
        }.exceptionOrNull()
        assertEquals("rollback", failure?.message)
        session.finishSubmission(queued)
        session.finishSubmission(queued)
        assertEquals(source, session.state.value)
        assertEquals(listOf(queued), session.messageQueue.state.value.messages)
        assertTrue(session.messageQueue.state.value.paused)
    }

    @Test
    fun lateSubAgentCannotRecreateDeletedAndReleasedSession() = runTest {
        val manager = ConversationSessionManager(this, { Conversation.ofId(it) }, { _, _ -> })
        val hub = SubAgentHub()
        val run = hub.register(source.id.toString(), "worker", "test")
        manager.withSession(source.id) { old ->
            old.publishCommitted(source)
            old.saveMutex.withLock { old.markDeleted() }
        }
        assertNull(manager.get(source.id))
        hub.finish(run, "late")
        manager.withSession(source.id) { cold ->
            val result = runCatching {
                cold.deliverSubAgentResult(run, { null }, { error("reinserted") }, { error("generated") })
            }
            assertTrue(result.exceptionOrNull() is CancellationException)
            assertFalse(cold.initialized)
            assertTrue(cold.state.value.messageNodes.isEmpty())
        }
        manager.cleanup()
    }

    @Test
    fun subAgentRequiresSuccessfulSaveOfLoadedHistoryBeforeGeneration() = runTest {
        val hub = SubAgentHub()
        val run = hub.register(source.id.toString(), "worker", "test")
        hub.finish(run, "result")
        val session = ConversationSession(source.id, Conversation.ofId(source.id), this, {})
        session.deliverSubAgentResult(run, { source }, { false }, { error("generated after refusal") })
        assertFalse(run.picked)
        assertEquals(source, session.state.value)
        var generated = 0
        session.deliverSubAgentResult(run, { error("reloaded live state") }, { updated ->
            assertTrue(session.saveMutex.isLocked)
            assertEquals(target, updated.messageNodes.first())
            assertEquals(MessageRole.SYSTEM, updated.currentMessages.last().role)
            session.publishCommitted(updated)
            true
        }) {
            assertTrue(run.picked)
            assertEquals(2, session.committedNodes.size)
            generated++
        }
        assertEquals(1, generated)
    }

    @Test
    fun subAgentWaitsForToolApprovalAndExecutionBeforeDeliveringOnce() = runTest {
        val hub = SubAgentHub()
        val run = hub.register(source.id.toString(), "worker", "test")
        hub.finish(run, "result")
        val pending = UIMessagePart.Tool("call", "example", "{}", approvalState = ToolApprovalState.Pending)
        val reply = UIMessage.assistant("").copy(parts = listOf(pending))
        val node = reply.toMessageNode()
        val awaiting = source.copy(messageNodes = source.messageNodes + node)
        val session = ConversationSession(source.id, Conversation.ofId(source.id), this, {})
        session.initialize { awaiting }
        suspend fun verifyDeferred() {
            session.deliverSubAgentResult(run, { error("reloaded") }, { error("displaced tool") }, { error("generated") })
            assertFalse(run.picked)
            assertTrue(session.readySubAgentResults(hub).isEmpty())
            assertEquals(reply.id, session.state.value.currentMessages.last().id)
        }
        verifyDeferred()
        val approved = pending.copy(approvalState = ToolApprovalState.Approved)
        val ready = reply.copy(parts = listOf(approved), generationInterrupted = true)
        val resumed = awaiting.upsertMessage(node.id, ready)
        assertEquals(node.id, session.checkpointNode(resumed, ready.id)?.id)
        session.publishCommitted(resumed)
        assertTrue(session.state.value.currentMessages.last().getTools().single().canResumeExecution)
        verifyDeferred()
        val executed = approved.copy(output = listOf(UIMessagePart.Text("done")))
        session.publishCommitted(resumed.upsertMessage(node.id, reply.copy(parts = listOf(executed))))
        session.messageQueue.pause()
        assertTrue(session.readySubAgentResults(hub).isEmpty())
        session.messageQueue.resume()
        val deferred = session.readySubAgentResults(hub).single()
        var generated = 0
        session.deliverSubAgentResult(deferred, { error("reloaded") }, { updated ->
            session.publishCommitted(updated)
            true
        }) { generated++ }
        assertEquals(1, generated)
        assertTrue(run.picked)
        assertTrue(session.readySubAgentResults(hub).isEmpty())
        assertEquals(MessageRole.SYSTEM, session.state.value.currentMessages.last().role)
        assertEquals(executed, session.state.value.currentMessages[1].getTools().single())
    }

    @Test
    fun onlyUncommittedPresetTranslationCanInsertAndSaveRefusalIsReported() = runTest {
        val session = ConversationSession(source.id, Conversation.ofId(source.id), this, {})
        session.initialize { source.copy(newConversation = true) }
        val job = Job()
        session.trackTranslation(job, first.id)
        session.commitTranslation(first.id, job, "translated") { updated, insertGreeting ->
            assertTrue(session.saveMutex.isLocked)
            assertTrue(insertGreeting)
            assertEquals("translated", updated.currentMessages.single().translation)
            assertEquals(other, updated.messageNodes.single().messages.last())
            session.publishCommitted(updated)
            true
        }
        // A missing parent after the first commit is a deletion, even when newConversation remains true.
        assertTrue(session.state.value.newConversation)
        val failure = runCatching {
            session.commitTranslation(first.id, job, "refused") { _, insertGreeting ->
                assertFalse(insertGreeting)
                false
            }
        }.exceptionOrNull()
        assertTrue(failure is IllegalStateException)
        assertEquals("translated", session.state.value.currentMessages.single().translation)
        job.cancel()
    }

    @Test
    fun clearingOrDeletingDraftWhileTranslationWaitsCannotCreateRow() = runTest {
        for (delete in listOf(false, true)) {
            val session = ConversationSession(source.id, Conversation.ofId(source.id), this, {})
            session.initialize { source.copy(newConversation = true) }
            val job = Job()
            session.trackTranslation(job, first.id)
            session.saveMutex.lock()
            val late = launch(start = CoroutineStart.UNDISPATCHED) {
                session.commitTranslation(first.id, job, "late") { _, _ -> error("created row") }
            }
            val clear = if (delete) {
                session.markDeleted()
                null
            } else launch(start = CoroutineStart.UNDISPATCHED) {
                session.clearTranslation(first.id, { false }) { _, _ -> error("saved draft") }
            }
            assertTrue(job.isCancelled)
            session.saveMutex.unlock()
            late.join()
            clear?.join()
            assertNull(session.state.value.currentMessages.firstOrNull()?.translation)
        }
    }

    @Test
    fun clearCancelsOnlyTargetAndRejectsLateTranslationWrites() = runTest {
        val session = ConversationSession(source.id, source, this, {})
        val obsolete = Job()
        val active = Job()
        val unrelated = Job()
        session.trackTranslation(obsolete, first.id)
        session.trackTranslation(active, first.id)
        session.trackTranslation(unrelated, other.id)
        assertTrue(obsolete.isCancelled)
        session.writeTranslation(first.id, obsolete) { error("superseded translation") }
        session.writeTranslation(first.id, active) { session.updateConversation(it.withTranslation(first.id, "draft")) }
        var stored = target
        session.saveMutex.lock()
        val clear = launch(start = CoroutineStart.UNDISPATCHED) {
            session.clearTranslation(first.id, { true }) { id, change ->
                assertTrue(session.saveMutex.isLocked)
                session.updateCommittedNodeFields(id, change) { _, node, valid ->
                    assertTrue(valid())
                    stored = node
                    true
                }
            }
        }
        assertTrue(active.isCancelled)
        assertTrue(unrelated.isActive)
        session.saveMutex.unlock()
        clear.join()
        session.writeTranslation(first.id, active) { error("late translation") }
        assertNull(stored.messages.first().translation)
        assertEquals(other, stored.messages.last())
        assertEquals(stored, session.state.value.messageNodes.single())
        unrelated.cancel()
    }
}
