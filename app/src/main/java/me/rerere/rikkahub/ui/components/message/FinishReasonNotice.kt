package me.rerere.rikkahub.ui.components.message

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.FinishWarning
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.finishWarning
import me.rerere.rikkahub.R

@Composable
internal fun FinishReasonNotice(message: UIMessage, streaming: Boolean) {
    if (streaming || message.role != MessageRole.ASSISTANT) return
    val reason = message.finishReason?.trim() ?: return
    val label = when (reason.finishWarning()) {
        FinishWarning.OUTPUT_LIMIT -> R.string.chat_message_output_limit
        FinishWarning.CONTEXT_LIMIT -> R.string.chat_message_context_limit
        FinishWarning.FILTERED -> R.string.chat_message_filtered
        FinishWarning.INCOMPLETE -> R.string.chat_message_incomplete
        null -> return
    }
    Text(
        text = stringResource(label, reason.take(64)),
        modifier = Modifier.padding(top = 4.dp),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.error,
    )
}
