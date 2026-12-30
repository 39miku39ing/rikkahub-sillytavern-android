package me.rerere.rikkahub.ui.components.richtext

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PanelRenderAttemptTest {
    private val scheduler = TavernPanelLoadScheduler
    private val pool = ActivePanelWebViewPool
    private val originalReady = scheduler.hostReadyProvider

    @Before
    fun prepare() {
        scheduler.hostReadyProvider = { true }
    }

    @After
    fun cleanup() {
        scheduler.resetForTest()
        scheduler.hostReadyProvider = originalReady
        pool.clearAll()
    }

    @Test
    fun `five rebuilds then stop until manual reload`() = runBlocking {
        var attempt = PanelRenderAttempt("card")
        repeat(5) {
            val old = attempt
            attempt = checkNotNull(old.afterCrash())
            assertNull(old.afterCrash())
            assertFalse(attempt.stopped)
        }
        val stopped = checkNotNull(attempt.afterCrash())
        assertTrue(stopped.stopped)
        assertFalse(stopped.acquire("card") { error("must not enqueue") })
        assertNull(stopped.afterCrash())
        val manual = stopped.reload()
        assertEquals(0, manual.crashes)
        assertFalse(manual.stopped)
    }

    @Test
    fun `evicted card reload waits for scheduler and reacquires a bounded slot`() = runBlocking {
        withTimeout(5_000) {
            val original = PanelRenderAttempt("card")
            assertTrue(original.acquire("card") {})
            original.markDone()
            repeat(pool.MAX_ACTIVE_PANEL_WEBVIEWS) {
                pool.acquire("other$it", PanelRenderAttempt("other$it"))
            }
            assertFalse(pool.isActive("card"))
            val blocker = scheduler.enqueue("blocker", "blocker")
            assertTrue(blocker.awaitTurn())
            val manual = original.reload()
            original.dispose()
            val waiting = async(start = CoroutineStart.UNDISPATCHED) { manual.acquire("card") {} }
            original.markDone()
            assertFalse(waiting.isCompleted)
            assertFalse(pool.isActive("card"))
            scheduler.markDone(blocker)
            assertTrue(waiting.await())
            assertTrue(pool.isActive("card"))
            assertEquals(pool.MAX_ACTIVE_PANEL_WEBVIEWS, pool.activeCount())
            manual.dispose()
        }
    }

    @Test
    fun `late release and crash cannot retire the replacement`() = runBlocking {
        withTimeout(5_000) {
            val old = PanelRenderAttempt("card")
            assertTrue(old.acquire("card") {})
            val next = checkNotNull(old.afterCrash())
            old.markDone()
            assertTrue(next.acquire("card") {})
            old.dispose()
            old.markDone()
            assertNull(old.afterCrash())
            assertTrue(pool.isActive("card"))
            assertEquals(1, next.crashes)
            next.dispose()
            assertFalse(pool.isActive("card"))
        }
    }

    @Test
    fun `same key requests never share a gate or completion`() = runBlocking {
        withTimeout(5_000) {
            val old = scheduler.enqueue("card", "old")
            assertTrue(old.awaitTurn())
            val next = scheduler.enqueue("card", "new")
            assertNotSame(old.gate, next.gate)
            assertNotSame(old.done, next.done)
            assertFalse(next.gate.isCompleted)
            scheduler.cancel(old)
            assertTrue(next.awaitTurn())
            scheduler.markDone(old)
            scheduler.cancel(old)
            assertFalse(next.done.isCompleted)
            scheduler.markDone(next)
        }
    }

    @Test
    fun `reset finishes retained waiters and allows a fresh attempt with the same key`() = runBlocking {
        withTimeout(5_000) {
            val active = scheduler.enqueue("active", "active")
            assertTrue(active.awaitTurn())
            val retained = PanelRenderAttempt("card")
            val waiting = async(start = CoroutineStart.UNDISPATCHED) { retained.acquire("card") {} }
            val other = scheduler.enqueue("other", "other")
            assertFalse(waiting.isCompleted)

            // 保留组件，不触发 DisposableEffect 的 dispose()。
            scheduler.resetForTest()
            assertTrue(active.done.isCompleted)
            assertFalse(active.awaitTurn())
            assertFalse(waiting.await())
            assertFalse(other.awaitTurn())
            assertTrue(other.done.isCompleted)
            assertTrue(scheduler.queueSnapshot.value.isEmpty())
            assertEquals(0, pool.activeCount())

            val fresh = retained.reload()
            assertTrue(fresh.acquire("card") {})
            retained.dispose()
            assertTrue(pool.isActive("card"))
            fresh.dispose()
        }
    }

    @Test
    fun `identical cards in separate blocks and pieces hold independent slots`() = runBlocking {
        withTimeout(5_000) {
            val keys = listOf(0 to 0, 2 to 0, 2 to 1, -1 to 0, -2 to 0).map { (block, piece) ->
                panelRenderKey("floor", block, piece, contentHash = 17)
            }
            val attempts = keys.map { key ->
                PanelRenderAttempt(key).also {
                    assertTrue(it.acquire("card") {})
                    it.markDone()
                }
            }
            assertEquals(attempts.size, pool.activeCount())
            assertEquals(attempts, keys.map { pool.activeOwners.value[it] })
            assertEquals(keys.first(), panelRenderKey("floor", 0, 0, contentHash = 22))
            attempts.forEach { it.dispose() }
        }
    }

    @Test
    fun `refresh while queued cancels only the abandoned turn`() = runBlocking {
        withTimeout(5_000) {
            val blocker = scheduler.enqueue("blocker", "blocker")
            assertTrue(blocker.awaitTurn())
            val old = PanelRenderAttempt("card")
            val abandoned = async(start = CoroutineStart.UNDISPATCHED) { old.acquire("card") {} }
            val next = old.reload()
            old.dispose()
            assertFalse(abandoned.await())
            val waiting = async(start = CoroutineStart.UNDISPATCHED) { next.acquire("card") {} }
            old.markDone()
            scheduler.markDone(blocker)
            assertTrue(waiting.await())
            next.dispose()
        }
    }
}
