package me.rerere.rikkahub.ui.components.message

import kotlinx.serialization.json.Json
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.ui.components.richtext.MessageRenderPolicy
import me.rerere.rikkahub.ui.components.richtext.MixedContentPiece
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantBubblesTest {
    @Test fun listIndentFollowsMarkerWidthAndIgnoresProtectedExamples() {
        for (streaming in listOf(true, false)) {
            for (block in listOf("~~~\n- x\n~~~", "$$\n- x\n$$", "1. item", "    - example")) {
                val formula = "  $$\ny\n$$"
                assertEquals(listOf(block, formula), splitAssistantParagraphs("$block\n\n$formula", streaming))
            }
            for (block in listOf("- a\n\n- b", "10. a\n\n    b\n\n11. c", "1. a\n\n   - inner\n\n   b")) {
                assertEquals(listOf(block, "end"), splitAssistantParagraphs("$block\n\nend", streaming))
            }
        }
    }

    @Test fun displayMathAndListContinuationsStayTogether() {
        for (streaming in listOf(false, true)) {
            for (block in listOf("$$\nx < y\n\ny = 2\n$$", "1. item\r\n\r\n   continued\r\n\r\n   again", "- a\n\n  b\n\n\tc")) {
                assertEquals(listOf("top", block, "end"), splitAssistantParagraphs("top\n\n$block\n\nend", streaming))
            }
            val partial = "$$\nx\n\ny\n\nz"
            assertEquals(listOf("top", partial), splitAssistantParagraphs("top\n\n$partial", streaming))
        }
    }

    @Test fun examplesAndEscapedDollarsDoNotStartCardsOrMath() {
        for (example in listOf("`List<String>`", "`<ooc>`", "<ooc>", "```kt\nList<String>\n\nval x = 1\n```", "~~~txt\n<ooc> $$\n~~~", "`$$`", "\\$$")) {
            for (streaming in listOf(false, true)) {
                assertEquals(listOf(example, "a", "b"), splitAssistantParagraphs("$example\n\na\n\nb", streaming))
            }
        }
        val html = "<div>hello\n\nworld</div>"
        val parts = listOf("`<ooc>`", html, "a", "`List<String>`", "b")
        assertEquals(parts, splitAssistantParagraphs(parts.joinToString("\n\n"), false))
    }

    @Test
    fun oldSettingsDefaultOffAndOnlyVisibleAssistantBubblesCanSplit() {
        val defaults = Json.decodeFromString<DisplaySetting>("{}")
        assertFalse(defaults.splitAssistantBubble)
        val enabled = Json.decodeFromString<DisplaySetting>("""{"splitAssistantBubble":true}""")
        for (role in MessageRole.entries) {
            assertEquals(role == MessageRole.ASSISTANT, enabled.shouldSplitAssistantBubble(role, hasBubble = true))
            assertFalse(enabled.shouldSplitAssistantBubble(role, hasBubble = false))
            assertFalse(defaults.shouldSplitAssistantBubble(role, hasBubble = true))
        }
        assertFalse(enabled.copy(showAssistantBubble = false).shouldSplitAssistantBubble(MessageRole.ASSISTANT, true))
    }

    @Test
    fun blankLinesSplitButSingleNewlinesIndentationAndRepeatedParagraphsSurvive() {
        assertEquals(
            listOf("甲\r\n乙", "  丙", "  丙"),
            splitAssistantParagraphs("\r\n\r\n甲\r\n乙\r\n \t\r\n\r\n  丙\n\n  丙\n\n", false),
        )
        assertTrue(splitAssistantParagraphs("\n \t\n", false).isEmpty())
    }

    @Test
    fun codeIsAtomicAndProseAfterTheClosingFenceStillSplits() {
        for (code in listOf(
            "```kotlin\nval x = 1\n\nprintln(x)\n```",
            "  ~~~js\r\na()\r\n\r\nb()\r\n  ~~~~",
            "````markdown\n```\n\ncode\n```\n\n````",
            "    one\n\n    two",
            "`inline\n\ncode`",
        )) {
            assertEquals(listOf("上", code, "下"), splitAssistantParagraphs("上\n\n$code\n\n下", false))
        }
    }

    @Test
    fun streamingNeverCreatesAnEmptyBubbleOrSplitsAnOpenBlock() {
        assertEquals(listOf("甲"), splitAssistantParagraphs("甲\n\n \t", true))
        for (tail in listOf("未完\n下一行", "```js\na\n\nb\n\n", "~~~\na\n\nb", "<article>开头\n\n<div>后续")) {
            assertEquals(listOf("甲", tail), splitAssistantParagraphs("甲\n\n$tail", true))
        }
        assertEquals(listOf("甲", "乙", "丙"), splitAssistantParagraphs("甲\n\n乙\n\n丙", true))
    }

    @Test
    fun rawEscapedAndFencedHtmlKeepTheirInteriorBlankLines() {
        val raw = "<div class='card'>\n\n<div>正文</div>\n\n</div>"
        for (html in listOf(raw, raw.replace("<", "&lt;").replace(">", "&gt;"), "```html\n$raw\n```")) {
            assertEquals(listOf("上", html, "下"), splitAssistantParagraphs("上\n\n$html\n\n下", false))
        }
        for (partial in listOf(
            "<div>\n\n<script>run()</script>\n\n后续",
            "<html><body>\n\n尚未闭合",
            "```html\n<div>卡片</div>\n\n尾部",
        )) {
            assertEquals(listOf("上", partial), splitAssistantParagraphs("上\n\n$partial", false))
        }
    }

    @Test
    fun multiplePanelsOfOneBlockDoNotRestartThePanelIndex() {
        val panel = "```html\n<html><body><script>run()</script></body></html>\n```"
        val text = "第一段\n\n$panel\n\n正文\n\n$panel\n\n末段"
        val paragraphs = splitAssistantParagraphs(text, false)
        val panels = paragraphs.flatMap { MessageRenderPolicy().splitCards(it) }
            .filterIsInstance<MixedContentPiece.HtmlPanel>()
        assertEquals(2, panels.size)
        assertEquals(2, panels.map { it.subIndex }.distinct().size)
    }

    @Test
    fun hudStaysOnTheFirstAndLastParagraphOnly() {
        val scene = TavernSceneInfo(location = "庭院")
        val status = TavernStatusInfo(mood = "开心")
        val hud = ParsedTavernHudMessage(scene, "甲\n\n乙\n\n丙", status)
        val paragraphs = hud.paragraphs(false)
        assertEquals(listOf(scene, null, null), paragraphs.map { it.scene })
        assertEquals(listOf(null, null, status), paragraphs.map { it.status })
        val noBody = hud.copy(bodyMarkdown = "")
        assertEquals(listOf(noBody), noBody.paragraphs(true))
    }

    @Test
    fun originalBlocksAreUntouchedAndAuxiliaryContentAppearsExactlyOnceInOrder() {
        val thought = MessagePartBlock.CustomThoughtBlock("思考", 0)
        val text = MessagePartBlock.ContentBlock(UIMessagePart.Text("原文"), -1)
        val image = MessagePartBlock.ContentBlock(UIMessagePart.Image("content://image"), 1)
        val end = MessagePartBlock.ContentBlock(UIMessagePart.Text("末段"), 2)
        val blocks = listOf(thought, text, image, end)
        val processed = ParsedTavernHudMessage(null, "甲\n\n乙", null)
        val byIndex = mapOf(-1 to processed.paragraphs(false), 2 to listOf(processed.copy(bodyMarkdown = "末段")))
        val bubbles = groupMessageBubbles(blocks, byIndex, split = true)
        assertEquals(listOf(listOf(thought, text), listOf(text, image), listOf(end)), bubbles.map { it.map { it.block } })
        assertSame(text, bubbles[1].first().block)
        assertEquals("原文", (text.part as UIMessagePart.Text).text)
        assertNull(bubbles.first().first().paragraph)
        assertEquals(listOf("甲", "乙", "末段"), bubbles.flatten().mapNotNull { it.paragraph?.bodyMarkdown })
        val single = groupMessageBubbles(blocks, mapOf(-1 to listOf(processed)), split = false)
        assertEquals(blocks, single.single().map { it.block })
        assertTrue(groupMessageBubbles(emptyList(), emptyMap(), split = true).single().isEmpty())
    }
}
