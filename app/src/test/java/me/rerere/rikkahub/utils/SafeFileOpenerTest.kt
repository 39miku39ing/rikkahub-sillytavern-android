package me.rerere.rikkahub.utils

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CancellationException

class SafeFileOpenerTest {
    @get:Rule val temp = TemporaryFolder()

    private val root get() = temp.root.canonicalFile

    private fun allowed(path: String, share: Boolean = false) = isToolFileAllowed(
        target = root.resolve(path),
        dataDir = root,
        filesDir = root.resolve("files"),
        cacheDir = root.resolve("cache"),
        externalFilesDir = root.resolve("external/files"),
        publicReadRoots = listOf(root.resolve("external/Download")),
        share = share,
    )

    @Test
    fun directoryBoundariesAndParentSegments() {
        assertTrue(allowed("files/upload/sub/report.pdf"))
        assertTrue(allowed("files/workspaces/abc/files/notes.txt", share = true))
        assertTrue(allowed("files/upload/sub/../report.pdf"))
        assertFalse(allowed("files/upload_evil/report.pdf"))
        assertFalse(allowed("files/upload/../other/report.pdf"))
        assertFalse(allowed("files/workspaces/../../databases/main.db"))
    }

    @Test
    fun sensitiveDirectoriesAndUnrelatedCachesAreDenied() {
        for (path in listOf(
            "databases/main.db", "shared_prefs/settings.xml", "files/datastore/config.pb",
            "no_backup/key", "code_cache/code", "cache/ocr_cache.json", "cache/shared_open/copy.txt",
        )) {
            assertFalse(path, allowed(path))
            assertFalse(path, allowed(path, share = true))
        }
        assertFalse(isPathWithinAllowedRoots(root.resolve("databases/db"), listOf(root), listOf(root.resolve("databases"))))
    }

    @Test
    fun symbolicLinksCannotExpandAllowedRoots() {
        val upload = temp.newFolder("files", "upload")
        val outside = temp.newFolder("outside")
        outside.resolve("private.txt").writeText("fixture")
        Files.createSymbolicLink(upload.resolve("link").toPath(), outside.toPath())
        Files.createSymbolicLink(root.resolve("files/workspaces").toPath(), outside.toPath())
        assertFalse(allowed("files/upload/link/private.txt"))
        assertFalse(allowed("files/workspaces/private.txt", share = true))
    }

    @Test
    fun publicStorageIsOnlyForViewing() {
        assertTrue(allowed("external/Download/book.pdf"))
        assertFalse(allowed("external/Download/book.pdf", share = true))
        assertFalse(allowed("external/Android/data/another/file"))
        assertTrue(allowed("external/files/media.jpg", share = true))
        assertTrue(allowed("cache/workspace_share/report.pdf"))
    }

    @Test
    fun sourceRoutingAndPathDecoding() {
        assertEquals(FileSource.CONTENT, classifyFileSource("content://documents/item%2F123"))
        assertEquals(FileSource.WEB, classifyFileSource("HTTPS://example.org/book.pdf?x=1"))
        assertEquals(FileSource.WEB, classifyFileSource("http://example.org"))
        assertEquals(File("/tmp/a b.txt"), localFileOrNull("file:///tmp/a%20b.txt"))
        assertEquals(File("/tmp/a%20b.txt"), localFileOrNull("/tmp/a%20b.txt"))
        assertNull(localFileOrNull("content://docs/file"))
        for (source in listOf("", "../secret", "file://host/tmp/a", "file:///tmp/%00", "content:///a", "https:///a", "intent://x", "javascript:foo")) {
            assertEquals(source, FileSource.UNSUPPORTED, classifyFileSource(source))
        }
    }

    @Test
    fun copyAcceptsExactLimitAndRejectsGrowingStream() {
        assertEquals(50L * 1024 * 1024, MAX_SHARED_COPY_BYTES)
        val bytes = ByteArray(8192) { it.toByte() }
        val output = ByteArrayOutputStream()
        copyWithinLimit(bytes.inputStream(), output, bytes.size.toLong())
        assertArrayEquals(bytes, output.toByteArray())
        output.reset()
        assertThrows(SharedCopyTooLarge::class.java) {
            copyWithinLimit((bytes + 0.toByte()).inputStream(), output, bytes.size.toLong())
        }
        assertTrue(output.size() <= bytes.size)
    }

    @Test
    fun cancellationPropagatesDuringCopy() {
        assertThrows(CancellationException::class.java) {
            copyWithinLimit(byteArrayOf(1).inputStream(), ByteArrayOutputStream()) { throw CancellationException() }
        }
    }
}
