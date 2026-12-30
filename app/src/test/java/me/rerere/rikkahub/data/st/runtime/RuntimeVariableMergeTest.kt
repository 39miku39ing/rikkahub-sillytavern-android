package me.rerere.rikkahub.data.st.runtime

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Test

class RuntimeVariableMergeTest {
    private fun obj(source: String) = Json.parseToJsonElement(source).jsonObject

    @Test
    fun newerMacroWritesAndDeletesWinAgainstStaleEdits() {
        val base = obj("""{"count":1,"deleted":true,"item":"old","remove":0}""")
        val edited = obj("""{"count":2,"deleted":false,"item":"new","newKey":null}""")
        val latest = obj("""{"count":3,"item":"old","remove":0,"macro":4}""")
        assertEquals(
            obj("""{"count":3,"item":"new","macro":4,"newKey":null}"""),
            mergeRuntimeVariables(base, edited, latest),
        )
    }

    @Test
    fun intentionalClearOnlyRemovesUnchangedKeys() {
        val base = obj("""{"nested":{"key":1},"unchanged":null}""")
        val latest = obj("""{"nested":{"key":2},"unchanged":null,"added":true}""")
        assertEquals(obj("""{"nested":{"key":2},"added":true}"""), mergeRuntimeVariables(base, obj("{}"), latest))
        assertEquals(obj("{}"), mergeRuntimeVariables(base, obj("{}"), base))
    }
}
