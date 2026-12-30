package me.rerere.rikkahub.ui.components.richtext

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScopedWebViewPresenceTest {
    @Test
    fun aSecondChatCannotClearTheFirstChatsWebViewsOrUnsafeHosts() {
        val first = ScopedWebViewPresenceCounter()
        val second = ScopedWebViewPresenceCounter()
        first.enter()
        first.enter()
        first.enterUnsafeHost()
        second.exit()
        second.exitUnsafeHost()
        first.exit()
        assertTrue(first.active)
        assertEquals(1, first.unsafeHostCount)
        assertFalse(second.active)
        assertEquals(0, second.unsafeHostCount)
        first.exit()
        first.exitUnsafeHost()
        assertFalse(first.active)
        assertEquals(0, first.unsafeHostCount)
    }
}
