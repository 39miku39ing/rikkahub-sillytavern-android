package me.rerere.rikkahub.data.repository

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.data.db.AppDatabaseFactory
import me.rerere.rikkahub.data.db.fts.MessageFtsManager
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.toMessageNode
import me.rerere.rikkahub.data.service.matchesProactiveHistory
import org.junit.Assert.*
import org.junit.Test
import org.koin.java.KoinJavaComponent
import kotlin.uuid.Uuid

class ProactiveAppendTest {
    @Test fun appendRequiresCompleteUnchangedHistoryAndPreservesSparseRows() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "proactive-${Uuid.random()}"
        val db = AppDatabaseFactory.create(context, name)
        try {
            val dao = db.messageNodeDao()
            val repo = ConversationRepository(db.conversationDao(), dao, db.favoriteDao(), db,
                KoinJavaComponent.get<FilesManager>(FilesManager::class.java), MessageFtsManager(db))
            val source = Conversation(assistantId = Uuid.random(), messageNodes = listOf(
                UIMessage.user("first").toMessageNode(), UIMessage.assistant("last").toMessageNode(),
            ))
            repo.insertConversation(source)
            val id = source.id.toString()
            suspend fun load() = checkNotNull(repo.getConversationById(source.id))
            val base = load()
            val reply = listOf(UIMessage.assistant("new"))
            val rows = dao.getNodesOfConversation(id)
            val first = rows.first()
            dao.update(first.copy(messages = "[]"))
            val partial = load()
            assertTrue(partial.messageLoadIncomplete)
            assertNull(repo.appendProactiveMessages(base, reply))
            dao.update(first)
            assertNull(repo.appendProactiveMessages(partial, reply))
            assertNull(repo.appendProactiveMessages(base.copy(messageLoadIncomplete = true), reply))
            assertNull(repo.appendProactiveMessages(base.copy(assistantId = Uuid.random()), reply))
            assertNull(repo.appendProactiveMessages(base, listOf(base.currentMessages.last())))
            assertNull(repo.appendProactiveMessages(base, reply) { false })
            assertEquals(rows, dao.getNodesOfConversation(id))

            dao.update(first.copy(messages = first.messages.replace("first", "edited")))
            val edited = load()
            assertEquals(base.updateAt, edited.updateAt)
            assertFalse(edited.matchesProactiveHistory(base))
            assertNull(repo.appendProactiveMessages(base, reply))
            assertEquals(edited, load())
            dao.deleteById(first.id)
            assertNull(repo.appendProactiveMessages(edited, reply))
            dao.insert(first.copy(id = Uuid.random().toString()))
            dao.update(rows.last().copy(nodeIndex = 90))
            assertNull(repo.appendProactiveMessages(base, reply))
            val sparse = load()
            val before = dao.getNodesOfConversation(id)
            val saved = checkNotNull(repo.appendProactiveMessages(sparse, reply))
            val after = dao.getNodesOfConversation(id)
            assertEquals(before, after.dropLast(1))
            assertEquals(91, after.last().nodeIndex)
            assertEquals(saved, load())
            assertEquals(sparse.currentMessages + reply, saved.currentMessages)
            assertNull(repo.appendProactiveMessages(sparse, listOf(UIMessage.assistant("stale"))))
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }
}
