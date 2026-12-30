package me.rerere.rikkahub.ui.pages.chat

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonObject
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.st.macro.MacroDefinitions
import me.rerere.rikkahub.data.st.macro.MacroEngine
import me.rerere.rikkahub.data.st.macro.MacroEnv
import me.rerere.rikkahub.data.st.macro.VariableStores
import me.rerere.rikkahub.data.st.runtime.TavernVariableStore
import me.rerere.rikkahub.ui.components.ai.SlashVarOp
import me.rerere.rikkahub.ui.components.ai.applyMacroVarSlash
import me.rerere.rikkahub.ui.components.ai.rerollPick
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ChatSlashVariablesTest {
    private val chat = "slash-test"

    @get:Rule
    val temp = TemporaryFolder()

    @Before
    fun initializeVariables() {
        clearVariables()
        TavernVariableStore.initialize(temp.root.resolve("vars.json"))
    }

    @After
    fun clearVariables() {
        TavernVariableStore.clearForTest()
    }

    private fun slash(op: SlashVarOp, name: String = "score", value: String = "", scope: String? = chat) =
        applyMacroVarSlash(null, op, name, value, scope)

    @Test
    fun readsSeeLiveStateWithoutMutatingItOrConsultingLegacySnapshots() {
        val legacy = Settings(macroChatVariables = mapOf(chat to mapOf("score" to "100")))
        TavernVariableStore.macroSet(chat, "score", "7")
        TavernVariableStore.macroSet(null, "score", "9")
        val before = TavernVariableStore.mutationVersion
        assertEquals("7", slash(SlashVarOp.GET))
        assertEquals("本对话: score=7", slash(SlashVarOp.LIST))
        assertEquals("全局: score=9", slash(SlashVarOp.LIST, scope = null))
        assertEquals("（未设置）", slash(SlashVarOp.GET, scope = "other"))
        assertEquals(before, TavernVariableStore.mutationVersion)

        assertEquals("已删除 score", slash(SlashVarOp.FLUSH))
        assertEquals("100", applyMacroVarSlash(null, legacy, SlashVarOp.GET, "score", "", chat).second)
        assertEquals("（暂无变量）", slash(SlashVarOp.LIST))
        assertFalse(TavernVariableStore.macroHas(chat, "score"))
        assertEquals("9", slash(SlashVarOp.GET, scope = null))
    }

    @Test
    fun slashOperationsAndInlineMacrosShareTheSameTypedVariables() {
        MacroDefinitions.registerAll()
        val env = MacroEnv(variables = VariableStores(SlashMacroVariableStore(chat), SlashMacroVariableStore(null)))
        val tree = Json.parseToJsonElement("""{"items":[1],"nested":{"a":true}}""").jsonObject
        TavernVariableStore.replaceChat(chat, tree)
        assertEquals("score = 2.5", slash(SlashVarOp.SET, value = "2.5"))
        assertEquals("3.5", slash(SlashVarOp.INC))
        assertEquals("2.5", slash(SlashVarOp.DEC))
        assertEquals("""[1,"x"]""", slash(SlashVarOp.ADD, "items", "x"))
        val text = "{{addvar::score::0.5}}{{getvar::score}}/{{incglobalvar::score}}" +
            "{{addvar::items::y}}{{getvar::items}}"
        assertEquals("""3/1[1,"x","y"]""", MacroEngine.evaluate(text, env))
        assertEquals("3", slash(SlashVarOp.GET))
        assertEquals("1", slash(SlashVarOp.GET, scope = null))
        assertTrue(TavernVariableStore.getChat(chat)["items"] is JsonArray)
        assertEquals(tree["nested"], TavernVariableStore.getChat(chat)["nested"])
        MacroEngine.evaluate("{{setvarkey::nested::b::new}}", env)
        assertEquals(Json.parseToJsonElement("""{"a":true,"b":"new"}"""), TavernVariableStore.getChat(chat)["nested"])
        MacroEngine.evaluate("{{flushvar::score}}", env)
        assertEquals("（未设置）", slash(SlashVarOp.GET))
    }

    @Test
    fun rerollUsesTheNumericEngineKeyAndTheCurrentConversationOnly() {
        assertEquals("1", rerollPick(null, chat, ""))
        assertEquals("42", rerollPick(null, chat, " 42 "))
        assertEquals("43", rerollPick(null, chat, "invalid"))
        assertEquals("43", TavernVariableStore.macroGet(chat, "__pick_reroll_seed"))
        assertEquals("43", chatSlashMacroSystem(chat).pickRerollSeed)
        assertNull(chatSlashMacroSystem("other").pickRerollSeed)
        assertNull(TavernVariableStore.macroGet(null, "__pick_reroll_seed"))
        assertNull(TavernVariableStore.macroGet(chat, "__pick_reroll_seed__"))
        TavernVariableStore.macroSet(chat, "__pick_reroll_seed", "broken")
        assertEquals("1", rerollPick(null, chat, ""))
    }

    @Test
    fun backupIncludesSlashWritesAndDeletionsSurviveLegacyReimport() = runBlocking {
        val file = temp.root.resolve("vars.json")
        val legacy = mapOf(chat to mapOf("score" to "7", "__pick_reroll_seed" to "12"))
        TavernVariableStore.initialize(file)
        TavernVariableStore.importLegacy(emptyMap(), legacy)
        assertEquals("13", rerollPick(null, chat, ""))
        slash(SlashVarOp.FLUSH)
        slash(SlashVarOp.SET, "color", "blue")
        val payload = TavernVariableStore.flushForBackup()
        assertEquals(payload, file.readText())

        TavernVariableStore.clearForTest()
        TavernVariableStore.initialize(file)
        TavernVariableStore.importLegacy(emptyMap(), legacy)
        assertEquals("13", chatSlashMacroSystem(chat).pickRerollSeed)
        assertEquals("blue", slash(SlashVarOp.GET, "color"))
        assertEquals("（未设置）", slash(SlashVarOp.GET))
    }
}
