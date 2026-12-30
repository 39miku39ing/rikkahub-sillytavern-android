package me.rerere.rikkahub.service

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.data.db.AppDatabaseFactory
import me.rerere.rikkahub.data.db.fts.MessageFtsManager
import me.rerere.rikkahub.data.db.migrations.MigrationJsonColumn
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.NodeFavoriteRef
import me.rerere.rikkahub.data.model.NodeFavoriteTarget
import me.rerere.rikkahub.data.model.toMessageNode
import me.rerere.rikkahub.data.repository.ConversationRepository
import me.rerere.rikkahub.data.repository.NodeFavoriteAdapter
import me.rerere.rikkahub.utils.JsonInstant
import org.junit.Assert.*
import org.junit.Test
import org.koin.java.KoinJavaComponent
import kotlin.uuid.Uuid

class HistoryStorageTest {
    @Test fun searchAndCompressThenProtectDamagedHistory() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "history-test-${Uuid.random()}"
        val db = AppDatabaseFactory.create(context, name)
        try {
            val fts = MessageFtsManager(db)
            val repo = ConversationRepository(db.conversationDao(), db.messageNodeDao(), db.favoriteDao(), db,
                KoinJavaComponent.get<FilesManager>(FilesManager::class.java), fts)
            val nodes = List(400) { UIMessage.user(if (it == 390) "唯一标记 amberfox" else "历史消息 $it").toMessageNode() }
            val source = Conversation(assistantId = Uuid.random(), messageNodes = nodes)
            repo.insertConversation(source)
            val favorites = db.favoriteDao()
            val progress = db.memoryConsolidationDao()
            fun favorite(index: Int) = NodeFavoriteAdapter.buildFavoriteEntity(
                NodeFavoriteTarget(source.id, source.title, nodes[index].id, nodes[index]), null, 1234L,
            )
            val prefix = favorite(367).copy(snapshotJson = "retained snapshot")
            val tail = favorite(368)
            favorites.upsert(prefix)
            favorites.upsert(tail)
            assertTrue(fts.search("amberfox").isNotEmpty())
            val loaded = checkNotNull(repo.getConversationById(source.id))
            assertEquals(400, loaded.currentMessages.size)
            val range = checkNotNull(loaded.messageNodes.compressionRange(32))
            val updated = loaded.withCompressionCheckpoint(range, "第一段\n\n第二段")
            val failure = IllegalStateException("concurrent edit")
            val aborted = runCatching {
                db.commitCompression(repo, loaded, updated, range, "changed") {
                    if (repoCount(db) > 1) throw failure
                }
            }
            assertSame(failure, aborted.exceptionOrNull())
            assertEquals(1L, repoCount(db))
            assertEquals(loaded, repo.getConversationById(source.id))
            assertEquals(prefix, favorites.getByRefKey(prefix.refKey))
            assertEquals(tail, favorites.getByRefKey(tail.refKey))
            db.openHelper.readableDatabase.compileStatement("SELECT COUNT(*) FROM memory_consolidation").use {
                assertEquals(0L, it.simpleQueryForLong())
            }
            val backup = checkNotNull(db.commitCompression(repo, loaded, updated, range, "changed") {})
            assertNotEquals(source.id, backup.id)
            assertEquals(loaded.currentMessages, repo.getConversationById(backup.id)?.currentMessages)
            assertEquals(2L, repoCount(db))
            val movedNode = backup.messageNodes[range.last]
            assertTrue(movedNode.isFavorite)
            assertFalse(backup.messageNodes[range.last + 1].isFavorite)
            assertNull(favorites.getByRefKey(prefix.refKey))
            assertEquals(tail, favorites.getByRefKey(tail.refKey))
            val newKey = NodeFavoriteAdapter.buildRefKey(backup.id.toString(), movedNode.id.toString())
            val moved = checkNotNull(favorites.getByRefKey(newKey))
            assertEquals(prefix.id, moved.id)
            assertEquals(prefix.createdAt, moved.createdAt)
            assertEquals(prefix.updatedAt, moved.updatedAt)
            assertEquals(prefix.snapshotJson, moved.snapshotJson)
            assertEquals(NodeFavoriteRef(backup.id, movedNode.id), NodeFavoriteAdapter.decodeRef(moved))
            assertEquals(backup.title, NodeFavoriteAdapter.decodeMeta(moved)?.title)
            assertEquals(movedNode.id.toString(), NodeFavoriteAdapter.decodeMeta(moved)?.subtitle)
            assertTrue(checkNotNull(progress.getConsolidatedAt(backup.id.toString())) >= backup.updateAt.toEpochMilli())
            assertNull(progress.getConsolidatedAt(source.id.toString()))
            assertEquals(listOf(source.id.toString()), progress.getUpdatedConversationIds(listOf(source.assistantId.toString()), 0L, 12))
            val saved = checkNotNull(repo.getConversationById(source.id))
            assertTrue(saved.messageNodes[1].isFavorite)
            assertEquals(updated.messageNodes, saved.messageNodes)
            assertEquals(33, saved.currentMessages.size)
            // A background request started before compression must not restore the old 400 rows.
            val replies = listOf(UIMessage.assistant("新回复"))
            assertNull(repo.appendProactiveMessages(loaded, replies))
            assertNull(repo.appendProactiveMessages(saved.copy(messageLoadIncomplete = true), replies))
            assertNull(repo.appendProactiveMessages(saved, replies) { false })
            val appended = checkNotNull(repo.appendProactiveMessages(saved, replies))
            assertNull(repo.appendProactiveMessages(saved, replies))
            assertEquals(appended.messageNodes, repo.getConversationById(source.id)?.messageNodes)
            assertEquals(34, appended.messageNodes.size)
            val dao = db.messageNodeDao()
            val row = dao.getNodesOfConversation(source.id.toString()).last()
            val large = "开始" + "历史🌟".repeat(350_000) + "结束"
            val largeJson = JsonInstant.encodeToString(listOf(UIMessage.user(large)))
            dao.update(row.copy(messages = largeJson))
            // Exercise chunked UTF-8 reads even when the device's CursorWindow fits the row.
            assertEquals(largeJson, MigrationJsonColumn.NODE_MESSAGES.readJson(
                db.openHelper.readableDatabase, row.id, largeJson.encodeToByteArray().size
            ))
            val recovered = checkNotNull(repo.getConversationById(source.id))
            assertFalse(recovered.messageLoadIncomplete)
            assertEquals(34, recovered.currentMessages.size)
            assertEquals(large, recovered.currentMessages.last().toText())
            val branches = listOf(UIMessage.user("分支一"), UIMessage.user("分支二"))
            dao.update(row.copy(messages = JsonInstant.encodeToString(branches), selectIndex = 9))
            val clamped = checkNotNull(repo.getConversationById(source.id))
            assertFalse(clamped.messageLoadIncomplete)
            assertEquals(34, clamped.currentMessages.size)
            assertEquals(1, clamped.messageNodes.last().selectIndex)
            assertEquals("分支二", clamped.currentMessages.last().toText())

            val damaged = row.copy(messages = "[  ]", selectIndex = 0)
            dao.update(damaged)
            val partial = checkNotNull(repo.getConversationById(source.id))
            assertTrue(partial.messageLoadIncomplete)
            assertEquals(33, partial.currentMessages.size)
            repo.updateConversation(partial)
            assertEquals(34, repo.getMessageNodeCount(source.id))
            val preserved = dao.getNodesOfConversation(source.id.toString()).single { it.id == damaged.id }
            assertEquals(damaged.messages, preserved.messages)
            assertEquals(damaged.selectIndex, preserved.selectIndex)
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
        Unit
    }
    private fun repoCount(db: me.rerere.rikkahub.data.db.AppDatabase): Long =
        db.openHelper.readableDatabase.compileStatement("SELECT COUNT(DISTINCT conversation_id) FROM message_node")
            .use { it.simpleQueryForLong() }
}
