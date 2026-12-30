package me.rerere.rikkahub.ui.pages.chat

import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.Lorebook
import me.rerere.rikkahub.data.model.PromptInjection
import me.rerere.rikkahub.data.model.TavernBookEntry
import me.rerere.rikkahub.data.model.TavernCharacterData
import me.rerere.rikkahub.data.model.TavernEmbeddedBook
import org.junit.Assert.assertEquals
import org.junit.Test

class ChatCurrentLorebookTest {
    private val literal = Lorebook(name = "current")
    private val other = Lorebook(name = "edited", isCharacterBook = true)
    private val bound = Lorebook(
        name = "edited",
        isCharacterBook = true,
        entries = listOf(PromptInjection.RegexInjection(content = "new content")),
    )
    private val card = TavernCharacterData(
        embeddedBookMaterialized = true,
        embeddedBook = TavernEmbeddedBook(
            name = "original",
            entries = listOf(TavernBookEntry(id = 37, content = "stale")),
        ),
    )
    private val assistant = Assistant(tavernData = card, lorebookIds = setOf(literal.id, bound.id))
    private val settings = Settings(lorebooks = listOf(literal, other, bound))

    @Test
    fun currentUsesBoundIdEvenWithDuplicateNamesAndLiteralCurrent() {
        assertEquals(2, settings.chatLorebookIndex(assistant, " current ", ignoreCurrentCase = false))
        assertEquals(2, settings.chatLorebookIndex(assistant, "CURRENT"))
        assertEquals("edited", settings.chatCharacterBookName(assistant))
        assertEquals("0", settings.findChatEntry(assistant, "current", "content", "NEW"))
        assertEquals("", settings.findChatEntry(assistant, "original", "content", "stale"))
        assertEquals(1, settings.chatLorebookIndex(assistant, "edited"))
    }

    @Test
    fun missingDisabledUnboundOrAmbiguousCurrentNeverTargetsLiteralOrSnapshot() {
        fun assertMissing(s: Settings, a: Assistant) {
            assertEquals(-1, s.chatLorebookIndex(a, "current"))
            assertEquals("", s.chatCharacterBookName(a))
            assertEquals("", s.findChatEntry(a, "current", "content", ""))
        }
        assertMissing(settings.copy(lorebooks = listOf(literal, other)), assistant)
        assertMissing(settings.copy(lorebooks = listOf(literal, bound.copy(enabled = false))), assistant)
        assertMissing(settings, assistant.copy(lorebookIds = emptySet()))
        assertMissing(settings, assistant.copy(lorebookIds = setOf(other.id, bound.id)))
    }

    @Test
    fun unmarkedCardKeepsEmbeddedUidEvenWhenBoundToForeignBook() {
        val old = assistant.copy(tavernData = card.copy(embeddedBookMaterialized = false))
        assertEquals("", settings.findChatEntry(old, "current", "content", "new"))
        assertEquals("37", settings.findChatEntry(old, "current", "content", "stale"))
        assertEquals(-1, settings.chatLorebookIndex(old, "current"))
        val legacy = old.copy(lorebookIds = emptySet())
        assertEquals("original", settings.chatCharacterBookName(legacy))
        assertEquals("37", settings.findChatEntry(legacy, "current", "content", "stale"))
        assertEquals(0, settings.chatLorebookIndex(assistant.copy(tavernData = null), "current"))
    }
}
