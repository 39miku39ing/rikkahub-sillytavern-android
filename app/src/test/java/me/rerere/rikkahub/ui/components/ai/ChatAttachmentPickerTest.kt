package me.rerere.rikkahub.ui.components.ai

import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

class ChatAttachmentPickerTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun `copy runs off caller and delivers partial results in order on caller`() = runBlocking {
        val caller = Thread.currentThread()
        var deliveries = 0
        copyPickerAttachments(listOf(1, 2, 3, 4, 5), null, copy = { item ->
            assertNotSame(caller, Thread.currentThread())
            when (item) {
                2 -> throw PickerFailure("bad.exe", unsupported = true)
                3 -> throw IOException()
                4 -> null
                else -> item
            }
        }, discard = { error("Delivered files must be retained") }) { copied, failures ->
            assertSame(caller, Thread.currentThread())
            assertEquals(listOf(1, 5), copied)
            assertEquals(listOf("bad.exe", "file", "file"), failures.map { it.name })
            assertTrue(failures.first().unsupported)
            deliveries++
        }
        assertEquals(1, deliveries)
    }

    @Test
    fun `cancellation during copy discards finished files and skips remaining sources and UI`() = runBlocking {
        val temporary = folder.newFile()
        val discarded = mutableListOf<Int>()
        val job = launch {
            copyPickerAttachments(listOf(1, 2, 3), temporary, copy = { item ->
                assertTrue(temporary.exists())
                if (item == 2) currentCoroutineContext().cancel()
                item
            }, discard = { discarded.addAll(it) }) { _, _ -> error("Stale delivery") }
        }
        job.join()
        assertTrue(job.isCancelled)
        assertEquals(listOf(1, 2), discarded)
        assertFalse(temporary.exists())
    }

    @Test
    fun `crop remains readable after launcher cleanup and is removed after import`() = runBlocking {
        val source = folder.newFile("crop.png").apply { writeText("pixels") }
        val owned = checkNotNull(takeCropOutput(source))
        source.delete()
        copyPickerAttachments(listOf(owned), owned, copy = { it.readText() }, discard = {}) { copied, _ ->
            assertEquals(listOf("pixels"), copied)
        }
        assertFalse(owned.exists())
    }
}
