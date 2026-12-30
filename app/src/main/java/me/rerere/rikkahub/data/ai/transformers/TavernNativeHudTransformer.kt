package me.rerere.rikkahub.data.ai.transformers

import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.model.FrontendCardMode
import me.rerere.rikkahub.data.st.regex.mergeActiveRegexScripts
import me.rerere.rikkahub.ui.components.message.TavernNativeHudParser

/**
 * 原生液态玻璃酒馆分层（场景头饰 + 正文 + 状态与心理抽屉）通用提示词模板。
 * 严格使用极轻量 XML 语义标签，禁止模型输出 HTML/CSS，由华灯客户端原生 Compose 120Hz 渲染。
 */
val DEFAULT_NATIVE_TAVERN_HUD_PROMPT: String = """
[Native Tavern HUD Format]
每次角色扮演回复请按以下三段结构输出，且标签内只写纯文本，严禁输出 HTML/CSS 或代码块：
1. 回复最开头输出当前场景信息：
<scene>
<time>日期与时间 · 天气</time>
<loc>具体地点</loc>
</scene>
2. 中间正常撰写生动连贯的故事正文与对白。
3. 回复最末尾输出角色当前状态与真实心理活动：
<status>
<mood>神情与情绪（简短）</mood>
<outfit>当前穿着与外观细节</outfit>
<action>当前动作或姿态</action>
<affinity>0-100数值/100（简短关系描述）</affinity>
<mind>角色此刻未说出口的真实内心独白</mind>
</status>
""".trimIndent()

/**
 * 原生场景与状态栏输入变换器：
 * 1. 自动清理早于最近 2 轮的历史 `<status>` 块（跳过 Markdown 代码块，保留 `<scene>` 维持时间地点连贯），省 Token 且防心理活动复读；
 * 2. 在开启「自动注入场景与状态栏提示词」、处于真实酒馆角色卡对话、且非 HTML/正则驱动型前端卡时，于对话末尾高权重位置注入轻量格式约定。
 */
object TavernNativeHudTransformer : InputMessageTransformer {
    private const val KEEP_RECENT_ASSISTANT_STATUS = 2
    private val HTML_CARD_REGEX = Regex("""<!doctype\s+html|<html\b|<style\b|<script\b""", RegexOption.IGNORE_CASE)

    private fun hasHtmlFrontendCard(ctx: TransformerContext, messages: List<UIMessage>): Boolean {
        val assistant = ctx.assistant
        if (assistant.frontendCardPreferred || assistant.frontendCardMode == FrontendCardMode.CONVERSATION) {
            return true
        }
        val hasHtmlInCard = assistant.presetMessages.any { msg ->
            msg.parts.any { p ->
                p is UIMessagePart.Text && TavernNativeHudParser.containsOutsideCode(p.text, HTML_CARD_REGEX)
            }
        } || (assistant.tavernData?.let { tav ->
            TavernNativeHudParser.containsOutsideCode(tav.firstMessage, HTML_CARD_REGEX) ||
                tav.alternateGreetings.any { TavernNativeHudParser.containsOutsideCode(it, HTML_CARD_REGEX) }
        } == true)
        if (hasHtmlInCard) return true

        // 正则驱动型前端卡：仅检查角色卡自有正则与当前会话挂载的预设/模式注入正则（global = emptyList()），
        // 避免单条面向特定卡片的全局 HTML 正则无差别禁用全 App 助手的原生 HUD 协议
        val hasHtmlDisplayRegex = assistant.effectiveRegexes.any { r ->
            r.enabled && !r.promptOnly && HTML_CARD_REGEX.containsMatchIn(r.replaceString)
        } || mergeActiveRegexScripts(
            ctx.settings,
            assistant,
            ctx.conversationModeInjectionIds,
            global = emptyList(),
            conversationLorebookIds = ctx.conversationLorebookIds,
        ).any { script ->
            !script.disabled && !script.promptOnly && HTML_CARD_REGEX.containsMatchIn(script.replaceString)
        }
        if (hasHtmlDisplayRegex) return true

        // 历史助手回复（仅非代码区）已含独立 HTML/CSS 前端卡时让路
        return messages.any { msg ->
            msg.role == MessageRole.ASSISTANT && msg.parts.any { p ->
                p is UIMessagePart.Text && TavernNativeHudParser.containsOutsideCode(p.text, HTML_CARD_REGEX)
            }
        }
    }

