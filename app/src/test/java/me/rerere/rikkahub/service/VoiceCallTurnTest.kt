package me.rerere.rikkahub.service

import kotlin.uuid.Uuid
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceCallTurnTest {
    @Test fun replayBeforeQueuedSendCannotAdvancePlayback() {
        val oldUser = Uuid.random()
        val oldReply = Uuid.random()
        val turn = VoiceCallTurn(setOf(oldUser, oldReply))
        assertFalse(turn.acceptsUser(null))
        assertFalse(turn.acceptsUser(oldUser))
        assertTrue(turn.sentences(oldReply, "上一轮的一段长回复。", false).isEmpty())
        val user = Uuid.random()
        assertTrue(turn.acceptsUser(user))
        assertTrue(turn.acceptsUser(user))
        assertTrue(turn.sentences(oldReply, "旧回复。", true).isEmpty())
        assertEquals(listOf("好。"), turn.sentences(Uuid.random(), "好。", false))
        assertFalse(turn.acceptsUser(Uuid.random()))
    }

    @Test fun finalSnapshotFlushesOnlyUnspokenTailAndEachMessageHasItsOwnOffset() {
        val turn = VoiceCallTurn(emptySet())
        assertTrue(turn.acceptsUser(Uuid.random()))
        val id = Uuid.random()
        assertEquals(listOf("一。"), turn.sentences(id, "一。二", false))
        assertTrue(turn.sentences(id, "一。二", false).isEmpty())
        assertEquals(listOf("二！", "尾句"), turn.sentences(id, "一。二！尾句", true))
        assertTrue(turn.sentences(id, "一。二！尾句", true).isEmpty())
        assertEquals(listOf("三"), turn.sentences(Uuid.random(), "三", true))
    }

    @Test fun cumulativeRecordingKeepsRepeatedWordsAndPartialCorrections() {
        val cursor = CallTranscript()
        assertEquals("你好", cursor.pending("你好"))
        cursor.consume("你好")
        assertEquals("", cursor.pending("你好"))
        assertEquals("你", cursor.pending("你好 你"))
        assertEquals("你好", cursor.pending("你好 你好"))
        cursor.consume("你好 你好")
        assertEquals("第三句", cursor.pending("你好 你好 第三句"))
    }

    @Test fun newRecordingCanRepeatTheEntirePreviousUtterance() {
        val cursor = CallTranscript()
        cursor.consume("再说一次")
        cursor.consume("")
        assertEquals("再说一次", cursor.pending("再说一次"))
    }

    @Test fun finalPunctuationAndCasingRevisionDoesNotReplayConsumedTurn() {
        val cursor = CallTranscript()
        cursor.consume("turn 1 hello world")
        assertEquals("", cursor.pending("Turn 1, hello world."))
        assertEquals("next question", cursor.pending("Turn 1, hello world. next question"))
    }
}
