package me.rerere.rikkahub.ui.pages.chat

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.GroupChat
import me.rerere.rikkahub.data.model.GroupSpeakerSelector
import me.rerere.rikkahub.data.model.MessageNode
import kotlin.uuid.Uuid

internal data class GroupTurn(
    val settings: Settings,
    val group: GroupChat,
    val members: List<Assistant>,
    val speaker: Assistant,
    val round: Int,
    val position: Int,
    val count: Int,
)

internal class GroupChatTurns(
    private val settings: StateFlow<Settings>,
    private val groupId: Uuid,
    private val conversationId: Uuid,
    private val conversation: () -> Conversation,
) {
    // 第 0 轮是用户触发的回复，不受自动接话开关影响。
    private fun Settings.group(round: Int): GroupChat? = groupChats.firstOrNull {
        it.id == groupId && it.enabled && it.conversationId == conversationId &&
            (round == 0 || it.autoModeDelay > 0 && (it.autoChatRounds <= 0 || round <= it.autoChatRounds))
    }

    private fun Settings.members(group: GroupChat) = group.memberIds.mapNotNull { id -> assistants.find { it.id == id } }

    private fun Settings.canSpeak(id: Uuid, round: Int): Boolean {
        val group = group(round) ?: return false
        return id in group.memberIds && id !in group.disabledMemberIds && assistants.any { it.id == id }
    }

    private fun Settings.autoDelay(round: Int): Int? {
        val group = group(round) ?: return null
        return group.autoModeDelay.takeIf { members(group).any { it.id !in group.disabledMemberIds } }
    }

    private suspend fun awaitRound(round: Int, onWaiting: (Int) -> Unit): Boolean {
        while (true) {
            val seconds = settings.value.autoDelay(round) ?: return false
            onWaiting(seconds)
            // 改延迟即重新计时，关闭、全员禁言或缩短轮数时立即结束等待。
            withTimeoutOrNull(seconds * 1000L) {
                settings.first { it.autoDelay(round) != seconds }
            } ?: return true
        }
    }

    private class TurnDisabled : CancellationException()

    // 只取消失效的这一位，下一位仍按最新名单判断。外部停止必须继续向上传递。
    private suspend fun generateIfEnabled(turn: GroupTurn, generate: suspend () -> UIMessage?): UIMessage? {
        fun enabled() = settings.value.canSpeak(turn.speaker.id, turn.round)
        val reply = try {
            coroutineScope {
                val watcher = launch(start = CoroutineStart.UNDISPATCHED) {
                    settings.first { !it.canSpeak(turn.speaker.id, turn.round) }
                    this@coroutineScope.cancel(TurnDisabled())
                }
                try {
                    currentCoroutineContext().ensureActive()
                    generate()
                } finally {
                    watcher.cancel()
                }
            }
        } catch (_: TurnDisabled) {
            null
        }
        currentCoroutineContext().ensureActive()
        return reply?.takeIf { enabled() && it.role == MessageRole.ASSISTANT && it.toText().isNotBlank() }
    }

    suspend fun regenerate(
        clicked: MessageNode,
        generate: suspend (GroupTurn, Conversation) -> UIMessage,
        commit: suspend (Uuid, UIMessage) -> Unit,
    ) {
        val source = conversation()
        check(!source.messageLoadIncomplete) { "会话历史不完整" }
        val index = source.messageNodes.indexOfFirst { it.id == clicked.id }
        check(index >= 0 && source.messageNodes[index] == clicked) { "消息已变更" }
        // 用户重发只重试紧随其后的回复，不能走会截断后文的单聊重发路径。
        val targetIndex = if (clicked.role == MessageRole.USER) index + 1 else index
        check(targetIndex > 0) { "首条开场白没有可用于重新生成的历史" }
        val target = source.messageNodes.getOrNull(targetIndex)
        check(target != null && target.role == MessageRole.ASSISTANT) { "没有可重新生成的成员回复" }
        val original = target.messages.getOrNull(target.selectIndex)
        check(original != null && original.role == MessageRole.ASSISTANT && !original.isContextCheckpoint) { "消息已变更" }
        val id = checkNotNull(source.speakerMap[target.id]) { "找不到原发言人" }
        val latest = settings.value
        val group = checkNotNull(latest.group(0)) { "群聊已停用或会话已变更" }
        val members = latest.members(group)
        val speaker = checkNotNull(members.find { it.id == id }) { "原发言人已不在群聊中" }
        check(id !in group.disabledMemberIds) { "原发言人已禁言" }
        val prefix = source.messageNodes.take(targetIndex)
        check(prefix.last().currentMessage.toText().isNotBlank()) { "上一条消息没有可用文本" }
        val turn = GroupTurn(latest, group, members, speaker, 0, 1, 1)
        val result = generateIfEnabled(turn) { generate(turn, source.copy(messageNodes = prefix)) }
        check(result != null) { "发言人不可用或回复为空" }
        val live = conversation()
        check(!live.messageLoadIncomplete && live.speakerMap[target.id] == id &&
            live.messageNodes.getOrNull(targetIndex) == target && live.messageNodes.take(targetIndex) == prefix
        ) { "消息已变更，请重试" }
        commit(original.id, result)
    }

    suspend fun replies(
        input: String,
        manualSpeakerId: Uuid?,
        onWaiting: (Int) -> Unit,
        onNoSpeaker: suspend (allMuted: Boolean) -> Unit,
        generate: suspend (GroupTurn, Conversation) -> UIMessage?,
        append: (Uuid, UIMessage) -> Unit,
    ) {
        var round = 0
        while (round == 0 || awaitRound(round, onWaiting)) {
            currentCoroutineContext().ensureActive()
            val latest = settings.value
            val group = latest.group(round) ?: return
            val members = latest.members(group)
            val enabled = members.filterNot { it.id in group.disabledMemberIds }
            val source = conversation()
            val last = source.messageNodes.lastOrNull() ?: return
            if (round > 0 && last.role != MessageRole.ASSISTANT) return
            val previous = source.messageNodes.asReversed().takeWhile { it.role != MessageRole.USER }
                .mapNotNull { source.speakerMap[it.id] }
            val picked = GroupSpeakerSelector.pick(
                strategy = group.activationStrategy,
                members = members,
                enabledMembers = enabled,
                userInput = if (round == 0) input else last.currentMessage.toText(),
                lastSpeakerId = source.speakerMap[last.id],
                speakerHistory = previous,
                allowSelfResponses = group.allowSelfResponses,
                manualSpeakerId = manualSpeakerId.takeIf { round == 0 },
                isUserInput = round == 0,
            )
            if (picked.isEmpty() && round == 0) onNoSpeaker(enabled.isEmpty())
            var generated = false
            for ((index, id) in picked.withIndex()) {
                currentCoroutineContext().ensureActive()
                val current = settings.value
                val config = current.group(round) ?: return
                if (config.activationStrategy != group.activationStrategy) break
                if (!current.canSpeak(id, round)) continue
                val roster = current.members(config)
                val speaker = roster.first { it.id == id }
                val before = conversation()
                val tail = before.messageNodes.lastOrNull() ?: return
                if (round > 0 && tail.role != MessageRole.ASSISTANT) return
                if (round > 0 && !config.allowSelfResponses && before.speakerMap[tail.id] == id) continue
                val turn = GroupTurn(current, config, roster, speaker, round, index + 1, picked.size)
                val reply = generateIfEnabled(turn) { generate(turn, before) } ?: continue
                if (conversation().messageNodes.lastOrNull() != tail) return
                append(id, reply)
                generated = true
            }
            if (!generated) return
            round++
        }
    }
}
