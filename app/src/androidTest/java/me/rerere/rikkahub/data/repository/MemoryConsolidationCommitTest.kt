package me.rerere.rikkahub.data.repository

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.requery.android.database.sqlite.RequerySQLiteOpenHelperFactory
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.withLock
import me.rerere.rikkahub.data.ai.MemoryProgress
import me.rerere.rikkahub.data.db.AppDatabase
import me.rerere.rikkahub.data.db.entity.ConversationEntity
import me.rerere.rikkahub.data.db.entity.MemoryConsolidationEntity
import me.rerere.rikkahub.data.db.entity.MemoryFileEntity
import me.rerere.rikkahub.data.db.entity.MessageNodeEntity
import me.rerere.rikkahub.data.model.MemoryFile
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.uuid.Uuid

@RunWith(AndroidJUnit4::class)
class MemoryConsolidationCommitTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: MemoryRepository
    private val owner = "assistant"
    private val original = MemoryFile("/old.md", "original", 1L)
    private val merged = MemoryFile("/merged.md", "merged", 2L)
    private val progress = MemoryProgressUpdate("chat", null, "42")

    @Before fun setUp() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .openHelperFactory(RequerySQLiteOpenHelperFactory()).build()
        repo = MemoryRepository(db.memoryDao())
        db.conversationDao().insert(ConversationEntity("chat", owner, "title", "[]", 1, 1, "[]", false))
        db.memoryDao().upsertFile(MemoryFileEntity(owner, original.path, original.content, original.updatedAt))
    }

    @After fun close() = db.close()

    private suspend fun commit(checkpoints: List<MemoryProgressUpdate> = listOf(progress)) =
        repo.commitConsolidation(db, owner, listOf(original), listOf(merged), checkpoints)

    @Test fun sameMillisecondCursorSurvivesCommitAndBothCandidateQueries() = runBlocking {
        val dao = db.memoryConsolidationDao()
        val tail = Uuid.random()
        db.messageNodeDao().insert(MessageNodeEntity(tail.toString(), "chat", 0, "[]", 0))
        dao.upsert(MemoryConsolidationEntity("chat", 0))
        val partial = MemoryProgress(0, 1, setOf(Uuid.random()))
        commit(listOf(MemoryProgressUpdate("chat", "0", partial.encode())))
        assertEquals(partial, MemoryProgress.decode(checkNotNull(dao.getCursor("chat"))))
        suspend fun checkCandidates(expected: Boolean) {
            assertEquals(expected, "chat" in dao.getUpdatedConversationIds(listOf(owner), 1, 1))
            assertEquals(expected, owner in dao.getAssistantIdsWithUpdatedConversations(listOf(owner), 1))
        }
        checkCandidates(true)
        val done = partial.copy(at = 1, processed = partial.processed + Uuid.random(), tailNodeId = tail)
        repo.commitConsolidation(
            db, owner, listOf(merged), listOf(merged),
            listOf(MemoryProgressUpdate("chat", partial.encode(), done.encode())),
        )
        assertEquals(1L, dao.getConsolidatedAt("chat"))
        checkCandidates(false)
        db.messageNodeDao().insert(MessageNodeEntity(Uuid.random().toString(), "chat", 1, "[]", 0))
        checkCandidates(true)
    }

    @Test fun staleCursorAtSameMillisecondRollsBackFileChanges() = runBlocking {
        val current = MemoryProgress(1, 2, setOf(Uuid.random())).encode()
        db.memoryConsolidationDao().putCursor("chat", current)
        val stale = MemoryProgress(1, 2, setOf(Uuid.random())).encode()
        assertTrue(runCatching { commit(listOf(progress.copy(expected = stale))) }.exceptionOrNull() is IllegalStateException)
        assertEquals(listOf(original), repo.getFiles(owner))
        assertEquals(current, db.memoryConsolidationDao().getCursor("chat"))
    }

    @Test fun importedFileInvalidatesWholePlanEvenWhenThatPathWasNotEdited() = runBlocking {
        val pending = MemoryRepository.writeLock.withLock {
            val job = launch(start = CoroutineStart.UNDISPATCHED) {
                assertTrue(runCatching { commit() }.exceptionOrNull() is IllegalStateException)
            }
            db.memoryDao().upsertFile(MemoryFileEntity(owner, "/import.md", "imported", 3))
            job
        }
        pending.join()
        assertEquals(listOf("imported", "original"), repo.getFiles(owner).map { it.content })
        assertNull(db.memoryConsolidationDao().getConsolidatedAt("chat"))
    }

    @Test fun checkpointFailureRollsBackDeletesInsertsAndEarlierProgress() = runBlocking {
        val bad = progress.copy(conversationId = "missing-parent")
        assertTrue(runCatching { commit(listOf(progress, bad)) }.isFailure)
        assertEquals(listOf(original), repo.getFiles(owner))
        assertNull(db.memoryConsolidationDao().getConsolidatedAt("chat"))
    }

    @Test fun evenSameContentReimportedAtADifferentTimeInvalidatesTheSnapshot() = runBlocking {
        db.memoryDao().upsertFile(MemoryFileEntity(owner, original.path, original.content, 99L))
        assertTrue(runCatching { commit() }.exceptionOrNull() is IllegalStateException)
        assertEquals(listOf(original.copy(updatedAt = 99L)), repo.getFiles(owner))
        assertNull(db.memoryConsolidationDao().getConsolidatedAt("chat"))
    }

    @Test fun cancellationWhileWaitingNeverPublishesAndOtherNamespacesDoNotConflict() = runBlocking {
        MemoryRepository.writeLock.withLock {
            launch(start = CoroutineStart.UNDISPATCHED) { commit() }.cancelAndJoin()
        }
        assertEquals(listOf(original), repo.getFiles(owner))
        assertNull(db.memoryConsolidationDao().getConsolidatedAt("chat"))
        repo.writeFile("other", merged.path, "other")
        commit()
        assertEquals(listOf(merged), repo.getFiles(owner))
        assertEquals("other", repo.getFiles("other").single().content)
        assertEquals(42L, db.memoryConsolidationDao().getConsolidatedAt("chat"))
    }
}
