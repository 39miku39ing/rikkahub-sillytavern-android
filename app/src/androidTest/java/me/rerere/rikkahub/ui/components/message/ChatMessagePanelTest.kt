package me.rerere.rikkahub.ui.components.message

import android.graphics.Rect
import android.view.ViewGroup
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.view.descendants
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.ui.context.LocalSettings
import org.junit.Rule
import org.junit.Test

class ChatMessagePanelTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun cardsBeforeAndAfterToolAreVisibleTogetherAndShareOriginalFloorId() {
        val floor = "fc22b235-3487-47ac-8952-b9addfa8a48c"
        fun card(label: String) = UIMessagePart.Text("```html\n<html><body><div>$label</div></body></html>\n```")
        val parts = listOf(
            card("before"),
            UIMessagePart.Tool("call", "get_time_info", "{}", output = listOf(UIMessagePart.Text("{}"))),
            card("after"),
        )
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalSettings provides Settings()) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        MessagePartsBlock(
                            assistant = null,
                            messageDepth = 0,
                            role = MessageRole.ASSISTANT,
                            model = null,
                            parts = parts,
                            annotations = emptyList(),
                            loading = false,
                            messageKey = floor,
                        )
                    }
                }
            }
        }

        val rendered = mutableMapOf<WebView, String>()
        val probe = """
            window.__rikkaPanelMessageKey === '$floor' && RikkaPanel.getPendingKey() === '$floor'
                && document.getElementById('rikka-panel-root').innerText.trim()
        """.trimIndent()
        compose.waitUntil(timeoutMillis = 15_000) {
            compose.runOnUiThread {
                val root = compose.activity.window.decorView as ViewGroup
                val visible = root.descendants.filterIsInstance<WebView>()
                    .filter { it.isShown && it.getGlobalVisibleRect(Rect()) }.toList()
                if (visible.size != 2) return@runOnUiThread false
                visible.forEach { view ->
                    view.evaluateJavascript(probe) { result -> rendered[view] = result.orEmpty() }
                }
                visible.map { rendered[it] }.toSet() == setOf("\"before\"", "\"after\"")
            }
        }
    }
}
