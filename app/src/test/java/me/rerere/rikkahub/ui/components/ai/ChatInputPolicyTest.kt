package me.rerere.rikkahub.ui.components.ai

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.ui.text.TextRange
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.ui.hooks.ChatInputState
import me.rerere.rikkahub.ui.components.ai.completion.ChatCompletionList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatInputPolicyTest {
    @Test
    fun unfocusedCompactDraftMustHaveNeitherWhitespaceNorAttachments() {
        val state = ChatInputState()
        assertTrue(isCompactDraftEmpty(state))
        for (text in listOf("\n", "\n".repeat(5), "  ")) {
            state.textContent.setTextAndPlaceCursorAtEnd(text)
            assertFalse(isCompactDraftEmpty(state))
        }
        state.clearInput()
        state.setContents(listOf(UIMessagePart.Image("file:///synthetic.png")))
        assertFalse(isCompactDraftEmpty(state))
    }

    @Test
    fun staticBackgroundTracksThresholdAndGeneration() {
        assertFalse(useStaticInputBackground(false, false, 400))
        assertTrue(useStaticInputBackground(false, false, 401))
        assertTrue(useStaticInputBackground(false, false, 5000))
        assertTrue(useStaticInputBackground(true, false, 0))
        assertTrue(useStaticInputBackground(false, true, 12))
    }

    @Test
    fun completionInside5000CharactersReadsOnlyCursorWindowAndPreservesSuffix() {
        val original = "文".repeat(3996) + " @文件" + "后".repeat(1000)
        val guarded = object : CharSequence by original {
            override fun toString(): String = error("Full draft copied")

            override fun subSequence(startIndex: Int, endIndex: Int): CharSequence {
                assertEquals(4000, endIndex)
                assertTrue(endIndex - startIndex <= 257)
                return original.substring(startIndex, endIndex)
            }
        }
        val window = requireNotNull(inputCompletionWindow(guarded, TextRange(4000)))
        val context = window.context
        assertTrue(context.text.endsWith(" @文件"))
        assertEquals(context.text.length, context.cursor)
        val local = TextRange(context.text.lastIndexOf('@'), context.cursor)
        val result = requireNotNull(window.toDocumentList(ChatCompletionList("workspace", local, emptyList())))
        val range = result.replacementRange
        assertEquals(TextRange(3997, 4000), range)
        assertEquals(
            "文".repeat(3996) + " @文件.txt " + "后".repeat(1000),
            original.replaceRange(range.start, range.end, "@文件.txt "),
        )
    }

    @Test
    fun truncatedWindowDoesNotInventMentionBoundary() {
        val text = "文".repeat(4743) + "@" + "x".repeat(256)
        val window = requireNotNull(inputCompletionWindow(text, TextRange(text.length)))
        val range = TextRange(0, window.context.cursor)
        assertNull(window.toDocumentList(ChatCompletionList("workspace", range, emptyList())))
        val short = requireNotNull(inputCompletionWindow("@abc", TextRange(4)))
        val list = ChatCompletionList("workspace", TextRange(0, 4), emptyList())
        assertEquals(list, short.toDocumentList(list))
        assertNull(inputCompletionWindow(text, TextRange(5000, 4999)))
        assertNull(inputCompletionWindow(text, TextRange(0)))
    }
}
