package me.rerere.rikkahub.data.ai.transformers

import android.content.ContextWrapper
import me.rerere.rikkahub.data.st.runtime.TavernVariableStore
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.uuid.Uuid
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import me.rerere.ai.provider.Model
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.GenerationType
import me.rerere.rikkahub.data.model.Lorebook
import me.rerere.rikkahub.data.model.Persona
import me.rerere.rikkahub.data.model.PromptInjection.RegexInjection
import me.rerere.rikkahub.data.model.TavernCharacterData
import me.rerere.rikkahub.data.st.regex.SubstituteRegex
import org.junit.Assert.assertEquals
import org.junit.Test

class PromptRequestContextTest {
    @get:Rule val temp = TemporaryFolder()
    private val context = ContextWrapper(null)
    private val model = Model()

    @Test
    fun `regenerating the same user message rescans generation triggers`() = runBlocking {
        val book = Lorebook(entries = listOf(
            RegexInjection(constantActive = true, triggers = listOf("normal"), content = "original"),
            RegexInjection(constantActive = true, triggers = listOf("regenerate"), content = "retry"),
        ))
        val assistant = Assistant(lorebookIds = setOf(book.id))
        val settings = Settings(lorebooks = listOf(book))
        val conversationId = Uuid.random()
        val history = listOf(UIMessage.system("base"), UIMessage.user("hello"))
        suspend fun prompt(type: GenerationType) = history.transforms(
            listOf(PromptInjectionTransformer), context, model, assistant, settings,
            conversationId = conversationId, conversationLorebookIds = setOf(book.id), generationType = type,
        ).first().toText()

        assertEquals("base\noriginal", prompt(GenerationType.NORMAL))
        assertEquals("base\nretry", prompt(GenerationType.REGENERATE))
        assertEquals("base", prompt(GenerationType.CONTINUE))
        assertEquals("base\noriginal", prompt(GenerationType.NORMAL))
    }

    private fun card(mode: Int, find: String, replacement: String = "X") = Assistant(
        name = "Rin",
        tavernData = TavernCharacterData(extensionsRaw = """{
            "regex_scripts":[{"placement":[1,2,6],"promptOnly":true,"substituteRegex":$mode,
            "findRegex":"$find","replaceString":"$replacement"}]
        }"""),
    )

    @Test
    fun `find macros respect the bound persona and mode across dialogue and unsigned reasoning`() {
        val text = "{{user}} axb a.b"
        val thought = UIMessagePart.Reasoning(text)
        val signed = thought.copy(metadata = JsonObject(emptyMap()))
        val history = listOf(
            UIMessage.user(text),
            UIMessage.assistant(text).copy(parts = listOf(UIMessagePart.Text(text), thought, signed)),
        )
        fun checkMode(mode: Int, expected: String) {
            val assistant = card(mode, "/{{user}}/g")
            val persona = Persona(name = "a.b", lockedCharacterIds = listOf(assistant.id))
            val result = history.applyPromptOnlyRegexes(Settings(personas = listOf(persona)), assistant)
            assertEquals(expected, result.first().toText())
            assertEquals(listOf(UIMessagePart.Text(expected), thought.copy(reasoning = expected), signed), result.last().parts)
        }
        checkMode(SubstituteRegex.NONE, "X axb a.b")
        checkMode(SubstituteRegex.RAW, "{{user}} X X")
        checkMode(SubstituteRegex.ESCAPED, "{{user}} axb X")
        assertEquals(text, history.first().toText())
    }

    @Test
    fun `request uses current conversation variables and leaves replacement macros for the next stage`() = runBlocking {
        val first = Uuid.random()
        val second = Uuid.random()
        val context = object : ContextWrapper(null) {
            override fun getApplicationContext() = this
            override fun getFilesDir() = temp.root
        }
        temp.newFolder("st_runtime").resolve("vars.json").writeText(
            """{"global":{},"chats":{"$first":{"place":"port"}}}""",
        )
        val settings = Settings(macroChatVariables = mapOf(
            first.toString() to mapOf("place" to "obsolete"),
            second.toString() to mapOf("place" to "bay"),
        ))
        val assistant = card(SubstituteRegex.ESCAPED, "{{char}}:{{getvar::place}}:{{lastGenerationType}}", "{{char}}")
        val history = listOf(UIMessage.user("Rin:port:regenerate Rin:bay:regenerate"))
        suspend fun request(id: Uuid) = history.transforms(
            listOf(object : InputMessageTransformer {}), context, model, assistant, settings,
            conversationId = id, generationType = GenerationType.REGENERATE,
        ).single().toText()

        TavernVariableStore.clearForTest()
        try {
            assertEquals("{{char}} Rin:bay:regenerate", request(first))
            assertEquals("Rin:port:regenerate {{char}}", request(second))
        } finally {
            TavernVariableStore.clearForTest()
        }
    }
}
