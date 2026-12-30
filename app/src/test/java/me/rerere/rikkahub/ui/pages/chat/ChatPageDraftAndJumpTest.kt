package me.rerere.rikkahub.ui.pages.chat

import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.ui.hooks.ChatInputState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatPageDraftAndJumpTest {
    @Test
    fun impersonationCannotReplaceAnOpenHistoryEdit() {
        val input = ChatInputState()
        val original = UIMessage.user("old")
        input.beginEdit(original)
        input.setMessageText("unsaved")
        assertNull(input.draftWriter())
        assertEquals(original.id, input.editingMessage)
        assertEquals("unsaved", input.textContent.text.toString())
    }

    @Test
    fun streamedDraftNeverBecomesAHistoryEdit() {
        val input = ChatInputState()
        val write = checkNotNull(input.draftWriter())
        assertTrue(write("first"))
        assertTrue(write("first second"))
        assertFalse(input.isEditing())
        val original = UIMessage.assistant("first second")
        input.beginEdit(original)
        assertFalse(write("late"))
        assertEquals(original.id, input.editingMessage)
        assertEquals("first second", input.textContent.text.toString())
        input.clearInput()
        assertFalse(write("final"))
        assertFalse(input.isEditing())
        assertEquals("", input.textContent.text.toString())
    }

    @Test
    fun clearOrManualTypingInvalidatesPendingWrites() {
        val input = ChatInputState()
        val old = checkNotNull(input.draftWriter())
        input.clearInput()
        assertFalse(old("late"))
        val write = checkNotNull(input.draftWriter())
        assertTrue(write("start"))
        input.setMessageText("manual")
        assertFalse(write("more"))
        assertEquals("manual", input.textContent.text.toString())
        input.setMessageText("start")
        assertFalse(write("final"))
    }

    @Test
    fun jumpsExpandOnlyBeforeTheCheckpoint() {
        assertNull(chatNodeJump(-1, 3))
        assertEquals(ChatNodeJump(2, true), chatNodeJump(2, 3))
        assertEquals(ChatNodeJump(0, false), chatNodeJump(3, 3))
        assertEquals(ChatNodeJump(2, false), chatNodeJump(5, 3))
        assertEquals(ChatNodeJump(5, false), chatNodeJump(5, 0))
    }
}
