package me.rerere.rikkahub.data.model

import me.rerere.rikkahub.data.datastore.HuaDengSettings
import me.rerere.rikkahub.data.datastore.Settings
import org.junit.Assert.assertEquals
import org.junit.Test

class ConversationPromptBindingTest {
    private val mode = PromptInjection.ModeInjection()
    private val book = Lorebook()
    private val assistant = Assistant(modeInjectionIds = emptySet(), lorebookIds = emptySet())
    private val conversation = Conversation(
        assistantId = assistant.id,
        messageNodes = emptyList(),
        config = ConversationConfig(),
        modeInjectionIds = setOf(mode.id),
        lorebookIds = setOf(book.id),
    )

    private fun settings(enabled: Boolean) = Settings(
        assistants = listOf(assistant),
        modeInjections = listOf(mode),
        lorebooks = listOf(book),
        huadengSettings = HuaDengSettings(enableConversationPromptBinding = enabled),
    )

    @Test
    fun `changing search while following assistant preserves bindings for later`() {
        val disabled = settings(false)
        val updated = disabled.getAssistantOf(conversation).copy(enableWebSearch = true)
        val saved = conversation.withAssistantUpdate(updated, disabled)

        assertEquals(true, saved.config?.enableWebSearch)
        val restored = settings(true).getAssistantOf(saved)
        assertEquals(conversation.modeInjectionIds, restored.modeInjectionIds)
        assertEquals(conversation.lorebookIds, restored.lorebookIds)
    }

    @Test
    fun `enabled binding allows clearing both selections`() {
        val saved = conversation.withAssistantUpdate(assistant, settings(true))

        assertEquals(assistant.modeInjectionIds, saved.modeInjectionIds)
        assertEquals(assistant.lorebookIds, saved.lorebookIds)
    }
}
