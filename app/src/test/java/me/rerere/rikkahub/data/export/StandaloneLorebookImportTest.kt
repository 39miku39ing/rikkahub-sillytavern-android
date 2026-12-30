package me.rerere.rikkahub.data.export

import me.rerere.rikkahub.data.model.InjectionPosition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StandaloneLorebookImportTest {
    @Test
    fun characterBookArrayPreservesKeysStateAndPosition() {
        val json = """{"entries":[
            {"keys":["城"],"secondary_keys":["夜"],"content":"灯火","enabled":false,
             "insertion_order":42,"position":"after_char","extensions":{"position":4,"depth":2}},
            {"keys":["海"],"content":"潮汐","position":"after_char"}
        ]}"""
        val (first, second) = LorebookSerializer.importFromJson(json, "世界").entries
        assertEquals(listOf("城"), first.keywords)
        assertEquals(listOf("夜"), first.secondaryKeys)
        assertFalse(first.enabled)
        assertEquals(42, first.priority)
        assertEquals(InjectionPosition.AT_DEPTH, first.position)
        assertEquals(2, first.injectDepth)
        assertEquals(InjectionPosition.AFTER_CHARACTER, second.position)
    }

    @Test
    fun worldInfoMapSupportsLegacyStickyAndNullableFields() {
        val json = """{"entries":{
            "7":{"key":["A"],"content":"one","position":5,"disable":true,"sticky":3},
            "9":{"keys":["B"],"content":"two","position":"before_char","sticky":true,
                 "depth":null,"extensions":[]}
        }}"""
        val (first, second) = LorebookSerializer.importFromJson("\uFEFF$json", "book").entries
        assertEquals(InjectionPosition.EM_TOP, first.position)
        assertFalse(first.enabled)
        assertEquals(3, first.sticky)
        assertEquals(InjectionPosition.BEFORE_CHARACTER, second.position)
        assertEquals(1, second.sticky)
        assertEquals(4, second.injectDepth)
        assertTrue(second.enabled)
    }

    @Test
    fun rejectsEmptyOrUnrelatedArrays() {
        for (json in listOf("""{"entries":[]}""", """{"entries":[{"url":"example"}]}""")) {
            assertTrue(runCatching { LorebookSerializer.importFromJson(json, "book") }.isFailure)
        }
    }

    @Test
    fun ignoresEmptyStringNumericFieldsAndMapsInclusionGroup() {
        val json = """{"entries":{"0":{"uid":0,"key":["emptytest"],"content":"LORE_EMPTY_NUM_OK","sticky":"","depth":"","order":"","inclusion_group":"grp1","position":"outlet"}}}"""
        val entry = LorebookSerializer.importFromJson(json, "empty_nums").entries.single()
        assertEquals(listOf("emptytest"), entry.keywords)
        assertEquals("LORE_EMPTY_NUM_OK", entry.content)
        assertEquals(0, entry.sticky)
        assertEquals(4, entry.injectDepth)
        assertEquals("grp1", entry.group)
    }
}
