package me.rerere.rikkahub.data.ai.transformers

import android.content.ContextWrapper
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import me.rerere.ai.core.TokenUsage
import me.rerere.ai.provider.Model
import me.rerere.ai.ui.FinishWarning
import me.rerere.ai.ui.StreamChunk
import me.rerere.ai.ui.StreamChunkHandler
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.ai.ui.finishWarning
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.model.Assistant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class StreamingThoughtFinishTest {
    private val context = ContextWrapper(null)
    private val model = Model()
    private val assistant = Assistant(name = "test")
    private val settings = Settings()
    private val transformers = listOf(OutputTagCleanupTransformer, ThinkTagTransformer)
    private val handler = StreamChunkHandler(model)
    private var messages = listOf(UIMessage.user("question"))

    // Like GenerationLoop, feed the next delta into the original parts, never the preview.
    private suspend fun emit(chunk: StreamChunk): UIMessage {
        messages = handler.handle(messages, chunk)
        return messages.takeLast(1).visualTransforms(transformers, context, model, assistant, settings).single()
    }

    private suspend fun finish(reason: String): UIMessage {
        assertEquals(reason, emit(StreamChunk.Finish(reason)).finishReason)
        assertEquals(reason, emit(StreamChunk.Usage(TokenUsage())).finishReason)
        val reply = messages.visualTransforms(transformers, context, model, assistant, settings)
            .onGenerationFinish(transformers, context, model, assistant, settings).last()
        assertEquals(reason, reply.finishReason)
        val json = kotlinx.serialization.json.Json
        val restored = json.decodeFromString<UIMessage>(json.encodeToString(reply))
        assertEquals(reason, restored.finishReason)
        return restored
    }

    @Test
    fun `split tags preserve signed native reasoning and ordered body across a token limit`() = runBlocking {
        val nativeSignature = buildJsonObject { put("thoughtSignature", JsonPrimitive("native")) }
        val textSignature = buildJsonObject { put("thoughtSignature", JsonPrimitive("body")) }
        emit(StreamChunk.ReasoningStart("r"))
        emit(StreamChunk.ReasoningDelta("r", "native reasoning"))
        val native = emit(StreamChunk.ReasoningEnd("r", nativeSignature)).parts.single() as UIMessagePart.Reasoning
        assertEquals("native reasoning", native.reasoning)
        assertEquals(nativeSignature, native.metadata)
        assertNotNull(native.finishedAt)

        emit(StreamChunk.TextStart("a", textSignature))
        emit(StreamChunk.TextDelta("a", "<thi"))
        val preview = emit(StreamChunk.TextDelta("a", "nk>one</thi"))
        val pending = preview.parts[1] as UIMessagePart.Reasoning
        assertEquals("one", pending.reasoning)
        assertNull(pending.finishedAt)
        assertEquals("", preview.parts.filterIsInstance<UIMessagePart.Text>().joinToString("") { it.text })
        emit(StreamChunk.TextDelta("a", "nk>A<thou"))
        emit(StreamChunk.TextDelta("a", "ght>two</thought>B"))
        emit(StreamChunk.TextEnd("a"))
        emit(StreamChunk.TextDelta("b", "<thinking>three</thinking>C"))

        val reply = finish("MAX_TOKENS")
        assertEquals(FinishWarning.OUTPUT_LIMIT, reply.finishReason.finishWarning())
        assertEquals(native, reply.parts.first())
        assertEquals(7, reply.parts.size)
        assertEquals(UIMessagePart.Text("A", textSignature), reply.parts[2])
        assertEquals(UIMessagePart.Text("B"), reply.parts[4])
        assertEquals(UIMessagePart.Text("C"), reply.parts[6])
        listOf("one", "two", "three").forEachIndexed { index, expected ->
            val thought = reply.parts[1 + index * 2] as UIMessagePart.Reasoning
            assertEquals(expected, thought.reasoning)
            assertNull(thought.metadata)
            assertNotNull(thought.finishedAt)
        }
    }

    @Test
    fun `markdown examples survive character deltas and a filtered finish alongside actual reasoning`() = runBlocking {
        val inline = "`<think>inline</think>`"
        val fences = "\n```xml\n<thought>example</thought>\n```\n~~~xml\n<thinking>sample</thinking>\n~~~"
        assertEquals(listOf(UIMessagePart.Text(inline)), emit(StreamChunk.TextDelta("code", inline)).parts)
        for (char in fences) {
            val preview = emit(StreamChunk.TextDelta("code", char.toString()))
            assertEquals(0, preview.parts.filterIsInstance<UIMessagePart.Reasoning>().size)
        }
        emit(StreamChunk.TextEnd("code"))
        emit(StreamChunk.TextDelta("reply", "<think>real `</think>`</th"))
        emit(StreamChunk.TextDelta("reply", "ink><reply>answer</reply>"))

        val reply = finish("content_filter")
        assertEquals(FinishWarning.FILTERED, reply.finishReason.finishWarning())
        assertEquals(3, reply.parts.size)
        assertEquals(UIMessagePart.Text(inline + fences), reply.parts[0])
        assertEquals("real `</think>`", (reply.parts[1] as UIMessagePart.Reasoning).reasoning)
        assertEquals(UIMessagePart.Text("answer"), reply.parts[2])
    }
}
