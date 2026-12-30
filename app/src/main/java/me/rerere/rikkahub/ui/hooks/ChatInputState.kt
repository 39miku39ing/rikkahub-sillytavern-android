package me.rerere.rikkahub.ui.hooks

import android.net.Uri
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.model.localFileUrls
import kotlin.uuid.Uuid

class ChatInputState(
    private val referencedElsewhere: (String) -> Boolean = { false },
) {
    // 普通打字和追加附件属于同一草稿；清空或载入历史消息后，旧导入结果失效。
    internal var draftVersion = 0L
        private set

    val textContent = TextFieldState()
    var messageContent by mutableStateOf(listOf<UIMessagePart>())
    var editingMessage by mutableStateOf<Uuid?>(null)
    var editingAssistant by mutableStateOf(false)
        private set

    /** 编辑中的消息允许改思考内容时不为 null，见 [setContents] */
    var editingReasoning by mutableStateOf<TextFieldState?>(null)
        private set
    private var editingParts: List<UIMessagePart>? = null
    private var editingAttachmentUrls: Set<String> = emptySet()

    fun clearInput() {
        draftVersion++
        textContent.setTextAndPlaceCursorAtEnd("")
        messageContent = emptyList()
        editingMessage = null
        editingAssistant = false
        editingReasoning = null
        editingParts = null
        editingAttachmentUrls = emptySet()
    }

    fun isEditing() = editingMessage != null

    internal fun hasDraft() = isEditing() || textContent.text.isNotEmpty() || messageContent.isNotEmpty()

    // 旧编辑尚未返回时，用户可以取消并开始另一份编辑。两次提交都可能落盘。
    private val savingAttachments = mutableMapOf<Long, Set<String>>()

    /** A delayed acknowledgement belongs only to the draft that was submitted. */
    internal suspend fun saveEdit(save: suspend (Uuid, List<UIMessagePart>) -> Uuid?): Boolean {
        val id = editingMessage ?: return false
        val version = draftVersion
        if (version in savingAttachments) return false
        val submitted = getContents()
        val submittedUrls = submitted.localFileUrls()
        savingAttachments[version] = submittedUrls
        try {
            val savedId = save(id, submitted) ?: return false
            if (draftVersion != version || editingMessage != id) return false
            if (getContents() != submitted) {
                // Further typing edits the newly created branch on the next attempt.
                editingMessage = savedId
                editingAttachmentUrls = editingAttachmentUrls + submittedUrls
                return false
            }
            clearInput()
            return true
        } finally {
            savingAttachments.remove(version)
        }
    }

    fun setMessageText(text: String) {
        textContent.setTextAndPlaceCursorAtEnd(text)
    }

    // 追加到已有文本之后；已有内容且不以换行结尾时自动补一个换行
    fun appendText(content: String) {
        val current = textContent.text.toString()
        val text = when {
            current.isBlank() -> content
            current.endsWith('\n') -> current + content
            else -> current + "\n" + content
        }
        textContent.setTextAndPlaceCursorAtEnd(text)
    }

    // 在光标处插入符号；双字符符号（如引号/括号）插入后光标落在中间
    fun insertSymbol(symbol: String) {
        if (symbol.isEmpty()) return
        val textLength = textContent.text.length
        textContent.edit {
            val start = selection.min.coerceIn(0, textLength)
            val end = selection.max.coerceIn(start, textLength)
            replace(start, end, symbol)
            selection = TextRange(start + if (symbol.length == 1) 1 else symbol.length / 2)
        }
    }

    fun beginEdit(message: UIMessage) {
        setContents(message.parts)
        editingMessage = message.id
        editingAssistant = message.role == MessageRole.ASSISTANT
    }

    fun setContents(contents: List<UIMessagePart>) {
        editingAssistant = false
        draftVersion++
        val lastTextIndex = contents.indexOfLast { it is UIMessagePart.Text }
        val text = if (lastTextIndex >= 0) {
            (contents[lastTextIndex] as UIMessagePart.Text).text
        } else {
            ""
        }
        textContent.setTextAndPlaceCursorAtEnd(text)
        val reasoning = contents.editableReasoningOrNull()
        editingReasoning = reasoning?.let { TextFieldState(it.reasoning) }
        messageContent = contents.filter { it !is UIMessagePart.Text && (reasoning == null || it !is UIMessagePart.Reasoning) }
        editingParts = contents
        editingAttachmentUrls = contents.localFileUrls()
    }

    fun getContents(): List<UIMessagePart> {
        val text = textContent.text.toString()
        if (isEditing()) {
            val originalParts = editingParts
            if (originalParts != null) {
                val editedTextIndex = originalParts.indexOfLast { it is UIMessagePart.Text }
                val remainingAttachments = messageContent.toMutableList()
                val merged = mutableListOf<UIMessagePart>()

                originalParts.forEachIndexed { index, part ->
                    when {
                        index == editedTextIndex -> {
                            if (text.isNotBlank()) {
                                merged.add(UIMessagePart.Text(text))
                            }
                        }

                        part is UIMessagePart.Text -> {
                            if (part.text.isNotBlank()) {
                                merged.add(part)
                            }
                        }

                        part is UIMessagePart.Reasoning && editingReasoning != null -> {
                            val reasoning = editingReasoning!!.text.toString()
                            if (reasoning.isNotBlank()) {
                                merged.add(part.copy(reasoning = reasoning))
                            }
                        }

                        else -> {
                            val currentIndex = remainingAttachments.indexOf(part)
                            if (currentIndex >= 0) {
                                merged.add(remainingAttachments.removeAt(currentIndex))
                            }
                        }
                    }
                }
                if (editedTextIndex < 0 && text.isNotBlank()) {
                    merged.add(0, UIMessagePart.Text(text))
                }
                // Newly added attachments are appended in insertion order.
                merged.addAll(remainingAttachments)
                return merged
            }
            return if (text.isBlank()) messageContent else listOf(UIMessagePart.Text(text)) + messageContent
        }
        return if (text.isBlank()) messageContent else listOf(UIMessagePart.Text(text)) + messageContent
    }

    fun isEmpty(): Boolean {
        return textContent.text.isBlank() && messageContent.isEmpty()
    }

    fun addImages(uris: List<Uri>) {
        val newMessage = messageContent.toMutableList()
        uris.forEach { uri ->
            newMessage.add(UIMessagePart.Image(uri.toString()))
        }
        messageContent = newMessage
    }

    fun addVideos(uris: List<Uri>) {
        val newMessage = messageContent.toMutableList()
        uris.forEach { uri ->
            newMessage.add(UIMessagePart.Video(uri.toString()))
        }
        messageContent = newMessage
    }

    fun addAudios(uris: List<Uri>) {
        val newMessage = messageContent.toMutableList()
        uris.forEach { uri ->
            newMessage.add(UIMessagePart.Audio(uri.toString()))
        }
        messageContent = newMessage
    }

    fun addFiles(uris: List<UIMessagePart.Document>) {
        val newMessage = messageContent.toMutableList()
        uris.forEach {
            newMessage.add(it)
        }
        messageContent = newMessage
    }

    /**
     * 仅删除当前输入组件临时新增的本地文件。
     * 编辑历史消息时，原有附件不在这里删除，由会话层统一做差异清理。
     */
    fun shouldDeleteFileOnRemove(part: UIMessagePart): Boolean {
        val url = part.attachmentUrlOrNull() ?: return false
        if (!url.startsWith("file://")) return false
        return !retainsAttachment(url, removing = part) && !referencedElsewhere(url)
    }

    internal fun retainsAttachment(url: String, removing: UIMessagePart? = null): Boolean =
        url in editingAttachmentUrls || savingAttachments.values.any { url in it } ||
            messageContent.any { it != removing && it.referencesAttachment(url) }

    /**
     * 只有一段思考加正文的消息才允许改思考内容。
     * 带 metadata 的思考（Claude/Gemini 签名、OpenAI 加密内容等）回传时要和原文对得上，改了会失效或被拒，不允许编辑。
     */
    private fun List<UIMessagePart>.editableReasoningOrNull(): UIMessagePart.Reasoning? {
        if (!all { it is UIMessagePart.Text || it is UIMessagePart.Reasoning }) return null
        val reasoning = filterIsInstance<UIMessagePart.Reasoning>().singleOrNull() ?: return null
        return reasoning.takeIf { it.metadata.isNullOrEmpty() }
    }
}

// 查长会话时遇到第一个引用即可停止，避免在主线程为每条消息创建文件集合。
internal fun UIMessagePart.referencesAttachment(url: String): Boolean = when (this) {
    is UIMessagePart.Tool -> output.any { it.referencesAttachment(url) }
    else -> attachmentUrlOrNull() == url
}

private fun UIMessagePart.attachmentUrlOrNull(): String? = when (this) {
    is UIMessagePart.Image -> url
    is UIMessagePart.Video -> url
    is UIMessagePart.Audio -> url
    is UIMessagePart.Document -> url
    else -> null
}
