package me.rerere.rikkahub.ui.pages.chat

import me.rerere.rikkahub.data.repository.RecentChatPreview
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatOpeningTest {
    @Test
    fun failureAndRetryClearPartialPreviewWithoutEnablingWrites() {
        val states = listOf(
            ChatOpening.Loading(listOf(RecentChatPreview.Line(true, "preview"))),
            ChatOpening.Failed,
            ChatOpening.Loading(),
            ChatOpening.Ready,
        )
        assertTrue(states.first().partialLoaded)
        assertTrue(states.drop(1).none { it.partialLoaded })
        assertTrue(states.dropLast(1).none { it.canWrite })
    }

    @Test
    fun previewAndFailureNeverUnlockWrites() {
        val preview = ChatOpening.Loading(listOf(RecentChatPreview.Line(false, "tail")))
        assertTrue(preview.partialLoaded)
        assertFalse(preview.canWrite)
        assertFalse(ChatOpening.Loading().canWrite)
        assertFalse(ChatOpening.Failed.canWrite)
        assertTrue(ChatOpening.Ready.canWrite)
    }
}
