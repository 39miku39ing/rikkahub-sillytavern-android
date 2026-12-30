package me.rerere.rikkahub.data.ai.transformers

import kotlin.uuid.Uuid
import kotlinx.serialization.json.Json
import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.allRegexesOf
import me.rerere.rikkahub.data.datastore.globalRegexesOf
import me.rerere.rikkahub.data.export.SillyTavernRegexImporter
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.AssistantAffectScope
import me.rerere.rikkahub.data.model.AssistantRegex
import me.rerere.rikkahub.data.model.Lorebook
import me.rerere.rikkahub.data.model.RegexBinding
import me.rerere.rikkahub.data.model.PromptInjection
import me.rerere.rikkahub.data.model.RegexGroup
import me.rerere.rikkahub.data.model.RegexGroupSource
import me.rerere.rikkahub.data.model.TavernCharacterData
import me.rerere.rikkahub.data.model.replaceRegexes
import me.rerere.rikkahub.data.st.regex.RegexPlacement
import me.rerere.rikkahub.data.st.regex.getStRegexed
import me.rerere.rikkahub.data.st.regex.mergeActiveRegexScripts
import me.rerere.rikkahub.data.st.regex.renderRegexText
import org.junit.Assert.assertEquals
import org.junit.Test

class RegexSourceIsolationTest {
    private val user = AssistantAffectScope.USER
    private val rule = AssistantRegex(id = Uuid.random(), findRegex = "A", replaceString = "AA", affectingScope = setOf(user))

    private fun card(flags: String = "", pattern: String = "A"): Assistant {
        val raw = """[{"scriptName":"card","placement":[1,2],"findRegex":"$pattern","replaceString":"AA"$flags}]"""
        return Assistant(
            name = "test", regexes = SillyTavernRegexImporter.parse(raw),
            tavernData = TavernCharacterData(extensionsRaw = """{"regex_scripts":$raw}"""),
        )
    }

    private fun send(settings: Settings, assistant: Assistant): String = "A"
        .replaceRegexes(settings.allRegexesOf(assistant), user, visual = false, depth = 1)
        .getStRegexed(mergeActiveRegexScripts(settings, assistant, global = emptyList()), RegexPlacement.USER_INPUT, depth = 1)

    private fun display(settings: Settings, assistant: Assistant, stored: String, expected: String) {
        val scripts = mergeActiveRegexScripts(settings, assistant)
        assertEquals(expected, stored.renderRegexText(assistant, scripts, user, RegexPlacement.USER_INPUT, 0))
        assertEquals(expected, listOf(UIMessage.user(stored)).replaceRegexesForDisplay(
            assistant, null, true, settings.globalRegexesOf(assistant), scripts,
        ).single().toText())
    }

    @Test fun ordinaryRulesAreNotReappliedToStoredInput() {
        val settings = Settings(regexGroups = listOf(RegexGroup(regexes = listOf(rule))))
        val assistant = card()
        assertEquals("AAAA", send(settings, assistant)) // 两个独立来源各执行一次
        display(settings, assistant, "AAAA", "AAAA")
        assertEquals("AA", send(settings, assistant.copy(regexesEnabled = false)))
        assertEquals("A", send(Settings(), assistant.copy(regexes = assistant.regexes.map { it.copy(enabled = false) })))
    }

    @Test fun displayKeepsManualRulesAndHonorsTheCardSwitch() {
        val imported = card(",\"markdownOnly\":true")
        val manual = rule.copy(name = "card", visualOnly = true, findRegex = "^", replaceString = "!")
        val assistant = imported.copy(regexes = imported.regexes + manual)
        val settings = Settings()
        assertEquals("A", send(settings, assistant))
        display(settings, assistant, "A", "!AA")
        display(settings, assistant.copy(regexesEnabled = false), "A", "A")
        display(settings, imported.copy(regexes = emptyList()), "A", "AA") // 只有原始扩展的旧卡
    }

