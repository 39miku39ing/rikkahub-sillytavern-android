package me.rerere.rikkahub.data.ai

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.ToolApprovalState
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.tools.LazyToolGroups
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.uuid.Uuid

class GenerationToolsTest {
    private val id = Uuid.random()
    private val previous = LazyToolGroups.availableGroups()
    private fun tool(name: String) = Tool(name, name, execute = { listOf(UIMessagePart.Text(name)) })
    private val file = tool("file")
    private val shell = tool("execute_command")
    private val memory = tool("memory_write")

    @Before
    fun registerGroups() {
        LazyToolGroups.register(mapOf("file" to listOf(file), "shell" to listOf(shell)))
    }

    @After
    fun restoreGroups() {
        LazyToolGroups.clear(id.toString())
        LazyToolGroups.register(previous.mapValues { (_, names) -> names.map(::tool) })
    }

    @Test
    fun `disabled tavern drops even explicit loader and previously loaded groups`() {
        LazyToolGroups.markLoaded(id.toString(), "file")
        val tools = GenerationTools(listOf(file, memory, tool("load_tools")), id, true, false)
        assertTrue(tools.allowed.isEmpty())
        assertTrue(tools.forStep().isEmpty())
    }

    @Test
    fun `tavern keeps executable base tools independent of stale catalog`() = runBlocking {
        val plugin = tool("plugin_example")
        val tools = GenerationTools(listOf(file, memory, plugin, shell), id, true, true)
        val step = tools.forStep()
        assertEquals(listOf(file, memory, plugin), step)
        assertEquals(listOf(UIMessagePart.Text("file")), step.first().execute(buildJsonObject {}))
    }

    @Test
    fun `declared loader activates only requested group on next step`() = runBlocking {
        val tools = GenerationTools(listOf(file, memory, shell), id, false, false)
        val first = tools.forStep()
        val loader = first.single { it.name == "load_tools" }
        assertEquals(listOf(memory, loader), first)
        loader.execute(buildJsonObject { put("group", "file") })
        val next = tools.forStep()
        assertEquals(listOf(file, memory, loader), next)
        assertEquals(listOf(memory, loader), first)
        assertEquals(listOf(UIMessagePart.Text("file")), next.first().execute(buildJsonObject {}))
    }

    @Test
    fun `preserves explicit loader and does not synthesize one without tools or conversation`() {
        val loader = tool("load_tools")
        val step = GenerationTools(listOf(loader, file), id, false, true).forStep()
        assertSame(loader, step.single())
        assertTrue(GenerationTools(emptyList(), id, false, true).forStep().isEmpty())
        assertEquals(listOf(file), GenerationTools(listOf(file), null, false, false).forStep())
    }

    @Test
    fun `auto calls stay scoped to stepTools while approved calls survive restart`() {
        val tools = GenerationTools(listOf(memory, shell), id, false, false)
        val step = tools.forStep()
        // Auto 状态下未加载的 shell 不得进入执行查找集（与审批判定一致）
        assertTrue(tools.executionToolsFor(step, ToolApprovalState.Auto).none { it.name == "execute_command" })
        // 已获用户 Approved 后即使重启清掉内存懒加载状态，仍可恢复执行
        LazyToolGroups.clear(id.toString())
        assertTrue(tools.executionToolsFor(step, ToolApprovalState.Approved).any { it.name == "execute_command" })
    }

    @Test
    fun `core-only assistant does not synthesize ghost load_tools`() {
        val tools = GenerationTools(listOf(memory), id, false, false)
        assertEquals(listOf(memory), tools.forStep())
    }
}
