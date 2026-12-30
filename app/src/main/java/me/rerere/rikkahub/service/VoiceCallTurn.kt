package me.rerere.rikkahub.service

import kotlin.uuid.Uuid

/** One call submission. A StateFlow replay can arrive before the queued user message. */
internal class VoiceCallTurn(private val history: Set<Uuid>) {
    private var userId: Uuid? = null
    private val spoken = mutableMapOf<Uuid, Int>()

    fun acceptsUser(id: Uuid?): Boolean {
        if (id == null || id in history) return false
        if (userId == null) userId = id
        return userId == id
    }

    fun sentences(id: Uuid, text: String, finished: Boolean): List<String> {
        if (userId == null || id in history) return emptyList()
        var offset = spoken[id] ?: 0
        val result = mutableListOf<String>()
        for (i in offset until text.length) {
            if (text[i] in "。？！.?!\n" || (finished && i == text.lastIndex)) {
                text.substring(offset, i + 1).trim().takeIf { it.isNotEmpty() }?.let(result::add)
                offset = i + 1
            }
        }
        spoken[id] = offset
        return result
    }
}

/** Providers publish the whole recording. Only the call consumes a prefix between turns. */
internal class CallTranscript {
    private var consumed = ""

    fun consume(snapshot: String) { consumed = snapshot }

    fun pending(snapshot: String): String {
        if (consumed.isEmpty()) return snapshot.trimStart()
        if (snapshot.startsWith(consumed)) return snapshot.substring(consumed.length).trimStart()
        // 部分流式 ASR 在定稿时会给已消费前缀补标点或改大小写，按字母数字序列对齐避免重放整段通话记录。
        val consumedNorm = consumed.filter(Char::isLetterOrDigit).lowercase()
        if (consumedNorm.isNotEmpty()) {
            var matched = 0
            for (i in snapshot.indices) {
                val ch = snapshot[i]
                if (!ch.isLetterOrDigit()) continue
                if (ch.lowercaseChar() != consumedNorm[matched]) break
                matched++
                if (matched == consumedNorm.length) {
                    var cut = i + 1
                    while (cut < snapshot.length && !snapshot[cut].isLetterOrDigit()) cut++
                    return snapshot.substring(cut).trimStart()
                }
            }
        }
        return snapshot.trimStart()
    }
}
