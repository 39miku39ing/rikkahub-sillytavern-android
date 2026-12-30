package me.rerere.rikkahub.data.ai.transformers

import android.content.ContextWrapper
import java.io.File
import kotlin.uuid.Uuid
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import me.rerere.ai.provider.Model
import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.toMergedMessageNode
import me.rerere.rikkahub.data.st.runtime.insertMessageVariableRows
import me.rerere.rikkahub.data.st.runtime.parseRuntimeChatInserts
import me.rerere.rikkahub.service.ConversationSession
import me.rerere.rikkahub.service.initialGreetingId
import me.rerere.rikkahub.service.greetingChoices
import me.rerere.rikkahub.data.st.runtime.TavernVariableStore as Store
import me.rerere.rikkahub.ui.components.ai.SlashVarOp
import me.rerere.rikkahub.ui.components.ai.applyMacroVarSlash
import me.rerere.rikkahub.ui.pages.assistant.detail.parseTavernCardJson
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TavernPromptVariablesTest {
    @get:Rule val temp = TemporaryFolder()
    private val file get() = File(temp.root, "vars.json")
    private val assistant = Assistant()
    private val a = Uuid.random()
    private val b = Uuid.random()
    private val key = a.toString()

    @Before fun setup() {
        Store.clearForTest()
        Store.initialize(file)
    }

    @After fun finish() = Store.clearForTest()

    @Test fun `new messages keep swipe arrays and fill missing rows at the actual message index`() {
        val items = parseRuntimeChatInserts("""[{"message":"new","data":{"hp":7}},{"message":"last"}]""")
        val rows = Json.parseToJsonElement("""[[{"a":1},{"b":2}]]""") as JsonArray
        assertEquals(
            """[[{"a":1},{"b":2}],[{}],[{"hp":7}],[{}]]""",
            rows.insertMessageVariableRows(2, items).toString(),
        )
        assertEquals(
            """[[{"hp":7}],[{}],[{"a":1},{"b":2}]]""",
            rows.insertMessageVariableRows(0, items).toString(),
        )
    }

    @Test fun `stale swipe edits cannot restore deleted rows or overwrite inserted rows`() {
        val before = Json.parseToJsonElement("""[[{"id":0}],[{"id":1}]]""") as JsonArray
        val edit = Json.parseToJsonElement("""[[{"id":2}],[{"id":1}]]""") as JsonArray
        Store.replaceMessageVars(key, before)
        Store.updateMessageVars(key) { JsonArray(it.drop(1)) }
        val afterDelete = Store.getMessageVars(key) as JsonArray
        assertFalse(Store.replaceMessageVarsIfCurrent(key, before, edit))
        assertEquals(JsonArray(before.drop(1)), Store.getMessageVars(key))
        Store.updateMessageVars(key) { JsonArray(it + before.first()) }
        assertFalse(Store.replaceMessageVarsIfCurrent(key, afterDelete, edit))
        val latest = Store.getMessageVars(key) as JsonArray
        assertEquals(JsonArray(before.reversed()), latest)
        assertTrue(Store.replaceMessageVarsIfCurrent(key, latest, edit))
        assertEquals(edit, Store.getMessageVars(key))
    }

    @Test fun `only the confirmed default or alternate greeting can write once`() = runBlocking {
        val raw = """{"spec":"chara_card_v2","data":{"name":"A","first_mes":"{{incvar::default}}","alternate_greetings":["{{incvar::alternate}}"]}}"""
        val card = parseTavernCardJson(raw, mergeGreetings = true).first
        for ((index, id) in listOf(a, b).withIndex()) {
            val ctx = PlaceholderCtx(null, null, model = Model(), assistant = card, conversationId = id)
            val previews = card.presetMessages.mapIndexed { i, msg ->
                val receipt = card.initialGreetingId(i, 0, card.greetingChoices().size > 1)
                UIMessage.assistant(PlaceholderTransformer.renderGreeting(ctx, msg.toText(), receipt))
            }
            assertTrue(Store.getChat(id.toString()).isEmpty())
            val nodes = listOf(previews.toMergedMessageNode())
            val session = ConversationSession(id, Conversation.ofId(id), this, {})
            session.initialize { Conversation.ofId(id, card.id, nodes, newConversation = true) }
            session.resolveDraftGreeting(nodes) {
                UIMessage.assistant(PlaceholderTransformer.renderGreeting(ctx, card.presetMessages[index].toText(), "selection"))
            }
            session.resolveDraftGreeting(session.state.value.messageNodes) { error("second callback ran") }
            assertEquals("1", session.state.value.currentMessages.single().toText())
            assertEquals(setOf(if (index == 0) "default" else "alternate"), Store.getChat(id.toString()).keys)
        }
    }

    @Test fun `before load all writes fail without poisoning the disk snapshot`() = runBlocking {
        Store.clearForTest()
        val empty = Json.parseToJsonElement("{}").jsonObject
        val writes = listOf<() -> Unit>(
            { Store.macroSet(null, "n", "bad") }, { Store.macroInc(key, "n") }, { Store.macroDelete(null, "saved") },
            { Store.macroSetAtKey(key, "k", "a", "1") }, { Store.removeChat(key) },
            { Store.replaceGlobal(empty) }, { Store.replaceChat(key, empty) }, { Store.replaceScoped("x", empty) },
            { Store.mergeGlobal(empty, empty) }, { Store.replaceMessageVars(key, JsonNull) },
            { Store.importLegacy(mapOf("n" to "bad"), emptyMap()) }, { Store.beginPrompt(key, "turn") },
        )
        writes.forEach { assertTrue(runCatching(it).exceptionOrNull() is IllegalStateException) }
        file.writeText("""{"global":{"saved":1},"deletedGlobalKeys":["n"],"chats":{"$key":{"n":9}}}""")
        Store.initialize(file)
        assertEquals("1", Store.macroGet(null, "saved"))
        assertEquals("9", Store.macroGet(key, "n"))
        assertTrue(Store.isDeleted(null, "n"))
        Store.validateSnapshot(Store.flushForBackup())
    }

    private suspend fun render(
        text: String,
        chat: Uuid = a,
        history: List<UIMessage>? = listOf(UIMessage.user("hello")),
    ): List<String> {
        val context = TransformerContext(
            ContextWrapper(null), Model(), assistant, Settings(), chat, generationHistory = history,
        )
        val messages = listOf(UIMessage.system(text)) + history.orEmpty()
        return PlaceholderTransformer.renderPrompt(context, messages, null).map { it.toText() }
    }

    @Test fun `documented sample card and slash commands share one station per chat`() = runBlocking {
        val sample = "docs/examples/tavern-variables.json"
        val source = listOf(File(sample), File("..", sample)).first { it.isFile }
        val card = parseTavernCardJson(source.readText()).first
        val greeting = card.presetMessages.single().toText()
        val description = checkNotNull(card.tavernData).description
        val station = "hd_demo_station"
        assertEquals("观测站 001 已就绪。", render(greeting).first())
        assertEquals("001", applyMacroVarSlash(null, SlashVarOp.GET, station, "", key))
        applyMacroVarSlash(null, SlashVarOp.SET, station, "042", key)
        assertEquals("观测站 001 已就绪。", render(greeting, b).first())
        assertTrue(render(description).first().contains("042"))
        assertTrue(render(description, b).first().contains("001"))
        assertTrue(Store.getGlobal().isEmpty())
    }

    @Test fun `card macros and slash share typed state and distinguish absent and null`() = runBlocking {
        val json = """{"pin":"001","n":1.5,"arr":[1],"obj":{"ok":true},"blank":"","nil":null}"""
        Store.replaceChat(key, Json.parseToJsonElement(json).jsonObject)
        Store.macroSetAtKey(key, "obj", "new", "x")
        Store.replaceGlobal(Json.parseToJsonElement("""{"flag":false}""").jsonObject)
        val prompt = "{{getvar::pin}}/{{hasvar::nil}}/{{hasvar::blank}}/{{hasvar::missing}}/{{getglobalvar::flag}}/" +
            "{{incvar::n}}/{{addvar::arr::cat}}{{getvar::arr}}/{{setvar::k::001}}{{getvar::k}}/{{getvar::obj}}"
        assertEquals("""001/true/true/false/false/2.5/[1,"cat"]/001/{"ok":true,"new":"x"}""", render(prompt).first())
        assertEquals(JsonPrimitive(2.5), Store.getChat(key)["n"])
        assertEquals(JsonPrimitive("001"), Store.getChat(key)["k"])
        assertEquals(JsonNull, Store.getChat(key)["nil"])
        Store.macroSet(key, "k", "updated")
        assertEquals("updated", render("{{getvar::k}}").first())
    }

    @Test fun `retries cold restart and returning to an earlier branch never replay effects`() = runBlocking {
        val first = UIMessage.user("{{incvar::n}}")
        val other = UIMessage.user("another branch")
        val prompt = "{{.n++}} {{incvar::n}} {{incglobalvar::g}}"
        assertEquals(listOf("1 2 1", "3"), render(prompt, history = listOf(first)))
        render(prompt, history = listOf(first, UIMessage.assistant("{{incvar::n}}")))
        assertEquals("3", Store.macroGet(key, "n"))
        render(prompt, history = listOf(other))
        assertEquals("5", Store.macroGet(key, "n"))
        render(prompt, b, listOf(first))
        assertEquals("3", Store.macroGet(b.toString(), "n"))
        val version = Store.mutationVersion
        setup() // Confirmed prompt was persisted without waiting for the debounce timer.
        val checkpoint = UIMessage.user("{{incvar::n}}").copy(isContextCheckpoint = true)
        render(prompt, history = listOf(first, checkpoint))
        assertEquals(version, Store.mutationVersion)
        assertEquals("5", Store.macroGet(key, "n"))
        assertEquals("3", Store.macroGet(null, "g"))
        assertFalse(Store.beginPrompt(key, "${assistant.id}:${first.id}:${java.util.UUID.nameUUIDFromBytes(first.toText().toByteArray())}").writable)
    }

    @Test fun `historical assistant user checkpoint and preview macros are read only`() = runBlocking {
        val text = "{{incvar::count}}{{.n++}}{{setglobalvar::hidden::1}}{{.k = BAD}}"
        render(text, history = null)
        render(text, history = listOf(UIMessage.user(text).copy(isContextCheckpoint = true)))
        render("{{getvar::count}}", history = listOf(UIMessage.user(text), UIMessage.assistant(text), UIMessage.user("next")))
        assertTrue(Store.getChat(key).isEmpty())
        assertTrue(Store.getGlobal().isEmpty())
    }

    @Test fun `active branch commits even when first encountered as history and retries reuse injected renders`() = runBlocking {
        val first = UIMessage.user("{{incvar::n}}")
        render("plain", history = listOf(first, UIMessage.user("second")))
        val prompt = "{{incvar::n}}/{{incvar::n}}"
        val expected = listOf("1/2", "3")
        assertEquals(expected, render(prompt, history = listOf(first)))
        assertEquals(expected, render(prompt, history = listOf(first)))
        assertEquals("3", Store.macroGet(key, "n"))
    }

    @Test fun `simultaneous increments serialize and duplicated generation commits once`() = runBlocking {
        val text = "{{incglobalvar::score}}"
        val results = listOf(a, b).map { async(Dispatchers.Default) { render(text, it).first() } }.awaitAll()
        assertEquals(setOf("1", "2"), results.toSet())
        val history = listOf(UIMessage.user("same request"))
        List(2) { async(Dispatchers.Default) { render(text, history = history) } }.awaitAll()
        assertEquals("3", Store.macroGet(null, "score"))
    }

    @Test fun `v1 migration archives conflicts and tombstones survive repeated imports`() = runBlocking {
        file.writeText("""{"version":1,"global":{"old":4},"chats":{"$key":{"k":true}}}""")
        setup()
        val globals = mapOf("old" to "stale")
        val chats = mapOf(key to mapOf("k" to "stale", "n" to "001"))
        assertEquals(2, Store.importLegacy(globals, chats))
        assertEquals("true:001:4", render("{{getvar::k}}:{{getvar::n}}:{{getglobalvar::old}}").first())
        render("{{deletevar::k}}{{deleteglobalvar::old}}")
        val snapshot = Json.parseToJsonElement(file.readText()).jsonObject
        assertEquals(2, snapshot.getValue("legacyConflicts").jsonObject.size)
        setup()
        assertEquals(0, Store.importLegacy(globals, chats))
        assertTrue(Store.isDeleted(null, "old"))
        assertTrue(Store.isDeleted(key, "k"))
        assertNull(Store.macroGet(key, "k"))
        assertNull(Store.macroGet(null, "old"))
        assertEquals("001", Store.macroGet(key, "n"))
    }

    @Test fun `failed publish does not commit the turn or freeze its render`() = runBlocking {
        val turn = listOf(UIMessage.user("hello"))
        val text = "{{incvar::n}}"
        check(file.mkdir()) // Replacing a directory with the snapshot must fail.
        assertTrue(runCatching { render(text, history = turn) }.isFailure)
        assertNull(Store.macroGet(key, "n"))
        check(file.delete())
        assertEquals("1", render(text, history = turn).first())
        assertEquals("1", Store.macroGet(key, "n"))
    }

    @Test fun `corrupt snapshot cannot be silently overwritten`() = runBlocking {
        file.writeText("{truncated")
        assertTrue(runCatching { setup() }.isFailure)
        assertTrue(runCatching { Store.flushForBackup() }.isFailure)
        assertEquals("{truncated", file.readText())
    }
}