    private fun isTavernRoleplayConversation(ctx: TransformerContext): Boolean {
        val assistant = ctx.assistant
        // 绑定代码工作区的编程助手绝不注入角色扮演状态栏指令
        if (assistant.workspaceId != null) return false
        if (ctx.settings.huadengSettings.enableTavernMode) return true
        if (assistant.tavernData != null) return true
        if (assistant.lorebookIds.isNotEmpty() || ctx.conversationLorebookIds.isNotEmpty()) return true
        // 自建角色卡（具备开场白）
        if (assistant.presetMessages.any { it.role == MessageRole.ASSISTANT }) {
            return true
        }
        return false
    }

    override suspend fun transform(
        ctx: TransformerContext,
        messages: List<UIMessage>,
    ): List<UIMessage> {
        val display = ctx.settings.displaySetting
        if (!display.enableNativeTavernHud) return messages

        // 非酒馆角色扮演会话（尤其是绑定代码工作区的编程助手）直接放行，既不清理也不注入
        if (!isTavernRoleplayConversation(ctx)) return messages

        // 若该助手/正则/历史已使用独立 HTML/CSS 前端卡，不强行覆盖它的专用格式协议
        if (hasHtmlFrontendCard(ctx, messages)) return messages

        // 1. 清理历史早于最近 2 条助手消息的 <status> 块（跳过代码块，保留 <scene>）
        val assistantIndices = messages.indices.filter { messages[it].role == MessageRole.ASSISTANT }
        val pruneBefore = if (assistantIndices.size > KEEP_RECENT_ASSISTANT_STATUS) {
            assistantIndices[assistantIndices.size - KEEP_RECENT_ASSISTANT_STATUS]
        } else {
            -1
        }
        val pruned = if (pruneBefore > 0) {
            messages.mapIndexed { idx, msg ->
                if (idx < pruneBefore && msg.role == MessageRole.ASSISTANT) {
                    val newParts = msg.parts.map { part ->
                        if (part is UIMessagePart.Text) {
                            val stripped = TavernNativeHudParser.stripStatusBlocks(part.text)
                            if (stripped != part.text) part.copy(text = stripped) else part
                        } else {
                            part
                        }
                    }
                    if (newParts != msg.parts) msg.copy(parts = newParts) else msg
                } else {
                    msg
                }
            }
        } else {
            messages
        }

        if (!display.autoInjectNativeTavernHudPrompt) return pruned

        // 2. 在最后一条非注入用户消息之前（depth=1 黄金位置）注入格式指令，确保长对话也稳定遵守
        val rawPrompt = display.nativeTavernHudCustomPrompt.ifBlank { DEFAULT_NATIVE_TAVERN_HUD_PROMPT }
        val promptText = if (
            rawPrompt.startsWith("[Native Tavern HUD Format]") ||
            rawPrompt.startsWith("[Native Tavern HUD Format - ")
        ) {
            rawPrompt
        } else {
            "[Native Tavern HUD Format]\n$rawPrompt"
        }
        val injectionMsg = UIMessage(
            role = MessageRole.SYSTEM,
            parts = listOf(UIMessagePart.Text(promptText)),
        )
        val lastUserIdx = pruned.indexOfLast { it.role == MessageRole.USER && !it.isInjectedBlock() }
        return if (lastUserIdx >= 0) {
            pruned.toMutableList().apply { add(lastUserIdx, injectionMsg) }
        } else {
            pruned + injectionMsg
        }
    }
}
