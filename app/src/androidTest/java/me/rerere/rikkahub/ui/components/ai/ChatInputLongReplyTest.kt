package me.rerere.rikkahub.ui.components.ai

import android.content.ContextWrapper
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.FrameMetrics
import android.view.Window
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextRange
import androidx.test.platform.app.InstrumentationRegistry
import dev.chrisbanes.haze.HazePerformanceMode
import dev.chrisbanes.haze.LocalHazePerformanceMode
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.asr.ASRState
import me.rerere.rikkahub.data.datastore.BackgroundEffectType
import me.rerere.rikkahub.data.datastore.DisplayMaterialMode
import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.data.datastore.GlassStylePreference
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.MessageNode
import me.rerere.rikkahub.data.skills.SkillManager
import me.rerere.rikkahub.ui.components.message.ChatMessage
import me.rerere.rikkahub.ui.context.LocalASRState
import me.rerere.rikkahub.ui.context.LocalTTSState
import me.rerere.rikkahub.ui.hooks.rememberCustomTtsState
import me.rerere.rikkahub.ui.context.LocalDisplaySettings
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.ui.context.LocalSettings
import me.rerere.rikkahub.ui.context.LocalToaster
import me.rerere.rikkahub.ui.context.Navigator
import me.rerere.rikkahub.ui.hooks.ChatInputState
import me.rerere.rikkahub.ui.hooks.CustomAsrState
import me.rerere.rikkahub.ui.theme.LiquidGlassOptics
import me.rerere.rikkahub.ui.theme.LocalClassicGlass
import me.rerere.rikkahub.ui.theme.LocalLiquidGlassOptics
import me.rerere.rikkahub.ui.theme.LocalMaterialMode
import me.rerere.rikkahub.utils.SoundEffectPlayer
import me.rerere.ui.toast.rememberToasterState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.koin.compose.KoinIsolatedContext
import org.koin.core.context.GlobalContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module

@OptIn(ExperimentalTestApi::class)
class ChatInputLongReplyTest {
    @get:Rule(order = 0) val scratch = TemporaryFolder(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir)
    @get:Rule(order = 1) val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun frosted() = exercise(DisplayMaterialMode.GLASS, GlassStylePreference.FROSTED)
    @Test fun classic() = exercise(DisplayMaterialMode.GLASS, GlassStylePreference.CLASSIC)
    @Test fun translucent() = exercise(DisplayMaterialMode.TRANSLUCENT)
    @Test fun flat() = exercise(DisplayMaterialMode.FLAT)

