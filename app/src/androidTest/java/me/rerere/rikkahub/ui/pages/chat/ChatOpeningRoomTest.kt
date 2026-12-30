package me.rerere.rikkahub.ui.pages.chat

import android.os.SystemClock
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.navigation3.runtime.NavKey
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import io.requery.android.database.sqlite.RequerySQLiteOpenHelperFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.AppScope
import me.rerere.rikkahub.R
import me.rerere.rikkahub.Screen
import me.rerere.rikkahub.data.db.AppDatabase
import me.rerere.rikkahub.data.db.entity.MessageNodeEntity
import me.rerere.rikkahub.data.db.fts.MessageFtsManager
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.repository.ConversationRepository
import me.rerere.rikkahub.data.repository.FilesRepository
import me.rerere.rikkahub.data.repository.GenMediaRepository
import me.rerere.rikkahub.data.repository.RecentChatPreview
import me.rerere.rikkahub.service.ConversationSession
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.ui.context.Navigator
import me.rerere.rikkahub.utils.JsonInstant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.atomic.AtomicLong
import kotlin.uuid.Uuid

class ChatOpeningRoomTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun failedOpeningOffersRetrySystemBackAndHistoryAtRoot() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val failed = Screen.Chat(Uuid.random().toString(), text = "private draft")
        val stack = mutableListOf<NavKey>(failed)
        var backs = 0
        var retries = 0
        val navigator = Navigator(stack)
        compose.setContent {
            CompositionLocalProvider(LocalNavController provides navigator) {
                BackHandler { backs++ }
                MaterialTheme { ChatOpeningContent(ChatOpening.Failed) { retries++ } }
            }
        }
        fun click(label: Int) = compose.onNodeWithText(context.getString(label)).performScrollTo().performClick()
        click(R.string.chat_page_notice_retry)
        click(R.string.back)
        compose.runOnIdle {
            assertEquals(1, retries)
            assertEquals(1, backs)
            assertEquals(failed, stack.single())
        }
        click(R.string.chat_page_history)
        compose.runOnIdle {
            assertEquals(listOf(failed, Screen.History), stack)
        }
    }

    @Test
    fun coldOpenDrawsRecentTwentyAndPublishesOnlyCompleteHistory() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .openHelperFactory(RequerySQLiteOpenHelperFactory())
            .build()
        val scope = AppScope()
        try {
            val files = FilesManager(
                context, FilesRepository(db.managedFileDao()), GenMediaRepository(db.genMediaDao()), scope,
            )
            val repo = ConversationRepository(
                db.conversationDao(), db.messageNodeDao(), db.favoriteDao(), db, files, MessageFtsManager(db),
            )
            val shell = Conversation(assistantId = Uuid.random(), title = "E07 synthetic", messageNodes = emptyList())
            val count = 1024
            val paragraph = "隔离测试长段落。".repeat(384)
            fun body(index: Int) = "E07-$index $paragraph"

            // Seed in batches outside the measurement. No application DB, FTS or file access.
            db.conversationDao().insert(repo.conversationToConversationEntity(shell))
            for (start in 0 until count step 32) {
                db.messageNodeDao().insertAll((start until minOf(count, start + 32)).map { i ->
                    val message = if (i % 2 == 0) UIMessage.user(body(i)) else UIMessage.assistant(body(i))
                    MessageNodeEntity(
                        Uuid.random().toString(), shell.id.toString(), i, JsonInstant.encodeToString(listOf(message)), 0,
                    )
                })
            }

            val session = ConversationSession(shell.id, shell, scope, {})
            val opening = MutableStateFlow<ChatOpening.Loading?>(null)
            val firstDraw = AtomicLong()
            val previewDraw = AtomicLong()
            val previewReady = AtomicLong()
            compose.setContent {
                MaterialTheme {
                    opening.collectAsState().value?.let { frame ->
                        Box(Modifier.fillMaxSize().drawWithContent {
                            drawContent()
                            val now = SystemClock.elapsedRealtimeNanos()
                            firstDraw.compareAndSet(0L, now)
                            if (frame.lines.isNotEmpty()) previewDraw.compareAndSet(0L, now)
                        }) {
                            ChatOpeningContent(frame, retry = { error("Unexpected retry") })
                        }
                    }
                }
            }
            val observer = RecentChatPreview(shell.id) { lines ->
                check(previewReady.compareAndSet(0L, SystemClock.elapsedRealtimeNanos()))
                check(!session.initialized && session.state.value.messageNodes.isEmpty())
                opening.value = ChatOpening.Loading(lines)
            }

            val started = SystemClock.elapsedRealtimeNanos()
            opening.value = ChatOpening.Loading()
            val completed = coroutineScope {
                val load = async(Dispatchers.IO + observer) {
                    session.initialize { checkNotNull(repo.getConversationById(shell.id)) }
                    SystemClock.elapsedRealtimeNanos()
                }
                compose.waitUntil(timeoutMillis = 60_000) { load.isCompleted }
                load.await()
            }
            // Retain the preview for inspection even if Room wins the race. Never stall the
            // transaction for a frame, and report that race rather than imposing a timing limit.
            val lines = checkNotNull(opening.value).lines
            assertEquals(20, lines.size)
            assertEquals((count - 20 until count).map { i ->
                RecentChatPreview.Line(i % 2 == 0, body(i).take(240))
            }, lines)
            compose.waitUntil(timeoutMillis = 10_000) { previewDraw.get() != 0L }
            compose.onNodeWithText(body(count - 1).take(240)).assertIsDisplayed()

            fun ms(time: Long) = (time - started) / 1_000_000.0
            Log.i(
                "E07FirstScreen",
                "rows=$count firstDrawMs=${ms(firstDraw.get())} previewReadyMs=${ms(previewReady.get())} " +
                    "previewDrawMs=${ms(previewDraw.get())} fullSessionMs=${ms(completed)} " +
                    "previewDrawBeforeFull=${previewDraw.get() < completed}",
            )
            assertTrue(previewReady.get() in started..completed)
            assertTrue(firstDraw.get() in started..previewDraw.get())
            assertTrue(previewDraw.get() >= previewReady.get())
            assertTrue(session.initialized)
            val full = session.state.value
            assertFalse(full.messageLoadIncomplete)
            assertEquals(count, full.messageNodes.size)
            full.messageNodes.forEachIndexed { i, node ->
                assertEquals(body(i), (node.currentMessage.parts.single() as UIMessagePart.Text).text)
            }
            session.initialize { error("Warm open must reuse the initialized session") }
        } finally {
            scope.cancel()
            db.close()
        }
    }
}