    @Test fun promptOnlyNeverRewritesStorageStreamingOrDisplay() {
        val assistant = card(",\"promptOnly\":true")
        val settings = Settings(regexGroups = listOf(RegexGroup(regexes = listOf(rule.copy(promptOnly = true)))))
        assertEquals("A", send(settings, assistant))
        display(settings, assistant, "A", "A")
        val history = listOf(UIMessage.user("A"), UIMessage.assistant("A"))
        assertEquals(history, history.applyStreamingRegexTail(assistant, null, settings.globalRegexes))
        repeat(2) {
            val request = history.applyPromptOnlyRegexes(settings, assistant)
            // 原生全局 A → AA，随后无 g 的 ST 脚本只替换第一个 A。
            assertEquals(listOf("AAA", "AA"), request.map { it.toText() })
            assertEquals(listOf("A", "A"), history.map { it.toText() })
        }
    }

    @Test fun explicitGlobalFlagReplacesBothMatchesOnTheRequestCopy() {
        val assistant = card(",\"promptOnly\":true", pattern = "/A/g")
        val settings = Settings(regexGroups = listOf(RegexGroup(regexes = listOf(rule.copy(promptOnly = true)))))
        val history = listOf(UIMessage.user("A"), UIMessage.assistant("A"))
        assertEquals(listOf("AAAA", "AA"), history.applyPromptOnlyRegexes(settings, assistant).map { it.toText() })
    }

    @Test fun manualPromptRuleAndAnUnpairedCardScriptBothSurvive() {
        val imported = card(",\"promptOnly\":true,\"maxDepth\":0")
        val manual = rule.copy(promptOnly = true, findRegex = "^", replaceString = "!")
        val assistant = imported.copy(regexes = listOf(manual))
        val history = listOf(UIMessage.user("A"), UIMessage.user("A"))
        assertEquals(listOf("!A", "!AA"), history.applyPromptOnlyRegexes(Settings(), assistant).map { it.toText() })
        assertEquals(history, history.applyPromptOnlyRegexes(Settings(), assistant.copy(regexesEnabled = false)))
    }

    @Test fun assistantDisplayUsesTheEditedScriptOnceAndKeepsIndependentManualRules() {
        val original = card(",\"markdownOnly\":true")
        val edited = original.regexes.single().copy(replaceString = "AAA")
        val manual = edited.copy(id = Uuid.random(), findRegex = "^", replaceString = "!")
        val assistant = original.copy(regexes = listOf(edited, manual))
        val scripts = mergeActiveRegexScripts(Settings(), assistant)
        val text = "A".renderRegexText(assistant, scripts, AssistantAffectScope.ASSISTANT, RegexPlacement.AI_OUTPUT, 0)
        assertEquals("!AAA", text)
    }

    @Test fun boundPresetAndItsEditableCopyRunOnceAndOnlyExplicitGlobalsSurvive() {
        val mode = PromptInjection.ModeInjection(presetGroup = "p")
        val bound = card(",\"markdownOnly\":true")
        val folder = RegexGroup(name = "p", source = RegexGroupSource.PRESET, regexes = bound.regexes)
        val legacy = RegexGroup(name = "old", source = RegexGroupSource.PRESET, regexes = listOf(rule), binding = RegexBinding.GLOBAL)
        val preset = Json.parseToJsonElement("""{"extensions":${bound.tavernData!!.extensionsRaw}}""")
        val settings = Settings(
            modeInjections = listOf(mode), regexGroups = listOf(folder, legacy),
            huadengSettings = Settings().huadengSettings.copy(tavernPresets = mapOf("p" to preset)),
        )
        val assistant = Assistant(name = "a", modeInjectionIds = setOf(mode.id))
        val other = Assistant(name = "b")
        display(settings, assistant, "A", "AA")
        display(settings, other, "A", "A")
        assertEquals(listOf(rule), settings.globalRegexesOf(other))
        display(settings.copy(regexGroups = listOf(folder.copy(enabled = false))), assistant, "A", "A")
        val conversation = settings.copy(huadengSettings = settings.huadengSettings.copy(enableConversationPromptBinding = true))
        assertEquals(listOf(rule), conversation.globalRegexesOf(assistant))
        assertEquals(bound.regexes + rule, conversation.globalRegexesOf(other, setOf(mode.id)))
    }

