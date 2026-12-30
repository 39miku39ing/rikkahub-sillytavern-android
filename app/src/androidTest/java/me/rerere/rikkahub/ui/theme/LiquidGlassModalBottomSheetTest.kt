package me.rerere.rikkahub.ui.theme

import android.view.View
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createComposeRule
import me.rerere.rikkahub.data.datastore.DisplayMaterialMode
import me.rerere.rikkahub.ui.components.richtext.LocalMessageRenderPolicy
import me.rerere.rikkahub.ui.components.richtext.LocalScopedWebViewPresence
import me.rerere.rikkahub.ui.components.richtext.MessageRenderPolicy
import me.rerere.rikkahub.ui.components.richtext.ScopedWebViewPresenceCounter
import me.rerere.rikkahub.ui.components.richtext.TrackWebViewPresence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test

class LiquidGlassModalBottomSheetTest {
    @get:Rule val compose = createComposeRule()

    @Test fun delayedOverlayUsesLatestCallerLocalsAndReleasesOldScope() {
        val host = LiquidGlassSheetHostState()
        val hostScope = ScopedWebViewPresenceCounter()
        val first = ScopedWebViewPresenceCounter()
        val second = ScopedWebViewPresenceCounter()
        val scope = mutableStateOf<ScopedWebViewPresenceCounter?>(first)
        val policy = mutableStateOf(MessageRenderPolicy())
        val render = mutableStateOf(false)
        var observed: MessageRenderPolicy? = null
        compose.setContent {
            CompositionLocalProvider(
                LocalMaterialMode provides DisplayMaterialMode.GLASS,
                LocalLiquidGlassSheetHost provides host,
                LocalMessageRenderPolicy provides policy.value,
                LocalScopedWebViewPresence provides scope.value,
            ) {
                LiquidGlassModalBottomSheet(onDismissRequest = {}) {
                    val current = LocalMessageRenderPolicy.current
                    SideEffect { observed = current }
                    TrackWebViewPresence()
                }
            }
            if (render.value) {
                CompositionLocalProvider(LocalScopedWebViewPresence provides hostScope) {
                    Column { host.entries.single().content(this) }
                }
            }
        }
        val entry = compose.runOnIdle { host.entries.single() }
        compose.runOnIdle { policy.value = MessageRenderPolicy(isStreaming = true) }
        compose.runOnIdle { render.value = true }
        compose.runOnIdle {
            assertEquals(policy.value, observed)
            assertEquals(1, first.count)
            assertEquals(0, hostScope.count)
            scope.value = second
            policy.value = MessageRenderPolicy(renderCards = false)
        }
        compose.runOnIdle {
            assertSame(entry, host.entries.single())
            assertEquals(policy.value, observed)
            assertEquals(0, first.count)
            assertEquals(1, second.count)
            scope.value = null
        }
        compose.runOnIdle {
            assertEquals(0, second.count)
            assertEquals(0, hostScope.count)
        }
    }

    @Test fun materialSheetKeepsItsOwnWindowAndFollowsCallerPolicy() {
        val scope = ScopedWebViewPresenceCounter()
        val policy = mutableStateOf(MessageRenderPolicy(isStreaming = true))
        lateinit var callerView: View
        lateinit var sheetView: View
        var observed: MessageRenderPolicy? = null
        compose.setContent {
            callerView = LocalView.current
            CompositionLocalProvider(
                LocalMaterialMode provides DisplayMaterialMode.FLAT,
                LocalMessageRenderPolicy provides policy.value,
                LocalScopedWebViewPresence provides scope,
            ) {
                LiquidGlassModalBottomSheet(onDismissRequest = {}) {
                    sheetView = LocalView.current
                    val current = LocalMessageRenderPolicy.current
                    SideEffect { observed = current }
                    TrackWebViewPresence()
                    Text("detail")
                }
            }
        }
        compose.runOnIdle {
            assertNotSame(callerView.rootView, sheetView.rootView)
            assertEquals(1, scope.count)
            assertEquals(policy.value, observed)
            policy.value = MessageRenderPolicy()
        }
        compose.runOnIdle { assertEquals(policy.value, observed) }
    }
}
