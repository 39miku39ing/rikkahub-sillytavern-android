package me.rerere.rikkahub.ui.hooks

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.uuid.Uuid

class ChatInputStateTest {
    @Test
    fun `failed save retains a long edit and only a successful retry clears it`() = runTest {
        val state = ChatInputState()
        val original = UIMessage.assistant("old")
        val draft = "/长稿\n".repeat(20000)
        state.beginEdit(original)
        state.setMessageText(draft)
        assertEquals(false, state.saveEdit { _, _ -> null })
        assertEquals(original.id, state.editingMessage)
        assertEquals(true, state.editingAssistant)
        assertEquals(draft, state.textContent.text.toString())
        assertEquals(true, state.saveEdit { id, parts ->
            assertEquals(original.id, id)
            assertEquals(listOf(UIMessagePart.Text(draft)), parts)
            assertEquals(false, state.saveEdit { _, _ -> error("duplicate submission") })
            Uuid.random()
        })
        assertNull(state.editingMessage)
        assertEquals("", state.textContent.text.toString())
    }

    @Test
    fun `late success preserves newer typing and a reopened copy of the same message`() = runTest {
        val state = ChatInputState()
        val original = UIMessage.user("before")
        val branch = Uuid.random()
        state.beginEdit(original)
        assertEquals(false, state.saveEdit { _, _ ->
            state.setMessageText("more")
            branch
        })
        assertEquals(branch, state.editingMessage)
        assertEquals("more", state.textContent.text.toString())
        state.beginEdit(original)
        assertEquals(false, state.saveEdit { _, _ ->
            state.beginEdit(original)
            branch
        })
        assertEquals(original.id, state.editingMessage)
        assertEquals("before", state.textContent.text.toString())
    }

    @Test
    fun `a late edit protects exactly the submitted attachments including while saving`() = runTest {
        val state = ChatInputState()
        val original = UIMessagePart.Image("file:///original.png")
        val submitted = UIMessagePart.Image("file:///submitted.png")
        val later = UIMessagePart.Image("file:///later.png")
        val branch = Uuid.random()
        state.beginEdit(UIMessage.user("before").copy(parts = listOf(original)))
        state.messageContent += submitted
        assertEquals(false, state.saveEdit { _, _ ->
            state.messageContent -= submitted
            assertEquals(false, state.shouldDeleteFileOnRemove(submitted))
            state.messageContent += listOf(submitted, later)
            state.setMessageText("continuing")
            branch
        })
        assertEquals(branch, state.editingMessage)
        state.messageContent = emptyList()
        assertEquals(false, state.shouldDeleteFileOnRemove(original))
        assertEquals(false, state.shouldDeleteFileOnRemove(submitted))
        assertEquals(true, state.shouldDeleteFileOnRemove(later))

        state.messageContent += later
        assertEquals(false, state.saveEdit { _, _ -> null })
        state.messageContent = emptyList()
        assertEquals(true, state.shouldDeleteFileOnRemove(later))
    }

    @Test
    fun `short assistant replies retain their role only while editing`() {
        val state = ChatInputState()
        state.beginEdit(UIMessage.assistant("短回复"))
        assertEquals(true, state.editingAssistant)
        state.beginEdit(UIMessage.user("问题"))
        assertEquals(false, state.editingAssistant)
        state.beginEdit(UIMessage.assistant("回复"))
        state.clearInput()
        assertEquals(false, state.editingAssistant)
    }

    private fun editing(parts: List<UIMessagePart>) = ChatInputState().apply {
        editingMessage = Uuid.random()
        setContents(parts)
    }

    @Test
    fun `reasoning and text message allows editing reasoning in place`() {
        val reasoning = UIMessagePart.Reasoning("old thought")
        val state = editing(listOf(reasoning, UIMessagePart.Text("answer")))

        assertNotNull(state.editingReasoning)
        assertEquals(emptyList<UIMessagePart>(), state.messageContent)

        state.editingReasoning!!.setTextAndPlaceCursorAtEnd("new thought")
        state.textContent.setTextAndPlaceCursorAtEnd("new answer")

        assertEquals(
            listOf(reasoning.copy(reasoning = "new thought"), UIMessagePart.Text("new answer")),
            state.getContents(),
        )
    }

    @Test
    fun `blank reasoning is dropped`() {
        val state = editing(listOf(UIMessagePart.Reasoning("old thought"), UIMessagePart.Text("answer")))

        state.editingReasoning!!.setTextAndPlaceCursorAtEnd("  ")

        assertEquals(listOf(UIMessagePart.Text("answer")), state.getContents())
    }

    @Test
    fun `signed reasoning is not editable and kept as is`() {
        val reasoning = UIMessagePart.Reasoning(
            reasoning = "thought",
            metadata = buildJsonObject { put("signature", JsonPrimitive("sig")) },
        )
        val state = editing(listOf(reasoning, UIMessagePart.Text("answer")))

        assertNull(state.editingReasoning)
        state.textContent.setTextAndPlaceCursorAtEnd("new answer")

        assertEquals(listOf(reasoning, UIMessagePart.Text("new answer")), state.getContents())
    }

    @Test
    fun `message with other parts is not editable`() {
        val state = editing(
            listOf(
                UIMessagePart.Reasoning("thought"),
                UIMessagePart.Text("answer"),
                UIMessagePart.Image("file:///image.png"),
            )
        )

        assertNull(state.editingReasoning)
    }

    @Test
    fun `clear input resets reasoning editing`() {
        val state = editing(listOf(UIMessagePart.Reasoning("thought"), UIMessagePart.Text("answer")))

        state.clearInput()

        assertNull(state.editingReasoning)
    }
}
