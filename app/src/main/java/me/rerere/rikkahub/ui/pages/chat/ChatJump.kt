package me.rerere.rikkahub.ui.pages.chat

import me.rerere.rikkahub.data.model.MessageNode
import kotlin.uuid.Uuid

internal data class ChatNodeJump(val visibleIndex: Int, val expandHistory: Boolean)

internal fun chatNodeJump(index: Int, prefix: Int): ChatNodeJump? = when {
    index < 0 -> null
    index < prefix -> ChatNodeJump(index, true)
    else -> ChatNodeJump(index - prefix, false)
}

internal data class ChatMessageJump(
    val position: ChatNodeJump,
    val messageId: Uuid,
    val branchToSelect: MessageNode?,
)

// 收藏等旧路由只指定节点；搜索指定了消息时，过期索引不能回退到同节点的其他回复。
internal fun resolveChatJump(nodes: List<MessageNode>, nodeId: Uuid, messageId: Uuid?, prefix: Int): ChatMessageJump? {
    val index = nodes.indexOfFirst { it.id == nodeId }
    val position = chatNodeJump(index, prefix) ?: return null
    val node = nodes[index]
    val branch = if (messageId == null) node.selectIndex else node.messages.indexOfFirst { it.id == messageId }
    val message = node.messages.getOrNull(branch) ?: return null
    return ChatMessageJump(position, message.id, if (branch == node.selectIndex) null else node.copy(selectIndex = branch))
}
