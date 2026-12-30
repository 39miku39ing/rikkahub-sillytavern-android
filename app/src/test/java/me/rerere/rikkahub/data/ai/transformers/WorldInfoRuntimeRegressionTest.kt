package me.rerere.rikkahub.data.ai.transformers

import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.InjectionPosition
import me.rerere.rikkahub.data.model.Lorebook
import me.rerere.rikkahub.data.model.PromptInjection.RegexInjection
import me.rerere.rikkahub.data.model.SelectiveLogic
import me.rerere.rikkahub.data.model.TavernBookEntry
import me.rerere.rikkahub.data.model.TavernCharacterData
import me.rerere.rikkahub.data.model.TavernEmbeddedBook
import me.rerere.rikkahub.data.model.isTriggered
import me.rerere.rikkahub.data.model.matchedKeyScore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorldInfoRuntimeRegressionTest {
    private fun scan(entries: List<RegexInjection>, steps: Int = 0): List<String> {
        val book = Lorebook(entries = entries)
        return collectInjections(
            messages = listOf(UIMessage.user("alpha")),
            assistant = Assistant(lorebookIds = setOf(book.id)),
            modeInjections = emptyList(), lorebooks = listOf(book),
            worldInfoRecursive = true, worldInfoMaxRecursionSteps = steps,
        ).map { it.content }
    }

    @Test
    fun `embedded vector hit publishes named outlet without inserting chat text`() {
        val entry = TavernBookEntry(
            position = 7, outletName = "Scene", content = "hidden lore",
            extensionsRaw = """{"vectorized":true}""",
        )
        val card = TavernCharacterData(name = "Card", embeddedBook = TavernEmbeddedBook(entries = listOf(entry)))
        val mapped = buildCharacterBookEntries(card).single()
        assertEquals(InjectionPosition.OUTLET, mapped.position)
        assertTrue(mapped.vectorized)
        val messages = listOf(UIMessage.user("alpha"))
        val assistant = Assistant(tavernData = card)
        assertTrue(collectInjections(messages, assistant, emptyList(), emptyList()).isEmpty())
        var outlets = emptyMap<String, String>()
        val output = transformMessages(
            messages, assistant, emptyList(), emptyList(),
            vectorActivatedIds = setOf(mapped.id), outletSink = { outlets = it },
        )
        assertEquals(mapOf("Scene" to "hidden lore"), outlets)
        assertEquals(messages, output)
    }

    @Test
    fun `blank keys never match and padded literal and regex keys score consistently`() {
        val blank = RegexInjection(keywords = listOf("", " \t"))
        assertFalse(blank.isTriggered("alpha"))
        assertFalse(blank.copy(useRegex = true).isTriggered("alpha"))
        assertEquals(0, blank.matchedKeyScore("alpha"))
        val entry = blank.copy(
            keywords = listOf("", " alpha "), selective = true,
            secondaryKeys = listOf(" ", " /BETA/i "), selectiveLogic = SelectiveLogic.AND_ALL,
        )
        assertTrue(entry.isTriggered("alpha beta"))
        assertFalse(entry.isTriggered("alpha"))
        assertEquals(2, entry.matchedKeyScore("alpha beta"))
        assertTrue(entry.copy(secondaryKeys = listOf(" ")).isTriggered("alpha"))
        assertTrue(entry.copy(selectiveLogic = SelectiveLogic.NOT_ANY).isTriggered("alpha"))
    }

    @Test
    fun `multi group winner reserves all labels including in recursive scans`() {
        val winner = RegexInjection(constantActive = true, group = " a, b, a, ", groupOverride = true, content = "beta")
        val a = RegexInjection(constantActive = true, group = "a", content = "lost A")
        val b = RegexInjection(constantActive = true, group = "b", content = "lost B")
        val late = RegexInjection(keywords = listOf("beta"), inclusionGroup = "b", content = "lost later")
        assertEquals(listOf("beta"), scan(listOf(winner, a, b, late)))
    }

    @Test
    fun `loser cannot reenter through another group and leaves that group available`() {
        val a = RegexInjection(constantActive = true, group = "a", groupOverride = true, priority = 100, content = "A")
        val both = RegexInjection(constantActive = true, group = "a,b", groupOverride = true, priority = 50, content = "AB")
        val b = RegexInjection(constantActive = true, group = "b", content = "B")
        assertEquals(listOf("A", "B"), scan(listOf(a, both, b)))
    }

    @Test
    fun `max recursion steps includes initial scan and zero remains unlimited`() {
        val chain = listOf(
            RegexInjection(keywords = listOf("alpha"), content = "beta"),
            RegexInjection(keywords = listOf("beta"), content = "gamma"),
            RegexInjection(keywords = listOf("gamma"), content = "end"),
        )
        val all = chain.map { it.content }
        for (limit in 1..3) assertEquals(all.take(limit), scan(chain, limit))
        assertEquals(all, scan(chain, 0))
    }
}
