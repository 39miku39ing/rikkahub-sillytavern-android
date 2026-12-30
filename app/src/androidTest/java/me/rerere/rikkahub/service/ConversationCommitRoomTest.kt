package me.rerere.rikkahub.service

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.withLock
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.db.AppDatabase
import me.rerere.rikkahub.data.db.AppDatabaseFactory
import me.rerere.rikkahub.data.db.fts.MessageFtsManager
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.MessageNode
import me.rerere.rikkahub.data.model.toMessageNode
import me.rerere.rikkahub.data.repository.ConversationRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.koin.java.KoinJavaComponent
import kotlin.uuid.Uuid

class ConversationCommitRoomTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private suspend fun open(name: String, block: suspend (AppDatabase, ConversationRepository) -> Unit) {
        val db = AppDatabaseFactory.create(context, name)
        try {
            block(db, ConversationRepository(
                db.conversationDao(), db.messageNodeDao(), db.favoriteDao(), db,
                KoinJavaComponent.get<FilesManager>(FilesManager::class.java), MessageFtsManager(db),
            ))
        } finally {
            db.close()
        }
    }

    @Test
    fun firstGreetingTranslationCreatesOneDurableConversation() = runBlocking {
        val name = "greeting-translation-${Uuid.random()}.db"
        val greeting = UIMessage.assistant("greeting")
        val alternate = UIMessage.assistant("other")
        val node = MessageNode(messages = listOf(alternate, greeting), selectIndex = 1)
        val draft = Conversation.ofId(Uuid.random(), messages = listOf(node), newConversation = true)
        try {
            open(name) { _, repo ->
                val session = ConversationSession(draft.id, Conversation.ofId(draft.id), this, {})
                session.initialize { draft }
                val job = Job()
                session.trackTranslation(job, greeting.id)
                session.commitTranslation(greeting.id, job, "translation") { updated, insertGreeting ->
                    assertTrue(insertGreeting)
                    repo.insertConversation(updated)
                    session.publishCommitted(updated)
                    true
                }
                job.cancel()
            }
            open(name) { _, repo ->
                val saved = checkNotNull(repo.getConversationById(draft.id)).messageNodes.single()
                assertEquals(node.id, saved.id)
                assertEquals(greeting.id, saved.currentMessage.id)
                assertEquals("translation", saved.currentMessage.translation)
                assertNull(saved.messages.first().translation)
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test
    fun continuationAndTranslationClearSurviveColdReopen() = runBlocking {
        val name = "continuation-${Uuid.random()}.db"
        val selected = UIMessage.assistant("original").copy(translation = "clear")
        val other = UIMessage.assistant("alternative").copy(translation = "keep")
        val node = MessageNode(messages = listOf(other, selected), selectIndex = 1)
        val source = Conversation.ofId(Uuid.random(), messages = listOf(node))
        try {
            open(name) { _, repo ->
                repo.insertConversation(source)
                val session = ConversationSession(source.id, source, this, {})
                assertTrue(session.commitContinuation(node, "more", "stop") { updated ->
                    repo.updateConversation(updated)
                    session.publishCommitted(updated)
                    true
                })
            }
            open(name) { _, repo ->
                val loaded = checkNotNull(repo.getConversationById(source.id))
                val message = loaded.currentMessages.single()
                assertEquals(selected.id, message.id)
                assertEquals(UIMessagePart.Text("\n\nmore"), message.parts.last())
                assertEquals("stop", message.finishReason)
                assertEquals("clear", message.translation)
                val cold = ConversationSession(loaded.id, loaded, this, {})
                cold.clearTranslation(selected.id, repo::existsConversationById) { id, change ->
                    cold.updateCommittedNodeFields(id, change) { base, changed, valid ->
                        repo.upsertMessageNode(base, changed, canCommit = valid)
                    }
                }
            }
            open(name) { _, repo ->
                val loaded = checkNotNull(repo.getConversationById(source.id)).messageNodes.single()
                assertEquals(node.id, loaded.id)
                assertEquals(selected.id, loaded.currentMessage.id)
                assertNull(loaded.currentMessage.translation)
                assertEquals("keep", loaded.messages.first().translation)
                assertEquals(UIMessagePart.Text("\n\nmore"), loaded.currentMessage.parts.last())
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test
    fun cancellingIndexAfterInsertAndAppendLeavesOneCopyAndAnEmptyQueue() = runBlocking {
        val name = "queue-${Uuid.random()}.db"
        val greeting = UIMessage.assistant("greeting")
        val source = Conversation.ofId(Uuid.random(), messages = listOf(greeting.toMessageNode()), newConversation = true)
        val ids = mutableListOf(greeting.id)
        try {
            for (exists in listOf(false, true)) {
                open(name) { db, repo ->
                    val current = if (exists) checkNotNull(repo.getConversationById(source.id)) else source
                    val session = ConversationSession(current.id, current, this, {})
                    val input = UIMessage.user("input-${ids.size}")
                    ids += input.id
                    session.messageQueue.enqueue(input.parts)
                    val queued = checkNotNull(session.messageQueue.takeNext())
                    session.submittingMessage = queued
                    val indexing = CompletableDeferred<Unit>()
                    val job = launch {
                        session.saveMutex.withLock {
                            val updated = current.copy(messageNodes = current.messageNodes + input.toMessageNode())
                            session.commitSubmission(queued, updated, exists, persist = { committed ->
                                db.appendQueuedMessage(repo, committed, exists) { true }
                            }) {
                                indexing.complete(Unit)
                                awaitCancellation()
                            }
                        }
                    }
                    job.invokeOnCompletion { session.finishSubmission(queued) }
                    indexing.await()
                    session.messageQueue.pause()
                    job.cancelAndJoin()
                    assertNull(session.submittingMessage)
                    assertTrue(session.messageQueue.state.value.messages.isEmpty())
                    assertEquals(ids, session.state.value.currentMessages.map { it.id })
                }
                open(name) { _, repo ->
                    assertEquals(ids, checkNotNull(repo.getConversationById(source.id)).currentMessages.map { it.id })
                }
            }
        } finally {
            context.deleteDatabase(name)
        }
    }
}
