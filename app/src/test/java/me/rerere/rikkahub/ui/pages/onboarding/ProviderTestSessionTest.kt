package me.rerere.rikkahub.ui.pages.onboarding

import kotlin.coroutines.Continuation
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Test

class ProviderTestSessionTest {
    @Test
    fun switchingCardsAllowsImmediateRetryAndIgnoresLateSuccessOrFailure() = runBlocking {
        for (late in listOf("success", "failure")) {
            val session = ProviderTestSession("idle", "testing")
            lateinit var old: Continuation<String>
            session.start(this) { suspendCoroutine { old = it } }
            yield()
            session.reset()
            assertEquals("idle", session.result.value)
            session.start(this) { "second card" }
            yield()
            old.resume(late) // Simulate a provider that ignores cancellation.
            yield()
            assertEquals("second card", session.result.value)
        }
    }

    @Test
    fun editingConfigurationClearsCompletedOutcome() = runBlocking {
        val session = ProviderTestSession("idle", "testing")
        for (outcome in listOf("success", "failure")) {
            session.start(this) { outcome }
            yield()
            assertEquals(outcome, session.result.value)
            session.reset()
            assertEquals("idle", session.result.value)
        }
    }

    @Test
    fun lateCompletionCannotUnlockNewAttemptForSameCard() = runBlocking {
        val session = ProviderTestSession("idle", "testing")
        lateinit var old: Continuation<String>
        lateinit var retry: Continuation<String>
        session.start(this) { suspendCoroutine { old = it } }
        yield()
        session.reset()
        session.start(this) { suspendCoroutine { retry = it } }
        old.resume("old key")
        yield()
        session.start(this) { error("duplicate request") }
        yield()
        assertEquals("testing", session.result.value)
        retry.resume("new key")
        yield()
        assertEquals("new key", session.result.value)
    }
}
