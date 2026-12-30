package me.rerere.rikkahub.data.ai.transformers

import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import me.rerere.ai.provider.Model
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessageAnnotation
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.GenerationType
import me.rerere.rikkahub.utils.l10n
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours

class IdleDurationTest {
    private val previous = UIMessage.user("previous").copy(
        createdAt = (Clock.System.now() - 60.hours).toLocalDateTime(TimeZone.currentSystemDefault()),
    )
    private val reply = UIMessage.assistant("reply")
    private val current = UIMessage.user("current")
    private val elapsed = l10n("2 天前", "2 days ago")
    private val justNow = l10n("刚刚", "just now")

    private fun resolve(messages: List<UIMessage>, type: GenerationType = GenerationType.NORMAL): String {
        val ctx = PlaceholderCtx(
            context = null,
            settingsStore = null,
            model = Model(),
            assistant = Assistant(),
            messages = messages,
            generationType = type,
        )
        val placeholders = DefaultPlaceholderProvider.placeholders
        val result = placeholders.getValue("idleDuration").resolver(ctx)
        assertEquals(result, placeholders.getValue("idle_duration").resolver(ctx))
        return result
    }

    @Test
    fun normalSendSkipsCurrentInputAndIgnoresPromptBlocks() {
        val example = UIMessage.user("example").copy(annotations = listOf(UIMessageAnnotation.ExampleMessage))
        val messages = listOf(
            previous, reply, example, UIMessage.user("[User Persona]\npersona"), current,
            UIMessage.assistant("[Author's Note]\nnote"), UIMessage.system("instructions"),
        )
        assertEquals(elapsed, resolve(messages))
    }

    @Test
    fun regenerateAndContinueKeepTrailingHistoricalUser() {
        assertEquals(elapsed, resolve(listOf(previous), GenerationType.REGENERATE))
        assertEquals(elapsed, resolve(listOf(previous), GenerationType.CONTINUE))
    }

    @Test
    fun proactiveRequestUsesLastUserWithOrWithoutTemporaryTrigger() {
        val history = listOf(previous, reply)
        assertEquals(elapsed, resolve(history))
        assertEquals(elapsed, resolve(history + UIMessage.user("trigger")))
    }

    @Test
    fun missingHistoryFallsBackToJustNow() {
        assertEquals(justNow, resolve(emptyList()))
        assertEquals(justNow, resolve(listOf(previous)))
        assertEquals(justNow, resolve(listOf(reply, current)))
    }
}
