package me.rerere.rikkahub.ui.pages.chat

// 一行预览只高亮可显示的片段。否则长文本里每个命中都会创建一个 Span。
internal fun chatSearchSnippet(text: String, query: String): String {
    val start = if (query.isBlank()) 0 else text.indexOf(query, ignoreCase = true).coerceAtLeast(0)
    var end = start + minOf(300, text.length - start)
    if (end < text.length && text[end].isLowSurrogate() && text[end - 1].isHighSurrogate()) end--
    val snippet = text.substring(start, end)
    return if (start > 0) "...$snippet" else snippet
}
