package me.rerere.rikkahub.ui.pages.chat

import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.data.model.MessageNode
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class WebMessageNodeIndexTest {
    @Test
    fun `all branches resolve to the first matching node`() {
        val previous = UIMessage.user("previous")
        val selected = UIMessage.user("selected")
        val other = UIMessage.user("other")
        val first = MessageNode(messages = listOf(previous, selected), selectIndex = 1, isFavorite = true)
        val second = MessageNode(messages = listOf(previous.copy(), other))
        val index = indexWebMessageNodes(listOf(MessageNode(messages = emptyList()), first, second))

        assertSame(first, index[previous.id])
        assertSame(first, index[selected.id])
        assertSame(second, index[other.id])
        assertNull(index[UIMessage.user("missing").id])
    }
}
