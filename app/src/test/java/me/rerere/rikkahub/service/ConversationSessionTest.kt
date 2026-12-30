package me.rerere.rikkahub.service

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.model.Conversation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.uuid.Uuid

class ConversationSessionTest {
    @Test
    fun `alternate without preset id keeps surrounding draft turns and node identity`() = runBlocking {
        val id = Uuid.random()
        val draft = Conversation.ofId(id, newConversation = true).updateCurrentMessages(
            listOf(UIMessage.system("context"), UIMessage.assistant("original"), UIMessage.user("preset")),
        )
        val session = ConversationSession(id, Conversation.ofId(id), this, {})
        session.initialize { draft }
        val alternate = UIMessage.assistant("alternate")
        session.resolveDraftGreeting(draft.messageNodes) { alternate }
        val updated = session.state.value
        assertEquals(listOf("context", "alternate", "preset"), updated.currentMessages.map { it.toText() })
        assertEquals(draft.messageNodes.map { it.id }, updated.messageNodes.map { it.id })
        assertSame(updated.messageNodes, session.committedNodes)
    }

    @Test
    fun `select greeting then translate and edit the selected node`() = runBlocking {
        val id = Uuid.random()
        val draft = Conversation.ofId(id, newConversation = true).updateCurrentMessages(listOf(UIMessage.assistant("default")))
        val session = ConversationSession(id, Conversation.ofId(id), this, {})
        session.initialize { draft }
        val chosen = UIMessage.assistant("chosen")
        session.resolveDraftGreeting(draft.messageNodes) {
            assertTrue(session.saveMutex.isLocked)
            chosen
        }
        val node = session.state.value.messageNodes.single()
        assertSame(node, session.committedNodes.single())
        val job = Job()
        session.trackTranslation(job, chosen.id)
        session.commitTranslation(chosen.id, job, "translated") { updated, insertGreeting ->
            assertTrue(insertGreeting)
            session.publishCommitted(updated)
            true
        }
        job.complete()
        session.mutateMessages({ current ->
            val msg = current.currentMessages.single()
            assertEquals("translated", msg.translation)
            current.upsertMessage(node.id, msg.copy(parts = listOf(UIMessagePart.Text("edited"))))
        }) { session.publishCommitted(it) }
        assertEquals("edited", session.committedNodes.single().currentMessage.toText())
        assertEquals(chosen.id, session.state.value.currentMessages.single().id)
    }

    @Test
    fun `stale picker never runs variable side effects even when waiting for a save`() = runBlocking {
        val id = Uuid.random()
        val draft = Conversation.ofId(id, newConversation = true).updateCurrentMessages(listOf(UIMessage.assistant("preview")))
        val session = ConversationSession(id, Conversation.ofId(id), this, {})
        session.initialize { draft }
        session.saveMutex.lock()
        val picker = launch(start = CoroutineStart.UNDISPATCHED) {
            session.resolveDraftGreeting(draft.messageNodes) { error("ran discarded macro") }
        }
        session.publishCommitted(draft)
        session.saveMutex.unlock()
        picker.join()
        assertSame(draft, session.state.value)
    }

    @Test
    fun `late greeting selection only changes the original unsaved draft`() = runBlocking {
        val id = Uuid.random()
        val draft = Conversation.ofId(id, newConversation = true).updateCurrentMessages(listOf(UIMessage.assistant("default")))
        val session = ConversationSession(id, Conversation.ofId(id), this, {})
        session.initialize { draft }
        session.updateDraftState { it.copy(title = "new title") }
        val chosen = UIMessage.assistant("chosen")
        session.selectDraftGreeting(draft.messageNodes, chosen)
        val updated = session.state.value
        assertEquals("new title", updated.title)
        assertEquals(chosen, updated.currentMessages.single())
        session.selectDraftGreeting(draft.messageNodes, UIMessage.assistant("late"))
        assertSame(updated, session.state.value)
        session.publishCommitted(updated)
        session.selectDraftGreeting(updated.messageNodes, UIMessage.assistant("after save"))
        assertSame(updated, session.state.value)
    }

