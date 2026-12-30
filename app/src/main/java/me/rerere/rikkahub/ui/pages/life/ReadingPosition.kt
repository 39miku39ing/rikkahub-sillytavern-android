package me.rerere.rikkahub.ui.pages.life

// Only body paragraphs have persisted indices. The list also has a title and a trailing spacer.
internal fun readingParagraphIndex(itemIndex: Int, paragraphCount: Int): Int =
    (itemIndex.coerceAtLeast(1) - 1).coerceAtMost((paragraphCount - 1).coerceAtLeast(0))

internal fun readingListIndex(paragraphIndex: Int, paragraphCount: Int): Int {
    val paragraph = paragraphIndex.coerceIn(0, (paragraphCount - 1).coerceAtLeast(0))
    return if (paragraph == 0) 0 else paragraph + 1 // Keep the title visible at chapter start.
}
