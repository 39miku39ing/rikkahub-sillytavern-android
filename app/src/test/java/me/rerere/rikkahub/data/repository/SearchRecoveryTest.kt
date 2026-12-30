package me.rerere.rikkahub.data.repository

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.data.db.entity.ConversationEntity
import me.rerere.rikkahub.data.db.entity.MessageNodeEntity
import me.rerere.rikkahub.data.db.fts.MessageSearchResult
import me.rerere.rikkahub.data.db.fts.searchWithTokenFallback
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.MessageNode
import me.rerere.rikkahub.service.ConversationSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import kotlin.uuid.Uuid

class SearchRecoveryTest {
    private val entity = ConversationEntity(
        id = Uuid.random().toString(), assistantId = Uuid.random().toString(), title = "保留",
        nodes = "[]", createAt = 1, updateAt = 2, chatSuggestions = "[\"建议\"]", isPinned = false,
    )

    @Test fun invalidIdentityIsSkippedWithoutInventingAnOwner() {
        val rows = listOf(entity.copy(id = "bad"), entity.copy(assistantId = ""), entity)
        val result = rows.mapNotNull { conversationEntityToConversation(it, emptyList()) }.single()
        assertEquals(entity.id, result.id.toString())
        assertFalse(result.messageLoadIncomplete)
    }

    @Test fun damagedMetadataIsReadableButNeverSafeToSave() {
        val badRows = listOf(
            entity.copy(config = "{"),
            entity.copy(config = """{"chatModelId":"bad"}"""),
            entity.copy(modeInjectionIds = "[\"bad\"]"),
            entity.copy(lorebookIds = "{}"),
            entity.copy(rollingContextSummary = "["),
            entity.copy(folderId = "bad"),
        )
        for (row in badRows) {
            val result = conversationEntityToConversation(row, emptyList())!!
            assertTrue(result.messageLoadIncomplete)
            assertEquals(listOf("建议"), result.chatSuggestions)
            assertNull(result.config)
        }
        val row = entity.copy(chatSuggestions = "[", config = """{"enableWebSearch":true}""")
        val result = conversationEntityToConversation(row, emptyList())!!
        assertTrue(result.messageLoadIncomplete)
        assertTrue(result.chatSuggestions.isEmpty())
        assertTrue(result.config!!.enableWebSearch)
        assertTrue(conversationEntityToConversation(entity, emptyList(), true)!!.messageLoadIncomplete)
    }

    @Test fun cursorWindowRuntimeFailureIsRecognized() {
        assertTrue(IllegalStateException("Row too big to fit into CursorWindow").isCursorWindowFailure())
        assertFalse(IllegalStateException("closed").isCursorWindowFailure())
        assertFalse(CancellationException("CursorWindow").isCursorWindowFailure())
    }

    @Test fun damagedMetadataFailsBeforeInitializationAndRetryReadsAgain() = runBlocking {
        val id = Uuid.parse(entity.id)
        val session = ConversationSession(id, Conversation.ofId(id), this, onIdle = {})
        val nodes = listOf(MessageNode(messages = listOf(UIMessage.user("complete node"))))
        var reads = 0
        suspend fun open(row: ConversationEntity) = session.initialize {
            reads++
            conversationEntityToConversation(row, nodes).requireCompleteChat()
        }
        val failed = runCatching { open(entity.copy(config = "{")) }
        assertTrue(failed.exceptionOrNull() is IllegalStateException)
        assertFalse(session.initialized)
        assertTrue(session.state.value.messageNodes.isEmpty())
        open(entity)
        assertEquals(2, reads)
        assertTrue(session.initialized)
        assertEquals(nodes, session.state.value.messageNodes)
    }

    @Test fun recoveryDecodesImmediatelyAndSharesByteLimitAcrossPages() = runBlocking {
        val budget = NodeRecoveryBudget()
        val events = mutableListOf<String>()
        val request = RecentChatPreview(Uuid.parse(entity.id)) { _ -> }
        val result = runCatching {
            readChatPages(84, request) { offset, count ->
                (offset until offset + count).mapNotNull { index ->
                    // The preview uses 20 MiB, leaving room for exactly three 4 MiB rows.
                    val size = if (index >= 64) 1024 * 1024 else 4 * 1024 * 1024
                    budget.recover(size.toLong(), read = { bytes ->
                        assertEquals(size, bytes)
                        events.add("read $index")
                        MessageNodeEntity(Uuid.random().toString(), entity.id, index, "[]", 0)
                    }, decode = { row ->
                        events.add("decode ${row.nodeIndex}")
                        MessageNode(messages = listOf(UIMessage.user("row $index")))
                    })
                }
            }
        }
        assertTrue(result.exceptionOrNull() is IllegalStateException)
        val admitted = (64..83).toList() + (0..2)
        assertEquals(admitted.flatMap { listOf("read $it", "decode $it") }, events)
    }

    @Test fun oversizedOrInvalidRowsNeverAllocateAndFailedDecodeStillConsumesBudget() {
        val budget = NodeRecoveryBudget()
        val limit = 16_777_216L
        for (size in listOf(0L, -1L, limit + 1, Long.MAX_VALUE)) {
            assertNull(budget.recover(size, { error("unexpected allocation") }, { error("unexpected decode") }))
        }
        var reads = 0
        repeat(2) {
            assertNull(budget.recover(limit, {
                reads++
                MessageNodeEntity(Uuid.random().toString(), entity.id, 0, "broken", 0)
            }, { null }))
        }
        assertEquals(2, reads)
        assertNull(budget.recover(1L, { error("budget exceeded") }, { error("unexpected decode") }))
    }

    @Test fun failedPhraseAndOneBadTokenKeepOtherMatches() = runBlocking {
        val calls = mutableListOf<String>()
        val hit = MessageSearchResult("n", "m", "c", "", Instant.EPOCH, "")
        val phrase = "甲 !! 坏 乙 甲"
        val results = searchWithTokenFallback(phrase) { text ->
            calls += text
            when (text) {
                "甲" -> listOf(hit)
                "乙" -> listOf(hit, hit.copy(messageId = "m2"))
                else -> error("CursorWindow")
            }
        }
        assertEquals(listOf(phrase, "甲", "坏", "乙"), calls)
        assertEquals(listOf("m", "m2"), results.map { it.messageId })
    }

    @Test fun totalFailureAndCancellationRemainVisible() = runBlocking {
        val failure = IllegalStateException("database closed")
        assertSame(failure, runCatching { searchWithTokenFallback("a b") { throw failure } }.exceptionOrNull())
        val cancel = CancellationException()
        var calls = 0
        val result = runCatching { searchWithTokenFallback("a b") { calls++; throw cancel } }
        assertSame(cancel, result.exceptionOrNull())
        assertEquals(1, calls)
    }

    @Test fun failedAndMissingRowsAdvanceProgressButCancellationStopsRebuild() = runBlocking {
        val progress = mutableListOf<Pair<Int, Int>>()
        val ids = listOf("bad", "missing", "ok")
        val indexed = mutableListOf<String>()
        val failures = rebuildIndexes(ids, { count, total -> progress += count to total }) { id ->
            if (id == "bad") error("CursorWindow")
            if (id == "missing") return@rebuildIndexes
            indexed += id
        }
        assertEquals(1, failures)
        assertEquals(listOf("ok"), indexed)
        assertEquals(listOf(1 to 3, 2 to 3, 3 to 3), progress)
        val cancel = CancellationException()
        val result = runCatching { rebuildIndexes(ids, { _, _ -> error("unexpected progress") }) { throw cancel } }
        assertSame(cancel, result.exceptionOrNull())
    }
}
