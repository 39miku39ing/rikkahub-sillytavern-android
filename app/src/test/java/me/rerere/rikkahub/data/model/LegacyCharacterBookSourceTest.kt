package me.rerere.rikkahub.data.model

import me.rerere.rikkahub.data.ai.transformers.collectInjections
import me.rerere.rikkahub.data.datastore.HuaDengSettings
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.withoutInvalidReferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.uuid.Uuid

class LegacyCharacterBookSourceTest {
    private val original = TavernEmbeddedBook(
        name = "Shared title",
        entries = listOf(TavernBookEntry(content = "A", constant = true)),
    )
    private val card = Assistant(
        tavernData = TavernCharacterData(
            embeddedBook = original,
            postHistoryInstructions = "after",
            depthPrompt = "depth",
        ),
    )
    private val foreign = Lorebook(
        name = original.name,
        isCharacterBook = true,
        entries = listOf(PromptInjection.RegexInjection(content = "B", constantActive = true)),
    )

    @Test
    fun `binding another card's book preserves all three original injections`() {
        val bound = card.copy(lorebookIds = setOf(foreign.id))
        val settings = Settings(assistants = listOf(bound), lorebooks = listOf(foreign)).withoutInvalidReferences()
        val owner = settings.assistants.single()
        assertEquals(card.tavernData, owner.tavernData)
        val injected = collectInjections(emptyList(), owner, emptyList(), settings.lorebooks)
        assertEquals(listOf("A", "B", "after", "depth"), injected.map { it.content }.sorted())
    }

    @Test
    fun `conversation binding a disabled cleared book owned by B preserves A`() {
        val book = foreign.copy(enabled = false, entries = emptyList())
        val other = Assistant(
            lorebookIds = setOf(book.id),
            tavernData = TavernCharacterData(embeddedBook = original, embeddedBookMaterialized = true),
        )
        val settings = Settings(
            assistants = listOf(card, other),
            lorebooks = listOf(book),
            huadengSettings = HuaDengSettings(enableConversationPromptBinding = true),
        )
        val selected = settings.selectPrompts(card, emptySet(), setOf(book.id))
        assertEquals(original, selected.embeddedBook)
        assertTrue(selected.books.isEmpty())
    }

    @Test
    fun `matching title alone cannot establish ownership of an empty book`() {
        val bound = card.copy(lorebookIds = setOf(foreign.id))
        val settings = Settings(assistants = listOf(bound), lorebooks = listOf(foreign.copy(entries = emptyList())))
            .withoutInvalidReferences()
        assertEquals(original, settings.selectPrompts(settings.assistants.single()).embeddedBook)
    }

    @Test
    fun `own renamed disabled book still suppresses originals after migration and removal`() {
        val own = foreign.copy(
            id = Uuid.random(),
            name = "Renamed",
            enabled = false,
            entries = listOf(PromptInjection.RegexInjection(content = "A")),
        )
        val bound = card.copy(lorebookIds = setOf(foreign.id, own.id))
        val settings = Settings(assistants = listOf(bound), lorebooks = listOf(foreign, own))
        assertNull(settings.selectPrompts(bound).embeddedBook)
        val migrated = settings.withoutInvalidReferences().assistants.single()
        assertTrue(requireNotNull(migrated.tavernData).embeddedBookMaterialized)
        assertNull(migrated.selectPrompts(emptyList(), emptyList()).embeddedBook)
    }
}
