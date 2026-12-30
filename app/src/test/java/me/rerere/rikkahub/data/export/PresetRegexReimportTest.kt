package me.rerere.rikkahub.data.export

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.globalRegexesOf
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.RegexGroup
import me.rerere.rikkahub.data.model.RegexGroupSource
import me.rerere.rikkahub.data.st.import.applyPresetBundleToSettings
import me.rerere.rikkahub.data.st.import.importPresetBundleFromString
import me.rerere.rikkahub.data.st.regex.mergeActiveRegexScripts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PresetRegexReimportTest {
    private val scripts = """[{"scriptName":"old","findRegex":"OLD","placement":[2]}]"""
    private val folder = RegexGroup(
        name = "renamed", presetGroup = "p", source = RegexGroupSource.PRESET, enabled = true,
        regexes = SillyTavernRegexImporter.parse(scripts),
    )
    private val settings = Settings(regexGroups = listOf(folder))

    private fun preset(field: String) = """{
        "prompts":[{"identifier":"main","name":"Main","content":"prompt"}],
        "prompt_order":[{"character_id":100001,"order":[{"identifier":"main"}]}],
        "extensions":{$field}
    }"""

    private fun importBook(json: String, current: Settings = settings) =
        LorebookSerializer.importWithPresetRegexes(json, "p", "fallback").applyTo(current)

    private fun importArchive(json: String, current: Settings) =
        applyPresetBundleToSettings(current, importPresetBundleFromString(json, "p").getOrThrow()).first

    @Test fun explicitEmptyArrayClearsEnabledBoundRulesOnlyForMatchingPresetKeys() {
        val custom = RegexGroup(name = "p", regexes = folder.regexes, enabled = false)
        val unrelated = RegexGroup(name = "p", presetGroup = "other", source = RegexGroupSource.PRESET, regexes = folder.regexes)
        val duplicate = RegexGroup(name = "p", source = RegexGroupSource.PRESET, regexes = folder.regexes)
        val current = settings.copy(regexGroups = listOf(folder, duplicate, custom, unrelated))
        val cleared = importBook(preset(""""regex_scripts":[]"""), current)
        val book = cleared.lorebooks.last()
        assertEquals("p", book.presetGroup)
        val bound = Assistant(name = "bound", lorebookIds = setOf(book.id))
        assertEquals(folder.regexes + duplicate.regexes, current.copy(lorebooks = listOf(book)).globalRegexesOf(bound))
        assertTrue(cleared.globalRegexesOf(bound).isEmpty())
        assertTrue(mergeActiveRegexScripts(cleared, bound).isEmpty())
        assertEquals(listOf(folder.copy(regexes = emptyList()), duplicate.copy(regexes = emptyList()), custom, unrelated),
            cleared.regexGroups)
        assertTrue(importBook(preset(""""regex_scripts":[]"""), Settings()).regexGroups.isEmpty())
    }

    @Test fun missingFieldAndUnrelatedWorldDoNotClearRulesAndMalformedPresetFailsBeforeApply() {
        assertEquals(settings.regexGroups, importBook(preset("")).regexGroups)
        val world = """{"entries":[{"content":"world"}],"extensions":{"regex_scripts":[]}}"""
        assertEquals(settings.regexGroups, importBook(world).regexGroups)
        for (invalid in listOf("null", "{}", "[{}]", "[null]", """[{"scriptName":"x","findRegex":""}]""")) {
            val json = preset(""""regex_scripts":$invalid""")
            assertThrows(IllegalArgumentException::class.java) { importBook(json) }
            assertTrue(importPresetBundleFromString(json, "p").isFailure)
        }
    }

    @Test fun legacyRawScriptsCannotReappearAfterExplicitClear() {
        val raw = """{"extensions":{"keep":true,"regexScripts":$scripts}}"""
        val cleaned = """{"extensions":{"keep":true,"regex_scripts":[]}}"""
        for (original in listOf(Json.parseToJsonElement(raw), JsonPrimitive(raw))) {
            val legacy = Settings(huadengSettings = settings.huadengSettings.copy(tavernPresets = mapOf("p" to original)))
            val result = importBook("""{"main_prompt":"prompt","extensions":{"regexScripts":[]}}""", legacy)
            val bound = Assistant(name = "bound", lorebookIds = setOf(result.lorebooks.last().id))
            assertEquals("OLD", mergeActiveRegexScripts(legacy.copy(lorebooks = result.lorebooks), bound).single().findRegex)
            assertTrue(mergeActiveRegexScripts(result, bound).isEmpty())
            val expected = if (original is JsonPrimitive) JsonPrimitive(cleaned) else Json.parseToJsonElement(cleaned)
            assertEquals(expected, result.huadengSettings.tavernPresets["p"])
        }
    }

    @Test fun archivePreservesOmittedRulesAndClearsExplicitEmptyWithoutChangingFolderIdentity() {
        val first = importArchive(preset(""""regex_scripts":$scripts"""), Settings())
        val created = first.regexGroups.single()
        assertFalse(created.enabled)
        val enabled = first.copy(regexGroups = listOf(created.copy(enabled = true)))
        val bound = Assistant(name = "bound", modeInjectionIds = setOf(enabled.modeInjections.last().id))
        val omitted = importArchive(preset(""), enabled)
        assertEquals(enabled.regexGroups, omitted.regexGroups)
        assertEquals(enabled.huadengSettings.tavernPresets, omitted.huadengSettings.tavernPresets)
        assertEquals("OLD", mergeActiveRegexScripts(omitted, bound).single().findRegex)
        val cleared = importArchive(preset(""""regex_scripts":[]"""), omitted)
        assertEquals(created.copy(enabled = true, regexes = emptyList()), cleared.regexGroups.single())
        assertTrue(mergeActiveRegexScripts(cleared, bound).isEmpty())
    }
}
