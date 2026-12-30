package me.rerere.rikkahub.ui.components.message

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowDown01
import me.rerere.hugeicons.stroke.Clock02
import me.rerere.hugeicons.stroke.MapPin
import me.rerere.rikkahub.ui.theme.LocalDarkMode

@Immutable
data class TavernSceneInfo(
    val time: String = "",
    val location: String = "",
    val weather: String = "",
    val extra: List<Pair<String, String>> = emptyList(),
) {
    val isNotEmpty: Boolean
        get() = time.isNotBlank() || location.isNotBlank() || weather.isNotBlank() || extra.isNotEmpty()
}

@Immutable
data class TavernStatusInfo(
    val mood: String = "",
    val outfit: String = "",
    val action: String = "",
    val affinityRaw: String = "",
    val affinityProgress: Float? = null,
    val mind: String = "",
    val extra: List<Pair<String, String>> = emptyList(),
    val isStreamingIncomplete: Boolean = false,
) {
    val isNotEmpty: Boolean
        get() = mood.isNotBlank() ||
            outfit.isNotBlank() ||
            action.isNotBlank() ||
            affinityRaw.isNotBlank() ||
            mind.isNotBlank() ||
            extra.isNotEmpty()
}

@Immutable
data class ParsedTavernHudMessage(
    val scene: TavernSceneInfo?,
    val bodyMarkdown: String,
    val status: TavernStatusInfo?,
)

/**
 * 原生液态玻璃酒馆分层标签解析器：
 * - 零 WebView 开销、兼容流式输出（未闭合标签实时隐藏源码并平滑渲染）
 * - 兼容原生 `<scene>` / `<status>` 以及社区常见 `<status_bar>` / `<hud>` / `<状态栏>` / `<mind>` / `<心理>` 标签
 * - 遇到完整 HTML 前端卡（<!doctype / <style / <script）自动让路，不抢占原有前端卡渲染
 */
