package me.rerere.rikkahub.data.repository

import me.rerere.rikkahub.data.model.MessageNode
import me.rerere.ai.ui.UIMessage
import kotlin.uuid.Uuid

internal fun readStoredNode(
    id: String,
    selectIndex: Int,
    favorites: Set<Uuid>,
    onIncomplete: () -> Unit,
    decode: ((Int) -> Unit) -> List<UIMessage>?,
): MessageNode? {
    val nodeId = Uuid.parseOrNull(id)
    var selected = selectIndex
    val messages = decode { droppedIndex ->
        onIncomplete()
        if (droppedIndex in 0 until selectIndex) selected--
    }
    if (messages.isNullOrEmpty() || nodeId == null) {
        onIncomplete()
        return null
    }
    return MessageNode(nodeId, messages, selected, nodeId in favorites).withReadableBranch()
}

// 外部备份的宽松解码可能丢弃部分消息，数据库里的原分支下标此时可能越界。
internal fun MessageNode.withReadableBranch(): MessageNode? = when {
    messages.isEmpty() -> null
    selectIndex in messages.indices -> this
    else -> copy(selectIndex = selectIndex.coerceIn(messages.indices))
}
