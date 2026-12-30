package me.rerere.rikkahub.data.sync

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.requery.android.database.sqlite.RequerySQLiteOpenHelperFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import me.rerere.rikkahub.data.db.AppDatabase
import me.rerere.rikkahub.data.db.dao.MemoryDAO
import me.rerere.rikkahub.data.db.entity.MemoryFileEntity
import me.rerere.rikkahub.data.model.MemoryFile
import me.rerere.rikkahub.data.repository.MemoryRepository
import me.rerere.rikkahub.data.repository.MemoryWriteResult
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(AndroidJUnit4::class)
class MemoryBackupInstrumentedTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var database: AppDatabase
    private val profile = MemoryFileEntity("source", "/profile.md", "---\nname: profile\n---\n合成记忆 🌱\n", 123L)
    private val topic = MemoryFileEntity("source", "/topics/test.md", "synthetic topic", 456L)
    private val other = MemoryFileEntity("other", "/profile.md", "separate assistant", 789L)

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .openHelperFactory(RequerySQLiteOpenHelperFactory())
            .build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test fun consolidationSnapshotRoundTripsThroughMemoryOnlyImporter() = runBlocking {
        val root = Files.createTempDirectory(context.noBackupFilesDir.toPath(), "snapshot-test-").toFile()
        try {
            val snapshots = MemoryConsolidationSnapshots(root)
            val original = listOf(profile, topic)
            val files = original.map { MemoryFile(it.path, it.content, it.updatedAt) }
            snapshots.save("source", files)
            val zip = snapshots.history().single()
            snapshots.save("source", files)
            assertEquals(listOf(zip), snapshots.history())
            val restored = zip.inputStream().use { readMemoryBackup(context.cacheDir, it) }
            assertEquals(setOf("source"), restored.keys)
            assertEquals(original.toSet(), restored.getValue("source").toSet())
            val oversized = MemoryFile(profile.path, "x".repeat(MemoryFile.MAX_BYTES + 1), 789L)
            assertTrue(runCatching { snapshots.save("source", listOf(oversized)) }.isFailure)
            assertEquals(listOf(zip), snapshots.history())
        } finally {
            root.deleteRecursively()
        }
    }

    private suspend fun readSyntheticBackup(): Map<String, List<MemoryFileEntity>> {
        val root = Files.createTempDirectory(context.cacheDir.toPath(), "memory-backup-test-").toFile()
        try {
            val snapshot = File(root, "synthetic.db")
            SQLiteDatabase.openOrCreateDatabase(snapshot, null).use { db ->
                db.disableWriteAheadLogging()
                db.execSQL(
                    "CREATE TABLE memory_file (assistant_id TEXT NOT NULL, path TEXT NOT NULL, " +
                        "content TEXT NOT NULL, updated_at INTEGER NOT NULL, PRIMARY KEY (assistant_id, path))"
                )
                for (row in listOf(profile, topic, other)) {
                    db.execSQL(
                        "INSERT INTO memory_file VALUES (?, ?, ?, ?)",
                        arrayOf<Any>(row.assistantId, row.path, row.content, row.updatedAt),
                    )
                }
            }
            val archive = ByteArrayOutputStream()
            ZipOutputStream(archive).use { zip ->
                zip.putNextEntry(ZipEntry("rikka_hub.db"))
                snapshot.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
            val scratch = File(root, "preview").apply { check(mkdir()) }
            val groups = archive.toByteArray().inputStream().use { readMemoryBackup(scratch, it) }
            assertTrue(scratch.listFiles()!!.isEmpty())
            return groups
        } finally {
            check(root.deleteRecursively())
        }
    }

    @Test
    fun previewGroupsFilesAndRepeatedMergePreservesBothVersions() = runBlocking {
        val dao = database.memoryDao()
        val local = MemoryFileEntity("target", "/profile.md", "local version", 900L)
        dao.upsertFile(local)
        val groups = readSyntheticBackup()
        assertEquals(setOf("source", "other"), groups.keys)
        assertEquals(listOf(other), groups.getValue("other"))
        val source = groups.getValue("source")
        assertEquals(listOf(profile, topic), source.sortedBy { it.path })
        val preview = planMemoryMerge(source, "target", dao.getFilesOfAssistant("target"))
        assertEquals(1, preview.renamed)
        assertEquals(listOf(local), dao.getFilesOfAssistant("target"))

        database.mergeMemories(source, "target", preview)
        val expected = listOf(
            local,
            profile.copy(assistantId = "target", path = "/profile-import-1.md"),
            topic.copy(assistantId = "target"),
        ).sortedBy { it.path }
        assertEquals(expected, dao.getFilesOfAssistant("target"))

        val again = readSyntheticBackup().getValue("source")
        val repeatPlan = planMemoryMerge(again, "target", dao.getFilesOfAssistant("target"))
        assertEquals(2, repeatPlan.duplicates)
        assertTrue(repeatPlan.additions.isEmpty())
        database.mergeMemories(again, "target", repeatPlan)
        assertEquals(expected, dao.getFilesOfAssistant("target"))
        assertTrue(dao.getFilesOfAssistant("source").isEmpty())
        assertTrue(dao.getFilesOfAssistant("other").isEmpty())
    }

    @Test
    fun foregroundCreateBetweenCheckAndUpsertMakesMergePreviewStale() = runBlocking {
        withTimeout(10_000L) {
            val dao = database.memoryDao()
            val source = listOf(profile, topic)
            val preview = planMemoryMerge(source, "target", emptyList())
            val checked = CompletableDeferred<Unit>()
            val resumeWrite = CompletableDeferred<Unit>()
            val repository = MemoryRepository(object : MemoryDAO by dao {
                override suspend fun upsertFile(file: MemoryFileEntity) {
                    checked.complete(Unit)
                    resumeWrite.await()
                    dao.upsertFile(file)
                }
            })
            val foreground = async {
                repository.writeFile("target", profile.path, "foreground", MemoryRepository.NEW_FILE_VERSION)
            }
            checked.await()
            val merge = async(start = CoroutineStart.UNDISPATCHED) {
                try {
                    database.mergeMemories(source, "target", preview)
                    null
                } catch (e: IllegalStateException) {
                    e.message
                }
            }
            resumeWrite.complete(Unit)
            assertTrue(foreground.await() is MemoryWriteResult.Success)
            assertEquals("目标记忆已变化，请重新预览", merge.await())
            val saved = dao.getFilesOfAssistant("target").single()
            assertEquals(profile.path, saved.path)
            assertEquals("foreground", saved.content)
        }
    }

    @Test
    fun mergeQueuedFirstMakesForegroundNewConflict() = runBlocking {
        withTimeout(10_000L) {
            val dao = database.memoryDao()
            val repository = MemoryRepository(dao)
            val source = listOf(profile)
            val preview = planMemoryMerge(source, "target", emptyList())
            // Queue both waiters in a known order without sleeps or scheduler timing assumptions.
            val (merge, foreground) = MemoryRepository.writeLock.withLock {
                val first = async(start = CoroutineStart.UNDISPATCHED) {
                    database.mergeMemories(source, "target", preview)
                }
                val second = async(start = CoroutineStart.UNDISPATCHED) {
                    repository.writeFile("target", profile.path, "foreground", MemoryRepository.NEW_FILE_VERSION)
                }
                first to second
            }
            merge.await()
            val result = foreground.await()
            assertTrue(result is MemoryWriteResult.Conflict)
            assertEquals(profile.content, (result as MemoryWriteResult.Conflict).current?.content)
            assertEquals(listOf(profile.copy(assistantId = "target")), dao.getFilesOfAssistant("target"))
        }
    }

    @Test
    fun stalePreviewRejectsEntireMergeIncludingUncontestedFile() = runBlocking {
        val dao = database.memoryDao()
        val source = readSyntheticBackup().getValue("source").sortedBy { it.path }
        val preview = planMemoryMerge(source, "target", dao.getFilesOfAssistant("target"))
        assertEquals(2, preview.additions.size)
        val concurrent = topic.copy(assistantId = "target", content = "written after preview", updatedAt = 999L)
        dao.upsertFile(concurrent)
        try {
            database.mergeMemories(source, "target", preview)
            fail("A stale preview must be rejected")
        } catch (e: IllegalStateException) {
            assertEquals("目标记忆已变化，请重新预览", e.message)
        }
        assertEquals(listOf(concurrent), dao.getFilesOfAssistant("target"))
    }
}
