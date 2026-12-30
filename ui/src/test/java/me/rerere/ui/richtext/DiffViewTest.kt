package me.rerere.ui.richtext

import org.junit.Assert.assertEquals
import org.junit.Test

class DiffViewTest {
    @Test
    fun `ordinary and exact limit lines stay unchanged`() {
        for (line in listOf("", "--- a/file", "+++ b/file", "@@ -1 +1 @@", "-old", "+new", "a".repeat(1000))) {
            assertEquals(line, truncateDiffLine(line))
        }
    }

    @Test
    fun `very long line keeps its prefix and reports omitted length`() {
        val line = "+" + "A".repeat(300_000)
        assertEquals("+" + "A".repeat(999) + "… +299001 chars", truncateDiffLine(line))
    }

    @Test
    fun `truncation keeps surrogate pairs intact`() {
        assertEquals("+a… +3 chars", truncateDiffLine("+a😀b", maxChars = 3))
        assertEquals("+a😀… +1 chars", truncateDiffLine("+a😀b", maxChars = 4))
    }
}
