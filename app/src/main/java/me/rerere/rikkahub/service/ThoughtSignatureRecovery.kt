package me.rerere.rikkahub.service

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import me.rerere.ai.core.MessageRole
import me.rerere.ai.provider.ProviderSetting
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.model.Conversation

private val corruptedSignature = Regex("""\bcorrupted\s+thought\s+signature\b""", RegexOption.IGNORE_CASE)
private val responseStatus = Regex(
    """(?:^\s*|\bHTTP(?:/\d+(?:\.\d+)?)?\s+|response:\s*|\b(?:code|status)\s*[:=]\s*|"code"\s*:\s*)([1-5]\d\d)\b""",
    RegexOption.IGNORE_CASE,
)

internal fun Throwable.isCorruptedThoughtSignature(): Boolean {
    // Both Google streaming adapters can pass through just error.message, without HTTP status.
    val messages = generateSequence(this) { it.cause }.take(8).mapNotNull { it.message }.toList()
    if (messages.none(corruptedSignature::containsMatchIn)) return false
    return messages.all { message -> responseStatus.findAll(message).all { it.groupValues[1] == "400" } }
}

internal enum class GoogleSignature(val key: String, val protocol: String, val wireKey: String) {
    CONTENT("thoughtSignature", "google_generate_content", "thoughtSignature"),
    INTERACTIONS("interactions_signature", "google_interactions", "signature"),
}

// Match GoogleProvider's Vertex fallback to generateContent.
internal fun ProviderSetting.Google.signatureType() = if (useInteractionsApi &&
    (!vertexAI || (useServiceAccount && location in setOf("global", "us", "eu")))
) GoogleSignature.INTERACTIONS else GoogleSignature.CONTENT

private fun UIMessagePart.withoutSignature(type: GoogleSignature): UIMessagePart {
    val original = metadata ?: return this
    var fields = original - type.key
    if (this is UIMessagePart.ServerTool && original["server_tool_protocol"] == JsonPrimitive(type.protocol)) {
        // Only strip the outer wire signature. Tool payloads may have their own `signature` fields.
        for (key in listOf("server_tool_call", "server_tool_result")) {
            val block = original[key] as? JsonObject ?: continue
            if (type.wireKey in block) fields = fields + (key to JsonObject(block - type.wireKey))
        }
    }
    if (fields == original) return this
    val cleaned = JsonObject(fields).takeIf { it.isNotEmpty() }
    return when (this) {
        is UIMessagePart.Text -> copy(metadata = cleaned)
        is UIMessagePart.Image -> copy(metadata = cleaned)
        is UIMessagePart.Reasoning -> copy(metadata = cleaned)
        is UIMessagePart.Tool -> copy(metadata = cleaned)
        is UIMessagePart.ServerTool -> copy(metadata = cleaned)
        else -> this
    }
}

// Null means there is nothing safe to retry. Leave inactive alternatives and later turns intact.
internal fun Conversation.withoutGoogleSignatures(type: GoogleSignature, range: ClosedRange<Int>?): Conversation? {
    if (messageLoadIncomplete || currentMessages.any { message -> message.getTools().any { !it.isExecuted } }) return null
    var changed = false
    val nodes = messageNodes.mapIndexed { index, node ->
        val message = node.currentMessage
        if (message.role != MessageRole.ASSISTANT || (range != null && index !in range)) return@mapIndexed node
        val parts = message.parts.map { it.withoutSignature(type) }
        if (parts == message.parts) return@mapIndexed node
        changed = true
        node.copy(messages = node.messages.toMutableList().apply { this[node.selectIndex] = message.copy(parts = parts) })
    }
    return if (changed) copy(messageNodes = nodes) else null
}
