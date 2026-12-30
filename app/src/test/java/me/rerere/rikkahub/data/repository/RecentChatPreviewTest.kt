package me.rerere.rikkahub.data.repository

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.data.model.MessageNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.uuid.Uuid

class RecentChatPreviewTest {
    private fun node(text: String) = MessageNode(messages = listOf(UIMessage.user(text)))

    @Test
    fun `full only opening reads forward once and rejects missing rows`() = runBlocking {
        val request = RecentChatPreview(Uuid.random())
        val history = List(129) { node(it.toString()) }
        val offsets = mutableListOf<Int>()
        val full = readChatPages(history.size, request) { offset, limit ->
            offsets.add(offset)
            history.subList(offset, offset + limit)
        }
        assertEquals(listOf(0, 64, 128), offsets)
        assertEquals(history, full)
        val missing = runCatching { readChatPages(1, request) { _, _ -> emptyList() } }
        assertTrue(missing.exceptionOrNull() is IllegalStateException)
    }

    @Test
    fun `preview precedes prefix and each row is read once in a complete open`() = runBlocking {
        for (size in listOf(0, 1, 19, 20, 21, 64, 84, 85, 150)) {
            val history = List(size) { node(it.toString()) }
            val reads = mutableListOf<Int>()
            val previews = mutableListOf<List<String?>>()
            val observer = RecentChatPreview(Uuid.random()) { lines ->
                assertEquals(history.indices.toList().takeLast(20), reads)
                previews.add(lines.map { it.text })
            }
            val full = readChatPages(size, observer) { offset, limit ->
                assertTrue(limit in 1..64)
                reads.addAll(offset until offset + limit)
                history.subList(offset, offset + limit)
            }
            assertEquals(history.indices.toList(), reads.sorted())
            assertEquals(if (size == 0) 0 else 1, previews.size)
            assertEquals(history.indices.map { it.toString() }.takeLast(20), previews.flatten())
            assertEquals(size, full.size)
            history.indices.forEach { assertSame(history[it], full[it]) }
        }
    }

    @Test
    fun `preview respects selected branch and checkpoint and leaves cards inert`() = runBlocking {
        val history = listOf(
            node("older"),
            MessageNode(messages = listOf(UIMessage.assistant("summary").copy(isContextCheckpoint = true))),
            MessageNode(messages = listOf(UIMessage.user("hidden"), UIMessage.user("chosen")), selectIndex = 1),
            MessageNode(messages = listOf(UIMessage.assistant("<script>unsafe()</script>"))),
        )
        var preview = emptyList<RecentChatPreview.Line>()
        val full = readChatPages(history.size, RecentChatPreview(Uuid.random()) { preview = it }) { _, _ -> history }
        assertEquals(listOf("summary", "chosen", null), preview.map { it.text })
        assertEquals(listOf(false, true, false), preview.map { it.fromUser })
        assertEquals(history, full)
    }

    @Test
    fun `missing rows and cancellation never return a partial history`() = runBlocking {
        val history = List(21) { node(it.toString()) }
        var published = 0
        val observer = RecentChatPreview(Uuid.random()) { published++ }
        val missingTail = runCatching { readChatPages(21, observer) { _, _ -> emptyList() } }
        assertTrue(missingTail.exceptionOrNull() is IllegalStateException)
        assertEquals(0, published)
        val missingPrefix = runCatching {
            readChatPages(21, observer) { offset, _ -> if (offset == 0) emptyList() else history.drop(1) }
        }
        assertTrue(missingPrefix.exceptionOrNull() is IllegalStateException)
        val cancelled = runCatching {
            readChatPages(21, observer) { offset, _ ->
                if (offset == 0) throw CancellationException()
                history.drop(1)
            }
        }
        assertTrue(cancelled.exceptionOrNull() is CancellationException)
        assertEquals(2, published)
    }

    @Test
    fun `ordinary reads retain forward paging across a damaged page`() = runBlocking {
        val reads = mutableListOf<Pair<Int, Int>>()
        val result = readChatPages(129, null) { offset, limit ->
            reads.add(offset to limit)
            if (offset == 64) emptyList() else List(limit) { node((offset + it).toString()) }
        }
        assertEquals(listOf(0 to 64, 64 to 64, 128 to 1), reads)
        assertEquals(65, result.size)
    }
}
