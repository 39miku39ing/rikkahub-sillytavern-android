package me.rerere.rikkahub.data.db

import androidx.paging.PagingSource
import androidx.room.withTransaction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import me.rerere.rikkahub.data.db.dao.DrawerConversationRow
import me.rerere.rikkahub.data.db.entity.ConversationEntity
import me.rerere.rikkahub.data.db.entity.FolderEntity
import me.rerere.rikkahub.data.db.entity.MessageNodeEntity
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.uuid.Uuid

@RunWith(AndroidJUnit4::class)
class DrawerFloorCountTest {
    private suspend fun PagingSource<Int, DrawerConversationRow>.counts(): Map<String, Int> {
        val result = load(PagingSource.LoadParams.Refresh<Int>(null, 20, false))
        check(result is PagingSource.LoadResult.Page) { result.toString() }
        return result.data.associate { it.summary.id to it.floorCount }
    }

    @Test
    fun sparseBranchesAndCompressionInvalidateDrawerWithoutMetadataWrites() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "drawer-${Uuid.random()}"
        val db = AppDatabaseFactory.create(context, name)
        try {
            val conversations = db.conversationDao()
            val nodes = db.messageNodeDao()
            val chat = ConversationEntity("chat", "a", "title", "[]", 1, 1, "[]", true)
            db.folderDao().insert(FolderEntity("folder", "a", "folder", createAt = 1))
            conversations.insert(chat)
            conversations.insert(chat.copy(id = "empty", isPinned = false))
            conversations.insert(chat.copy(id = "backup", folderId = "folder"))
            conversations.insert(chat.copy(id = "other", assistantId = "b"))
            nodes.insert(MessageNodeEntity("first", "chat", 0, "[{},{}]", 1))
            nodes.insert(MessageNodeEntity("second", "chat", 7, "invalid JSON", 0))
            nodes.insert(MessageNodeEntity("last", "chat", 999, "[]", 0))
            nodes.insert(MessageNodeEntity("saved", "backup", 42, "[]", 0))

            val source = conversations.getUnfiledConversationsOfAssistantPaging("a", false)
            assertEquals(mapOf("chat" to 3, "empty" to 0), source.counts())
            val invalidated = CompletableDeferred<Unit>()
            source.registerInvalidatedCallback { invalidated.complete(Unit) }
            db.withTransaction {
                nodes.deleteById("first")
                nodes.deleteById("second")
                nodes.insert(MessageNodeEntity("checkpoint", "chat", 0, "[{\"isContextCheckpoint\":true}]", 0))
            }
            withTimeout(5000) { invalidated.await() }
            assertEquals(
                mapOf("chat" to 2, "empty" to 0),
                conversations.getUnfiledConversationsOfAssistantPaging("a", true).counts(),
            )
            assertEquals(mapOf("backup" to 1), conversations.getConversationsOfFolderPaging("folder", false).counts())
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }
}
