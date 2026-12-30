package me.rerere.rikkahub

import kotlinx.coroutines.runBlocking
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import me.rerere.ai.core.Tool
import me.rerere.ai.provider.Model
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessageAnnotation
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.GenerationTools
import me.rerere.rikkahub.data.ai.tools.LazyToolGroups
import me.rerere.rikkahub.data.ai.transformers.DefaultPlaceholderProvider
import me.rerere.rikkahub.data.ai.transformers.PlaceholderCtx
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.GenerationType
import me.rerere.rikkahub.service.CallInterruptionDetector
import me.rerere.rikkahub.utils.l10n
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.uuid.Uuid

class HuadengFeedbackDeviceTest {
    @Test
    fun issue39IdleDurationUsesHistoricalUserForBothAliases() {
        val previous = UIMessage.user("previous").copy(
            createdAt = (Clock.System.now() - 60.hours).toLocalDateTime(TimeZone.currentSystemDefault()),
        )
        val history = listOf(previous, UIMessage.assistant("reply"))
        val example = UIMessage.user("example").copy(annotations = listOf(UIMessageAnnotation.ExampleMessage))
        val elapsed = l10n("2 天前", "2 days ago")
        val justNow = l10n("刚刚", "just now")

        fun checkIdle(expected: String, messages: List<UIMessage>, type: GenerationType = GenerationType.NORMAL) {
            val ctx = PlaceholderCtx(
                context = null, settingsStore = null, model = Model(), assistant = Assistant(),
                messages = messages, generationType = type,
            )
            for (key in listOf("idleDuration", "idle_duration")) {
                val placeholder = DefaultPlaceholderProvider.placeholders.getValue(key)
                assertEquals("$key ($type)", expected, placeholder.resolver(ctx))
            }
        }

        checkIdle(elapsed, history + listOf(
            example, UIMessage.user("[User Persona]\npersona"), UIMessage.user("current"),
            UIMessage.assistant("[Author's Note]\nnote"), UIMessage.system("instructions"),
        ))
        checkIdle(elapsed, history)
        checkIdle(elapsed, history + UIMessage.user("trigger"))
        checkIdle(elapsed, listOf(previous), GenerationType.REGENERATE)
        checkIdle(elapsed, listOf(previous), GenerationType.CONTINUE)
        checkIdle(justNow, emptyList())
        checkIdle(justNow, listOf(previous))
    }

    @Test
    fun issue40TavernFilteringAndNextStepToolLoading() = runBlocking {
        fun tool(name: String) = Tool(name, name, execute = { listOf(UIMessagePart.Text(name)) })
        val id = Uuid.random()
        val file = tool("file")
        val memory = tool("memory_write")
        val shell = tool("execute_command")
        val plugin = tool("plugin_example")
        val tools = listOf(file, memory, plugin, shell)
        val previous = LazyToolGroups.availableGroups()
        try {
            LazyToolGroups.register(mapOf("file" to listOf(file), "shell" to listOf(shell)))
            val tavern = GenerationTools(tools, id, tavernMode = true, keepTools = true).forStep()
            assertEquals(listOf(file, memory, plugin), tavern)
            assertEquals(listOf(UIMessagePart.Text("file")), tavern.first().execute(buildJsonObject {}))

            val normal = GenerationTools(tools, id, tavernMode = false, keepTools = false)
            val first = normal.forStep()
            val loader = first.single { it.name == "load_tools" }
            assertEquals(listOf(memory, plugin, loader), first)
            loader.execute(buildJsonObject { put("group", "file") })
            val next = normal.forStep()
            assertEquals(listOf(file, memory, plugin, loader), next)
            assertEquals(listOf(memory, plugin, loader), first)
            assertEquals(listOf(UIMessagePart.Text("file")), next.first().execute(buildJsonObject {}))

            val disabled = GenerationTools(tools + loader, id, tavernMode = true, keepTools = false)
            assertTrue(disabled.allowed.isEmpty())
            assertTrue(disabled.forStep().isEmpty())
        } finally {
            LazyToolGroups.clear(id.toString())
            LazyToolGroups.register(previous.mapValues { (_, names) -> names.map(::tool) })
        }
    }

    @Test
    fun issue36SilenceAndOldTextDoNotInterruptSpeech() {
        val detector = CallInterruptionDetector("上一句。")
        repeat(40) { assertFalse(detector.sample("", false)) }
        for (text in listOf("上一句", "上一句！", "上一句，嗯。", "上一句 嗯！", "修改后的旧句子")) {
            repeat(2) { assertFalse(text, detector.sample(text, false)) }
        }
    }

    @Test
    fun issue36RequiresConsistentNewSpeechAndResetsOnMute() {
        val streaming = CallInterruptionDetector("之前")
        assertFalse(streaming.sample("之前，等", false))
        assertFalse(streaming.sample("之前，等一", false))
        assertTrue(streaming.sample("之前，等一下！", false))

        val detector = CallInterruptionDetector("")
        assertFalse(detector.sample("你好", false))
        assertFalse(detector.sample("再见", false))
        assertFalse(detector.sample("", false))
        assertFalse(detector.sample("再见", false))
        assertFalse(detector.sample("再见", true))
        assertFalse(detector.sample("再见", false))
        assertFalse(detector.sample("再见 等等", false))
        assertTrue(detector.sample("再见 等等", false))
    }
}
