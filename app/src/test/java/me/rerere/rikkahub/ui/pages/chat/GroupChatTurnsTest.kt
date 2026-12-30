package me.rerere.rikkahub.ui.pages.chat

import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.GroupChat
import me.rerere.rikkahub.data.model.GroupGenerationMode
import me.rerere.rikkahub.data.model.editMessage
import me.rerere.rikkahub.data.model.toMessageNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.uuid.Uuid

class GroupChatTurnsTest {
    private val a = Assistant(name = "a")
    private val b = Assistant(name = "b")
    private val greeting = UIMessage.assistant("greeting").toMessageNode()
    private val user = UIMessage.user("input").toMessageNode()
    private val reply = UIMessage.assistant("original").toMessageNode()
    private val tail = UIMessage.assistant("later").toMessageNode()
    private val original = Conversation(
        assistantId = a.id,
        messageNodes = listOf(greeting, user, reply, tail),
        speakerMap = mapOf(greeting.id to a.id, reply.id to b.id, tail.id to a.id),
    )
    private var live = original
    private val group = GroupChat(
        conversationId = original.id,
        memberIds = listOf(a.id, b.id),
        autoModeDelay = 1,
        autoChatRounds = 2,
        allowSelfResponses = true,
    )
    private val settings = MutableStateFlow(Settings(assistants = listOf(a, b), groupChats = listOf(group)))
    private val turns = GroupChatTurns(settings, group.id, original.id) { live }
    private val committed = mutableListOf<String>()

    private fun setGroup(value: GroupChat) {
        settings.value = settings.value.copy(groupChats = listOf(value))
    }

    private suspend fun send(generate: suspend (GroupTurn) -> UIMessage?) {
        live = original.copy(messageNodes = listOf(user), speakerMap = emptyMap())
        turns.replies("input", null, {}, {}, { turn, _ -> generate(turn) }) { id, message ->
            committed += message.toText()
            val node = message.toMessageNode()
            live = live.copy(messageNodes = live.messageNodes + node, speakerMap = live.speakerMap + (node.id to id))
        }
    }

    @Test
    fun greetingMissingSpeakerAndMutedSpeakerAreRejectedBeforeGeneration() = runTest {
        for (node in listOf(greeting, reply, tail)) {
            live = original.copy(speakerMap = original.speakerMap - reply.id)
            val before = live
            setGroup(group.copy(disabledMemberIds = listOf(a.id)))
            val failure = runCatching {
                turns.regenerate(node, { _, _ -> throw AssertionError() }, { _, _ -> throw AssertionError() })
            }.exceptionOrNull()
            assertTrue(failure is IllegalStateException && !failure.message.isNullOrBlank())
            assertSame(before, live)
        }
    }

    @Test
    fun failedEmptyAndCancelledRegenerationNeverCommit() = runTest {
        for (empty in listOf(true, false)) {
            val failure = runCatching {
                turns.regenerate(reply, { _, _ ->
                    if (empty) UIMessage.assistant("   ") else error("network")
                }, { _, _ -> throw AssertionError() })
            }.exceptionOrNull()
            assertTrue(failure is IllegalStateException)
        }
        val job = launch {
            turns.regenerate(reply, { _, _ -> awaitCancellation() }, { _, _ -> throw AssertionError() })
        }
        runCurrent()
        job.cancelAndJoin()
        assertSame(original, live)
    }

    @Test
    fun retryUsesOnlyPrefixAndCommitsBranchWithoutLosingLaterChanges() = runTest {
        turns.regenerate(user, { turn, history ->
            assertEquals(b.id, turn.speaker.id)
            assertEquals(listOf(greeting, user), history.messageNodes)
            assertSame(original, live)
            live = live.copy(title = "updated", messageNodes = live.messageNodes + UIMessage.user("new").toMessageNode())
            UIMessage.assistant("replacement")
        }) { id, message -> live = live.editMessage(id, message.parts) }
        assertEquals("updated", live.title)
        assertEquals(original.speakerMap, live.speakerMap)
        assertEquals(listOf("original", "replacement"), live.messageNodes[2].messages.map { it.toText() })
        assertEquals("replacement", live.messageNodes[2].currentMessage.toText())
        assertEquals(tail, live.messageNodes[3])
        assertEquals("new", live.messageNodes.last().currentMessage.toText())
    }

    @Test
    fun changedTargetOrMutedMemberRejectsLateResult() = runTest {
        for (mute in listOf(true, false)) {
            setGroup(group)
            val failure = runCatching {
                turns.regenerate(reply, { _, _ ->
                    if (mute) setGroup(group.copy(disabledMemberIds = listOf(b.id)))
                    else live = live.copy(messageNodes = live.messageNodes - reply)
                    UIMessage.assistant("late")
                }, { _, _ -> throw AssertionError() })
            }.exceptionOrNull()
            assertTrue(failure is IllegalStateException)
        }
    }

    @Test
    fun eachQueuedSpeakerAndNextRoundUseLatestSettings() = runTest {
        val model = Uuid.random()
        val c = Assistant(name = "c")
        send { turn ->
            if (turn.round == 0 && turn.speaker.id == a.id) {
                settings.value = settings.value.copy(
                    assistants = listOf(a, b.copy(name = "new b"), c),
                    groupChats = listOf(group.copy(
                        memberIds = listOf(a.id, b.id, c.id),
                        chatModelId = model,
                        generationMode = GroupGenerationMode.APPEND,
                        autoChatRounds = 1,
                    )),
                )
            } else {
                assertSame(settings.value, turn.settings)
                assertEquals(model, turn.group.chatModelId)
                assertEquals(GroupGenerationMode.APPEND, turn.group.generationMode)
                if (turn.round == 1) setGroup(turn.group.copy(disabledMemberIds = listOf(b.id)))
            }
            UIMessage.assistant("${turn.round}:${turn.speaker.name}")
        }
        assertEquals(listOf("0:a", "0:new b", "1:a", "1:c"), committed)
    }

    @Test
    fun muteInterruptsCurrentMemberAndDisablingAutoStopsUnlimitedWait() = runTest {
        setGroup(group.copy(autoChatRounds = 0))
        val job = launch {
            send { turn ->
                if (turn.speaker.id == a.id) awaitCancellation()
                UIMessage.assistant("${turn.round}:b")
            }
        }
        runCurrent()
        setGroup(group.copy(autoChatRounds = 0, disabledMemberIds = listOf(a.id)))
        runCurrent()
        assertEquals(listOf("0:b"), committed)
        advanceTimeBy(1100L)
        setGroup(group.copy(autoModeDelay = 0))
        runCurrent()
        assertTrue(job.isCompleted)
        assertEquals(listOf("0:b", "1:b"), committed)
    }

    @Test
    fun autoStopWhileGeneratingDropsCurrentAndRemainingSpeakers() = runTest {
        val job = launch {
            send { turn ->
                if (turn.round > 0) awaitCancellation()
                UIMessage.assistant(turn.speaker.name)
            }
        }
        advanceTimeBy(1100L)
        setGroup(group.copy(autoModeDelay = 0))
        runCurrent()
        assertTrue(job.isCompleted)
        assertEquals(listOf("a", "b"), committed)
    }

    @Test
    fun explicitCancellationStopsWaitingAndNoReplyCannotRestartOldHistory() = runTest {
        val job = launch { send { UIMessage.assistant(it.speaker.name) } }
        runCurrent()
        job.cancelAndJoin()
        advanceUntilIdle()
        assertEquals(listOf("a", "b"), committed)
        send { turn ->
            assertEquals(0, turn.round)
            null
        }
        assertEquals(listOf("a", "b"), committed)
    }
}
