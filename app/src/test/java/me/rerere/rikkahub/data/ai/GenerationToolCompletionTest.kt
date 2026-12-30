package me.rerere.rikkahub.data.ai

import kotlinx.coroutines.test.runTest
import me.rerere.ai.ui.ToolApprovalState
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.ai.ui.checkToolCompletion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GenerationToolCompletionTest {
    private val call = UIMessagePart.Tool("a", "search", "{}")
    private val result = call.copy(output = listOf(UIMessagePart.Text("done")))
    private val reply = UIMessage.assistant("").copy(parts = listOf(call))

    @Test
    fun `non streaming interruption blocks pending calls but preserves text and completed tools`() {
        for (reason in listOf(
            "length", "MAX_TOKENS", "incomplete:max_output_tokens", "content_filter", "failed",
            "max_completion_tokens", "context_length_exceeded", "SAFETY", "refusal", "unexpected_tool_call",
        )) {
            val failure = runCatching { reply.checkToolCompletion(reason = reason) }.exceptionOrNull()
            assertTrue(reason, failure is IllegalStateException)
            reply.copy(parts = listOf(result, UIMessagePart.Text("partial")))
                .checkToolCompletion(reason = reason)
        }
    }

    @Test
    fun `stream checks the new call even when the old id already has output`() {
        val message = reply.copy(parts = listOf(result, call))
        val failure = runCatching { message.copy(finishReason = "SAFETY").checkToolCompletion(from = 1) }.exceptionOrNull()
        assertTrue(failure is IllegalStateException)
        val eof = runCatching { message.checkToolCompletion(from = 1, openTools = setOf("a")) }.exceptionOrNull()
        assertTrue(eof is java.io.EOFException)
    }

    @Test
    fun `approved calls from abnormal responses cannot resume or publish results`() = runTest {
        val approved = call.copy(approvalState = ToolApprovalState.Approved)
        var runs = 0
        val saved = mutableListOf<UIMessage>()
        for (reason in listOf("max_completion_tokens", "context_length_exceeded", "SAFETY", "malformed_function_call")) {
            val restored = reply.copy(parts = listOf(result, approved), finishReason = reason)
            val failure = runCatching {
                restored.executeGenerationTools(
                    parallel = true,
                    resumeOnly = true,
                    execute = { runs++; Result.success(result) },
                    resolve = { _, output -> output.getOrThrow() },
                ) { saved.add(it) }
            }.exceptionOrNull()
            assertTrue(reason, failure is IllegalStateException)
        }
        assertEquals(0, runs)
        assertTrue(saved.isEmpty())
    }

    @Test
    fun `non streaming completed calls do not require stream events`() {
        for (reason in listOf("tool_calls", "stop", "tool_use", "requires_action", "completed", null)) {
            reply.checkToolCompletion(reason = reason)
        }
    }
}
