package me.rerere.rikkahub.ui.components.message

import me.rerere.ai.core.MessageRole
import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.ui.components.richtext.decodeEscapedCardHtml
import me.rerere.rikkahub.ui.components.richtext.hasCompleteCardSource

internal fun DisplaySetting.shouldSplitAssistantBubble(role: MessageRole, hasBubble: Boolean): Boolean =
    splitAssistantBubble && showAssistantBubble && hasBubble && role == MessageRole.ASSISTANT

private val blankLines = Regex("""\r?\n(?:[ \t]*\r?\n)++""")
private val markupStart = Regex("""(?:<|&lt;)(?!/?ooc\b)[!/?a-zA-Z]""", RegexOption.IGNORE_CASE)
private val htmlFence = Regex("""[ \t]*(?:`{3,}|~{3,})[ \t]*html\b""", RegexOption.IGNORE_CASE)
private val listStart = Regex("""(?m)^ {0,3}(?:[-+*]|\d{1,9}[.)])[ \t]+""")

private fun String.indentWidth(start: Int, column: Int = 0): Int {
    var width = column
    for (i in start until length) {
        when (this[i]) {
            ' ' -> width++
            '\t' -> width += 4 - width % 4
            else -> break
        }
    }
    return width - column
}

/**
 * 只切显示文本。空行后有正文才产生下一段；最后一段随流式输出继续增长。
 * 同一原文块里的 HTML 共用一个 MarkdownBlock，保留面板序号、整段转义判断和闭合检查。
 * 生成中不解析 DOM，也不尝试把未闭合的 HTML 或代码补齐。
 */
internal fun splitAssistantParagraphs(source: String, streaming: Boolean): List<String> {
    if (source.isBlank()) return emptyList()
    if (!blankLines.containsMatchIn(source)) return listOf(source)

    val code = if ('`' in source || "~~~" in source) {
        TavernNativeHudParser.computeMarkdownCodeRanges(source)
    } else emptyList()
    val math = if ("$$" in source) displayMathRanges(source, code) else emptyList()
    val markup = protectedMarkup(source, code, math, streaming)

    val result = mutableListOf<String>()
    var start = 0
    var codeIndex = 0
    var mathIndex = 0
    fun protectedAt(offset: Int): Boolean {
        while (codeIndex < code.size && code[codeIndex].last < offset) codeIndex++
        while (mathIndex < math.size && math[mathIndex].last < offset) mathIndex++
        return (codeIndex < code.size && offset in code[codeIndex]) ||
            (mathIndex < math.size && offset in math[mathIndex]) || (markup != null && offset in markup)
    }

    var listIndent = 0
    var listMarker: Char? = null
    val markers = listStart.findAll(source).iterator()
    var marker = if (markers.hasNext()) markers.next() else null
    for (separator in blankLines.findAll(source)) {
        // Advance the same range cursors in source order. Examples inside protected blocks
        // must not turn the next indented paragraph into a list continuation.
        while (marker != null && marker.range.first < separator.range.first) {
            val pos = marker.range.first
            if (!protectedAt(pos) && (listIndent == 0 || source.indentWidth(pos) < listIndent)) {
                val prefix = marker.value.trimEnd()
                listMarker = prefix.last()
                val padding = source.indentWidth(pos + prefix.length, prefix.length)
                listIndent = prefix.length + if (padding in 1..4) padding else 1
            }
            marker = if (markers.hasNext()) markers.next() else null
        }
        // 围栏的结束行可能包含换行符，取其下一行起点判断是否还在代码中。
        val blank = source.indexOf('\n', separator.range.first) + 1
        if (protectedAt(blank)) continue

        val end = separator.range.first
        val next = separator.range.last + 1
        if (listIndent > 0) {
            if (source.indentWidth(next) >= listIndent) continue
            if (marker?.range?.first == next && marker.value.trimEnd().last() == listMarker) continue
            listIndent = 0
        }
        if (source.isIndentedAt(next) && source.isIndentedAt(source.lastIndexOf('\n', end - 1) + 1)) continue
        val paragraph = source.substring(start, end)
        if (paragraph.isNotBlank()) result += paragraph
        start = next
    }
    val tail = source.substring(start)
    if (tail.isNotBlank()) result += tail
    return result
}

