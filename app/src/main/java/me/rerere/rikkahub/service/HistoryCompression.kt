package me.rerere.rikkahub.service

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import me.rerere.rikkahub.data.ai.context.DEFAULT_ROLLING_CONTEXT_THRESHOLD_TOKENS
import me.rerere.rikkahub.data.ai.context.effectiveRollingContextThreshold
import me.rerere.rikkahub.data.ai.context.estimateTextTokens
import me.rerere.rikkahub.data.ai.context.splitTextForTokenBudget
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.MessageNode
import me.rerere.rikkahub.data.model.replacePrefixWithSummaries
import java.time.Instant
import kotlin.uuid.Uuid

/** Called inside the same write transaction as the prefix replacement. */
internal suspend fun Conversation.prepareCompressionBackup(
    label: String?,
    replacedPrefix: IntRange,
    validateSession: () -> Unit,
    persistAndReload: suspend (Conversation) -> Conversation?,
): Conversation? {
    check(!messageLoadIncomplete && messageNodes.isNotEmpty())
    validateSession()
    if (label == null) return null
    val now = Instant.now()
    val backup = copy(
        id = Uuid.random(),
        title = "[$label] $title".trimEnd(),
        createAt = now,
        updateAt = now,
        isPinned = false,
        newConversation = false,
        messageNodes = messageNodes.mapIndexed { index, node ->
            node.copy(id = Uuid.random(), isFavorite = index in replacedPrefix && node.isFavorite)
        },
    )
    val saved = persistAndReload(backup)
    check(
        saved != null && saved.matchesCompressionSource(backup) &&
            saved.title == backup.title && saved.folderId == backup.folderId &&
            saved.customSystemPrompt == backup.customSystemPrompt
    ) { "Incomplete compression backup" }
    validateSession()
    return saved
}

/** Older versions stored each independent chunk as a separate, consecutive checkpoint. */
internal fun List<MessageNode>.compressionRange(keepRecent: Int): IntRange? {
    val end = size - keepRecent.coerceAtLeast(0)
    val last = indexOfLast { it.currentMessage.isContextCheckpoint }
    // Insertions can precede an older checkpoint. Summarize every row we will remove.
    if (end <= last || end <= 0 || (end == 1 && last == 0)) return null
    return 0 until end
}

internal fun Conversation.matchesCompressionSource(source: Conversation, storedCount: Int = messageNodes.size): Boolean =
    !messageLoadIncomplete && !source.messageLoadIncomplete &&
        id == source.id && assistantId == source.assistantId && storedCount == source.messageNodes.size &&
        messageNodes == source.messageNodes

internal fun Conversation.withCompressionCheckpoint(range: IntRange, summary: String): Conversation {
    require(range.first == 0 && !range.isEmpty())
    require(summary.isNotBlank())
    return checkNotNull(replacePrefixWithSummaries(messageNodes[range.last].id, listOf(summary)))
        .copy(chatSuggestions = emptyList())
}

internal suspend fun summarizeHistory(
    nodes: List<MessageNode>,
    window: Int?,
    targetTokens: Int,
    prompt: (String, Int) -> String,
    generate: suspend (String) -> String,
): String {
    require(targetTokens > 0 && nodes.isNotEmpty())
    val messages = nodes.map { it.currentMessage }
    // Repair a legacy run locally when there is no new history to summarize.
    if (messages.all { it.isContextCheckpoint }) return messages.joinToString("\n\n") { it.toText() }

    val threshold = effectiveRollingContextThreshold(DEFAULT_ROLLING_CONTEXT_THRESHOLD_TOKENS, window, targetTokens)
    val limit = minOf(threshold, window?.let { it - targetTokens } ?: threshold)
    val overhead = estimateTextTokens(prompt("", targetTokens))
    val budget = limit - overhead
    require(budget > 0) { "Compression instructions or output target exceed the model context window" }
    val text = messages.joinToString("\n\n") { it.summaryAsText() }
    require(estimateTextTokens(text) <= 32L * budget) { "Too many compression requests; keep more recent messages" }
    val chunks = splitTextForTokenBudget(text, budget).filterNot { it.isBlank() }
    // Bound billing before sending the first request. Never truncate the source to fit.
    require(chunks.size in 1..32) { "Too many compression requests; keep more recent messages" }
    val perChunk = (targetTokens / chunks.size).coerceAtLeast(1)
    val prompts = chunks.map { prompt(it, perChunk) }
    require(prompts.all { estimateTextTokens(it) <= limit }) { "Compression prompt exceeds the input budget" }
    val summaries = prompts.map { request ->
        currentCoroutineContext().ensureActive()
        generate(request).trim().also { check(it.isNotBlank()) { "Failed to generate compressed summary" } }
    }
    return summaries.joinToString("\n\n")
}
