package me.rerere.rikkahub.data.service

import me.rerere.ai.ui.ToolApprovalState
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import org.junit.Assert.assertEquals
import org.junit.Test

class ProactiveReplyDecisionTest {
    private val call = UIMessagePart.Tool("a", "search", "{}")
    private val completed = call.copy(output = listOf(UIMessagePart.Text("done")))

    private fun reply(vararg parts: UIMessagePart) = UIMessage.assistant("").copy(parts = parts.toList())

    @Test
    fun `tool awaiting approval without text is incomplete`() {
        val pending = call.copy(approvalState = ToolApprovalState.Pending)
        assertEquals(ProactiveReplyDecision.INCOMPLETE, classifyProactiveReply("", listOf(reply(pending))))
    }

    @Test
    fun `pass marker cannot hide an unfinished tool in this round`() {
        val replies = listOf(reply(completed, call.copy(toolCallId = "b")), UIMessage.assistant("[pass]。"))
        assertEquals(ProactiveReplyDecision.INCOMPLETE, classifyProactiveReply("[pass]。", replies))
    }

    @Test
    fun `completed tools allow silence`() {
        assertEquals(ProactiveReplyDecision.PASS, classifyProactiveReply("", listOf(reply(completed))))
        assertEquals(ProactiveReplyDecision.PASS, classifyProactiveReply("[PASS]", listOf(UIMessage.assistant("[PASS]"))))
    }

    @Test
    fun `body with pending tool remains sendable`() {
        val text = "正文提到了 [PASS]"
        assertEquals(ProactiveReplyDecision.SEND, classifyProactiveReply(text, listOf(reply(call, UIMessagePart.Text(text)))))
    }
}