private fun displayMathRanges(source: String, code: List<IntRange>): List<IntRange> = buildList {
    var open = -1
    var i = 0
    var codeIndex = 0
    while (i < source.lastIndex) {
        while (codeIndex < code.size && code[codeIndex].last < i) codeIndex++
        when {
            codeIndex < code.size && i in code[codeIndex] -> i = code[codeIndex].last + 1
            source[i] == '\\' -> i += 2
            source.startsWith("$$", i) -> {
                if (open < 0) open = i else {
                    add(open..i + 1)
                    open = -1
                }
                i += 2
            }
            else -> i++
        }
    }
    if (open >= 0) add(open until source.length)
}

private fun protectedMarkup(source: String, code: List<IntRange>, math: List<IntRange>, streaming: Boolean): IntRange? {
    if ('<' !in source && "&lt;" !in source) return null
    // Mask examples for both tag detection and closure checking, keeping offsets and line breaks intact.
    val ignored = code.filterNot { htmlFence.matchesAt(source, it.first) } + math
    val visible = if (ignored.isEmpty()) source else StringBuilder(source).apply {
        for (range in ignored) for (i in range) if (this[i] != '\n' && this[i] != '\r') set(i, ' ')
    }.toString()
    val tag = markupStart.find(visible)?.range?.first ?: return null
    // 前置散文会让 HTML 解析器忽略真正的 <html> 文档壳；围栏则必须从开头一起校验。
    val start = code.firstOrNull { tag in it }?.first ?: tag
    if (streaming) return start until source.length
    val end = maxOf(visible.lastIndexOf('>'), visible.lastIndexOf("&gt;"))
    if (end < start || !blankLines.containsMatchIn(source.substring(end))) return start until source.length
    val html = decodeEscapedCardHtml(visible.substring(start))
    return if (hasCompleteCardSource(html)) start..end else start until source.length
}

private fun String.isIndentedAt(index: Int) = startsWith("    ", index) || getOrNull(index) == '\t'

// 场景头和状态栏各属于原文块一次，空正文的 HUD 也要显示。
internal fun ParsedTavernHudMessage.paragraphs(streaming: Boolean): List<ParsedTavernHudMessage> {
    val paragraphs = splitAssistantParagraphs(bodyMarkdown, streaming)
    if (paragraphs.isEmpty()) return if (scene != null || status != null) listOf(this) else emptyList()
    return paragraphs.mapIndexed { index, markdown ->
        copy(
            scene = scene.takeIf { index == 0 },
            bodyMarkdown = markdown,
            status = status.takeIf { index == paragraphs.lastIndex },
        )
    }
}

internal data class BubblePart(val block: MessagePartBlock, val paragraph: ParsedTavernHudMessage? = null)

/** 保持原块和索引。思考、工具、附件随相邻正文展示，不独立生成空的头卡或尾卡。 */
internal fun groupMessageBubbles(
    blocks: List<MessagePartBlock>,
    textByIndex: Map<Int, List<ParsedTavernHudMessage>>,
    split: Boolean,
): List<List<BubblePart>> {
    val bubbles = mutableListOf<List<BubblePart>>()
    var current = mutableListOf<BubblePart>()
    var hasParagraph = false
    for (block in blocks) {
        val paragraphs = (block as? MessagePartBlock.ContentBlock)?.let { textByIndex[it.index] }
        if (paragraphs == null) {
            current += BubblePart(block)
            continue
        }
        for (paragraph in paragraphs) {
            if (split && hasParagraph) {
                bubbles += current
                current = mutableListOf()
            }
            current += BubblePart(block, paragraph)
            hasParagraph = true
        }
    }
    // 即使没有正文，消息级的生成提示、引用和操作仍需挂载一次。
    bubbles += current
    return bubbles
}