    private fun exercise(mode: DisplayMaterialMode, style: GlassStylePreference = GlassStylePreference.FROSTED) {
        val glass = mode == DisplayMaterialMode.GLASS
        val classic = glass && style == GlassStylePreference.CLASSIC
        val display = DisplaySetting(
            materialMode = mode,
            glassStyle = style,
            enableBlurEffect = mode != DisplayMaterialMode.FLAT,
            backgroundEffectType = if (glass) BackgroundEffectType.GLASS else BackgroundEffectType.BLUR,
            sendOnEnter = false,
        )
        val settings = Settings(displaySetting = display)
        val optics = LiquidGlassOptics(
            frost = display.glassFrost * if (classic) 0.35f else 1f,
            bend = display.glassBend * if (classic) 1.35f else 1f,
            shine = display.glassShine * if (classic) 1.3f else 1f,
            prism = display.glassPrism,
        )
        val reply = "合成长回复：" + "远处山谷中的小河沿着树林流向平原，岸边的白鹭迎着晨光飞向湖心。".repeat(200)
        assertTrue(reply.count { it in '一'..'龥' } >= 5_000)
        val message = UIMessage.assistant(reply)
        val node = MessageNode(messages = listOf(message))
        val assistant = Assistant()
        val input = ChatInputState()
        val navigator = Navigator(mutableListOf())
        val asr = object : CustomAsrState {
            override val state = MutableStateFlow(ASRState())
            override fun start(onTranscriptChange: (String) -> Unit) = error("Unexpected ASR")
            override fun stop() = Unit
            override fun cleanup() = Unit
        }
        // ChatInput scans skills even with no enabled skills. Redirect both roots without
        // registering anything in the application's Koin or touching the user's skill files.
        val root = scratch.newFolder()
        val context = object : ContextWrapper(compose.activity.applicationContext) {
            override fun getFilesDir(): File = root
            override fun getExternalFilesDir(type: String?): File = root
        }
        val app = GlobalContext.get()
        val dependencies = koinApplication {
            modules(module {
                single { SkillManager(context, app.get<SettingsStore>()) }
                single { app.get<FilesManager>() }
                single { app.get<SoundEffectPlayer>() }
            })
        }
        lateinit var focus: FocusManager
        compose.setContent {
            val haze = rememberHazeState()
            focus = LocalFocusManager.current
            MaterialTheme {
                CompositionLocalProvider(
                    LocalSettings provides settings,
                    LocalDisplaySettings provides display,
                    LocalMaterialMode provides mode,
                    LocalClassicGlass provides classic,
                    LocalLiquidGlassOptics provides optics,
                    LocalHazePerformanceMode provides if (classic) HazePerformanceMode.Quality else HazePerformanceMode.Balanced,
                    LocalNavController provides navigator,
                    LocalToaster provides rememberToasterState(),
                    LocalASRState provides asr,
                    LocalTTSState provides rememberCustomTtsState(),
                ) {
                    Box(Modifier.fillMaxSize()) {
                        LazyColumn(Modifier.fillMaxSize().hazeSource(haze)) {
                            item {
                                ChatMessage(
                                    node = node, assistant = assistant, lastMessage = true, renderCards = false,
                                    onEdit = {}, onFork = {}, onRegenerate = {}, onDelete = {}, onShare = {}, onUpdate = {},
                                )
                            }
                        }
                        KoinIsolatedContext(dependencies) {
                            ChatInput(
                                modifier = Modifier.align(Alignment.BottomCenter),
                                state = input, loading = false, settings = settings, assistant = assistant,
                                chatModel = null, hazeState = haze, onUpdateSearchMode = {}, onUpdateChatModel = {},
                                onUpdateAssistant = {}, onUpdateSearchService = {}, onMoreClick = {}, onCancelClick = {},
                                onSendClick = { error("Unexpected send") }, onLongSendClick = { error("Unexpected send") },
                            )
                        }
                    }
                }
            }
        }
        compose.onNodeWithText("合成长回复", substring = true, useUnmergedTree = true).assertIsDisplayed()
        val field = compose.onNodeWithTag("chat_input")
        fun checkInput(expected: String, caret: Int) {
            field.assertIsFocused()
            compose.runOnIdle {
                assertEquals(expected, input.textContent.text.toString())
                assertEquals(TextRange(caret), input.textContent.selection)
            }
        }
        val label = if (glass) style.name else mode.name
        measureFrames("$label newline blur") {
            field.assertIsDisplayed().performClick()
            field.performTextInput("\n\n")
            checkInput("\n\n", 2)
            val expandedSize = field.fetchSemanticsNode().size
            compose.runOnIdle { focus.clearFocus(force = true) }
            field.assertIsNotFocused()
            assertEquals(expandedSize, field.fetchSemanticsNode().size)
            compose.runOnIdle { assertEquals("\n\n", input.textContent.text.toString()) }
        }
        measureFrames("$label 400-401-400") {
            field.performClick()
            val boundary = "甲".repeat(400)
            field.performTextReplacement(boundary)
            checkInput(boundary, 400)
            field.performTextInput("乙")
            checkInput(boundary + "乙", 401)
            field.performKeyInput { pressKey(Key.Backspace) }
            checkInput(boundary, 400)
        }
        measureFrames("$label draft") {
            field.performTextReplacement("甲乙")
            repeat(6) { index ->
                if (index == 0) field.performKeyInput { pressKey(Key.Enter) } else field.performTextInput("\n")
                val text = "甲乙" + "\n".repeat(index + 1)
                checkInput(text, text.length)
            }
            field.performTextInput("丙丁")
            val draft = "甲乙" + "\n".repeat(6) + "丙丁"
            for (offset in draft.lastIndex downTo 0) {
                field.performKeyInput { pressKey(Key.DirectionLeft) }
                checkInput(draft, offset)
            }
            field.performKeyInput { pressKey(Key.DirectionRight) }
            checkInput(draft, 1)
            field.performTextInput("中")
            checkInput("甲中" + draft.drop(1), 2)
            field.performKeyInput { pressKey(Key.Backspace) }
            checkInput(draft, 1)

        }
        compose.runOnIdle { focus.clearFocus(force = true) }
        measureFrames("$label edit") {
            compose.runOnIdle {
                input.beginEdit(message)
            }
            checkInput(reply, reply.length)
            field.performTextInputSelection(TextRange(2_501, 2_504))
            field.performTextInput("改\n写")
            val edited = reply.replaceRange(2_501, 2_504, "改\n写")
            checkInput(edited, 2_504)
            compose.runOnIdle {
                assertEquals(message.id, input.editingMessage)
                assertEquals(listOf(UIMessagePart.Text(edited)), input.getContents())
            }
        }
    }

    // Reject observed frozen frames (>700 ms). p95 remains diagnostic: Compose synchronizes
    // between actions, and late callbacks may be absent on removal.
    private fun measureFrames(label: String, actions: () -> Unit) {
        val window = compose.activity.window
        val nanos = mutableListOf<Long>()
        var dropped = 0
        val listener = Window.OnFrameMetricsAvailableListener { _, metrics, missed ->
            dropped += missed
            val duration = metrics.getMetric(FrameMetrics.TOTAL_DURATION)
            if (duration > 0) nanos.add(duration)
        }
        compose.runOnIdle { window.addOnFrameMetricsAvailableListener(listener, Handler(Looper.getMainLooper())) }
        try {
            actions()
        } finally {
            compose.runOnUiThread {
                window.removeOnFrameMetricsAvailableListener(listener)
            }
        }
        val (samples, missedReports) = compose.runOnUiThread { nanos.sorted() to dropped }
        val p95 = samples.getOrNull((samples.size * 95 + 99) / 100 - 1)
        val report = "$label frames=${samples.size} missedReports=$missedReports p95Ns=$p95 maxNs=${samples.lastOrNull()}"
        Log.i("ChatInputWave2", report)
        assertTrue("No frame metrics: $report", samples.isNotEmpty())
        assertTrue("Frozen frame: $report", samples.last() <= 700_000_000L)
    }
}
