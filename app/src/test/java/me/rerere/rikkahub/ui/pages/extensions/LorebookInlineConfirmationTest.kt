package me.rerere.rikkahub.ui.pages.extensions

import me.rerere.rikkahub.data.model.Lorebook
import me.rerere.rikkahub.data.model.PromptInjection.RegexInjection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class LorebookInlineConfirmationTest {
    private val first = RegexInjection(name = "北门", content = "日出开门", enabled = false)
    private val second = RegexInjection(name = "南门", content = "日落关门", group = "城镇")
    private val book = Lorebook(name = "地图", entries = listOf(second, first))

    @Test
    fun confirmMergesUncheckedRenameAndBodyAcrossEntries() {
        val merged = mergeLorebookInlineDrafts(
            book,
            mapOf(first.id to (first.content.hashCode() to "正午开门"), second.id to (second.content.hashCode() to "")),
            mapOf(first.id to (first.name.hashCode() to "新北门")),
        )
        assertEquals(
            book.copy(entries = listOf(second.copy(content = ""), first.copy(name = "新北门", content = "正午开门"))),
            merged,
        )
    }

    @Test
    fun externalEditsInvalidateOnlyTheAffectedField() {
        val renamed = first.copy(name = "外部改名")
        val rewritten = second.copy(content = "外部正文")
        val merged = mergeLorebookInlineDrafts(
            book.copy(entries = listOf(renamed, rewritten)),
            book.entries.associate { it.id to (it.content.hashCode() to "新正文") },
            book.entries.associate { it.id to (it.name.hashCode() to "") },
        )
        assertEquals(listOf(renamed.copy(content = "新正文"), rewritten.copy(name = "")), merged.entries)
    }

    @Test
    fun deletedAndUnchangedDraftsLeaveBookUntouched() {
        val remaining = book.copy(entries = listOf(first))
        val merged = mergeLorebookInlineDrafts(
            remaining,
            mapOf(second.id to (second.content.hashCode() to "已删除")),
            mapOf(first.id to (first.name.hashCode() to first.name)),
        )
        assertSame(remaining, merged)
    }
}
