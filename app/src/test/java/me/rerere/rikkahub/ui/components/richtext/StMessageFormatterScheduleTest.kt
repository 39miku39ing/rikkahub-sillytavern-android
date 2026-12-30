package me.rerere.rikkahub.ui.components.richtext

import me.rerere.rikkahub.data.model.AssistantAffectScope
import me.rerere.rikkahub.data.st.runtime.TavernRuntimeManager.FormatterCapabilities
import me.rerere.rikkahub.data.st.runtime.isSafeThirdPartyCssPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StMessageFormatterScheduleTest {
    @Test
    fun noHooksUsesKotlinUnlessEvaluatorIsInstalled() {
        val empty = FormatterCapabilities(ready = true)
        assertFalse(shouldInvokeWebViewMessageFormatter("<tts>text</tts>", empty, false))
        assertFalse(shouldInvokeWebViewMessageFormatter("<hud>", FormatterCapabilities(), false))
        assertTrue(shouldInvokeWebViewMessageFormatter("plain", empty, true))
    }

    @Test
    fun eachStageAcceptsArbitraryInput() {
        val ready = FormatterCapabilities(ready = true)
        for (hooks in listOf(
            ready.copy(hasBeforeRegex = true),
            ready.copy(hasAfterRegex = true),
            ready.copy(hasAfterMarkdown = true),
            ready.copy(hasUnrestrictedHooks = true),
        )) {
            for (text in listOf("<status>1</status>", "<hud>", "[面板]", "plain")) {
                assertTrue(text, shouldInvokeWebViewMessageFormatter(text, hooks, false))
            }
        }
    }

    @Test
    fun lateCallbackCannotOverwriteFinalResult() {
        val schedule = StFormatterSchedule()
        val first = schedule.begin(streaming = true)
        val second = schedule.begin(streaming = true)
        assertTrue(schedule.wasStreaming)
        val completed = schedule.begin(streaming = false)
        assertFalse(schedule.wasStreaming)
        var rendered = "preview"
        fun deliver(id: Long, text: String) {
            if (schedule.isCurrent(id)) rendered = text
        }
        deliver(completed, "final")
        deliver(first, "old")
        deliver(second, "intermediate")
        assertEquals("final", rendered)
    }

    @Test
    fun streamingBurstsShareDeadlineAndFinalBypassesIt() {
        val schedule = StFormatterSchedule()
        assertEquals(0L, schedule.waitMs(1000, true))
        schedule.started(1000)
        assertEquals(150L, schedule.waitMs(1030, true))
        assertEquals(50L, schedule.waitMs(1130, true))
        assertEquals(0L, schedule.waitMs(1130, false))
        assertEquals(0L, schedule.waitMs(1180, true))
    }

    @Test
    fun cacheSeparatesConversationRoleAndHookRevision() {
        fun key(conversation: String, role: AssistantAffectScope, revision: Long) = StRegexTextCache.keyOf(
            text = "same", scripts = emptyList(), assistant = null, scope = role, placement = 2,
            conversationId = conversation, varVersion = 0, formatterRevision = revision,
        )
        val original = key("a", AssistantAffectScope.ASSISTANT, 1)
        assertNotEquals(original, key("b", AssistantAffectScope.ASSISTANT, 1))
        assertNotEquals(original, key("a", AssistantAffectScope.USER, 1))
        assertNotEquals(original, key("a", AssistantAffectScope.ASSISTANT, 2))
    }

    @Test
    fun thirdPartyAssetUrlAcceptsOnlyLocalCssSegments() {
        assertTrue(isSafeThirdPartyCssPath("扩展 A", "styles/夜间 theme.CSS"))
        for (path in listOf(
            "../x.css", "a/../../x.css", "a\\..\\x.css", "%2e%2e/x.css", "%252e%252e/x.css",
            "/x.css", "//host/x.css", "https://host/x.css", "http://host/x.css", "file:x.css",
            "a//b.css", "x.css?y.css", "x.css#y.css", "x.js", "x\u0000.css",
        )) assertFalse(path, isSafeThirdPartyCssPath("ext", path))
        for (folder in listOf("..", "a/b", "a\\b", "%2e%2e", "")) {
            assertFalse(folder, isSafeThirdPartyCssPath(folder, "theme.css"))
        }
    }
}
