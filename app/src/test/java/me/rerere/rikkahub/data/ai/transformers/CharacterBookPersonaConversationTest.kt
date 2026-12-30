package me.rerere.rikkahub.data.ai.transformers

import me.rerere.ai.core.MessageRole
import me.rerere.ai.provider.Model
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.datastore.HuaDengSettings
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.resolveEffectivePersona
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.Lorebook
import me.rerere.rikkahub.data.model.Persona
import me.rerere.rikkahub.data.model.PromptInjection.RegexInjection
import me.rerere.rikkahub.data.model.TavernBookEntry
import me.rerere.rikkahub.data.model.TavernCharacterData
import me.rerere.rikkahub.data.model.TavernEmbeddedBook
import me.rerere.rikkahub.data.model.bindConfig
import me.rerere.rikkahub.data.model.getAssistantOf
import me.rerere.rikkahub.data.model.selectPrompts
import org.junit.Assert.assertEquals
import org.junit.Test

class CharacterBookPersonaConversationTest {
    private fun entry(keyword: String, label: String) = RegexInjection(
        keywords = listOf(keyword),
        matchPersonaDescription = true,
        content = "$label:{{user}}/{{persona}}/{{getvar::place}}",
    )

    private val book = Lorebook(
        isCharacterBook = true,
        entries = listOf(entry("navigator", "edited"), entry("merchant", "trade")),
    )
    private val card = Assistant(
        lorebookIds = setOf(book.id),
        tavernData = TavernCharacterData(
            embeddedBookMaterialized = true,
            embeddedBook = TavernEmbeddedBook(
                entries = listOf(TavernBookEntry(constant = true, content = "obsolete original")),
            ),
        ),
    )
    private val global = Persona(name = "Bo", description = "merchant")
    private val bound = Persona(name = "Lin", description = "navigator", lockedCharacterIds = listOf(card.id))
    private val settings = Settings(
        assistants = listOf(card),
        lorebooks = listOf(book),
        personas = listOf(global, bound),
        activePersonaId = global.id,
        huadengSettings = HuaDengSettings(enableConversationPromptBinding = true),
    )
    private val first = Conversation(assistantId = card.id, messageNodes = emptyList()).bindConfig(settings)
    private val second = Conversation(assistantId = card.id, messageNodes = emptyList()).bindConfig(settings)
        .copy(lorebookIds = emptySet())
    private val engine = MacroEngine(DefaultPlaceholderProvider.placeholders, object : MacroVars {
        private val places = mapOf(first.id.toString() to "port", second.id.toString() to "bay")

        override fun get(chatKey: String?, name: String) = if (name == "place") places[chatKey] else null
        override fun has(chatKey: String?, name: String) = get(chatKey, name) != null
        override fun set(chatKey: String?, name: String, value: String) = error("Unexpected write")
        override fun inc(chatKey: String?, name: String) = error("Unexpected increment")
        override fun dec(chatKey: String?, name: String) = error("Unexpected decrement")
        override fun add(chatKey: String?, name: String, value: String) = error("Unexpected addition")
        override fun delete(chatKey: String?, name: String) = error("Unexpected deletion")
    })

    private fun assertPrompt(expected: String, chat: Conversation, snapshot: Settings = settings) {
        val assistant = snapshot.getAssistantOf(chat)
        val injected = transformMessages(
            messages = listOf(UIMessage.system("base:{{user}}/{{getvar::place}}"), UIMessage.user("hello")),
            assistant = assistant,
            modeInjections = snapshot.modeInjections,
            lorebooks = snapshot.lorebooks,
            selection = snapshot.selectPrompts(assistant, chat.modeInjectionIds, chat.lorebookIds),
            conversationModeInjectionIds = chat.modeInjectionIds,
            conversationLorebookIds = chat.lorebookIds,
            allowConversationBinding = snapshot.huadengSettings.enableConversationPromptBinding,
            personaDescription = snapshot.resolveEffectivePersona(assistant.id)?.description.orEmpty(),
        )
        val ctx = PlaceholderCtx(
            context = null,
            settingsStore = null,
            settings = snapshot,
            model = Model(),
            assistant = assistant,
            messages = injected,
            conversationId = chat.id,
        )
        val rendered = injected.map { message ->
            message.role to engine.substitute((message.parts.single() as UIMessagePart.Text).text, ctx)
        }
        assertEquals(listOf(MessageRole.SYSTEM to expected, MessageRole.USER to "hello"), rendered)
    }

    @Test
    fun `bound persona drives scanning and macros without tavern data or global selection`() {
        val snapshot = settings.copy(
            assistants = listOf(card.copy(tavernData = null)),
            lorebooks = listOf(book.copy(isCharacterBook = false)),
            activePersonaId = null,
        )
        assertPrompt("base:Lin/port\nedited:Lin/navigator/port", first, snapshot)
        assertPrompt("base:Lin/bay", second, snapshot)
    }

    @Test
    fun `disabling the bound persona changes both the matching entry and its expanded values`() {
        assertPrompt("base:Lin/port\nedited:Lin/navigator/port", first)
        val fallback = settings.copy(personas = listOf(global, bound.copy(enabled = false)))
        assertPrompt("base:Bo/port\ntrade:Bo/merchant/port", first, fallback)
    }

    @Test
    fun `disabling the materialized book or its matching entry never restores the embedded original`() {
        assertPrompt("base:Lin/port", first, settings.copy(lorebooks = listOf(book.copy(enabled = false))))
        val muted = book.copy(entries = listOf(book.entries.first().copy(enabled = false), book.entries.last()))
        assertPrompt("base:Lin/port", first, settings.copy(lorebooks = listOf(muted)))
    }

    @Test
    fun `switching conversations keeps book bindings and local variables separate`() {
        assertPrompt("base:Lin/port\nedited:Lin/navigator/port", first)
        assertPrompt("base:Lin/bay", second)
        assertPrompt("base:Lin/bay\nedited:Lin/navigator/bay", second.copy(lorebookIds = setOf(book.id)))
        assertPrompt("base:Lin/port\nedited:Lin/navigator/port", first)
    }
}
