package me.rerere.rikkahub.data.st.regex

import org.junit.Assert.assertEquals
import org.junit.Test

class RegexScriptReplacementTest {
    @Test
    fun `missing named group does not interrupt other replacements`() {
        val script = RegexScript(
            findRegex = "/(?<word>[a-z]+)/g",
            replaceString = "[\$<missing>\$<word>:\$1]",
        )
        assertEquals("[one:one] [two:two]", RegexScriptEngine.runRegexScript(script, "one two"))
    }

    @Test
    fun `match macro followed by digits preserves trailing digits`() {
        val script0 = RegexScript(findRegex = "/(foo)/g", replaceString = "{{match}}0")
        val script1 = RegexScript(findRegex = "/(foo)/g", replaceString = "{{match}}1")
        val scriptNoGroup = RegexScript(findRegex = "/foo/g", replaceString = "{{match}}1")
        assertEquals("foo0", RegexScriptEngine.runRegexScript(script0, "foo"))
        assertEquals("foo1", RegexScriptEngine.runRegexScript(script1, "foo"))
        assertEquals("foo1", RegexScriptEngine.runRegexScript(scriptNoGroup, "foo"))
    }
}
