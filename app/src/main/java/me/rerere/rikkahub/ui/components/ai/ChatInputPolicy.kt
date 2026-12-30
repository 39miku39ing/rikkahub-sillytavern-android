package me.rerere.rikkahub.ui.components.ai

import androidx.compose.ui.text.TextRange
import me.rerere.rikkahub.ui.components.ai.completion.ChatCompletionContext
import me.rerere.rikkahub.ui.components.ai.completion.ChatCompletionList
import me.rerere.rikkahub.ui.hooks.ChatInputState

internal fun isCompactDraftEmpty(state: ChatInputState): Boolean =
    state.textContent.text.isEmpty() && state.messageContent.isEmpty()

internal fun useStaticInputBackground(loading: Boolean, editingAssistant: Boolean, length: Int): Boolean =
    loading || editingAssistant || length > 400

private const val COMPLETION_WINDOW = 256

internal data class InputCompletionWindow(val context: ChatCompletionContext, val offset: Int) {
    fun toDocumentList(list: ChatCompletionList): ChatCompletionList? {
        val range = list.replacementRange
        if (range.max > context.cursor) return null
        // 截断时首字符仅用于判断 @ 前的边界，不能把窗口开头当成文首。
        if (offset > 0 && range.min == 0) return null
        return list.copy(replacementRange = TextRange(offset + range.start, offset + range.end))
    }
}

internal fun inputCompletionWindow(text: CharSequence, selection: TextRange): InputCompletionWindow? {
    val cursor = selection.end
    if (!selection.collapsed || cursor !in 1..text.length) return null
    val offset = (cursor - COMPLETION_WINDOW - 1).coerceAtLeast(0)
    val prefix = text.subSequence(offset, cursor).toString()
    return InputCompletionWindow(ChatCompletionContext(prefix, TextRange(prefix.length)), offset)
}
