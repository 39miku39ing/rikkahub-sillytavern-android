package me.rerere.rikkahub.data.ai.transformers

import androidx.core.net.toUri
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import me.rerere.ai.core.MessageRole
import me.rerere.ai.provider.Model
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.files.FileFolders
import me.rerere.rikkahub.data.model.Assistant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.uuid.Uuid

class DocumentAsPromptTransformerTest {
    @Test
    fun copiedDocumentKeepsPromptStableUnlessWorkspaceNeedsItsPath() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val upload = context.filesDir.resolve(FileFolders.UPLOAD).apply { mkdirs() }
        val original = File.createTempFile("original-", ".txt", upload)
        val copy = upload.resolve("${Uuid.random()}.txt")
        try {
            val content = "第一行\nSecond line"
            original.writeText(content)
            val document = UIMessagePart.Document(original.toUri().toString(), "notes.txt", "text/plain")
            val assistant = Assistant()
            val settings = Settings()
            val model = Model()

            suspend fun prompt(part: UIMessagePart.Document, owner: Assistant): String {
                val ctx = TransformerContext(context, model, owner, settings)
                val message = UIMessage(role = MessageRole.USER, parts = listOf(part))
                val result = DocumentAsPromptTransformer.transform(ctx, listOf(message)).single()
                return result.parts.filterIsInstance<UIMessagePart.Text>().single().text
            }

            val before = prompt(document, assistant)
            assertTrue(before.contains("<UploadFile name=\"notes.txt\">"))
            assertTrue(before.contains(content))
            assertFalse(before.contains("/upload/"))

            original.copyTo(copy)
            val fork = document.copy(url = copy.toUri().toString())
            assertEquals(before, prompt(fork, assistant))

            val bound = assistant.copy(workspaceId = Uuid.random())
            assertTrue(prompt(document, bound).contains("path=\"/upload/${original.name}\""))
            assertTrue(prompt(fork, bound).contains("path=\"/upload/${copy.name}\""))
            assertTrue(original.delete())
            assertEquals(before, prompt(fork, assistant))
        } finally {
            original.delete()
            copy.delete()
        }
    }
}
