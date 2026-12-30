package me.rerere.rikkahub.ui.pages.chat

import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.data.model.MessageNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.uuid.Uuid

class ChatSearchJumpTest {
    private val hit = UIMessage.assistant("旧分支命中")
    private val current = UIMessage.assistant("当前回复")
    private val node = MessageNode(messages = listOf(hit, current), selectIndex = 1)
    private val other = MessageNode.of(UIMessage.user("另一楼"))

    @Test fun hiddenHitRequiresSelectionBeforeScrollingAndRechecksPosition() {
        val pending = checkNotNull(resolveChatJump(listOf(node, other), node.id, hit.id, prefix = 1))
        assertEquals(ChatNodeJump(0, true), pending.position)
        val selected = checkNotNull(pending.branchToSelect)
        assertEquals(node.copy(selectIndex = 0), selected)
        assertEquals(hit.id, selected.currentMessage.id)
        assertEquals(current.id, node.currentMessage.id)

        val ready = checkNotNull(resolveChatJump(listOf(other, selected), node.id, hit.id, prefix = 0))
        assertNull(ready.branchToSelect)
        assertEquals(hit.id, ready.messageId)
        assertEquals(ChatNodeJump(1, false), ready.position)
    }

    @Test fun nodeOnlyAndAlreadySelectedRoutesKeepCurrentBranch() {
        for (id in listOf(null, current.id)) {
            val jump = checkNotNull(resolveChatJump(listOf(other, node), node.id, id, prefix = 1))
            assertNull(jump.branchToSelect)
            assertEquals(current.id, jump.messageId)
            assertEquals(ChatNodeJump(0, false), jump.position)
        }
    }

    @Test fun staleResultNeverSelectsAnUnrelatedBranch() {
        assertNull(resolveChatJump(listOf(other, node), node.id, other.currentMessage.id, prefix = 0))
        assertNull(resolveChatJump(listOf(node), Uuid.random(), hit.id, prefix = 0))
        assertNull(resolveChatJump(listOf(node.copy(messages = listOf(current), selectIndex = 0)), node.id, hit.id, 0))
    }
}
