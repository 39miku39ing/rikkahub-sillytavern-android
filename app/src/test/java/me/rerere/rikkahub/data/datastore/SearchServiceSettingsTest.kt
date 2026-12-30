package me.rerere.rikkahub.data.datastore

import me.rerere.search.SearchServiceOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class SearchServiceSettingsTest {
    private val a = SearchServiceOptions.ZhipuOptions()
    private val b = SearchServiceOptions.ZhipuOptions()
    private val c = SearchServiceOptions.ZhipuOptions()
    private val settings = Settings(searchServices = listOf(a, b, c), searchServiceSelected = 1)

    private fun Settings.selected() = searchServices[searchServiceSelected]

    @Test
    fun `removing a preceding provider preserves the selected id even when the old index is valid`() {
        val result = settings.removeSearchService(a.id)
        assertEquals(listOf(b, c), result.searchServices)
        assertEquals(0, result.searchServiceSelected)
        assertEquals(b, result.selected())
    }

    @Test
    fun `prepend and reorders in either direction keep selection and edits on the same provider`() {
        val added = settings.addSearchService(SearchServiceOptions.BingLocalOptions())
        assertEquals(2, added.searchServiceSelected)
        val moved = added.moveSearchService(b.id, c.id)
        assertEquals(3, moved.searchServiceSelected)
        val edited = b.copy(apiKey = "updated")
        val latest = moved.updateSearchService(edited).moveSearchService(b.id, a.id)
        assertEquals(1, latest.searchServiceSelected)
        assertEquals(edited, latest.selected())
        assertEquals(edited, latest.moveSearchService(c.id, b.id).selected())
    }

    @Test
    fun `deleting selection falls back to the same position or last remaining service`() {
        val removed = settings.removeSearchService(b.id)
        assertEquals(c, removed.selected())
        val last = removed.removeSearchService(c.id)
        assertEquals(a, last.selected())
        assertSame(last, last.removeSearchService(a.id))
    }

    @Test
    fun `stale edit and drag callbacks cannot resurrect deleted providers or overwrite other rows`() {
        val latest = settings.removeSearchService(a.id)
        assertSame(latest, latest.updateSearchService(a.copy(apiKey = "stale")))
        assertSame(latest, latest.moveSearchService(a.id, c.id))
        assertSame(latest, latest.moveSearchService(c.id, a.id))
    }
}
