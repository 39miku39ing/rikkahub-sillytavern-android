package me.rerere.rikkahub.service

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.ai.ui.limitContext
import me.rerere.rikkahub.data.ai.context.estimateTextTokens
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.toMessageNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.uuid.Uuid

class HistoryCompressionTest {
    private fun node(text: String, checkpoint: Boolean = false) =
        UIMessage.user(text).copy(isContextCheckpoint = checkpoint).toMessageNode()

    private val identityPrompt = { content: String, _: Int -> content }

    @Test
    fun `backup retains alternatives attachments checkpoints and the entire recent tail`() = runBlocking {
        val image = UIMessage.user("").copy(parts = listOf(UIMessagePart.Image("file:///chat/a.jpg")))
        val doc = UIMessage.user("").copy(parts = listOf(UIMessagePart.Document("file:///chat/b.pdf", "b.pdf")))
        val alternatives = image.toMessageNode().copy(messages = listOf(image, doc), selectIndex = 1)
        val nodes = listOf(node("previous", true), alternatives, node("recent"))
        val source = Conversation(
            assistantId = Uuid.random(), title = "原对话", messageNodes = nodes,
            folderId = Uuid.random(), customSystemPrompt = "system",
        )
        val events = mutableListOf<String>()
        val branch = checkNotNull(source.prepareCompressionBackup("备份", 0..1, { events += "check" }) {
            events += "write"
            yield()
            events += "read"
            it
        })
        assertEquals(listOf("check", "write", "read", "check"), events)
        assertTrue(branch.id != source.id)
        assertEquals("[备份] 原对话", branch.title)
        assertEquals(source.folderId, branch.folderId)
        assertEquals(source.customSystemPrompt, branch.customSystemPrompt)
        assertEquals(nodes.size, branch.messageNodes.map { it.id }.distinct().size)
        assertTrue(branch.messageNodes.none { copy -> nodes.any { it.id == copy.id } })
        assertEquals(nodes, branch.messageNodes.mapIndexed { i, copy -> copy.copy(id = nodes[i].id) })
    }

    @Test
    fun `failed incomplete or stale backup cannot authorize prefix replacement`() = runBlocking {
        val source = Conversation(assistantId = Uuid.random(), messageNodes = listOf(node("old"), node("tail")))
        var latest = source
        suspend fun rejected(save: suspend (Conversation) -> Conversation?) {
            val result = runCatching {
                source.prepareCompressionBackup("backup", 0..0, { check(latest.matchesCompressionSource(source)) }, save)
            }
            assertTrue(result.isFailure)
        }
        rejected { error("disk full") }
        rejected { null }
        rejected { it.copy(title = source.title) }
        rejected { it.copy(folderId = Uuid.random()) }
        rejected { it.copy(customSystemPrompt = "unexpected prompt") }
        rejected { it.copy(messageLoadIncomplete = true) }
        rejected { it.copy(messageNodes = it.messageNodes.dropLast(1)) }
        rejected { it.copy(messageNodes = listOf(node("edited"), it.messageNodes.last())) }
        rejected {
            yield()
            latest = source.copy(messageNodes = source.messageNodes + node("concurrent append"))
            it
        }
        assertEquals("concurrent append", latest.currentMessages.last().toText())
    }

    @Test
    fun `opting out skips backup but still validates the session`() = runBlocking {
        val source = Conversation(assistantId = Uuid.random(), messageNodes = listOf(node("old")))
        var checked = false
        assertNull(source.prepareCompressionBackup(null, 0..0, { checked = true }) { error("unexpected backup") })
        assertTrue(checked)
    }

    @Test
    fun `only replaced favorites move and missing favorite on reload aborts compression`() = runBlocking {
        val nodes = listOf(node("old"), node("boundary"), node("tail")).map { it.copy(isFavorite = true) }
        val source = Conversation(assistantId = Uuid.random(), messageNodes = nodes)
        val backup = checkNotNull(source.prepareCompressionBackup("backup", 0..1, {}) { it })
        assertEquals(listOf(true, true, false), backup.messageNodes.map { it.isFavorite })
        val updated = source.withCompressionCheckpoint(0..1, "summary")
        assertEquals(nodes.last(), updated.messageNodes.last())
        assertFalse(updated.messageNodes.first().isFavorite)
        val failed = runCatching {
            source.prepareCompressionBackup("backup", 0..1, {}) { branch ->
                branch.copy(messageNodes = branch.messageNodes.map { it.copy(isFavorite = false) })
            }
        }
        assertTrue(failed.isFailure)
    }