    @Test
    fun `stop does not resume queued approval when predecessor cancels immediately`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val id = Uuid.random()
        val session = ConversationSession(id, Conversation.ofId(id), scope, {})
        try {
            var saved = false
            val first = scope.launch(start = CoroutineStart.LAZY) { awaitCancellation() }
            session.setJob(first)
            val second = scope.launch(start = CoroutineStart.LAZY) {
                afterPreviousGeneration(first) { saved = true }
            }
            session.setJob(second, cancelPrevious = false)
            session.cancelJobs().forEach { it.join() }
            assertFalse(saved)
            assertTrue(first.isCancelled)
            assertTrue(second.isCancelled)
        } finally {
            session.cleanup()
            scope.cancel()
        }
    }

    @Test
    fun `queued approvals preserve a decision while its save is suspended`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val id = Uuid.random()
        val completions = mutableListOf<Throwable?>()
        val session = ConversationSession(id, Conversation.ofId(id), scope, {},
            { _, cause -> completions.add(cause) })
        try {
            val save = CompletableDeferred<Unit>()
            val decisions = mutableListOf<String>()
            val first = scope.launch(start = CoroutineStart.LAZY) {
                afterPreviousGeneration(null) {
                    save.await()
                    decisions.add("A")
                }
            }
            session.setJob(first, cancelPrevious = false)
            val second = scope.launch(start = CoroutineStart.LAZY) {
                afterPreviousGeneration(first) { decisions.add("B") }
            }
            session.setJob(second, cancelPrevious = false)
            assertTrue(first.isActive)
            assertTrue(decisions.isEmpty())
            save.complete(Unit)
            second.join()
            assertEquals(listOf("A", "B"), decisions)
            assertEquals(listOf<Throwable?>(null), completions)
            assertNull(session.getJob())
        } finally {
            session.cleanup()
            scope.cancel()
        }
    }

    @Test
    fun `stopping queued approvals waits for all predecessors to stop`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val id = Uuid.random()
        val session = ConversationSession(id, Conversation.ofId(id), scope, {})
        try {
            val cleanup = CompletableDeferred<Unit>()
            val first = scope.launch(start = CoroutineStart.LAZY) {
                afterPreviousGeneration(null) {
                    try {
                        awaitCancellation()
                    } finally {
                        withContext(NonCancellable) { cleanup.await() }
                    }
                }
            }
            session.setJob(first, cancelPrevious = false)
            val second = scope.launch(start = CoroutineStart.LAZY) {
                afterPreviousGeneration(first) { error("Must not execute") }
            }
            session.setJob(second, cancelPrevious = false)
            val third = scope.launch(start = CoroutineStart.LAZY) {
                afterPreviousGeneration(second) { error("Must not execute") }
            }
            session.setJob(third, cancelPrevious = false)
            val stopped = session.cancelJobs()
            assertTrue(first.isCancelled)
            assertTrue(second.isCancelled)
            assertFalse(third.isCompleted)
            cleanup.complete(Unit)
            stopped.forEach { it.join() }
            assertTrue(third.isCompleted)
            assertTrue(first.isCompleted)
            assertTrue(second.isCompleted)
            assertNull(session.getJob())
        } finally {
            session.cleanup()
            scope.cancel()
        }
    }

    @Test
    fun `replaced job finishing late cannot clear successor or advance queue`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val completions = mutableListOf<Throwable?>()
        val id = Uuid.random()
        val session = ConversationSession(
            id,
            Conversation.ofId(id),
            scope,
            {},
            { _, cause -> completions.add(cause) })
        try {
            val releaseOld = CompletableDeferred<Unit>()
            val releaseNew = CompletableDeferred<Unit>()
            val old = scope.launch(start = CoroutineStart.LAZY) {
                try {
                    awaitCancellation()
                } finally {
                    withContext(NonCancellable) { releaseOld.await() }
                }
            }
            session.setJob(old)
            val successor = scope.launch(start = CoroutineStart.LAZY) { releaseNew.await() }
            session.setJob(successor)

            releaseOld.complete(Unit)
            old.join()
            assertSame(successor, session.getJob())
            assertTrue(completions.isEmpty())

            releaseNew.complete(Unit)
            successor.join()
            assertNull(session.getJob())
            assertEquals(listOf<Throwable?>(null), completions)
        } finally {
            session.cleanup()
            scope.cancel()
        }
    }

    @Test
    fun `instant completion does not leave a stale generation job`() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val id = Uuid.random()
        val session = ConversationSession(id, Conversation.ofId(id), scope, {})
        try {
            session.setJob(scope.launch(start = CoroutineStart.LAZY) {})
            assertNull(session.getJob())
            assertFalse(session.isGenerating)
        } finally {
            session.cleanup()
            scope.cancel()
        }
    }

    @Test
    fun `pending messages retain session even when queue is paused and page has no references`() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val id = Uuid.random()
        val session = ConversationSession(id, Conversation.ofId(id), scope, {})
        try {
            assertFalse(session.isInUse)
            session.messageQueue.enqueue(listOf(UIMessagePart.Text("next")))
            session.messageQueue.pause()
            assertTrue(session.isInUse)
        } finally {
            session.cleanup()
            scope.cancel()
        }
    }
}
