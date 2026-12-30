package me.rerere.rikkahub.data.ai.transformers

import kotlin.uuid.Uuid
import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.globalRegexScripts
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.AssistantAffectScope
import me.rerere.rikkahub.data.model.AssistantRegex
import me.rerere.rikkahub.data.model.RegexGroup
import me.rerere.rikkahub.data.st.regex.RegexPlacement
import me.rerere.rikkahub.data.st.regex.RegexScript
import me.rerere.rikkahub.data.st.regex.getStRegexed
import org.junit.Assert.assertEquals
import org.junit.Test

class GlobalRegexRoutingTest {
    private val rule = AssistantRegex(
        id = Uuid.random(),
        findRegex = "raw",
        replaceString = "global",
        affectingScope = setOf(AssistantAffectScope.ASSISTANT),
        minDepth = 1,
        maxDepth = 1,
    )

    @Test
    fun `global depth one and card depth zero both target the newest bubble`() {
        val settings = Settings(regexGroups = listOf(RegexGroup(regexes = listOf(rule))))
        val global = settings.globalRegexScripts()
        val scripts = global + RegexScript(
            findRegex = "tag",
            replaceString = "card",
            placement = listOf(RegexPlacement.AI_OUTPUT),
            maxDepth = 0,
        )
        fun render(depth: Int) = "raw tag".getStRegexed(scripts, RegexPlacement.AI_OUTPUT, isMarkdown = true, depth = depth)

        assertEquals("global card", render(0))
        assertEquals("raw tag", render(1))
        assertEquals("global", "raw".getStRegexed(global, RegexPlacement.AI_OUTPUT, isPrompt = true, depth = 1))
    }

    @Test
    fun `web display honors user scope without reprocessing input on output`() {
        val userRule = rule.copy(affectingScope = setOf(AssistantAffectScope.USER), minDepth = 0, maxDepth = 0)
        val assistant = Assistant(name = "test", regexesEnabled = false)
        val messages = listOf(UIMessage.user("raw"), UIMessage.assistant("raw"))
        val display = messages.replaceRegexesForDisplay(assistant, null, true, listOf(userRule.copy(visualOnly = true)))
        assertEquals(listOf("global", "raw"), display.map { it.toText() })
        val output = messages.replaceRegexesForDisplay(assistant, null, false, listOf(userRule))
        assertEquals(listOf("raw", "raw"), output.map { it.toText() })
    }
}
