package me.rerere.rikkahub.data.export

import me.rerere.rikkahub.data.model.InjectionPosition
import me.rerere.rikkahub.ui.pages.assistant.detail.parseTavernCardJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorldInfoCompatibilityTest {
    @Test
    fun worldInfoUsesCurrentTopLevelFieldsOverStaleCardExtensions() {
        val json = """{"entries":{"bad":null,"12":{
            "uid":12,"key":["A"],"content":"text","comment":"","name":"Slot",
            "position":7,"outletName":"gear","ignoreBudget":true,"useGroupScoring":true,
            "matchCharacterDepthPrompt":true,"matchCreatorNotes":true,"automationId":"auto",
            "triggers":["normal","continue"],"displayIndex":5,"vectorized":true,
            "extensions":{"position":0,"outlet_name":"stale","ignore_budget":false,
            "use_group_scoring":false,"triggers":["quiet"]}
        }}}"""
        val entry = LorebookSerializer.importFromJson(json, "World").entries.single()
        assertEquals("Slot", entry.name)
        assertEquals(InjectionPosition.OUTLET, entry.position)
        assertEquals("gear", entry.outletName)
        assertTrue(entry.ignoreBudget)
        assertTrue(entry.useGroupScoring)
        assertTrue(entry.matchCharacterDepthPrompt)
        assertTrue(entry.matchCreatorNotes)
        assertTrue(entry.vectorized)
        assertEquals("auto", entry.automationId)
        assertEquals(5, entry.displayIndex)
        assertEquals(listOf("normal", "continue"), entry.triggers)
    }

    @Test
    fun cardAndStandaloneAgreeOnOutletAndAliasesButKeepTheirEnablePolicies() {
        val card = """{"spec":"chara_card_v2","data":{"name":"A","character_book":{
            "name":"Items","scan_depth":6,"entries":[{
                "keys":["key"],"content":"value","enabled":true,"position":"before_char","vectorized":true,
                "ignoreBudget":true,"triggers":["normal"],"useGroupScoring":true,
                "extensions":{"position":7,"outlet_name":"items","delay_until_recursion":3,
                "group_weight":50,"selectiveLogic":3,"case_sensitive":true}
            }]}}}"""
        val standalone = LorebookSerializer.importFromJson(card, null).entries.single()
        val embedded = parseTavernCardJson(card).second.single().entries.single()
        assertFalse(embedded.enabled)
        assertTrue(standalone.enabled)
        for (entry in listOf(standalone, embedded)) {
            assertEquals(InjectionPosition.OUTLET, entry.position)
            assertEquals("items", entry.outletName)
            assertTrue(entry.vectorized)
            assertTrue(entry.ignoreBudget)
            assertTrue(entry.useGroupScoring)
            assertEquals(listOf("normal"), entry.triggers)
            assertEquals(3, entry.delayUntilRecursion)
            assertEquals(50, entry.groupWeight)
            assertEquals("AND_ALL", entry.selectiveLogic.name)
            assertTrue(entry.caseSensitive)
            assertEquals(6, entry.scanDepth)
        }
    }

    @Test
    fun lorebookV3EnvelopePreservesRegexAndExplicitZeroOrFalse() {
        val json = """{"spec":"lorebook_v3","data":{"name":"Book","description":"Lore",
            "scan_depth":8,"recursive_scanning":false,"entries":[{
                "keys":["a{1,3}"],"content":"abc","use_regex":true,"enabled":false,
                "insertion_order":41,"sticky":4,"extensions":{"scan_depth":0,"sticky":false,
                "probability":0,"useProbability":false,"group_override":true}
            }]}}"""
        val book = LorebookSerializer.importFromJson(json, null)
        assertEquals("Book", book.name)
        assertEquals("Lore", book.description)
        val entry = book.entries.single()
        assertEquals(listOf("a{1,3}"), entry.keywords)
        assertEquals(InjectionPosition.AFTER_CHARACTER, entry.position)
        assertTrue(entry.useRegex)
        assertFalse(entry.enabled)
        assertEquals(41, entry.priority)
        assertEquals(0, entry.scanDepth)
        assertEquals(0, entry.sticky)
        assertEquals(0, entry.probability)
        assertFalse(entry.useProbability)
        assertTrue(entry.groupOverride)
        assertTrue(entry.excludeRecursion)
        assertTrue(entry.preventRecursion)
    }
}
