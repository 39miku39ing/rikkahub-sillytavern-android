package me.rerere.rikkahub.data.st.import

import java.io.File
import java.io.IOException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import me.rerere.rikkahub.data.st.runtime.TavernVariableStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StSettingsImportTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val store = TavernVariableStore
    private val globals = Json.parseToJsonElement("""{"nested":[1,true,{"key":"value"}]}""").jsonObject
    private val settings = """{"extension_settings":{"variables":{"global":$globals}}}"""

    @After
    fun clearVariables() {
        store.clearForTest()
    }

    @Test
    fun importReplacesOnlyRuntimeGlobalsAndWaitsForPersistence() = runTest {
        val target = File(temp.root, "vars.json")
        store.initialize(target)
        store.macroSet(null, "old", "global")
        store.macroSet("chat", "pending", "unsaved")
        val importer = StSettingsImporter(applySettings = {}, initializeVariables = { store.initialize(target) })

        assertEquals(1, importer.import(settings).globalVariables)
        assertEquals(globals, store.getGlobal())
        store.clearForTest()
        store.initialize(target)
        assertEquals(globals, store.getGlobal())
        assertEquals("unsaved", store.macroGet("chat", "pending"))
    }

    @Test
    fun absentGlobalsSkipStoreButExplicitEmptyGlobalsMustPersist() = runTest {
        val target = temp.newFile("vars.json")
        target.writeText("""{"global":$globals}""")
        val importer = StSettingsImporter(applySettings = {}, initializeVariables = { store.initialize(target) })

        importer.import("""{"extension_settings":{}}""")
        assertEquals("""{"global":$globals}""", target.readText())
        importer.import("""{"extension_settings":{"variables":{"global":{}}}}""")
        store.clearForTest()
        store.initialize(target)
        assertTrue(store.getGlobal().isEmpty())
        assertTrue(store.isGlobalInitialized())
    }

    @Test
    fun persistenceFailureReachesCaller() = runTest {
        val target = File(temp.newFile(), "vars.json")
        val importer = StSettingsImporter(applySettings = {}, initializeVariables = { store.initialize(target) })
        assertTrue(runCatching { importer.import(settings) }.exceptionOrNull() is IOException)
    }

    @Test
    fun initializationFailureStopsReplacementAndReachesCaller() = runTest {
        val target = temp.newFile("vars.json")
        target.writeText("{")
        val importer = StSettingsImporter(
            applySettings = { error("unexpected settings write") },
            initializeVariables = { store.initialize(target) },
        )

        assertTrue(runCatching { importer.import(settings) }.exceptionOrNull() is IllegalArgumentException)
        assertEquals("{", target.readText())
        assertTrue(store.getGlobal().isEmpty())
    }

    @Test
    fun malformedSettingsAndInvalidOrOversizedGlobalsFailBeforeWrites() = runTest {
        val importer = StSettingsImporter(
            applySettings = { error("unexpected settings write") },
            initializeVariables = { error("unexpected initialization") },
        )
        val oversized = (1..5001).joinToString(",", "{", "}") { "\"$it\":0" }
        val invalidInputs = listOf(
            "{",
            "[]",
            """{"extension_settings":{"variables":{"global":[]}}}""",
            """{"extension_settings":{"variables":{"global":$oversized}}}""",
        )
        for (input in invalidInputs) {
            assertTrue(runCatching { importer.import(input) }.exceptionOrNull() is IllegalArgumentException)
        }
    }
}