    @Test
    fun `400 floors produce one ordered checkpoint with no merge request`() = runBlocking {
        val nodes = List(400) { node("$it " + "灯".repeat(110)) }
        val source = Conversation(assistantId = Uuid.random(), messageNodes = nodes)
        val range = nodes.compressionRange(32)!!
        val inputs = mutableListOf<String>()
        var active = false
        val summary = summarizeHistory(nodes.slice(range), 128000, 2000, identityPrompt) {
            assertFalse(active)
            active = true
            yield()
            assertTrue(estimateTextTokens(it) <= 32000)
            inputs += it
            active = false
            "part ${inputs.size}"
        }
        assertEquals(2, inputs.size)
        assertEquals(nodes.take(368).joinToString("\n\n") { it.currentMessage.summaryAsText() }, inputs.joinToString(""))
        val result = source.withCompressionCheckpoint(range, summary)
        assertEquals(nodes.takeLast(32), result.messageNodes.drop(1))
        assertEquals(1, result.currentMessages.count { it.isContextCheckpoint })
        assertEquals("part 1\n\npart 2", result.currentMessages.limitContext(0).first().toText())
    }

    @Test
    fun `legacy adjacent checkpoints are repaired locally or both included in next request`() = runBlocking {
        val nodes = listOf(node("first", true), node("second", true), node("new"))
        assertNull(nodes.compressionRange(2))
        val old = nodes.slice(nodes.compressionRange(1)!!)
        assertEquals("first\n\nsecond", summarizeHistory(old, null, 500, identityPrompt) { error("unexpected request") })
        val selected = nodes.slice(nodes.compressionRange(0)!!)
        val text = summarizeHistory(selected, null, 500, identityPrompt) { it }
        assertEquals("[USER]: first\n\n[USER]: second\n\n[USER]: new", text)
        assertNull(listOf(node("only", true)).compressionRange(0))
        assertNull(emptyList<me.rerere.rikkahub.data.model.MessageNode>().compressionRange(0))
    }

    @Test
    fun `insertions before checkpoints are included in the exact prefix replaced`() = runBlocking {
        val nodes = listOf(node("inserted"), node("old", true), node("second", true), node("tail"))
        val source = Conversation(assistantId = Uuid.random(), messageNodes = nodes)
        val range = checkNotNull(nodes.compressionRange(1))
        assertEquals(0..2, range)
        val summary = summarizeHistory(nodes.slice(range), null, 500, identityPrompt) { it }
        assertEquals("[USER]: inserted\n\n[USER]: old\n\n[USER]: second", summary)
        val result = source.withCompressionCheckpoint(range, summary)
        assertEquals(nodes.last(), result.messageNodes.last())
        assertEquals(summary, result.currentMessages.first().toText())
        assertTrue(runCatching { source.withCompressionCheckpoint(1..2, summary) }.isFailure)
        assertNull(nodes.compressionRange(2))
    }

    @Test
    fun `a long single message is never truncated and blank second output aborts`() = runBlocking {
        val nodes = listOf(node("灯".repeat(9000) + "END"))
        val full = summarizeHistory(nodes, 4096, 256, identityPrompt) { it }
        assertTrue(full.endsWith("END"))
        assertEquals(9000, full.count { it == '灯' })
        var calls = 0
        val failure = runCatching {
            summarizeHistory(nodes, 4096, 256, identityPrompt) { if (++calls == 1) "ok" else " " }
        }
        assertTrue(failure.isFailure)
        assertEquals(2, calls)
        assertFalse(nodes.single().currentMessage.isContextCheckpoint)
    }

    @Test
    fun `missing page appended message or in-place edit invalidates snapshot`() {
        val nodes = listOf(node("a"), node("b"))
        val source = Conversation(assistantId = Uuid.random(), messageNodes = nodes)
        assertTrue(source.matchesCompressionSource(source, 2))
        assertFalse(source.copy(messageLoadIncomplete = true).matchesCompressionSource(source))
        assertFalse(source.matchesCompressionSource(source.copy(messageLoadIncomplete = true)))
        assertFalse(source.matchesCompressionSource(source, 66))
        assertFalse(source.copy(messageNodes = nodes + node("new")).matchesCompressionSource(source, 2))
        val edited = nodes.first().copy(messages = node("changed").messages)
        assertFalse(source.copy(messageNodes = listOf(edited, nodes.last())).matchesCompressionSource(source, 2))
    }
}
