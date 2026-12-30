package me.rerere.rikkahub.data.ai

import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.data.ai.transformers.collectInjections
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.Lorebook
import me.rerere.rikkahub.data.model.PromptInjection.RegexInjection
import me.rerere.rikkahub.data.model.TavernBookEntry
import me.rerere.rikkahub.data.model.TavernCharacterData
import me.rerere.rikkahub.data.model.TavernEmbeddedBook
import org.junit.Assert.assertEquals
import org.junit.Test

class CharacterBookBudgetTest {
    @Test
    fun `card and ignoreBudget entries neither consume quota nor get cut after overflow`() {
        val book = Lorebook(entries = listOf(
            RegexInjection(content = "豁免在前", constantActive = true, ignoreBudget = true, priority = 500),
            RegexInjection(content = "甲乙", constantActive = true, priority = 400),
            RegexInjection(content = "超限", constantActive = true, priority = 300),
            RegexInjection(content = "豁免在后", constantActive = true, ignoreBudget = true, priority = 200),
        ))
        val card = TavernCharacterData(
            name = "Card",
            embeddedBook = TavernEmbeddedBook(name = "Card Book", entries = listOf(
                TavernBookEntry(id = 1, keys = emptyList(), content = "生成格式", constant = true, priority = 600),
                TavernBookEntry(id = 2, keys = emptyList(), content = "状态面板", constant = true, priority = 100),
            )),
        )
        val result = collectInjections(
            messages = listOf(UIMessage.user("你好")),
            assistant = Assistant(lorebookIds = setOf(book.id), tavernData = card),
            modeInjections = emptyList(),
            lorebooks = listOf(book),
            worldInfoCharacterStrategy = 0,
            worldInfoBudgetCap = 2,
        )
        assertEquals(setOf("生成格式", "豁免在前", "甲乙", "豁免在后", "状态面板"), result.map { it.content }.toSet())
    }

    @Test
    fun `default settings preserve long entries in a short conversation`() {
        val settings = Settings()
        val entry = RegexInjection(content = "世界".repeat(40000), constantActive = true)
        val book = Lorebook(entries = listOf(entry))
        val result = collectInjections(
            messages = listOf(UIMessage.user("嗨")),
            assistant = Assistant(lorebookIds = setOf(book.id)),
            modeInjections = emptyList(),
            lorebooks = listOf(book),
            worldInfoBudget = settings.worldInfoBudget,
            worldInfoBudgetCap = settings.worldInfoBudgetCap,
        )
        assertEquals(listOf(entry), result)
    }
}
