package me.rerere.rikkahub.ui.pages.life

import org.junit.Assert.assertEquals
import org.junit.Test

class ReadingPositionTest {
    @Test
    fun clicksAndScrollsPersistTheSameZeroBasedParagraph() {
        val count = 5
        for (clicked in 0 until count) {
            assertEquals(clicked, readingParagraphIndex(clicked + 1, count))
            val restored = readingListIndex(clicked, count)
            assertEquals(clicked, readingParagraphIndex(restored, count))
        }
        assertEquals(2, readingListIndex(1, count))
        assertEquals(5, readingListIndex(4, count))
    }

    @Test
    fun chapterStartShowsTitleAndSpacerCannotBecomeProgress() {
        assertEquals(0, readingListIndex(0, 3))
        assertEquals(0, readingParagraphIndex(0, 3))
        assertEquals(0, readingParagraphIndex(1, 3))
        assertEquals(2, readingParagraphIndex(4, 3))
    }

    @Test
    fun staleProgressIsClampedBeforeAddingHeaderOffset() {
        assertEquals(3, readingListIndex(Int.MAX_VALUE, 3))
        assertEquals(0, readingListIndex(-1, 3))
        assertEquals(0, readingListIndex(7, 0))
        assertEquals(0, readingParagraphIndex(1, 0))
        assertEquals(0, readingParagraphIndex(2, 1))
    }
}
