package me.rerere.rikkahub.service

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.rerere.ai.ui.ToolApprovalState
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.GenerationChunk
import me.rerere.rikkahub.data.db.AppDatabase
import me.rerere.rikkahub.data.db.AppDatabaseFactory
import me.rerere.rikkahub.data.db.fts.MessageFtsManager
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.toMessageNode
import me.rerere.rikkahub.data.repository.ConversationRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.koin.java.KoinJavaComponent
import kotlin.uuid.Uuid

class GenerationCheckpointRoomTest {
    private fun repository(db: AppDatabase) = ConversationRepository(
        db.conversationDao(), db.messageNodeDao(), db.favoriteDao(), db,
        KoinJavaComponent.get<FilesManager>(FilesManager::class.java), MessageFtsManager(db),
    )

    @Test
    fun checkpointSurvivesReopenAndUnknownApprovedCallCannotReplay() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "generation-checkpoint-${Uuid.random()}.db"
        suspend fun withRepository(block: suspend (ConversationRepository) -> Unit) {
            val db = AppDatabaseFactory.create(context, name)
            try {
                block(repository(db))
            } finally {
                db.close()
            }
        }

        val question = UIMessage.user("Synthetic checkpoint test")
        val source = Conversation(assistantId = Uuid.random(), messageNodes = listOf(question.toMessageNode()))
        val completed = UIMessagePart.Tool(
            toolCallId = "first", toolName = "synthetic_read", input = "{}",
            output = listOf(UIMessagePart.Text("synthetic saved result")),
        )
        val unknown = UIMessagePart.Tool(
            toolCallId = "second", toolName = "synthetic_write", input = "{}",
            approvalState = ToolApprovalState.Approved,
        )
        val reply = UIMessage.assistant("").copy(parts = listOf(completed), generationInterrupted = true)
        try {
            withRepository { repo ->
                repo.insertConversation(source)
                val session = ConversationSession(source.id, source, this, {})
                val targets = GenerationTargets(source, source.currentMessages.size)
                for (step in listOf(reply, reply.copy(parts = listOf(completed, unknown)))) {
                    val chunk = GenerationChunk.Messages(listOf(question, step), checkpoint = true)
                    session.acceptGenerationChunk(targets, chunk) { latest ->
                        assertTrue(session.saveMutex.isLocked)
                        session.saveCheckpointLocked(repo, latest, step.id) { true }
                    }
                }
                // Simulate process loss before finishGeneration can flush anything.
            }
            withRepository { repo ->
                val loaded = checkNotNull(repo.getConversationById(source.id))
                assertFalse(loaded.messageLoadIncomplete)
                val cold = ConversationSession(loaded.id, loaded, this, {})
                assertNull(cold.getJob())
                val interrupted = checkNotNull(cold.state.value.interruptedReply)
                assertTrue(interrupted.generationInterrupted)
                assertEquals(reply.id, interrupted.id)
                assertEquals(listOf(completed, unknown), interrupted.getTools())
                assertTrue(interrupted.getTools().last().canResumeExecution)

                // Only the explicit recovery action closes the unresolved call.
                cold.mutateMessages({ current ->
                    val node = current.messageNodes.last()
                    current.upsertMessage(node.id, node.currentMessage.closeUnknownToolCalls())
                }) { updated ->
                    assertTrue(cold.saveCheckpointLocked(repo, updated, interrupted.id) { true })
                }
            }
            withRepository { repo ->
                val recovered = checkNotNull(repo.getConversationById(source.id))
                val message = checkNotNull(recovered.interruptedReply)
                val tools = message.getTools()
                assertEquals(listOf("first", "second"), tools.map { it.toolCallId })
                assertEquals(completed, tools.first())
                val output = tools.last().output.single() as UIMessagePart.Text
                assertEquals("unknown", Json.parseToJsonElement(output.text).jsonObject.getValue("status").jsonPrimitive.content)
                assertTrue(tools.all { it.isExecuted && !it.canResumeExecution })
                assertEquals(message, message.closeUnknownToolCalls())
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test
    fun approvalAndRepeatedStepsOnlyTouchOneSparseRowUntilFinalIndexing() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "generation-approval-${Uuid.random()}.db"
        val db = AppDatabaseFactory.create(context, name)
        try {
            val repo = repository(db)
            val question = UIMessage.user("synthetic question")
            val original = UIMessage.assistant("oldbranchword")
            val source = Conversation(assistantId = Uuid.random(), messageNodes = listOf(
                question.toMessageNode(), original.toMessageNode(),
            ))
            repo.insertConversation(source)
            val dao = db.messageNodeDao()
            val id = source.id.toString()
            val rows = dao.getNodesOfConversation(id)
            dao.update(rows.last().copy(nodeIndex = 90))
            val sql = db.openHelper.writableDatabase
            // A full FTS refresh removes this synthetic row, even if the real reply is unchanged.
            sql.execSQL("INSERT INTO message_fts(text, conversation_id) VALUES ('indexsentinel', ?)", arrayOf(id))
            fun sentinelCount() = sql.compileStatement(
                "SELECT COUNT(*) FROM message_fts WHERE conversation_id = ? AND text = 'indexsentinel'"
            ).use { statement ->
                statement.bindString(1, id)
                statement.simpleQueryForLong()
            }
            sql.execSQL("CREATE TABLE checkpoint_writes (kind TEXT, node TEXT)")
            for (op in listOf("INSERT", "UPDATE", "DELETE")) {
                val row = if (op == "DELETE") "OLD" else "NEW"
                sql.execSQL("CREATE TRIGGER log_$op AFTER $op ON message_node BEGIN INSERT INTO checkpoint_writes VALUES ('$op', $row.id); END")
            }
            val session = ConversationSession(source.id, source, this, {})
            val pending = UIMessagePart.Tool("one", "example", "{}", approvalState = ToolApprovalState.Pending)
            val text = UIMessagePart.Text("checkpointword")
            val reply = UIMessage.assistant("").copy(parts = listOf(text, pending))
            suspend fun step(targets: GenerationTargets, message: UIMessage) {
                session.acceptGenerationChunk(targets, GenerationChunk.Messages(listOf(question, message), true)) {
                    session.saveCheckpointLocked(repo, it, message.id) { true }
                }
                assertEquals(1L, sentinelCount())
            }
            val beforeApproval = GenerationTargets(source, 1)
            step(beforeApproval, reply)
            assertTrue(beforeApproval.deferFinalSave)
            assertTrue(checkNotNull(repo.getConversationById(source.id)).currentMessages.last().getTools().single().isPending)
            val approved = pending.copy(approvalState = ToolApprovalState.Approved)
            val ready = reply.copy(parts = listOf(text, approved), generationInterrupted = true)
            session.saveMutex.withLock {
                val updated = session.state.value.upsertMessage(source.messageNodes.last().id, ready)
                assertTrue(session.saveCheckpointLocked(repo, updated, ready.id) { true })
            }
            val resumed = GenerationTargets(session.state.value, 2)
            step(resumed, ready)
            val result = approved.copy(output = listOf(UIMessagePart.Text("result")))
            step(resumed, ready.copy(parts = listOf(text, result)))
            val next = ready.copy(parts = listOf(text, result, result.copy(toolCallId = "two")))
            step(resumed, next)
            assertFalse(resumed.deferFinalSave)
            val saved = dao.getNodesOfConversation(id)
            assertEquals(rows.first(), saved.first())
            assertEquals(90, saved.last().nodeIndex)
            assertEquals(listOf(original, next), checkNotNull(repo.getConversationById(source.id)).messageNodes.last().messages)
            sql.query("SELECT kind, node FROM checkpoint_writes").use { writes ->
                assertEquals(5, writes.count)
                while (writes.moveToNext()) {
                    assertEquals("UPDATE", writes.getString(0))
                    assertEquals(rows.last().id, writes.getString(1))
                }
            }
            assertTrue(repo.searchMessages("checkpointword").isEmpty())
            assertTrue(repo.searchMessages("oldbranchword").isNotEmpty())
            val answer = next.copy(generationInterrupted = false)
            session.acceptGenerationChunk(resumed, GenerationChunk.Messages(listOf(question, answer))) { error("draft flush") }
            session.finishGeneration { repo.updateConversation(it) }
            assertEquals(0L, sentinelCount())
            assertEquals(listOf(reply.id.toString()), repo.searchMessages("checkpointword").map { it.messageId })
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }

    @Test
    fun nodeUpsertRejectsStaleBranchesForeignRowsAndDeletedParents() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "generation-guard-${Uuid.random()}.db"
        val db = AppDatabaseFactory.create(context, name)
        try {
            val repo = repository(db)
            val node = UIMessage.user("synthetic").toMessageNode()
            val source = Conversation(assistantId = Uuid.random(), messageNodes = listOf(node))
            repo.insertConversation(source)
            val foreign = UIMessage.assistant("foreign").toMessageNode()
            repo.insertConversation(Conversation(assistantId = Uuid.random(), messageNodes = listOf(foreign)))
            val next = UIMessage.assistant("new").toMessageNode()
            assertFalse(repo.upsertMessageNode(source, foreign))
            assertFalse(repo.upsertMessageNode(source.copy(messageLoadIncomplete = true), next))
            assertFalse(repo.upsertMessageNode(source.copy(assistantId = Uuid.random()), next))
            assertFalse(repo.upsertMessageNode(source, next) { false })
            val dao = db.messageNodeDao()
            val id = source.id.toString()
            val sparse = dao.getNodesOfConversation(id).single().copy(nodeIndex = 40)
            dao.update(sparse)
            assertTrue(repo.upsertMessageNode(source, next))
            val rows = dao.getNodesOfConversation(id)
            assertEquals(sparse, rows.first())
            assertEquals(41, rows.last().nodeIndex)
            assertFalse(repo.upsertMessageNode(source, next))
            val base = checkNotNull(repo.getConversationById(source.id))
            val edited = next.copy(messages = next.messages + UIMessage.assistant("alternative"), selectIndex = 1)
            assertTrue(repo.upsertMessageNode(base, edited))
            assertFalse(repo.upsertMessageNode(base, next))
            val selected = checkNotNull(repo.getConversationById(source.id))
            val changed = edited.copy(messages = edited.messages + UIMessage.assistant("another"))
            assertTrue(repo.upsertMessageNode(selected, changed))
            assertFalse(repo.upsertMessageNode(selected, edited))
            val latest = checkNotNull(repo.getConversationById(source.id))
            assertEquals(changed, latest.messageNodes.last())
            val damaged = dao.getNodesOfConversation(id).last().copy(messages = "[]")
            dao.update(damaged)
            assertFalse(repo.upsertMessageNode(latest, changed))
            assertEquals(damaged, dao.getNodesOfConversation(id).last())
            dao.deleteById(next.id.toString())
            assertFalse(repo.upsertMessageNode(latest, changed))
            db.openHelper.writableDatabase.execSQL("DELETE FROM conversationentity WHERE id = ?", arrayOf(id))
            assertFalse(repo.upsertMessageNode(source, next))
            assertFalse(repo.existsConversationById(source.id))
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }
}
