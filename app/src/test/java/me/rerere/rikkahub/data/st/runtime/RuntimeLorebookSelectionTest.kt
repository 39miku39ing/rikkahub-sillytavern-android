package me.rerere.rikkahub.data.st.runtime

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.Lorebook
import me.rerere.rikkahub.data.model.TavernBookEntry
import me.rerere.rikkahub.data.model.TavernCharacterData
import me.rerere.rikkahub.data.model.TavernEmbeddedBook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RuntimeLorebookSelectionTest {
    private val book = Lorebook(name = "synthetic", isCharacterBook = true)
    private val card = Assistant(
        lorebookIds = setOf(book.id),
        tavernData = TavernCharacterData(
            embeddedBookMaterialized = true,
            extensionsRaw = """{"world":"synthetic"}""",
            embeddedBook = TavernEmbeddedBook(
                name = book.name, entries = listOf(TavernBookEntry(content = "stale-entry")),
            ),
        ),
    )

    @Test
    fun deletionNeverExposesOriginalInCharacterJsonOrNativeScan() {
        val removed = card.copy(lorebookIds = emptySet())
        assertFalse(buildCharacterJson(removed).contains("stale-entry"))
        assertEquals("null", buildLorebookJson(removed, "current", Settings()))
        assertEquals(null, removed.runtimeEmbeddedBook(null))
    }

    @Test
    fun disabledCharacterBookCannotBeSelectedByWorldAlias() {
        val settings = Settings(lorebooks = listOf(book.copy(enabled = false)))
        val names = Json.parseToJsonElement(buildWorldNamesJson(settings, card)).jsonObject
        assertEquals("[]", names["selected"].toString())
        assertEquals("[]", names["boundCharacterBooks"].toString())
        assertEquals("null", buildLorebookJson(card, "current", settings))
    }

    @Test
    fun boundCharacterBookSuppliesCurrentInsteadOfOriginalCard() {
        val settings = Settings(lorebooks = listOf(book))
        val current = buildLorebookJson(card, "current", settings)
        val names = Json.parseToJsonElement(buildWorldNamesJson(settings, card)).jsonObject
        assertEquals("[\"synthetic\"]", names["boundCharacterBooks"].toString())
        assertFalse(current.contains("stale-entry"))
        assertTrue(current.contains(book.name))
    }
}