    @Test fun lorebookAndConversationBindingsGateBothEditableAndRawScripts() {
        val book = Lorebook(name = "renamed book", presetGroup = "p")
        val assistant = Assistant(name = "card", lorebookIds = setOf(book.id))
        val imported = card()
        val folder = RegexGroup(name = "renamed folder", presetGroup = "p", source = RegexGroupSource.PRESET,
            regexes = imported.regexes)
        val raw = Json.parseToJsonElement("""{"extensions":${imported.tavernData!!.extensionsRaw}}""")
        val settings = Settings(lorebooks = listOf(book), regexGroups = listOf(folder),
            huadengSettings = Settings().huadengSettings.copy(tavernPresets = mapOf("p" to raw)))
        val history = listOf(UIMessage.user("AA"), UIMessage.assistant("A"))
        fun checkBinding(s: Settings, expected: String, ids: Set<Uuid> = emptySet()) {
            val scripts = mergeActiveRegexScripts(s, assistant, conversationLorebookIds = ids)
            val rules = s.globalRegexesOf(assistant, conversationLorebookIds = ids)
            assertEquals(if (expected == "A") emptyList() else imported.regexes, rules)
            assertEquals(emptyList<AssistantRegex>(), s.globalRegexes)
            repeat(2) {
                val request = history.applyPromptOnlyRegexes(s, assistant, conversationLorebookIds = ids)
                val display = history.replaceRegexesForDisplay(assistant, null, true, rules, scripts)
                assertEquals(listOf("AA", expected), request.map { it.toText() })
                assertEquals(listOf("AA", expected), display.map { it.toText() })
                assertEquals(listOf("AA", "A"), history.map { it.toText() })
            }
        }
        checkBinding(settings, "AA")
        checkBinding(settings.copy(lorebooks = emptyList()), "A")
        checkBinding(settings.copy(lorebooks = listOf(book.copy(enabled = false))), "A")
        checkBinding(settings.copy(lorebooks = listOf(book.copy(name = "p", presetGroup = null))), "A")
        val scoped = settings.copy(regexGroups = listOf(folder.copy(binding = RegexBinding.CONVERSATION)))
        checkBinding(scoped, "A", setOf(book.id))
        val chat = scoped.copy(huadengSettings = scoped.huadengSettings.copy(enableConversationPromptBinding = true))
        checkBinding(chat, "AA", setOf(book.id))
        checkBinding(chat, "A")
        checkBinding(chat.copy(regexGroups = listOf(folder.copy(enabled = false))), "A", setOf(book.id))
    }

    @Test fun olderFoldersDefaultToScopedExceptForSettingsImports() {
        fun decode(name: String) = Json.decodeFromString(RegexGroup.serializer(),
            """{"name":"$name","source":"PRESET"}""")
        val folder = decode("p").copy(regexes = listOf(rule))
        assertEquals(RegexBinding.PRESET, folder.binding)
        assertEquals(RegexBinding.GLOBAL, decode("SillyTavern settings").binding)
        val oldBook = Lorebook(name = "p", description = "SillyTavern preset import")
        val settings = Settings(lorebooks = listOf(oldBook), regexGroups = listOf(folder))
        assertEquals(emptyList<AssistantRegex>(), settings.globalRegexesOf(Assistant(name = "other")))
        assertEquals(listOf(rule), settings.globalRegexesOf(Assistant(name = "bound", lorebookIds = setOf(oldBook.id))))
        val scoped = folder.copy(binding = RegexBinding.CONVERSATION, presetGroup = "p", name = "renamed")
        assertEquals(scoped, Json.decodeFromString(RegexGroup.serializer(), Json.encodeToString(RegexGroup.serializer(), scoped)))
    }

    @Test fun ordinaryOutputNeverAccumulatesAcrossToolStepsOrRewritesStoredHistory() {
        val assistant = Assistant(name = "test", regexes = listOf(rule.copy(affectingScope = setOf(AssistantAffectScope.ASSISTANT))))
        val history = listOf(UIMessage.assistant("A"), UIMessage.user("A"), UIMessage.assistant("A"))
        repeat(3) {
            assertEquals(listOf("A", "A", "AA"), history.applyStreamingRegexTail(assistant, null).map { it.toText() })
            assertEquals(listOf("AA", "A", "AA"), history.applyPromptOnlyRegexes(Settings(), assistant).map { it.toText() })
            assertEquals(listOf("AA", "A", "AA"), history.replaceRegexesForDisplay(assistant, null, true).map { it.toText() })
            assertEquals(listOf("A", "A", "A"), history.map { it.toText() })
        }
    }
}
