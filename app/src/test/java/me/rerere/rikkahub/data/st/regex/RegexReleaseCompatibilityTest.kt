package me.rerere.rikkahub.data.st.regex

import org.junit.Assert.assertEquals
import org.junit.Test

class RegexReleaseCompatibilityTest {
    private val rule = RegexScript(findRegex = "a", replaceString = "X", placement = listOf(RegexPlacement.AI_OUTPUT))

    @Test
    fun `preset preserves whitespace and runs between global and card`() {
        val preset = parsePresetRegexScripts(
            """{"extensions":{"regex_scripts":[{"id":"p","findRegex":" ","replaceString":"b","trimStrings":" ","placement":[2]}]}}""",
            "demo",
        )
        assertEquals(listOf(" "), preset.single().trimStrings)
        assertEquals("demo", preset.single().sourcePresetGroup)
        val scripts = mergeRegexScripts(listOf(rule.copy(replaceString = " ")), listOf(rule.copy(findRegex = "b")), preset)
        assertEquals("X", "a".getStRegexed(scripts, RegexPlacement.AI_OUTPUT))
    }

    @Test
    fun `bare and slash patterns replace once unless global`() {
        fun apply(pattern: String) = RegexScriptEngine.runRegexScript(rule.copy(findRegex = pattern), "Aaa")
        assertEquals("AXa", apply("a"))
        assertEquals("AXa", apply("/a/"))
        assertEquals("Xaa", apply("/a/i"))
        assertEquals("XXX", apply("/a/giu"))
        assertEquals("Aaa", apply("/a/gg"))
        assertEquals("Aaa", apply("/a/G"))
        assertEquals("Aaa", apply("/a/x"))
        assertEquals("X /a/gg", RegexScriptEngine.runRegexScript(rule.copy(findRegex = "/a/gg"), "/a/gg /a/gg"))
        assertEquals("AXX", RegexScriptEngine.runRegexScript(rule.copy(usesNativeDepth = true), "Aaa"))
    }

    @Test
    fun `capture trims precede replacement macros and JS dollars remain literal`() {
        val script = rule.copy(
            findRegex = "/(?<word>a-a)/g",
            replaceString = "{{MATCH}}|\$0|\$1|\$<word>|\$\$|\$&|{{user}}",
            trimStrings = listOf("{{dash}}"),
        )
        val result = RegexScriptEngine.runRegexScript(script, "a-a") {
            it.replace("{{dash}}", "-").replace("{{user}}", "Ada")
        }
        assertEquals("aa|aa|aa|aa|\$\$|\$&|Ada", result)
    }

    @Test
    fun `find macros distinguish literal raw and escaped`() {
        fun apply(mode: Int) = RegexScriptEngine.runRegexScript(
            rule.copy(findRegex = "/{{user}}/g", substituteRegex = mode), "{{user}} axb a.b",
        ) { it.replace("{{user}}", "a.b") }
        assertEquals("X axb a.b", apply(SubstituteRegex.NONE))
        assertEquals("{{user}} X X", apply(SubstituteRegex.RAW))
        assertEquals("{{user}} axb X", apply(SubstituteRegex.ESCAPED))
    }

    @Test
    fun `depth is inclusive and absent depth bypasses limits`() {
        val script = rule.copy(markdownOnly = true, minDepth = 0, maxDepth = 0)
        fun apply(depth: Int?, placement: Int = RegexPlacement.AI_OUTPUT) =
            "a".getStRegexed(listOf(script), placement, isMarkdown = true, depth = depth)
        assertEquals("X", apply(null))
        assertEquals("X", apply(0))
        assertEquals("a", apply(-1))
        assertEquals("a", apply(1))
        assertEquals("a", apply(0, RegexPlacement.USER_INPUT))
        assertEquals("a", "a".getStRegexed(listOf(script), RegexPlacement.AI_OUTPUT, isPrompt = true))
    }
}
