package me.rerere.rikkahub.ui.pages.chat

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.MessageNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.uuid.Uuid

class ChatDraftsTest {
    @Test
    fun drawerRoundTripKeepsEditsSeparateAndDeletionInvalidatesOnlyThatDraft() {
        val drafts = ChatDrafts()
        val a = Uuid.random()
        val b = Uuid.random()
        val thought = UIMessagePart.Reasoning("old thought")
        val edit = UIMessage.assistant("old").copy(parts = listOf(thought, UIMessagePart.Text("old")))
        val photo = UIMessagePart.Image("file:///draft.png")
        val first = drafts.acquire(a) { null }
        first.beginEdit(edit)
        first.editingReasoning!!.setTextAndPlaceCursorAtEnd("thought")
        first.setMessageText("revision")
        first.messageContent += photo
        drafts.release(a, first)

        val second = drafts.acquire(b) { Conversation.ofId(b) }
        assertFalse(second.hasDraft())
        second.setMessageText("other")
        assertFalse(second.shouldDeleteFileOnRemove(photo))
        drafts.release(b, second)

        val restored = drafts.acquire(a) { null }
        assertEquals(edit.id, restored.editingMessage)
        assertTrue(restored.editingAssistant)
        assertEquals(
            listOf(thought.copy(reasoning = "thought"), UIMessagePart.Text("revision"), photo),
            restored.getContents(),
        )
        drafts.discard(a)
        drafts.release(a, restored)
        assertFalse(restored.hasDraft())
        assertFalse(drafts.acquire(a) { null }.hasDraft())
        val other = drafts.acquire(b) { Conversation.ofId(b) }
        assertEquals("other", other.textContent.text.toString())
        assertTrue(other.shouldDeleteFileOnRemove(photo))
        other.clearInput()
        drafts.release(b, other)
        assertNotSame(other, drafts.acquire(b) { null })
    }

    @Test
    fun attachmentOnAnUnselectedBranchIsStillInUse() {
        val photo = UIMessagePart.Image("file:///saved.png")
        val old = UIMessage.user("old").copy(parts = listOf(photo))
        val node = MessageNode(messages = listOf(UIMessage.user("active"), old))
        val history = Conversation.ofId(Uuid.random(), messages = listOf(node))
        val input = ChatDrafts().acquire(history.id) { history }
        input.beginEdit(history.currentMessages.single())
        assertFalse(input.shouldDeleteFileOnRemove(photo))
        assertTrue(input.shouldDeleteFileOnRemove(UIMessagePart.Image("file:///temporary.png")))
    }
}
