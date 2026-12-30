package me.rerere.rikkahub.ui.pages.backup

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream

class BackupDocumentTest {
    private fun archive() = File.createTempFile("backup-test", ".zip").apply { writeText("archive") }

    @Test
    fun recordsOnceAfterDestinationCloses() = runBlocking {
        val file = archive()
        var closed = false
        val target = object : ByteArrayOutputStream() {
            override fun close() {
                super.close()
                closed = true
            }
        }
        var records = 0
        writeBackupDocument(file, { target }) {
            assertTrue(closed)
            assertEquals("archive", target.toString("UTF-8"))
            records++
        }
        assertEquals(1, records)
        assertFalse(file.exists())
    }

    @Test
    fun missingDestinationDoesNotRecord() = assertFailedExport { null }

    @Test
    fun writeFailureDoesNotRecord() = assertFailedExport {
        object : OutputStream() {
            override fun write(b: Int) = throw IOException("write failed")
        }
    }

    @Test
    fun closeFailureDoesNotRecord() = assertFailedExport {
        object : ByteArrayOutputStream() {
            override fun close() = throw IOException("close failed")
        }
    }

    private fun assertFailedExport(open: () -> OutputStream?) = runBlocking {
        val file = archive()
        var recorded = false
        val result = runCatching { writeBackupDocument(file, open) { recorded = true } }
        assertTrue(result.exceptionOrNull() is IOException)
        assertFalse(recorded)
        assertFalse(file.exists())
    }
}
