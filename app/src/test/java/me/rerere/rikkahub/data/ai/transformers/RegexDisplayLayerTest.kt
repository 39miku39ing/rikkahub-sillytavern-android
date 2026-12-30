package me.rerere.rikkahub.data.ai.transformers

import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.data.export.SillyTavernRegexImporter
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.AssistantAffectScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 前端卡的 HTML 挂在 markdownOnly 正则的 replaceString 上，只有显示层会用它。
 * ChatService 会保存 GenerationChunk.Messages，生成管线必须保留正则处理前的正文。
 */
class RegexDisplayLayerTest {

    @Test
    fun `markdownOnly card regex only fires on the display layer`() {
        val greeting = "<status>晴天</status>"
        val regexes = SillyTavernRegexImporter.parse(
            """[{
                "scriptName": "天气卡",
                "findRegex": "/<status>(.*?)<\\/status>/g",
                "replaceString": "<html><head><style>p{color:blue}</style></head><body><p>$1</p></body></html>",
                "placement": [2], "markdownOnly": true, "promptOnly": false
            }]""",
        )
        assertTrue(regexes.single().visualOnly && regexes.single().enabled)
        val assistant = Assistant(name = "card", regexes = regexes)
        val messages = listOf(UIMessage.assistant(greeting))

        val forPrompt = messages.replaceRegexesForDisplay(assistant, null, visual = false)
        assertEquals(
            "提示词层不得展开卡片 HTML",
            greeting,
            forPrompt[0].toText(),
        )

        val forDisplay = messages.replaceRegexesForDisplay(assistant, null, visual = true)
        assertEquals(
            "<html><head><style>p{color:blue}</style></head><body><p>晴天</p></body></html>",
            forDisplay.single().toText(),
        )
        assertEquals(greeting, messages.single().toText())
    }

    @Test
    fun `a rule that is not idempotent runs once inside each layer`() {
        val regex = me.rerere.rikkahub.data.model.AssistantRegex(
            id = kotlin.uuid.Uuid.random(),
            name = "dup",
            findRegex = "x",
            replaceString = "xx",
            affectingScope = setOf(AssistantAffectScope.ASSISTANT),
        )
        val assistant = Assistant(name = "a", regexes = listOf(regex))
        val messages = listOf(UIMessage.assistant("x"))
        assertEquals("xx", messages.replaceRegexesForDisplay(assistant, null, visual = false)[0].toText())
        assertEquals("xx", messages.replaceRegexesForDisplay(assistant, null, visual = true)[0].toText())
    }

    @Test
    fun `only display code applies streaming and completed output regexes`() {
        val root = listOf(File("src/main/java"), File("app/src/main/java"))
            .map { it.resolve("me/rerere/rikkahub") }.first { it.isDirectory }
        val page = root.resolve("ui/pages/chat/ChatPage.kt").readText()
        assertTrue(page.contains("RegexVisualTransformer"))
        assertTrue(page.contains("RegexVisualCompletedOnlyTransformer"))
        for (path in listOf("data/ai/GenerationLoop.kt", "data/ai/ChatRequestFactory.kt", "service/ChatService.kt")) {
            val source = root.resolve(path).readText()
            for (symbol in listOf("RegexOutputTransformer", "applyStreamingRegexTail", "RegexVisualTransformer", "RegexVisualCompletedOnlyTransformer")) {
                assertTrue("$path 不得将 $symbol 写入历史", symbol !in source)
            }
        }
    }

    @Test
    fun `display layer keeps user messages untouched`() {
        val regex = me.rerere.rikkahub.data.model.AssistantRegex(
            id = kotlin.uuid.Uuid.random(),
            name = "only-assistant",
            findRegex = "hi",
            replaceString = "bye",
            affectingScope = setOf(AssistantAffectScope.ASSISTANT),
        )
        val assistant = Assistant(name = "a", regexes = listOf(regex))
        val messages = listOf(UIMessage.user("hi"))
        assertEquals("hi", messages.replaceRegexesForDisplay(assistant, null, visual = true)[0].toText())
    }
}
