package me.rerere.rikkahub.ui.components.richtext

// 每个文本块都从 subIndex = 0 开始；原生调度和缓存使用复合键，JS 只接收楼层 id。
internal fun panelRenderKey(messageKey: String, textBlockIndex: Int, subIndex: Int, contentHash: Int): String {
    val source = messageKey.ifBlank { "panel#$contentHash" }
    return "$source#block:$textBlockIndex#piece:$subIndex"
}

/** 每次装载使用独立身份；迟到的回调不能再次推进重试或让旧容器进入缓存。 */
internal class PanelRenderAttempt private constructor(private val key: String, val crashes: Int) {
    constructor(key: String) : this(key, 0)

    private companion object {
        const val MAX_RENDERER_CRASH_REBUILDS = 5
    }

    private var slot: TavernPanelLoadScheduler.Slot? = null
    private var disposed = false
    val stopped: Boolean get() = crashes > MAX_RENDERER_CRASH_REBUILDS
    var replaced = false
        private set

    suspend fun acquire(title: String, onQueued: (PanelLoadStage.Queued) -> Unit): Boolean {
        if (slot != null || replaced || disposed || stopped) return false
        val request = TavernPanelLoadScheduler.enqueue(key, title)
        slot = request
        onQueued(
            PanelLoadStage.Queued(
                panelTitle = title,
                position = TavernPanelLoadScheduler.positionOf(request) ?: 1,
                totalQueued = maxOf(1, TavernPanelLoadScheduler.queueSize()),
            ),
        )
        if (!request.awaitTurn() || replaced || disposed) return false
        ActivePanelWebViewPool.acquire(key, this)
        return true
    }

    fun markDone() {
        slot?.let(TavernPanelLoadScheduler::markDone)
    }

    fun dispose() {
        if (disposed) return
        disposed = true
        slot?.let(TavernPanelLoadScheduler::cancel)
        ActivePanelWebViewPool.release(key, this)
    }

    fun afterCrash(): PanelRenderAttempt? {
        if (replaced || disposed || stopped) return null
        replaced = true
        return PanelRenderAttempt(key, crashes + 1)
    }

    fun reload(): PanelRenderAttempt {
        replaced = true
        return PanelRenderAttempt(key)
    }
}
