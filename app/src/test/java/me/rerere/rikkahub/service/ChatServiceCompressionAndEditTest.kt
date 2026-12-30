package me.rerere.rikkahub.service

import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.toMessageNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.uuid.Uuid

class ChatServiceCompressionAndEditTest {
    @Test
    fun `compression rejects truncated filtered and incomplete summaries`() {
        for (reason in listOf(
            "length", "MAX_COMPLETION_TOKENS", "incomplete:max_output_tokens", "context_length_exceeded",
            "safety", "content_filter", "truncated", "incomplete:tool_stream_eof",
        )) {
            val failure = runCatching { checkCompressionFinish(reason) }.exceptionOrNull()
            assertTrue(reason, failure is IllegalStateException)
        }
    }

    @Test
    fun `compression accepts normal completion and clean text EOF`() {
        checkCompressionFinish("stop")
        checkCompressionFinish(null)
    }

    @Test
    fun `editing a user role compression checkpoint bypasses input preprocessing`() {
        val summary = UIMessage.user("summary").copy(isContextCheckpoint = true)
        val conversation = Conversation(assistantId = Uuid.random(), messageNodes = listOf(summary.toMessageNode()))
        val parts = listOf(UIMessagePart.Text("edited summary"))
        assertSame(parts, conversation.prepareEditedParts(summary.id, parts) {
            error("A compression checkpoint must not run user regexes")
        })
    }

    @Test
    fun `only the edited user message receives input preprocessing`() {
        val messages = MessageRole.entries.map { UIMessage(role = it, parts = listOf(UIMessagePart.Text("old"))) }
        val conversation = Conversation(assistantId = Uuid.random(), messageNodes = messages.map { it.toMessageNode() })
        val parts = listOf(UIMessagePart.Text("edited"))
        val processed = listOf(UIMessagePart.Text("processed"))
        for (message in messages) {
            var calls = 0
            val result = conversation.prepareEditedParts(message.id, parts) {
                calls++
                assertSame(parts, it)
                processed
            }
            val isUser = message.role == MessageRole.USER
            assertEquals(if (isUser) 1 else 0, calls)
            assertSame(if (isUser) processed else parts, result)
        }
    }
}
