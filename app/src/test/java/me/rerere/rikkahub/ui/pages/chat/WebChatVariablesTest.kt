package me.rerere.rikkahub.ui.pages.chat

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import me.rerere.rikkahub.data.st.runtime.TavernVariableStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.junit.Test

class WebChatVariablesTest {
    private val first = WebChatVariables("chatA", "alice", "day")
    private val second = first.copy(conversationId = "chatB")
    private val visible: (String) -> Boolean = { it == "m1" || it == "m2" }
    private val data = Json.parseToJsonElement("""{"nested":[42,true,null]}""") as JsonObject
    private val empty = JsonObject(emptyMap())

    @get:Rule val temp = TemporaryFolder()

    @Before fun start() {
        clear()
        TavernVariableStore.initialize(temp.root.resolve("vars.json"))
    }

    @After
    fun clear() = TavernVariableStore.clearForTest()

    private fun write(scope: String) {
        assertTrue(first.replace("""{"scope":"$scope","vars":$data}""", visible))
    }

    @Test
    fun onlyGlobalIsSharedBetweenChatsAndNativeChangesAreVisible() {
        write("local")
        write("global")
        assertEquals(data, TavernVariableStore.getChat("chatA"))
        assertEquals(data, TavernVariableStore.getGlobal())
        assertEquals(empty, second.snapshot()["local"])
        assertEquals(data, second.snapshot()["global"])
        val version = TavernVariableStore.changes.value
        TavernVariableStore.replaceChat("chatA", empty)
        assertTrue(TavernVariableStore.changes.value > version)
        assertEquals(empty, first.snapshot()["local"])
        assertEquals(data, first.snapshot()["global"])
    }

    @Test
    fun delayedEditsPreserveNativeWritesAndDeletions() {
        for (scope in listOf("local", "global", "message:m1")) {
            val request = """{"scope":"$scope","base":{"n":1,"gone":true},"vars":{"n":2,"gone":false,"added":1}}"""
            write(scope)
            assertTrue(first.replace(request, visible))
            assertEquals(Json.parseToJsonElement("""{"nested":[42,true,null],"added":1}"""), first.read(scope, visible))
        }
        TavernVariableStore.removeChat("chatA")
        assertEquals(empty, first.read("message:m1", visible))
        assertEquals(empty, first.read("local", visible))
        assertFalse(first.read("global", visible).isNullOrEmpty())
    }

    @Test
    fun messageWritesLeaveAllNativeSwipesIntact() {
        val swipes = Json.parseToJsonElement("""[[{"hp":1},{"hp":2}],[{"hp":3}]]""")
        TavernVariableStore.replaceMessageVars("chatA", swipes)
        write("message:m1")
        assertEquals(data, first.read("message:m1", visible))
        assertEquals(empty, first.read("message:m2", visible))
        assertEquals(empty, second.read("message:m1", visible))
        assertEquals(swipes, TavernVariableStore.getMessageVars("chatA"))
    }

    @Test
    fun scopesUseTheirOwnersAndKeepCaseSensitiveIds() {
        write("character")
        write("preset")
        write("script:Ab")
        write("extension:Ab")
        assertEquals(data, second.character("alice"))
        assertEquals(empty, first.copy(assistantId = "bob").read("character", visible))
        assertEquals(empty, first.copy(presetName = "night").read("preset", visible))
        assertEquals(empty, first.read("script:ab", visible))
        assertEquals(empty, second.read("extension:Ab", visible))
    }

    @Test
    fun invalidOrUnboundWritesCannotClearExistingData() {
        write("chat")
        val version = TavernVariableStore.changes.value
        val large = (0..5000).joinToString(",") { "\"$it\":true" }
        listOf(
            """{"scope":"local","vars":{$large}}""", """{"scope":"local","base":false,"vars":{}}""",
            "broken", "{}", """{"vars":{}}""", """{"scope":"local","vars":[]}""",
            """{"scope":"message","vars":{}}""", """{"scope":"message:stale","vars":{}}""",
            """{"scope":"unknown","vars":{}}""",
        ).forEach { assertFalse(first.replace(it, visible)) }
        assertEquals(version, TavernVariableStore.changes.value)
        assertEquals(data, first.snapshot()["local"])
    }
}
