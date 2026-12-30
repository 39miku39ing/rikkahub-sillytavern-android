package me.rerere.rikkahub.service

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.toMessageNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.uuid.Uuid

class ChatMetadataRaceTest {
    private fun source(path: String): String = sequenceOf("", "app/", "../app/")
        .map { File("${it}src/main/java/me/rerere/rikkahub/$path.kt") }
        .first { it.isFile }.readText()

    @Test
    fun `folder move waits for cold history and serializes removal with persistence`() = runTest {
        val manager = ConversationSessionManager(backgroundScope, { Conversation.ofId(it) }, { _, _ -> })
        val id = Uuid.random()
        val session = manager.acquire(id)
        val saved = Conversation.ofId(id).copy(
            title = "saved",
            messageNodes = listOf(UIMessage.user("history").toMessageNode()),
        )
        val loaded = CompletableDeferred<Conversation>()
        val opening = async(start = CoroutineStart.UNDISPATCHED) { session.initialize { loaded.await() } }
        val target = Uuid.random()
        val writing = CompletableDeferred<Unit>()
        val finishWrite = CompletableDeferred<Unit>()
        val writes = mutableListOf<Uuid?>()
        fun move(folder: Uuid?) = async(start = CoroutineStart.UNDISPATCHED) {
            manager.updateLoadedMetadata(
                id,
                load = { error("page already loading") },
                update = { it.copy(folderId = folder) },
                persist = {
                    assertEquals(saved.copy(folderId = folder), it)
                    writing.complete(Unit)
                    finishWrite.await()
                    writes.add(it.folderId)
                },
            )
        }
        val moving = move(target)
        assertFalse(session.initialized)
        assertFalse(writing.isCompleted)
        loaded.complete(saved)
        opening.await()
        writing.await()
        val removing = move(null)
        assertEquals(saved.copy(folderId = target), session.state.value)
        finishWrite.complete(Unit)
        moving.await()
        removing.await()
        assertEquals(listOf(target, null), writes)
        assertEquals(saved, session.state.value)
        assertEquals(saved.messageNodes, session.committedNodes)
        manager.release(id)
    }

    @Test
    fun `clearing draft folder leaves cold session loadable and respects a later move`() = runTest {
        val manager = ConversationSessionManager(backgroundScope, { Conversation.ofId(it) }, { _, _ -> })
        val session = manager.acquire(Uuid.random())
        val old = Uuid.random()
        session.updateDraftState { it.copy(folderId = old) }
        val loaded = CompletableDeferred<Conversation>()
        val opening = async(start = CoroutineStart.UNDISPATCHED) { session.initialize { loaded.await() } }
        session.clearFolderIfMatching(old)
        assertEquals(null, session.state.value.folderId)
        assertFalse(session.initialized)
        val saved = session.state.value.copy(
            messageNodes = listOf(UIMessage.user("history").toMessageNode()),
            folderId = Uuid.random(),
        )
        loaded.complete(saved)
        opening.await()
        session.clearFolderIfMatching(old)
        assertEquals(saved, session.state.value)
        assertEquals(saved.messageNodes, session.committedNodes)
        manager.release(session.id)
    }

    @Test
    fun `folder move uses loaded metadata and only persists folder column`() {
        val move = source("service/ChatService").substringAfter("suspend fun moveConversationToFolder(")
            .substringBefore("fun hasGeneratingConversationInFolder(")
        assertTrue(move.contains("updateConversationMetadata("))
        assertTrue(move.contains("conversationRepo.updateConversationFolderId(conversationId, it.folderId)"))
        assertFalse(move.contains("updateConversationState("))
    }

    @Test
    fun `late suggestions cannot clear or replace suggestions for a new turn or branch`() {
        val first = UIMessage.user("first")
        val next = UIMessage.user("next")
        val initial = Conversation.ofId(Uuid.random()).copy(messageNodes = listOf(first.toMessageNode()))
        val current = initial.withSuggestionsForMessage(first.id, listOf("current"))
        assertEquals(initial.copy(chatSuggestions = listOf("current")), current)
        val newTurn = current.copy(messageNodes = current.messageNodes + next.toMessageNode())
        val branch = current.copy(messageNodes = listOf(first.toMessageNode().copy(
            messages = listOf(first, next), selectIndex = 1,
        )))
        for (latest in listOf(newTurn, branch)) {
            assertSame(latest, latest.withSuggestionsForMessage(first.id, emptyList()))
            assertSame(latest, latest.withSuggestionsForMessage(first.id, listOf("late")))
        }
    }

    @Test
    fun `queued sends initialize before reading or changing history`() {
        val send = source("service/ChatService").substringAfter("private fun sendQueuedMessage(")
            .substringBefore("session.setJob(job)")
        assertTrue(send.indexOf("ensureInitialized(session)") in 0 until send.indexOf("finishInterruptedPendingTools("))
        assertTrue(send.indexOf("ensureInitialized(session)") < send.indexOf("session.state.value"))
    }

    @Test
    fun `background results only update existing rows and drawer uses session operations`() {
        val service = source("service/ChatService")
        for ((method, column) in listOf("generateTitle" to "updateTitle", "generateSuggestion" to "updateChatSuggestions")) {
            val body = service.substringAfter("suspend fun $method(").substringBefore("}.onFailure")
            assertTrue(body.contains("existsConversationById(conversationId)"))
            assertTrue(body.contains("updateConversationMetadata("))
            assertTrue(body.contains("conversationRepo.$column("))
            assertFalse(body.contains("saveConversation("))
        }
        val vm = source("ui/pages/chat/ChatVM")
        assertTrue(vm.contains("chatService.toggleConversationPinned(conversation.id)"))
        assertTrue(vm.contains("chatService.generateTitle(conversationFull.id, conversationFull, force)"))
        val deletion = service.substringAfter("suspend fun deleteConversation(").substringBefore("suspend fun stopGeneration(")
        assertTrue(deletion.indexOf("stopGeneration(conversation.id)") in 0 until deletion.indexOf("session.saveMutex.withLock"))
        assertTrue(deletion.contains("session.markDeleted()"))
    }

    @Test
    fun `web metadata and deletion use session aware operations`() {
        val routes = source("web/routes/ConversationRoutes").substringAfter("// DELETE /api/conversations/{id}")
            .substringBefore("// POST /api/conversations/{id}/injections")
        assertTrue(routes.contains("chatService.deleteConversation(conversation)"))
        assertTrue(routes.contains("chatService.toggleConversationPinned(uuid)"))
        assertTrue(routes.contains("chatService.updateConversationTitle(uuid, title)"))
        assertFalse(routes.contains("saveConversation("))
    }
}
