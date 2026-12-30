package me.rerere.rikkahub.data.st.regex

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.export.SillyTavernRegexImporter
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.PromptInjection
import me.rerere.rikkahub.data.model.RegexGroup
import me.rerere.rikkahub.data.model.RegexGroupSource
import org.junit.Assert.assertEquals
import org.junit.Test

class PresetRegexOwnershipTest {
    private val mode = PromptInjection.ModeInjection(presetGroup = "p")
    private val assistant = Assistant(name = "test", modeInjectionIds = setOf(mode.id))
    private val raw = """[
        {"scriptName":"one","findRegex":"A","replaceString":"AA","placement":[2]},
        {"scriptName":"two","findRegex":"B","replaceString":"BB","placement":[2,6]}
    ]"""
    private val preset = Json.parseToJsonElement("""{"name":"p","extensions":{"keep":1,"regex_scripts":$raw}}""")
    private val folder = RegexGroup(
        name = "renamed", presetGroup = "p", source = RegexGroupSource.PRESET,
        regexes = SillyTavernRegexImporter.parse(raw),
    )
    private val settings = Settings(
        modeInjections = listOf(mode), regexGroups = listOf(folder),
        huadengSettings = Settings().huadengSettings.copy(tavernPresets = mapOf("p" to preset)),
    )

    private fun Settings.patterns() = mergeActiveRegexScripts(this, assistant).map { it.findRegex }

    @Test fun legacyPresetStillRunsWithoutAnOwningFolder() {
        val custom = RegexGroup(name = "p")
        val legacy = settings.copy(regexGroups = listOf(custom))
        assertEquals(listOf("A", "B"), legacy.patterns())
        assertEquals(listOf("A", "B"), legacy.deleteRegexGroup(custom.id).patterns())
    }

    @Test fun clearingOrEditingNeverRestoresOriginalPatterns() {
        val cleared = settings.copy(regexGroups = listOf(folder.copy(regexes = emptyList())))
        assertEquals(emptyList<String>(), cleared.patterns())
        val edited = folder.regexes.first().copy(findRegex = "C")
        val changed = settings.copy(regexGroups = listOf(folder.copy(regexes = listOf(edited))))
        assertEquals(listOf("C"), changed.patterns())
        assertEquals(emptyList<RegexScript>(), mergeActiveRegexScripts(changed, assistant, global = emptyList()))
    }

    @Test fun partialDeletionRetainsOnlyTheSurvivingScriptsMetadata() {
        val retained = folder.regexes.last().copy(replaceString = "edited")
        val changed = settings.copy(regexGroups = listOf(folder.copy(regexes = listOf(retained))))
        val script = mergeActiveRegexScripts(changed, assistant).single()
        assertEquals("B", script.findRegex)
        assertEquals("edited", script.replaceString)
        assertEquals(listOf(2, 6), script.placement.sorted())
    }

    @Test fun deletingLastFolderRemovesOnlyEmbeddedRegexesInBothStorageFormats() {
        val cleaned = Json.parseToJsonElement("""{"name":"p","extensions":{"keep":1}}""")
        val other = RegexGroup(name = "p", source = RegexGroupSource.PRESET)
        val shared = settings.copy(regexGroups = listOf(other, folder)).deleteRegexGroup(other.id)
        assertEquals(preset, shared.huadengSettings.tavernPresets["p"])
        val deleted = shared.deleteRegexGroup(folder.id)
        assertEquals(emptyList<String>(), deleted.patterns())
        assertEquals(cleaned, deleted.huadengSettings.tavernPresets["p"])

        val encoded = JsonPrimitive(preset.toString().replace("regex_scripts", "regexScripts"))
        val legacy = settings.copy(huadengSettings = settings.huadengSettings.copy(tavernPresets = mapOf("p" to encoded)))
        val result = legacy.deleteRegexGroup(folder.id)
        assertEquals(emptyList<String>(), result.patterns())
        assertEquals(JsonPrimitive(cleaned.toString()), result.huadengSettings.tavernPresets["p"])
    }
}
