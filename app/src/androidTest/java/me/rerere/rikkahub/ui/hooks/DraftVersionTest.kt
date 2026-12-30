package me.rerere.rikkahub.ui.hooks

import me.rerere.ai.ui.UIMessagePart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class DraftVersionTest {
    @Test fun pendingImportSurvivesTypingButNotSendingOrEditingAnotherMessage() {
        val input = ChatInputState()
        val first = input.draftVersion
        input.setMessageText("继续输入")
        assertEquals(first, input.draftVersion)
        input.clearInput()
        val next = input.draftVersion
        assertNotEquals(first, next)
        input.setContents(listOf(UIMessagePart.Text("旧消息")))
        assertNotEquals(next, input.draftVersion)
    }
}
