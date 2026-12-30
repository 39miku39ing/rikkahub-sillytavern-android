package me.rerere.rikkahub.data.repository

import me.rerere.rikkahub.data.db.dao.DrawerConversationRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.uuid.Uuid

class DrawerConversationTest {
    @Test
    fun countSurvivesMappingWithoutPopulatingMessageNodes() {
        val id = Uuid.random()
        val summary = LightConversationEntity(id.toString(), Uuid.random().toString(), "chat", true, 1, 2)
        for (count in listOf(0, 1, 10000)) {
            val item = checkNotNull(DrawerConversationRow(summary, count).toDrawerConversation())
            assertEquals(id, item.conversation.id)
            assertTrue(item.conversation.messageNodes.isEmpty())
            assertEquals(count, item.floorCount)
        }
        assertNull(DrawerConversationRow(summary.copy(id = "bad"), 4).toDrawerConversation())
    }
}
