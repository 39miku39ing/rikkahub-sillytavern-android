package me.rerere.rikkahub.ui.pages.chat

import me.rerere.rikkahub.data.model.TavernBookEntry
import me.rerere.rikkahub.data.model.TavernCharacterData
import me.rerere.rikkahub.data.model.TavernEmbeddedBook
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class ChatEmbeddedBookTest {
    private val book = TavernEmbeddedBook(
        name = "world",
        entries = listOf(TavernBookEntry(id = 7, content = "original")),
    )

    @Test
    fun materializedCardKeepsSnapshotButSkipsItForEntryCommands() {
        val card = TavernCharacterData(embeddedBook = book, embeddedBookMaterialized = true)
        assertNull(card.chatEmbeddedBook())
        assertSame(book, card.embeddedBook)
    }

    @Test
    fun legacyCardStillUsesItsEmbeddedBook() {
        assertSame(book, TavernCharacterData(embeddedBook = book).chatEmbeddedBook())
    }

    @Test
    fun missingEmbeddedBookFallsThroughToLibrary() {
        assertNull(TavernCharacterData().chatEmbeddedBook())
    }
}