object TavernNativeHudParser {
    private val HTML_CARD_GUARD = Regex("""<!doctype\s+html|<html\b|<style\b|<script\b""", RegexOption.IGNORE_CASE)
    private val QUICK_TRIGGER = Regex(
        """<\s*(scene|status|status_bar|hud|状态栏|场景|mind|inner|inner_thought|心理|心理活动)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val HTML_TAG_STRIP_REGEX = Regex("""</?[^>]+>""")
    private val HORIZONTAL_WS_REGEX = Regex("""[ \t]+""")

    private val SCENE_CLOSED = Regex(
        """<\s*(scene|场景)\b[^>]*>([\s\S]*?)<\s*/\s*\1\s*>""",
        RegexOption.IGNORE_CASE,
    )
    private val SCENE_OPEN_LINE_START = Regex(
        """(?:^|\n)[ \t]*<\s*(scene|场景)\b[^>]*>""",
        RegexOption.IGNORE_CASE,
    )

    private val STATUS_CLOSED = Regex(
        """<\s*(status|status_bar|hud|状态栏)\b[^>]*>([\s\S]*?)<\s*/\s*\1\s*>""",
        RegexOption.IGNORE_CASE,
    )
    private val STATUS_OPEN_LINE_START = Regex(
        """(?:^|\n)[ \t]*<\s*(status|status_bar|hud|状态栏)\b[^>]*>""",
        RegexOption.IGNORE_CASE,
    )

    private val STANDALONE_MIND_CLOSED = Regex(
        """<\s*(mind|inner|inner_thought|心理|心理活动)\b[^>]*>([\s\S]*?)<\s*/\s*\1\s*>""",
        RegexOption.IGNORE_CASE,
    )

    private val SUB_TAG_CLOSED = Regex(
        """<\s*([a-zA-Z0-9_\u4e00-\u9fa5]+)\b[^>]*>([\s\S]*?)<\s*/\s*\1\s*>""",
        RegexOption.IGNORE_CASE,
    )
    private val SUB_TAG_UNCLOSED = Regex(
        """<\s*([a-zA-Z0-9_\u4e00-\u9fa5]+)\b[^>]*>([^<]*)$""",
        RegexOption.IGNORE_CASE,
    )
    private val AFFINITY_NUM = Regex("""(-?\d+(?:\.\d+)?)\s*(?:/\s*(\d+(?:\.\d+)?)|%)?""")

    /**
     * 扫描 Markdown 代码区间（fenced code blocks ``` / ~~~ 与行内代码 `...`），
     * 返回有序、互不重叠的闭区间索引列表。
     * 行内反引号使用逆序 HashMap 建立同长度下一个 run 索引，整体严格 O(N)，避免密集未闭合反引号退化为 O(N²)。
     */
    internal fun computeMarkdownCodeRanges(text: String): List<IntRange> {
        val len = text.length
        if (len == 0) return emptyList()
        val fencedRanges = mutableListOf<IntRange>()
        // 非围栏段落中的反引号 run：记录 (start, tickLen, segmentId)，确保行内代码不跨围栏块边界配对
        val runStarts = IntArray(len.coerceAtMost(64))
        var runStartsArr = runStarts
        var runLensArr = IntArray(runStarts.size)
        var runSegsArr = IntArray(runStarts.size)
        var runCount = 0

        fun addRun(start: Int, tickLen: Int, segId: Int) {
            if (runCount == runStartsArr.size) {
                val newCap = runStartsArr.size * 2
                runStartsArr = runStartsArr.copyOf(newCap)
                runLensArr = runLensArr.copyOf(newCap)
                runSegsArr = runSegsArr.copyOf(newCap)
            }
            runStartsArr[runCount] = start
            runLensArr[runCount] = tickLen
            runSegsArr[runCount] = segId
            runCount++
        }

        var i = 0
        var atLineStart = true
        var segmentId = 0

        while (i < len) {
            if (atLineStart) {
                val lineStart = i
                var j = i
                while (j < len && (text[j] == ' ' || text[j] == '\t')) j++
                if (j < len && (text[j] == '`' || text[j] == '~')) {
                    val fenceChar = text[j]
                    var fenceLen = 0
                    while (j + fenceLen < len && text[j + fenceLen] == fenceChar) fenceLen++
                    if (fenceLen >= 3) {
                        var lineEnd = j + fenceLen
                        var infoHasBacktick = false
                        while (lineEnd < len && text[lineEnd] != '\n') {
                            if (fenceChar == '`' && text[lineEnd] == '`') infoHasBacktick = true
                            lineEnd++
                        }
                        if (!infoHasBacktick) {
                            var cur = if (lineEnd < len) lineEnd + 1 else len
                            var blockEnd = len
                            while (cur < len) {
                                var k = cur
                                while (k < len && (text[k] == ' ' || text[k] == '\t')) k++
                                var closeLen = 0
                                while (k + closeLen < len && text[k + closeLen] == fenceChar) closeLen++
                                var nextNl = k + closeLen
                                var onlySpacesAfter = true
                                while (nextNl < len && text[nextNl] != '\n') {
                                    if (text[nextNl] != ' ' && text[nextNl] != '\t' && text[nextNl] != '\r') {
                                        onlySpacesAfter = false
                                    }
                                    nextNl++
                                }
                                if (closeLen >= fenceLen && onlySpacesAfter) {
                                    blockEnd = if (nextNl < len) nextNl + 1 else len
                                    break
                                }
                                cur = if (nextNl < len) nextNl + 1 else len
                            }
                            if (blockEnd > lineStart) {
                                fencedRanges.add(lineStart until blockEnd)
                                segmentId++
                            }
                            i = blockEnd
                            atLineStart = true
                            continue
                        }
                    }
                }
            }

            val ch = text[i]
            if (ch == '`') {
                var tickLen = 0
                while (i + tickLen < len && text[i + tickLen] == '`') tickLen++
                addRun(i, tickLen, segmentId)
                i += tickLen
                atLineStart = false
            } else {
                atLineStart = (ch == '\n')
                i++
            }
        }

        if (runCount < 2) return fencedRanges

        // 逆序为每个反引号 run 建立“同段落内下一个等长 run”的索引（O(N)）
        val nextSame = IntArray(runCount) { -1 }
        val lastByLen = HashMap<Int, Int>()
        var lastSeg = runSegsArr[runCount - 1]
        for (idx in runCount - 1 downTo 0) {
            val seg = runSegsArr[idx]
            if (seg != lastSeg) {
                lastByLen.clear()
                lastSeg = seg
            }
            val tickLen = runLensArr[idx]
            lastByLen[tickLen]?.let { nextSame[idx] = it }
            lastByLen[tickLen] = idx
        }

        val inlineRanges = mutableListOf<IntRange>()
        var rIdx = 0
        while (rIdx < runCount) {
            val closeIdx = nextSame[rIdx]
            if (closeIdx > rIdx) {
                val start = runStartsArr[rIdx]
                val endExclusive = runStartsArr[closeIdx] + runLensArr[closeIdx]
                inlineRanges.add(start until endExclusive)
                rIdx = closeIdx + 1
            } else {
                rIdx++
            }
        }

        if (inlineRanges.isEmpty()) return fencedRanges
        if (fencedRanges.isEmpty()) return inlineRanges

        // 归并两个已按起点升序排列的互不重叠列表（O(N)）
        val merged = ArrayList<IntRange>(fencedRanges.size + inlineRanges.size)
        var fi = 0
        var ii = 0
        while (fi < fencedRanges.size && ii < inlineRanges.size) {
            if (fencedRanges[fi].first <= inlineRanges[ii].first) {
                merged.add(fencedRanges[fi++])
            } else {
                merged.add(inlineRanges[ii++])
            }
        }
        while (fi < fencedRanges.size) merged.add(fencedRanges[fi++])
        while (ii < inlineRanges.size) merged.add(inlineRanges[ii++])
        return merged
    }

    /**
     * 等长遮罩代码区间：保留 `\n` 与 `\r` 维持行首边界与 UTF-16 索引 1:1 对齐，
     * 将代码区内其余字符替换为 `\u0000`，让全部 HUD 标签匹配天然跳过代码区且不跨代码区错误配对。
     */
    private fun maskCodeRanges(raw: String, codeRanges: List<IntRange>): String {
        if (codeRanges.isEmpty()) return raw
        val chars = raw.toCharArray()
        val lastIdx = chars.lastIndex
        for (range in codeRanges) {
            val start = range.first.coerceAtLeast(0)
            val end = range.last.coerceAtMost(lastIdx)
            for (idx in start..end) {
                val c = chars[idx]
                if (c != '\n' && c != '\r') {
                    chars[idx] = '\u0000'
                }
            }
        }
        return chars.concatToString()
    }

    private fun IntRange.overlapsAny(ranges: List<IntRange>): Boolean =
        ranges.any { this.first <= it.last && it.first <= this.last }

    /** 判断正则是否在非 Markdown 代码区段内命中。 */
    internal fun containsOutsideCode(text: String, regex: Regex): Boolean {
        if (text.isBlank()) return false
        val codeRanges = computeMarkdownCodeRanges(text)
        val masked = maskCodeRanges(text, codeRanges)
        return regex.containsMatchIn(masked)
    }

    /**
     * 移除指定区间并仅在删除接缝处折叠多余连续空行（绝不触碰保留的 Markdown 代码块内部空行与开头缩进）。
     */
    private fun removeRangesPreservingCodeWhitespace(text: String, ranges: List<IntRange>): String {
        if (ranges.isEmpty()) return text
        val sorted = ranges.sortedBy { it.first }
        // 先合并重叠或紧邻区间
        val merged = mutableListOf<IntRange>()
        for (r in sorted) {
            if (merged.isEmpty()) {
                merged.add(r)
            } else {
                val prev = merged.last()
                if (r.first <= prev.last + 1) {
                    merged[merged.lastIndex] = prev.first..maxOf(prev.last, r.last)
                } else {
                    merged.add(r)
                }
            }
        }

        val sb = StringBuilder(text.length)
        var cursor = 0
        for (r in merged) {
            if (r.first > cursor) {
                sb.append(text, cursor, r.first)
            }
            var nextCursor = (r.last + 1).coerceAtMost(text.length)
            // 仅在删除块接缝处避免产生 3 个以上连续换行（保留代码区内部原文）
            var trailingNls = 0
            var checkIdx = sb.length - 1
            while (checkIdx >= 0 && (sb[checkIdx] == '\n' || sb[checkIdx] == '\r')) {
                if (sb[checkIdx] == '\n') trailingNls++
                checkIdx--
            }
            while (nextCursor < text.length && (text[nextCursor] == '\n' || text[nextCursor] == '\r')) {
                val ch = text[nextCursor]
                if (ch == '\n') {
                    if (trailingNls >= 2) {
                        nextCursor++
                        continue
                    }
                    trailingNls++
                } else if (trailingNls >= 2) {
                    nextCursor++
                    continue
                }
                sb.append(ch)
                nextCursor++
            }
            cursor = nextCursor
        }
        if (cursor < text.length) {
            sb.append(text, cursor, text.length)
        }
        return sb.toString().trim('\r', '\n')
    }

    private fun mergeScene(acc: TavernSceneInfo?, next: TavernSceneInfo): TavernSceneInfo {
        if (acc == null) return next
        return TavernSceneInfo(
            time = next.time.ifBlank { acc.time },
            location = next.location.ifBlank { acc.location },
            weather = next.weather.ifBlank { acc.weather },
            extra = acc.extra + next.extra,
        )
    }

    private fun mergeStatus(acc: TavernStatusInfo?, next: TavernStatusInfo): TavernStatusInfo {
        if (acc == null) return next
        return TavernStatusInfo(
            mood = next.mood.ifBlank { acc.mood },
            outfit = next.outfit.ifBlank { acc.outfit },
            action = next.action.ifBlank { acc.action },
            affinityRaw = next.affinityRaw.ifBlank { acc.affinityRaw },
            affinityProgress = next.affinityProgress ?: acc.affinityProgress,
            mind = next.mind.ifBlank { acc.mind },
            extra = acc.extra + next.extra,
            isStreamingIncomplete = acc.isStreamingIncomplete || next.isStreamingIncomplete,
        )
    }

    fun parse(raw: String, isStreaming: Boolean = false): ParsedTavernHudMessage? {
        if (raw.isBlank()) return null
        if (!QUICK_TRIGGER.containsMatchIn(raw)) return null
        val codeRanges = computeMarkdownCodeRanges(raw)
        val masked = maskCodeRanges(raw, codeRanges)
        if (HTML_CARD_GUARD.containsMatchIn(masked)) return null

        val rangesToRemove = mutableListOf<IntRange>()
        var scene: TavernSceneInfo? = null
        var status: TavernStatusInfo? = null

        // 所有标签匹配在等长遮罩文本 masked 上执行（天然跳过代码块与行内反引号伪标签），
        // 内容提取统一按匹配索引从原文 raw 切片，完整保留块内行内代码（如 `MK-II`）
        // 1. 提取全部已闭合 <scene>...</scene>
        SCENE_CLOSED.findAll(masked).forEach { m ->
            if (!m.range.overlapsAny(rangesToRemove)) {
                val bodyRange = m.groups[2]?.range
                val rawBody = if (bodyRange != null && !bodyRange.isEmpty()) {
                    raw.substring(bodyRange.first, bodyRange.last + 1)
                } else ""
                scene = mergeScene(scene, parseSceneBlock(rawBody))
                rangesToRemove.add(m.range)
            }
        }

        // 2. 提取全部已闭合 <status>/<status_bar>/<hud>/<状态栏>
        STATUS_CLOSED.findAll(masked).forEach { m ->
            if (!m.range.overlapsAny(rangesToRemove)) {
                val bodyRange = m.groups[2]?.range
                val rawBody = if (bodyRange != null && !bodyRange.isEmpty()) {
                    raw.substring(bodyRange.first, bodyRange.last + 1)
                } else ""
                status = mergeStatus(status, parseStatusBlock(rawBody, incomplete = false))
                rangesToRemove.add(m.range)
            }
        }

        // 3. 流式输出期间先处理行首未闭合的 <scene> / <status>（必须在独立 <mind> 之前，
        //    否则 <status> 内部已闭合的 <mind>...</mind> 会先被移除并导致整块未闭合 <status> 被跳过）；
        //    未闭合 <scene> 若后续出现非代码区 <status>，则止步于 <status> 之前以免吞掉后续状态块
        if (isStreaming) {
            SCENE_OPEN_LINE_START.findAll(masked).forEach { open ->
                val tagStart = if (masked[open.range.first] == '\n') open.range.first + 1 else open.range.first
                val openTagRange = tagStart..open.range.last
                if (!openTagRange.overlapsAny(rangesToRemove)) {
                    val nextStatusStart = STATUS_OPEN_LINE_START.find(masked, startIndex = open.range.last + 1)?.let { m ->
                        if (masked[m.range.first] == '\n') m.range.first + 1 else m.range.first
                    }
                    val endExclusive = nextStatusStart ?: raw.length
                    if (endExclusive > open.range.last) {
                        val content = raw.substring(open.range.last + 1, endExclusive)
                        scene = mergeScene(scene, parseSceneBlock(content))
                        rangesToRemove.add(tagStart until endExclusive)
                    }
                }
            }
            STATUS_OPEN_LINE_START.findAll(masked).forEach { open ->
                val tagStart = if (masked[open.range.first] == '\n') open.range.first + 1 else open.range.first
                val openTagRange = tagStart..open.range.last
                val tailRange = tagStart..raw.lastIndex
                if (!openTagRange.overlapsAny(rangesToRemove)) {
                    val content = raw.substring(open.range.last + 1)
                    status = mergeStatus(status, parseStatusBlock(content, incomplete = true))
                    rangesToRemove.add(tailRange)
                }
            }
        }

        // 4. 提取全部已闭合独立 <mind>/<inner>/<inner_thought>/<心理>（未包在 <status> 内时）
        STANDALONE_MIND_CLOSED.findAll(masked).forEach { m ->
            if (!m.range.overlapsAny(rangesToRemove)) {
                val bodyRange = m.groups[2]?.range
                val rawBody = if (bodyRange != null && !bodyRange.isEmpty()) {
                    raw.substring(bodyRange.first, bodyRange.last + 1)
                } else ""
                val mindText = cleanValue(rawBody)
                rangesToRemove.add(m.range)
                if (mindText.isNotBlank()) {
                    status = mergeStatus(status, TavernStatusInfo(mind = mindText))
                }
            }
        }

        val validScene = scene?.takeIf { it.isNotEmpty }
        val validStatus = status?.takeIf { it.isNotEmpty || it.isStreamingIncomplete }
        if (validScene == null && validStatus == null) return null

        val cleanedBody = removeRangesPreservingCodeWhitespace(raw, rangesToRemove)

        return ParsedTavernHudMessage(
            scene = validScene,
            bodyMarkdown = cleanedBody,
            status = validStatus,
        )
    }

    /** 发送前清理历史旧楼层非代码区内的 `<status>` / `<mind>` 块，节省 Token 并防止心理活动复读（保留 `<scene>` 维持时空连续性）。 */
    fun stripStatusBlocks(raw: String): String {
        if (raw.isBlank() || !QUICK_TRIGGER.containsMatchIn(raw)) return raw
        val codeRanges = computeMarkdownCodeRanges(raw)
        val masked = maskCodeRanges(raw, codeRanges)
        if (HTML_CARD_GUARD.containsMatchIn(masked)) return raw

        val rangesToRemove = mutableListOf<IntRange>()
        STATUS_CLOSED.findAll(masked).forEach { m ->
            if (!m.range.overlapsAny(rangesToRemove)) {
                rangesToRemove.add(m.range)
            }
        }
        STANDALONE_MIND_CLOSED.findAll(masked).forEach { m ->
            if (!m.range.overlapsAny(rangesToRemove)) {
                rangesToRemove.add(m.range)
            }
        }
        if (rangesToRemove.isEmpty()) return raw

        return removeRangesPreservingCodeWhitespace(raw, rangesToRemove)
    }

    private fun parseSceneBlock(block: String): TavernSceneInfo {
        val pairs = extractPairs(block)
        var time = ""
        var location = ""
        var weather = ""
        val extra = mutableListOf<Pair<String, String>>()

        for ((rawKey, value) in pairs) {
            if (value.isBlank()) continue
            when (rawKey.lowercase()) {
                "time", "date", "datetime", "时间", "日期", "时刻" -> {
                    time = if (time.isBlank()) value else "$time · $value"
                }
                "loc", "location", "place", "地点", "位置", "场景" -> {
                    location = if (location.isBlank()) value else "$location · $value"
                }
                "weather", "天气", "气候" -> {
                    weather = value
                }
                else -> extra += normalizeLabel(rawKey) to value
            }
        }

        // 若未用子标签，也支持单行 `时间 | 地点`
        if (time.isBlank() && location.isBlank() && extra.isEmpty()) {
            val plain = cleanValue(block)
            if (plain.isNotBlank()) {
                val segs = plain.split("|", "｜", "·").map { it.trim() }.filter { it.isNotBlank() }
                if (segs.size >= 2) {
                    time = segs[0]
                    location = segs.drop(1).joinToString(" · ")
                } else {
                    time = plain
                }
            }
        }

        return TavernSceneInfo(
            time = time,
            location = location,
            weather = weather,
            extra = extra,
        )
    }

    private fun parseStatusBlock(block: String, incomplete: Boolean): TavernStatusInfo {
        val pairs = extractPairs(block)
        var mood = ""
        var outfit = ""
        var action = ""
        var affinityRaw = ""
        var mind = ""
        val extra = mutableListOf<Pair<String, String>>()

        for ((rawKey, value) in pairs) {
            if (value.isBlank()) continue
            when (rawKey.lowercase()) {
                "mood", "emotion", "feeling", "情绪", "心情", "神情", "表情" -> mood = value
                "outfit", "clothes", "attire", "衣着", "衣装", "穿着", "服装" -> outfit = value
                "action", "pose", "posture", "state", "动作", "姿态", "状态", "举动" -> action = value
                "affinity", "favor", "fav", "love", "bond", "relation", "relationship", "好感", "好感度", "关系" -> affinityRaw = value
                "mind", "inner", "thought", "inner_thought", "monologue", "心理", "心理活动", "内心", "内心独白", "想法" -> mind = value
                else -> extra += normalizeLabel(rawKey) to value
            }
        }

        if (mood.isBlank() && outfit.isBlank() && action.isBlank() && affinityRaw.isBlank() && mind.isBlank() && extra.isEmpty()) {
            val plain = cleanValue(block)
            if (plain.isNotBlank()) {
                mind = plain
            }
        }

        return TavernStatusInfo(
            mood = mood,
            outfit = outfit,
            action = action,
            affinityRaw = affinityRaw,
            affinityProgress = parseAffinityProgress(affinityRaw),
            mind = mind,
            extra = extra,
            isStreamingIncomplete = incomplete,
        )
    }

    private fun extractPairs(block: String): List<Pair<String, String>> {
        val result = mutableListOf<Pair<String, String>>()
        var remaining = block

        SUB_TAG_CLOSED.findAll(block).forEach { m ->
            val key = m.groupValues[1].trim()
            val value = cleanValue(m.groupValues[2])
            if (key.isNotBlank() && value.isNotBlank()) {
                result += key to value
            }
        }
        remaining = remaining.replace(SUB_TAG_CLOSED, "\n")

        // 流式生成中最后一个未闭合子标签
        val tailMatch = SUB_TAG_UNCLOSED.find(remaining)
        if (tailMatch != null) {
            val key = tailMatch.groupValues[1].trim()
            val value = cleanValue(tailMatch.groupValues[2])
            if (key.isNotBlank() && value.isNotBlank()) {
                result += key to value
            }
            remaining = remaining.removeRange(tailMatch.range)
        }

        // 兜底解析 `键：值` / `Key: Value` 行
        remaining.lineSequence().forEach { rawLine ->
            val line = rawLine.trim().removePrefix("-").removePrefix("•").removePrefix("*").trim()
            if (line.isBlank() || line.startsWith("<")) return@forEach
            val sepIdx = line.indexOfFirst { it == '：' || it == ':' }
            if (sepIdx in 1..12) {
                val key = line.substring(0, sepIdx).trim().trim('*', '`', '[', ']', '【', '】')
                val value = cleanValue(line.substring(sepIdx + 1))
                if (key.isNotBlank() && value.isNotBlank()) {
                    result += key to value
                }
            }
        }
        return result
    }

    private fun parseAffinityProgress(raw: String): Float? {
        if (raw.isBlank()) return null
        val match = AFFINITY_NUM.find(raw) ?: return null
        val num = match.groupValues[1].toFloatOrNull() ?: return null
        val denom = match.groupValues[2].toFloatOrNull() ?: 100f
        if (denom <= 0f) return null
        return (num / denom).coerceIn(0f, 1f)
    }

    private fun cleanValue(v: String): String =
        v.replace(HTML_TAG_STRIP_REGEX, "")
            .replace(HORIZONTAL_WS_REGEX, " ")
            .trim()

    private fun normalizeLabel(key: String): String = when (key.lowercase()) {
        "hp", "health" -> "体力"
        "mp", "energy" -> "精力"
        "item", "items", "inventory" -> "物品"
        "note", "memo" -> "备注"
        else -> key
    }
}

/**
 * 顶部场景信息条（时间 · 天气 · 地点）：
 * Opus 5.5 Round 3：去掉嵌套外框与底色，改为单行清爽 12sp secondaryLabel + 12dp 图标，用 `·` 分隔，消除对白框内第二层盒子。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NativeGlassSceneHeader(
    scene: TavernSceneInfo,
    modifier: Modifier = Modifier,
) {
    val dark = LocalDarkMode.current
    val secondaryLabel = if (dark) Color(0xFFEBEBF5).copy(alpha = 0.58f) else Color(0xFF3C3C43).copy(alpha = 0.58f)
    val dotColor = if (dark) Color(0xFFEBEBF5).copy(alpha = 0.35f) else Color(0xFF3C3C43).copy(alpha = 0.35f)

    val timeDisplay = buildString {
        append(scene.time)
        if (scene.weather.isNotBlank() && !scene.time.contains(scene.weather)) {
            if (isNotEmpty()) append(" · ")
            append(scene.weather)
        }
    }

    FlowRow(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        if (timeDisplay.isNotBlank()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = HugeIcons.Clock02,
                    contentDescription = null,
                    modifier = Modifier.size(12.dp),
                    tint = secondaryLabel,
                )
                Text(
                    text = timeDisplay,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Normal,
                        fontFeatureSettings = "tnum",
                    ),
                    color = secondaryLabel,
                )
            }
        }
        if (timeDisplay.isNotBlank() && scene.location.isNotBlank()) {
            Text(
                text = "·",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp),
                color = dotColor,
            )
        }
        if (scene.location.isNotBlank()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = HugeIcons.MapPin,
                    contentDescription = null,
                    modifier = Modifier.size(12.dp),
                    tint = secondaryLabel,
                )
                Text(
                    text = scene.location,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Normal,
                    ),
                    color = secondaryLabel,
                )
            }
        }
        scene.extra.forEach { (k, v) ->
            Text(
                text = "· $k $v",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                color = secondaryLabel,
            )
        }
    }
}

private val AFFINITY_DISPLAY_NUM_REGEX = Regex("""-?\d+(?:\.\d+)?(?:\s*/\s*\d+(?:\.\d+)?|%)?""")
private val WHITESPACE_REGEX = Regex("""\s+""")

private fun splitAffinityDisplay(raw: String): Pair<String, String?> {
    val trimmed = raw.trim()
    val numMatch = AFFINITY_DISPLAY_NUM_REGEX.find(trimmed)
        ?: return trimmed to null
    val numeric = numMatch.value.replace(WHITESPACE_REGEX, "")
    val rest = trimmed.removeRange(numMatch.range)
        .trim()
        .trim('(', ')', '（', '）', '[', ']', '【', '】', '·', '-', '—', ':', '：', ',', '，')
        .trim()
    return numeric to rest.takeIf { it.isNotBlank() }
}

/**
 * 底部可折叠「角色状态 · 心理」原生液态玻璃抽屉（Opus 5.5 Round 3 减嵌套 + 旗舰字阶重排）：
 * - 去掉外层套壳卡片，仅在正文下方加 0.5dp 分隔线（separator α 0.29）后直接排版，告别“三层套盒”
 * - 仅保留 Inset 属性列表一层 `#787880 α 0.08` 底色块，属性 key 固定 44dp 左对齐 + value 紧跟左侧展开
 * - 好感度：4dp 全圆角系统粉 `#FF2D55 -> #FF6482`（轨道 `#787880 α 0.12`），15sp Semibold 数值，关系文案 `#FF2D55 α 0.75`
 * - 心理活动：2dp `#5856D6` 竖条 + α 0.06 底色 + 14.5sp 1.55 行高 `#5856D6 α 0.85` 斜体正文
 */
@Composable
fun NativeGlassStatusDrawer(
    status: TavernStatusInfo,
    defaultExpanded: Boolean,
    floorNumber: Int = 0,
    @Suppress("UNUSED_PARAMETER") isStreaming: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val dark = LocalDarkMode.current
    val systemPinkStart = Color(0xFFFF2D55)
    val systemPinkEnd = Color(0xFFFF6482)
    val indigoBar = if (dark) Color(0xFF8B89FF) else Color(0xFF5856D6)
    val indigoBg = Color(0xFF5856D6).copy(alpha = if (dark) 0.15f else 0.06f)
    val secondaryGray = if (dark) Color(0xFFEBEBF5).copy(alpha = 0.58f) else Color(0xFF3C3C43).copy(alpha = 0.58f)
    val keyGray = if (dark) Color(0xFFEBEBF5).copy(alpha = 0.48f) else Color(0xFF3C3C43).copy(alpha = 0.45f)
    val topSeparatorColor = if (dark) Color(0xFFEBEBF5).copy(alpha = 0.20f) else Color(0xFF3C3C43).copy(alpha = 0.22f)

    var expanded by remember(defaultExpanded) { mutableStateOf(defaultExpanded) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(durationMillis = 200),
        label = "TavernStatusChevron",
    )

    // 展开/收起仅由内层 AnimatedVisibility 控制，避免双重尺寸动画；已展开内容的动态高度变化直接参与布局，不额外插值
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
    ) {
        // 顶部 0.5dp 轻量分隔线替代重壳套框，消除消息卡 → 状态卡 → Inset 列表三层嵌套
        HorizontalDivider(
            thickness = 0.5.dp,
            color = topSeparatorColor,
        )

        // 抽屉头部：44dp 高度、15sp Semibold、200ms 旋转箭头（楼层号仅独立预览时以 11sp 极淡呈现）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { expanded = !expanded },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = if (status.isStreamingIncomplete) "状态更新中…" else "角色状态 · 心理",
                style = MaterialTheme.typography.titleSmall.copy(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.92f),
                maxLines = 1,
                softWrap = false,
            )
            if (!expanded && status.mood.isNotBlank()) {
                Text(
                    text = status.mood,
                    modifier = Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                    color = secondaryGray,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.weight(1f))
            if (floorNumber > 0) {
                Text(
                    text = "#$floorNumber",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Normal,
                        fontFeatureSettings = "tnum",
                    ),
                    color = secondaryGray.copy(alpha = 0.60f),
                    maxLines = 1,
                    softWrap = false,
                )
            }
            Icon(
                imageVector = HugeIcons.ArrowDown01,
                contentDescription = null,
                modifier = Modifier
                    .size(16.dp)
                    .rotate(chevronRotation),
                tint = secondaryGray,
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(tween(180)) + expandVertically(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = 500f,
                ),
            ),
            exit = fadeOut(tween(140)) + shrinkVertically(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = 600f,
                ),
            ),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // 好感度模块：4dp 全圆角系统粉渐变条 + 15sp Semibold 数值 + 12sp Medium 系统粉关系文案
                if (status.affinityRaw.isNotBlank()) {
                    val (numericPart, relationLabel) = remember(status.affinityRaw) {
                        splitAffinityDisplay(status.affinityRaw)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "好感度",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Normal,
                                ),
                                color = keyGray,
                            )
                            Text(
                                text = numericPart,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = systemPinkStart,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        status.affinityProgress?.let { progress ->
                            val safeProgress = if (progress.isFinite()) progress.coerceIn(0.03f, 1f) else 0.03f
                            val animatedProgress = animateFloatAsState(
                                targetValue = safeProgress,
                                animationSpec = tween(durationMillis = 220),
                                label = "AffinityProgress",
                            )
                            val trackColor = Color(0xFF787880).copy(alpha = if (dark) 0.24f else 0.12f)
                            val gradientColors = remember(systemPinkStart, systemPinkEnd) {
                                listOf(systemPinkStart, systemPinkEnd)
                            }
                            Spacer(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .drawWithCache {
                                        val isRtl = layoutDirection == LayoutDirection.Rtl
                                        val fillBrush = Brush.horizontalGradient(
                                            colors = gradientColors,
                                            startX = if (isRtl) size.width else 0f,
                                            endX = if (isRtl) 0f else size.width,
                                        )
                                        onDrawBehind {
                                            if (size.width <= 0f || size.height <= 0f) return@onDrawBehind
                                            val trackCorner = CornerRadius(size.height / 2f, size.height / 2f)
                                            drawRoundRect(
                                                color = trackColor,
                                                size = size,
                                                cornerRadius = trackCorner,
                                            )
                                            val fillWidth = (size.width * animatedProgress.value)
                                                .coerceIn(0f, size.width)
                                            if (fillWidth > 0f) {
                                                val left = if (isRtl) size.width - fillWidth else 0f
                                                val fillRadius = minOf(fillWidth, size.height) / 2f
                                                drawRoundRect(
                                                    brush = fillBrush,
                                                    topLeft = Offset(left, 0f),
                                                    size = Size(fillWidth, size.height),
                                                    cornerRadius = CornerRadius(fillRadius, fillRadius),
                                                )
                                            }
                                        }
                                    },
                            )
                        }
                        if (!relationLabel.isNullOrBlank()) {
                            Text(
                                text = relationLabel,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                ),
                                color = systemPinkStart.copy(alpha = if (dark) 0.85f else 0.75f),
                            )
                        }
                    }
                }

                // 唯一保留的一层 Inset 属性列表块（#787880 α 0.08，key 固定 44dp + value 紧跟左对齐）
                val attrs = buildList {
                    if (status.mood.isNotBlank()) add("情绪" to status.mood)
                    if (status.outfit.isNotBlank()) add("衣装" to status.outfit)
                    if (status.action.isNotBlank()) add("姿态" to status.action)
                    addAll(status.extra)
                }
                if (attrs.isNotEmpty()) {
                    val insetBg = Color(0xFF787880).copy(alpha = if (dark) 0.16f else 0.08f)
                    val dividerCol = if (dark) Color.White.copy(alpha = 0.08f) else Color(0xFF3C3C43).copy(alpha = 0.10f)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(insetBg, RoundedCornerShape(14.dp)),
                    ) {
                        attrs.forEachIndexed { idx, (label, value) ->
                            var rowExpanded by remember(label, value) { mutableStateOf(false) }
                            var hasOverflow by remember(label, value) { mutableStateOf(false) }
                            val isMoodRow = label == "情绪"
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 36.dp)
                                    .then(
                                        if (hasOverflow || rowExpanded) {
                                            Modifier.clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null,
                                            ) { rowExpanded = !rowExpanded }
                                        } else Modifier
                                    )
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = label,
                                    modifier = Modifier
                                        .widthIn(min = 44.dp, max = 96.dp)
                                        .padding(top = 1.dp),
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Normal,
                                    ),
                                    color = keyGray,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = value,
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontSize = if (isMoodRow) 15.sp else 14.5.sp,
                                        lineHeight = 20.sp,
                                        fontWeight = if (isMoodRow) FontWeight.Medium else FontWeight.Normal,
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.92f),
                                    textAlign = TextAlign.Start,
                                    maxLines = if (rowExpanded) Int.MAX_VALUE else 2,
                                    overflow = TextOverflow.Ellipsis,
                                    onTextLayout = { layoutResult ->
                                        if (!rowExpanded && layoutResult.hasVisualOverflow) {
                                            hasOverflow = true
                                        }
                                    },
                                )
                            }
                            if (idx != attrs.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 12.dp),
                                    thickness = 0.5.dp,
                                    color = dividerCol,
                                )
                            }
                        }
                    }
                }

                // 心理活动独白块：2dp 靛蓝竖条 + α 0.06 底色 + 12sp 标题 + 14.5sp 1.55 行高 #5856D6 α 0.85 斜体正文
                if (status.mind.isNotBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min)
                            .clip(RoundedCornerShape(12.dp))
                            .background(indigoBg)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .width(2.dp)
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .background(indigoBar)
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = "心理活动",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = indigoBar,
                            )
                            Text(
                                text = status.mind,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = 14.5.sp,
                                    lineHeight = 22.5.sp,
                                    fontStyle = FontStyle.Italic,
                                ),
                                color = indigoBar.copy(alpha = if (dark) 0.90f else 0.85f),
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 设置页内嵌的原生液态玻璃场景与状态栏实时预览卡（点击可交互展开/折叠）。
 */
@Composable
fun TavernNativeHudPreviewCard(modifier: Modifier = Modifier) {
    val sampleScene = remember {
        TavernSceneInfo(
            time = "12月24日 深夜 01:25",
            weather = "细雨",
            location = "便利店后门小巷",
        )
    }
    val sampleStatus = remember {
        TavernStatusInfo(
            mood = "表面微笑 · 眼底微冷",
            outfit = "深色制服外套、微湿衬衫",
            action = "抱臂倚墙，指尖轻敲手肘",
            affinityRaw = "68/100（产生兴趣）",
            affinityProgress = 0.68f,
            mind = "嘴上装作不在意，其实一直悄悄留意你有没有转身离开。",
        )
    }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        NativeGlassSceneHeader(scene = sampleScene)
        Text(
            text = "“怎么站在那里不动了？……留下来陪我聊两句？”",
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
        )
        NativeGlassStatusDrawer(
            status = sampleStatus,
            defaultExpanded = true,
            floorNumber = 3,
        )
    }
}
