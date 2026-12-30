package me.rerere.rikkahub.data.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProactiveMessageDeadlineTest {
    private val start = 1_700_000_000_000L
    private val minute = 60_000L

    @Test
    fun `repeated cold starts preserve the original deadline down to milliseconds`() {
        var draws = 0
        fun draw(): Int = 60.also { draws++ }
        val first = ProactiveMessageDeadline.resolve(start, null, 90, ::draw)
        val restart = start + 50 * minute
        val restored = ProactiveMessageDeadline.resolve(restart, first, 90, ::draw)
        val reboot = ProactiveMessageDeadline.resolve(restart + 123, restored, 90, ::draw)
        assertEquals(1, draws)
        assertEquals(start + 60 * minute, reboot)
        assertEquals(10 * minute, ProactiveMessageDeadline.remainingMillis(restored, restart))
        assertEquals(10 * minute - 123, ProactiveMessageDeadline.remainingMillis(reboot, restart + 123))
    }

    @Test
    fun `overdue rounds are immediately eligible without another draw`() {
        for (now in listOf(start, start + minute)) {
            val deadline = ProactiveMessageDeadline.resolve(now, start, 60) { error("redraw") }
            assertTrue(ProactiveMessageDeadline.isDue(deadline, now))
            assertEquals(0L, ProactiveMessageDeadline.remainingMillis(deadline, now))
        }
    }

    @Test
    fun `cancel and timer reset block stale callbacks`() {
        assertFalse(ProactiveMessageDeadline.isDue(null, start))
        val reset = ProactiveMessageDeadline.resolve(start, null, 60) { 30 }
        assertFalse(ProactiveMessageDeadline.isDue(reset, reset - 1))
        assertTrue(ProactiveMessageDeadline.isDue(reset, reset))
    }

    @Test
    fun `invalid saved timestamps get a new interval`() {
        for (saved in listOf(-1L, 0L, start + 60 * minute + 1, Long.MAX_VALUE)) {
            assertEquals(start + minute, ProactiveMessageDeadline.resolve(start, saved, 60) { 1 })
        }
    }
}
