package me.rerere.rikkahub.data.model

import me.rerere.rikkahub.data.ai.transformers.collectInjections
import me.rerere.rikkahub.data.datastore.HuaDengSettings
import me.rerere.rikkahub.data.datastore.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.uuid.Uuid

class ExtensionSelectionTest {
    private val embedded = TavernEmbeddedBook(
        entries = listOf(TavernBookEntry(constant = true, content = "original")),
    )
    private val card = Assistant(tavernData = TavernCharacterData(embeddedBook = embedded))

    @Test
    fun `badge counts four categories without disabled or orphaned bindings`() {
        val quick = QuickMessage()
        val mode = PromptInjection.ModeInjection()
        val disabledMode = PromptInjection.ModeInjection(enabled = false)
        val book = Lorebook()
        val disabledBook = Lorebook(enabled = false)
        val assistant = card.copy(
            quickMessageIds = setOf(quick.id, Uuid.random()),
            modeInjectionIds = setOf(mode.id, disabledMode.id, Uuid.random()),
            lorebookIds = setOf(book.id, disabledBook.id, Uuid.random()),
            enabledSkills = setOf("available", "missing"),
        )
        val settings = Settings(
            modeInjections = listOf(mode, disabledMode, PromptInjection.ModeInjection()),
            lorebooks = listOf(book, disabledBook, Lorebook(isCharacterBook = true)),
        )
        val selection = settings.selectPrompts(assistant, emptySet(), emptySet())
        assertEquals(listOf(mode), selection.modes)
        assertEquals(listOf(book), selection.books)
        assertEquals(embedded, selection.embeddedBook)
        val counts = selection.countExtensions(assistant, listOf(quick, QuickMessage()), setOf("available", "other"))
        assertEquals(ExtensionCounts(1, 1, 2, 1), counts)
        assertEquals(5, counts.total)
    }

    @Test
    fun `conversation unbinding cannot revive the stored materialized book original`() {
        val materialized = Lorebook(isCharacterBook = true, entries = listOf(PromptInjection.RegexInjection(content = "original")))
        val stored = card.copy(lorebookIds = setOf(materialized.id))
        val settings = Settings(
            assistants = listOf(stored),
            lorebooks = listOf(materialized),
            huadengSettings = HuaDengSettings(enableConversationPromptBinding = true),
        )
        val conversation = Conversation(assistantId = stored.id, messageNodes = emptyList())
            .bindConfig(settings).copy(lorebookIds = emptySet())
        val assistant = settings.getAssistantOf(conversation)
        val selected = settings.selectPrompts(assistant, conversation.modeInjectionIds, conversation.lorebookIds)
        assertTrue(selected.books.isEmpty())
        assertNull(selected.embeddedBook)
        assertTrue(
            collectInjections(
                messages = emptyList(), assistant = assistant, modeInjections = emptyList(),
                lorebooks = settings.lorebooks, selection = selected, allowConversationBinding = true,
            ).isEmpty(),
        )
    }

    @Test
    fun `conversation materialization wins even when globally disabled`() {
        val book = Lorebook(isCharacterBook = true, entries = listOf(PromptInjection.RegexInjection(content = "original")))
        val mode = PromptInjection.ModeInjection()
        val settings = Settings(
            huadengSettings = HuaDengSettings(enableConversationPromptBinding = true),
            modeInjections = listOf(mode), lorebooks = listOf(book),
        )
        val selected = settings.selectPrompts(card, setOf(mode.id), setOf(book.id))
        assertNull(selected.embeddedBook)
        assertEquals(listOf(book), selected.books)
        assertEquals(listOf(mode), selected.modes)
        val disabled = settings.copy(lorebooks = listOf(book.copy(enabled = false)))
            .selectPrompts(card, emptySet(), setOf(book.id))
        assertNull(disabled.embeddedBook)
        assertEquals(0, disabled.countExtensions(card, emptyList(), emptySet()).total)
    }

    @Test
    fun `inactive embedded entries and independent card prompts do not inflate the badge`() {
        val assistant = Assistant(
            tavernData = TavernCharacterData(
                embeddedBook = TavernEmbeddedBook(entries = listOf(TavernBookEntry(disable = true))),
                postHistoryInstructions = "after", depthPrompt = "depth",
            ),
        )
        val selected = assistant.selectPrompts(emptyList(), emptyList())
        assertEquals(0, selected.countExtensions(assistant, emptyList(), emptySet()).books)
    }
}
