package me.rerere.rikkahub.ui.pages.onboarding

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

/** Start/reset and result publication run on the same UI dispatcher. Each attempt owns its Job. */
internal class ProviderTestSession<T>(private val idle: T, private val testing: T) {
    private val state = MutableStateFlow(idle)
    val result = state.asStateFlow()
    private var active: Job? = null

    fun reset() {
        val previous = active
        active = null
        state.value = idle
        previous?.cancel()
    }

    fun start(scope: CoroutineScope, test: suspend () -> T) {
        if (active != null) return
        val attempt = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val outcome = test()
                ensureActive()
                if (active === coroutineContext.job) state.value = outcome
            } finally {
                if (active === coroutineContext.job) {
                    active = null
                    if (state.value == testing) state.value = idle
                }
            }
        }
        active = attempt
        state.value = testing
        attempt.start()
    }
}
