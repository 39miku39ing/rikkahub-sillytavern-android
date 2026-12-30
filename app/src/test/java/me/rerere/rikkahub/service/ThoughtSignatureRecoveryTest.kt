package me.rerere.rikkahub.service

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import me.rerere.ai.provider.ProviderSetting
import me.rerere.ai.ui.ServerToolStatus
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.ai.util.HttpException
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.MessageNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.uuid.Uuid

class ThoughtSignatureRecoveryTest {
    private val metadata = buildJsonObject {
        put("thoughtSignature", "content")
        put("interactions_signature", "interactions")
        put("signature", "claude")
        put("extra", 42)
    }
    private val tool = UIMessagePart.Tool(
        "call", "lookup", "{}", output = listOf(UIMessagePart.Text("result")), metadata = metadata,
    )
    private val reply = UIMessage.assistant("reply").copy(parts = listOf(
        UIMessagePart.Text("reply", metadata), UIMessagePart.Reasoning("reason", metadata = metadata),
        UIMessagePart.Image("file:///image", metadata), tool,
    ))
    private val conversation = Conversation(
        assistantId = Uuid.random(),
        messageNodes = listOf(
            MessageNode.of(UIMessage.user("question").copy(parts = listOf(UIMessagePart.Text("question", metadata)))),
            MessageNode(messages = listOf(reply.copy(id = Uuid.random()), reply), selectIndex = 1),
            MessageNode.of(reply.copy(id = Uuid.random())),
        ),
    )

    @Test
    fun `matches Google nonstream and message-only stream failures but rejects unrelated errors`() {
        val message = "Corrupted thought signature."
        assertTrue(Exception("Failed to get response: 400 {\"message\":\"$message\"}").isCorruptedThoughtSignature())
        assertTrue(Exception("stream", HttpException(message.lowercase())).isCorruptedThoughtSignature())
        assertTrue(Exception(message).isCorruptedThoughtSignature())
        assertFalse(Exception("HTTP 403", Exception(message)).isCorruptedThoughtSignature())
        assertTrue(Exception("HTTP/1.1 400 Bad Request: $message").isCorruptedThoughtSignature())
        assertFalse(Exception("HTTP/2 503: $message").isCorruptedThoughtSignature())
        assertFalse(Exception("Response{protocol=h2, code=429, message=$message}").isCorruptedThoughtSignature())
        assertFalse(Exception("400 $message (upstream status: 502)").isCorruptedThoughtSignature())
        assertFalse(Exception("Failed to get response: 500 $message").isCorruptedThoughtSignature())
        assertFalse(Exception("400 missing thought signature").isCorruptedThoughtSignature())
        assertFalse(Exception("400 Corrupted signature").isCorruptedThoughtSignature())
    }

    @Test
    fun `clean only the selected assistant input and preserve the original and other protocol metadata`() {
        for (type in GoogleSignature.entries) {
            val cleaned = checkNotNull(conversation.withoutGoogleSignatures(type, 0..1))
            val before = conversation.messageNodes[1]
            val after = cleaned.messageNodes[1]
            assertSame(conversation.messageNodes.first(), cleaned.messageNodes.first())
            assertSame(conversation.messageNodes.last(), cleaned.messageNodes.last())
            assertSame(before.messages.first(), after.messages.first())
            val expected = JsonObject(metadata - type.key)
            assertEquals(before.copy(messages = listOf(before.messages.first(), reply.copy(parts = listOf(
                UIMessagePart.Text("reply", expected),
                (reply.parts[1] as UIMessagePart.Reasoning).copy(metadata = expected),
                UIMessagePart.Image("file:///image", expected), tool.copy(metadata = expected),
            )))), after)
            assertTrue(reply.parts.all { it.metadata == metadata })
            assertNull(cleaned.withoutGoogleSignatures(type, 0..1))
        }
    }

    @Test
    fun `server tool keeps payload signatures and results`() {
        val payload = buildJsonObject { put("signature", "payload") }
        val server = UIMessagePart.ServerTool("id", "search", payload, payload, ServerToolStatus.COMPLETED,
            metadata = buildJsonObject {
                put("server_tool_protocol", "google_interactions")
                put("server_tool_call", buildJsonObject { put("signature", "bad"); put("arguments", payload) })
                put("server_tool_result", buildJsonObject { put("output", payload) })
            },
        )
        val source = conversation.copy(messageNodes = listOf(MessageNode.of(reply.copy(parts = listOf(server)))))
        assertNull(source.withoutGoogleSignatures(GoogleSignature.CONTENT, null))
        val cleaned = checkNotNull(source.withoutGoogleSignatures(GoogleSignature.INTERACTIONS, null))
        val result = cleaned.currentMessages.single().parts.single() as UIMessagePart.ServerTool
        val call = result.metadata!!.getValue("server_tool_call").jsonObject
        assertNull(call["signature"])
        assertEquals(JsonPrimitive("payload"), call.getValue("arguments").jsonObject["signature"])
        assertEquals(server.metadata!!["server_tool_result"], result.metadata!!["server_tool_result"])
        assertEquals(server, result.copy(metadata = server.metadata))
    }

    @Test
    fun `incomplete history and unexecuted tools block retry`() {
        assertNull(conversation.copy(messageLoadIncomplete = true).withoutGoogleSignatures(GoogleSignature.CONTENT, null))
        val pending = reply.copy(parts = listOf(tool.copy(output = emptyList())))
        val source = conversation.copy(messageNodes = conversation.messageNodes + MessageNode.of(pending))
        assertNull(source.withoutGoogleSignatures(GoogleSignature.CONTENT, null))
    }

    @Test
    fun `Vertex fallback cleans only generateContent metadata`() {
        val google = ProviderSetting.Google(useInteractionsApi = true)
        assertEquals(GoogleSignature.INTERACTIONS, google.signatureType())
        assertEquals(GoogleSignature.CONTENT, google.copy(vertexAI = true).signatureType())
        assertEquals(GoogleSignature.INTERACTIONS,
            google.copy(vertexAI = true, useServiceAccount = true, location = "global").signatureType())
    }
}
