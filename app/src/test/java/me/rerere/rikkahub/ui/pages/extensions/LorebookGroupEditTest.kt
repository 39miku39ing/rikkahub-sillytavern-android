package me.rerere.rikkahub.ui.pages.extensions

import me.rerere.rikkahub.data.model.PromptInjection.RegexInjection
import org.junit.Assert.assertEquals
import org.junit.Test

class LorebookGroupEditTest {
    private val first = RegexInjection(
        group = "城镇", name = "北门", content = "日出开门", priority = 3,
        keywords = listOf("北"), secondaryKeys = listOf("早晨"),
    )
    private val second = RegexInjection(
        group = "城镇", name = "南门", content = "日落关门", priority = 8,
        keywords = listOf("南"), secondaryKeys = listOf("傍晚"), enabled = false, scanDepth = 6,
    )
    private val hidden = RegexInjection(group = "城镇", name = "广场", content = "集市", priority = 1)
    private val entries = listOf(first, hidden, second)

    @Test
    fun renamePreservesDistinctEntryFields() {
        val updated = mergeLorebookGroupEdits(entries, entries, first.copy(group = "旧城"))
        assertEquals(entries.map { it.copy(group = "旧城") }, updated)
    }

    @Test
    fun priorityChangeUsesFilteredSortedSelectionAndKeepsOriginalOrder() {
        val selected = entries.filter { it.name.contains("门") }.sortedByDescending { it.priority }
        val updated = mergeLorebookGroupEdits(entries, selected, selected.first().copy(priority = 12))
        assertEquals(listOf(first.copy(priority = 12), hidden, second.copy(priority = 12)), updated)
    }

    @Test
    fun filteredRenameAndExplicitContentChangeSkipHiddenEntry() {
        val edited = first.copy(group = "城门", content = "全天开放")
        val updated = mergeLorebookGroupEdits(entries, listOf(first, second), edited)
        assertEquals(listOf(edited, hidden, second.copy(group = "城门", content = "全天开放")), updated)
    }

    @Test
    fun comparesWithOpeningTemplateAndPreservesLatestUneditedValues() {
        val latest = first.copy(content = "新正文", priority = 10)
        val updated = mergeLorebookGroupEdits(listOf(latest, second), listOf(first, second), first.copy(scanDepth = 2))
        assertEquals(listOf(latest.copy(scanDepth = 2), second.copy(scanDepth = 2)), updated)
    }
}
