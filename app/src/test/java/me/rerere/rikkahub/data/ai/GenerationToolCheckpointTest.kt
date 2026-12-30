package me.rerere.rikkahub.data.ai

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.ToolApprovalState
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.datastore.SecuritySetting
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GenerationToolCheckpointTest {
    private val first = UIMessagePart.Tool("shared", "first", "{}")
    private val second = first.copy(toolName = "second")
    private val text = UIMessagePart.Text("between")
    private val reply = UIMessage.assistant("").copy(
        parts = listOf(first, text, second),
        generationInterrupted = true,
    )

    private fun completed(tool: UIMessagePart.Tool) =
        tool.copy(output = listOf(UIMessagePart.Text(tool.toolName)))

    @Test
    fun `sequential execution saves each result before starting the next tool`() = runTest {
        val saved = mutableListOf<UIMessage>()
        reply.executeGenerationTools(
            parallel = false,
            resumeOnly = false,
            execute = { tool ->
                if (tool == second) assertEquals(listOf(completed(first), text, second), saved.single().parts)
                Result.success(completed(tool))
            },
            resolve = { _, result -> result.getOrThrow() },
        ) { saved.add(it) }
        assertEquals(2, saved.size)
        assertEquals(listOf(completed(first), text, completed(second)), saved.last().parts)
        assertTrue(saved.all { it.id == reply.id && it.generationInterrupted })
    }

    @Test
    fun `parallel fast tool checkpoints while first is blocked even with reused ids`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val saved = mutableListOf<UIMessage>()
        reply.executeGenerationTools(
            parallel = true,
            resumeOnly = false,
            execute = { tool ->
                if (tool == first) gate.await()
                Result.success(completed(tool))
            },
            resolve = { _, result -> result.getOrThrow() },
        ) {
            saved.add(it)
            gate.complete(Unit)
        }
        assertEquals(2, saved.size)
        assertEquals(listOf(first, text, completed(second)), saved.first().parts)
        assertEquals(listOf(completed(first), text, completed(second)), saved.last().parts)
        assertTrue(saved.all { it.id == reply.id && it.generationInterrupted })
    }

    @Test
    fun `headless denial produces output without execution and allows next tool`() = runTest {
        val definition = Tool(first.toolName, "", needsApproval = { true }, execute = { error("unexpected") })
        val denied = first.resolveGenerationApproval(definition, SecuritySetting(autoApproveAllTools = false), true)
        val saved = mutableListOf<UIMessage>()
        reply.copy(parts = listOf(denied, second)).executeGenerationTools(
            parallel = false,
            resumeOnly = false,
            execute = { tool ->
                Result.success(if (tool == second) completed(tool) else executeToolCall(tool, listOf(definition), Json))
            },
            resolve = { _, result -> result.getOrThrow() },
        ) { saved.add(it) }
        assertEquals(2, saved.size)
        val calls = saved.last().getTools()
        assertTrue(calls.first().approvalState is ToolApprovalState.Denied && calls.first().isExecuted)
        assertEquals(completed(second), calls.last())
    }

    @Test
    fun `headless denies ordinary confirmation while preserving approval precedence`() {
        val definition = Tool(first.toolName, "", needsApproval = { true }, execute = { error("unexpected") })
        val manual = SecuritySetting(autoApproveAllTools = false)
        val forced = manual.copy(forceConfirmToolCalls = true)
        val automatic = forced.copy(autoApproveAllTools = true)
        assertTrue(first.resolveGenerationApproval(definition, manual, false).isPending)
        assertTrue(first.resolveGenerationApproval(definition, manual, true).approvalState is ToolApprovalState.Denied)
        assertTrue(first.resolveGenerationApproval(null, forced, true).approvalState is ToolApprovalState.Denied)
        assertEquals(first, first.resolveGenerationApproval(definition, automatic, true))
        val pending = first.copy(approvalState = ToolApprovalState.Pending)
        assertTrue(pending.resolveGenerationApproval(null, automatic, true).approvalState is ToolApprovalState.Denied)
        val mandatory = first.copy(toolName = "ask_user")
        assertTrue(mandatory.resolveGenerationApproval(null, automatic, true).approvalState is ToolApprovalState.Denied)
        val approved = first.copy(approvalState = ToolApprovalState.Approved)
        assertEquals(approved, approved.resolveGenerationApproval(definition, forced, true))
    }
}
