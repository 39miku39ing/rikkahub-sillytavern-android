package me.rerere.rikkahub.data.st.runtime

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.MessageNode
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.uuid.Uuid

class TavernPanelFloorIdTest {
    private val panel = MessageNode(messages = listOf(UIMessage.assistant("same"), UIMessage.assistant("other")))
    private val conversation = Conversation(
        assistantId = Uuid.random(),
        messageNodes = listOf(MessageNode.of(UIMessage.user("start")), panel, MessageNode.of(UIMessage.assistant("same"))),
    )

    private fun chat(source: Conversation) = Json.parseToJsonElement(buildTavernChatJson(source, null)).jsonArray

    @Test
    fun historicalPanelMatchesItsNodeEvenAfterCacheReuseAndReindexing() {
        val key = JsonPrimitive(panel.id.toString())
        val original = chat(conversation)
        assertEquals(1, original.indexOfFirst { it.jsonObject["id"] == key })
        assertEquals(JsonPrimitive(1), original[1].jsonObject["message_id"])
        assertEquals(original, chat(conversation))

        val shifted = chat(conversation.copy(messageNodes = conversation.messageNodes.drop(1)))
        assertEquals(key, shifted[0].jsonObject["id"])
        assertEquals(JsonPrimitive(0), shifted[0].jsonObject["message_id"])
    }

    @Test
    fun numericSwipeUpdatesKeepThePanelNodeIdAcrossBranches() {
        val original = chat(conversation)[1].jsonObject
        val switched = checkNotNull(applyTavernChatUpdates(conversation, """[{"message_id":1,"swipe_id":1}]"""))
        val selected = chat(switched)[1].jsonObject
        assertEquals(JsonPrimitive(panel.id.toString()), selected["id"])
        assertEquals(original["id"], selected["id"])
        assertEquals(JsonPrimitive(1), selected["message_id"])
        assertEquals(JsonPrimitive(1), selected["swipe_id"])
        assertEquals(JsonPrimitive("other"), selected["mes"])

        val restored = checkNotNull(applyTavernChatUpdates(switched, """[{"id":1,"swipe_id":0}]"""))
        assertEquals(original, chat(restored)[1].jsonObject)
    }
}
