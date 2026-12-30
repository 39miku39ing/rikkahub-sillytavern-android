package me.rerere.rikkahub.data.model

import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.getAssistantById
import kotlin.uuid.Uuid

/** 参与扫描的来源。绑定数量与本轮关键词命中的条目数无关。 */
internal data class PromptSelection(
    val modes: List<PromptInjection.ModeInjection>,
    val books: List<Lorebook>,
    val embeddedBook: TavernEmbeddedBook?,
)

// 旧备份没有来源 ID。isCharacterBook 只说明书来自某张卡，不能单凭绑定认定它替代了当前卡。
internal fun TavernEmbeddedBook.matchesMaterialization(book: Lorebook, assistants: List<Assistant>): Boolean {
    if (!book.isCharacterBook || entries.isEmpty()) return false
    if (assistants.any { it.tavernData?.embeddedBookMaterialized == true && book.id in it.lorebookIds }) {
        return false
    }
    // 清空的旧书已无可验证来源；同名（尤其是默认空名）不能永久隐藏原卡。
    if (book.entries.isEmpty()) return false
    // 导入时条目 UUID 会重新生成，开关也会重置；书名可改，PHI 和深度提示可能追加在末尾。
    val contents = book.entries.mapTo(hashSetOf()) { it.content }
    return entries.any { it.content.isNotBlank() } && entries.all { it.content in contents }
}

internal fun Assistant.selectPrompts(
    modes: List<PromptInjection.ModeInjection>,
    books: List<Lorebook>,
    modeIds: Set<Uuid> = modeInjectionIds,
    bookIds: Set<Uuid> = lorebookIds,
    storedBookIds: Set<Uuid> = lorebookIds,
    assistants: List<Assistant> = emptyList(),
): PromptSelection {
    // 物化书即使被禁用、清空或在会话中取消绑定，也不能恢复卡内旧内容。
    val embedded = tavernData?.embeddedBook?.takeUnless { original ->
        tavernData.embeddedBookMaterialized ||
            books.any { (it.id in storedBookIds || it.id in bookIds) && original.matchesMaterialization(it, assistants) }
    }
    return PromptSelection(
        modes = modes.filter { it.enabled && it.id in modeIds },
        books = books.filter { it.enabled && it.id in bookIds },
        embeddedBook = embedded,
    )
}

internal fun Settings.selectPrompts(
    assistant: Assistant,
    conversationModeIds: Set<Uuid>? = null,
    conversationBookIds: Set<Uuid>? = null,
): PromptSelection {
    val byConversation = huadengSettings.enableConversationPromptBinding &&
        conversationModeIds != null && conversationBookIds != null
    // getAssistantOf 可能已经用会话绑定覆盖了角色本身的绑定。
    return assistant.selectPrompts(
        modes = modeInjections,
        books = lorebooks,
        modeIds = if (byConversation) conversationModeIds else assistant.modeInjectionIds,
        bookIds = if (byConversation) conversationBookIds else assistant.lorebookIds,
        storedBookIds = if (byConversation) getAssistantById(assistant.id)?.lorebookIds ?: assistant.lorebookIds
        else assistant.lorebookIds,
        assistants = assistants,
    )
}

internal data class ExtensionCounts(val quickMessages: Int, val modes: Int, val books: Int, val skills: Int) {
    val total: Int get() = quickMessages + modes + books + skills
}

internal fun PromptSelection.countExtensions(
    assistant: Assistant,
    quickMessages: List<QuickMessage>,
    skillNames: Set<String>,
) = ExtensionCounts(
    quickMessages = quickMessages.count { it.id in assistant.quickMessageIds },
    modes = modes.size,
    books = books.size + if (embeddedBook?.entries?.any { !it.disable } == true) 1 else 0,
    skills = assistant.enabledSkills.count { it in skillNames },
)
