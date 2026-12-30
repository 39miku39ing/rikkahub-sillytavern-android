package me.rerere.rikkahub.service

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.db.AppDatabase
import me.rerere.rikkahub.data.db.AppDatabaseFactory
import me.rerere.rikkahub.data.db.fts.MessageFtsManager
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.toMessageNode
import me.rerere.rikkahub.data.repository.ConversationRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.koin.java.KoinJavaComponent
import java.time.Instant
import kotlin.uuid.Uuid

class MessageEditRoomTest {
    private suspend fun withDatabase(test: suspend (AppDatabase, ConversationRepository) -> Unit) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "message-edit-${Uuid.random()}.db"
        val db = AppDatabaseFactory.create(context, name)
        try {
            val repo = ConversationRepository(
                db.conversationDao(), db.messageNodeDao(), db.favoriteDao(), db,
                KoinJavaComponent.get<FilesManager>(FilesManager::class.java), MessageFtsManager(db),
            )
            test(db, repo)
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }

    private suspend fun ConversationSession.edit(repo: ConversationRepository, id: Uuid, text: String) =
        editMessageOptimistically(id, { listOf(UIMessagePart.Text(text)) }, { true }) { base, edited, node, valid ->
            assertTrue(saveMutex.isLocked)
            assertEquals(edited, state.value)
            repo.upsertMessageNode(base, node, editAt = edited.updateAt, canCommit = valid)
        }

    @Test
    fun backwardsClockKeepsParentAndNodeIndexTimestamps() = runBlocking {
        withDatabase { _, repo ->
            val future = Instant.parse("2099-01-01T00:00:00Z")
            val source = Conversation(
                assistantId = Uuid.random(), updateAt = future,
                messageNodes = listOf(UIMessage.user("clockbefore").toMessageNode()),
            )
            repo.insertConversation(source)
            val node = source.messageNodes.single()
            val change = node.copy(messages = listOf(node.currentMessage.copy(parts = listOf(UIMessagePart.Text("clockafter")))))
            assertTrue(repo.upsertMessageNode(source, change, editAt = Instant.EPOCH))
            assertEquals(future, checkNotNull(repo.getConversationById(source.id)).updateAt)
            assertEquals(future, repo.searchMessages("clockafter").single().updateAt)
        }
    }

    @Test
    fun editOnlyUpdatesTargetRowAndItsIndexWhilePreservingVersionsAndSparseOrder() = runBlocking {
        withDatabase { db, repo ->
            val original = UIMessage.assistant("originalword").copy(modelId = Uuid.random())
            val other = UIMessage.user("unrelatedword")
            val source = Conversation(
                assistantId = Uuid.random(), title = "synthetic", isPinned = true, updateAt = Instant.EPOCH,
                messageNodes = listOf(original.toMessageNode(), other.toMessageNode()),
            )
            repo.insertConversation(source)
            val dao = db.messageNodeDao()
            val id = source.id.toString()
            val rows = dao.getNodesOfConversation(id)
            val sparse = rows.last().copy(nodeIndex = 95)
            dao.update(sparse)
            val dbSql = db.openHelper.writableDatabase
            // A full rewrite, even one restoring the same content, must fail the test.
            dbSql.execSQL("CREATE TRIGGER no_delete BEFORE DELETE ON message_node BEGIN SELECT RAISE(ABORT, 'deleted history'); END")
            dbSql.execSQL("CREATE TRIGGER no_other_update BEFORE UPDATE ON message_node WHEN OLD.node_index=95 BEGIN SELECT RAISE(ABORT, 'unrelated write'); END")
            dbSql.execSQL("INSERT INTO message_fts(text, conversation_id, node_id) VALUES ('sentinel', ?, ?)", arrayOf(id, sparse.id))
            val initial = checkNotNull(repo.getConversationById(source.id))
            val session = ConversationSession(source.id, initial, this, {})
            assertTrue(session.edit(repo, original.id, "editedword"))
            val saved = checkNotNull(repo.getConversationById(source.id))
            assertEquals(session.state.value, saved)
            assertEquals(saved.messageNodes, session.committedNodes)
            assertTrue(saved.updateAt > initial.updateAt)
            assertEquals(initial.createAt, saved.createAt)
            assertEquals(sparse, dao.getNodesOfConversation(id).last())
            val node = saved.messageNodes.first()
            assertEquals(original, node.messages.first())
            assertEquals(1, node.selectIndex)
            assertEquals(original.modelId, node.currentMessage.modelId)
            assertEquals(original.id.toString(), repo.searchMessages("originalword").single().messageId)
            val hit = repo.searchMessages("editedword").single()
            assertEquals(node.currentMessage.id.toString(), hit.messageId)
            assertEquals(saved.updateAt, hit.updateAt)
            assertEquals(initial.updateAt, repo.searchMessages("unrelatedword").single().updateAt)
            dbSql.query("SELECT COUNT(*) FROM message_fts WHERE text = 'sentinel'").use {
                assertTrue(it.moveToFirst())
                assertEquals(1, it.getInt(0))
            }
            assertFalse(session.edit(repo, original.id, "staleversion"))
            assertEquals(saved, repo.getConversationById(source.id))
        }
    }

    @Test
    fun summaryReplacementClearsOldIndexAndFtsFailureRollsBackNodeTimestampAndUi() = runBlocking {
        withDatabase { db, repo ->
            val summary = UIMessage.user("summarybefore").copy(isContextCheckpoint = true)
            val source = Conversation(assistantId = Uuid.random(), messageNodes = listOf(summary.toMessageNode()))
            repo.insertConversation(source)
            val session = ConversationSession(source.id, checkNotNull(repo.getConversationById(source.id)), this, {})
            assertTrue(session.edit(repo, summary.id, "summaryafter"))
            val saved = checkNotNull(repo.getConversationById(source.id))
            assertEquals(summary.id, saved.messageNodes.single().messages.single().id)
            assertTrue(repo.searchMessages("summarybefore").isEmpty())
            assertEquals(summary.id.toString(), repo.searchMessages("summaryafter").single().messageId)
            db.openHelper.writableDatabase.execSQL("DROP TABLE message_fts")
            val error = runCatching { session.edit(repo, summary.id, "failededit") }.exceptionOrNull()
            assertTrue(error != null)
            assertEquals(saved, session.state.value)
            assertEquals(saved.messageNodes, session.committedNodes)
            assertEquals(saved, repo.getConversationById(source.id))
        }
    }

    @Test
    fun databaseBranchConflictAndDeletedConversationAreNeverOverwritten() = runBlocking {
        withDatabase { db, repo ->
            val original = UIMessage.user("original")
            val node = original.toMessageNode()
            val source = Conversation(assistantId = Uuid.random(), messageNodes = listOf(node))
            repo.insertConversation(source)
            val session = ConversationSession(source.id, source, this, {})
            val external = node.copy(messages = node.messages + UIMessage.user("external"), selectIndex = 1)
            assertTrue(repo.upsertMessageNode(source, external))
            assertFalse(session.edit(repo, original.id, "stale"))
            assertEquals(source, session.state.value)
            assertEquals(external, checkNotNull(repo.getConversationById(source.id)).messageNodes.single())
            db.openHelper.writableDatabase.execSQL("DELETE FROM conversationentity WHERE id = ?", arrayOf(source.id.toString()))
            assertFalse(session.edit(repo, original.id, "deleted"))
            assertFalse(repo.existsConversationById(source.id))
        }
    }
}
