package me.rerere.rikkahub.ui.components.richtext

import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import me.rerere.rikkahub.data.st.runtime.TavernRuntimeManager

private const val PANEL_TAG = "PanelLoad"

/** 面板分步装载阶段，驱动占位卡与状态文案。 */
internal sealed interface PanelLoadStage {
    data class Queued(val panelTitle: String, val position: Int, val totalQueued: Int) : PanelLoadStage
    data class WaitingHost(val panelTitle: String) : PanelLoadStage
    data class LoadingWebView(val panelTitle: String) : PanelLoadStage
    data class MountingDom(val panelTitle: String) : PanelLoadStage
    data class WaitingVars(val panelTitle: String) : PanelLoadStage
    data class ResourcesLoading(val panelTitle: String) : PanelLoadStage
    data object Suspended : PanelLoadStage
    data object Ready : PanelLoadStage
}

/** 阶段是否还没轮到本面板建 WebView（此时只显示占位卡）。 */
internal fun PanelLoadStage.isGatePending(): Boolean =
    this is PanelLoadStage.Queued || this is PanelLoadStage.WaitingHost

/**
 * 串行装载闸门：同一时刻只放行一个面板首次装载 WebView，期间留 [INTER_PANEL_COOLDOWN_MS] 冷却。
 */
internal object TavernPanelLoadScheduler {
    const val HOST_READY_WAIT_MAX_MS = 800L
    const val SINGLE_PANEL_TIMEOUT_MS = 2500L
    const val INTER_PANEL_COOLDOWN_MS = 60L

    class Slot internal constructor(val key: String, val title: String, private val generation: Long) {
        internal val gate = CompletableDeferred<Boolean>()
        internal val done = CompletableDeferred<Unit>()

        // 放行后主线程可能尚未恢复就切换会话，旧请求不能再占用新会话的名额。
        suspend fun awaitTurn(): Boolean = gate.await() && generation == currentGeneration

        internal fun cancel() {
            gate.complete(false)
            done.complete(Unit)
        }
    }

    private val lock = Any()
    @Volatile
    private var currentGeneration = 0L
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val pendingQueue = ArrayDeque<Slot>()
    private var activeRequest: Slot? = null
    private var pumpJob: Job? = null

    private val _queueSnapshot = MutableStateFlow<List<String>>(emptyList())
    val queueSnapshot: StateFlow<List<String>> = _queueSnapshot.asStateFlow()

    /** 宿主就绪探针：主运行时 WebView 未就绪时先等它，避免面板与主运行时抢渲染进程。 */
    @Volatile
    var hostReadyProvider: () -> Boolean = { TavernRuntimeManager.isPageReady }

    fun enqueue(key: String, title: String, prioritize: Boolean = false): Slot {
        val slot: Slot
        synchronized(lock) {
            // 同一消息的旧容器可能还在释放；每次挂载独占自己的闸门。
            slot = Slot(key, title, currentGeneration)
            if (prioritize) pendingQueue.addFirst(slot) else pendingQueue.addLast(slot)
            publishLocked()
            Log.i(PANEL_TAG, "[scheduler] queued key=$key pending=${pendingQueue.size}")
            ensurePumpLocked()
        }
        return slot
    }

    /** 面板完成首次装载（onPageFinished/首帧高度），放行下一个。 */
    fun markDone(slot: Slot) {
        slot.done.complete(Unit)
    }

    fun cancel(slot: Slot) {
        synchronized(lock) {
            if (activeRequest === slot) slot.cancel()
            val idx = pendingQueue.indexOfFirst { it === slot }
            if (idx >= 0) {
                pendingQueue.removeAt(idx).cancel()
                publishLocked()
            }
            Log.i(PANEL_TAG, "[scheduler] cancel key=${slot.key}")
        }
    }

    /** 队列中的位次（1 起）；不在队列里返回 null。 */
    fun positionOf(slot: Slot): Int? {
        synchronized(lock) {
            if (activeRequest === slot) return 1
            val idx = pendingQueue.indexOfFirst { it === slot }
            return if (idx < 0) null else idx + (if (activeRequest != null) 2 else 1)
        }
    }

    fun queueSize(): Int = synchronized(lock) { pendingQueue.size + (if (activeRequest != null) 1 else 0) }

    fun resetForTest() {
        val abandoned = synchronized(lock) {
            currentGeneration++
            pumpJob?.cancel()
            pumpJob = null
            val requests = listOfNotNull(activeRequest) + pendingQueue
            activeRequest = null
            pendingQueue.clear()
            _queueSnapshot.value = emptyList()
            requests
        }
        abandoned.forEach { it.cancel() }
    }

    private fun publishLocked() {
        _queueSnapshot.value = buildList {
            activeRequest?.let { add(it.key) }
            pendingQueue.forEach { add(it.key) }
        }
    }

    private fun ensurePumpLocked() {
        if (pumpJob?.isActive == true) return
        val job = scope.launch(start = CoroutineStart.LAZY) { pumpLoop(coroutineContext[Job]!!) }
        pumpJob = job
        job.start()
    }

    private suspend fun pumpLoop(owner: Job) {
        var waited = 0L
        while (!hostReadyProvider() && waited < HOST_READY_WAIT_MAX_MS) {
            delay(50L)
            waited += 50L
        }
        while (true) {
            val next = synchronized(lock) {
                // reset 取消旧任务后，旧协程仍可能在等锁，不能取走新队列的请求。
                if (pumpJob !== owner) return
                if (pendingQueue.isEmpty()) {
                    activeRequest = null
                    pumpJob = null
                    publishLocked()
                    return
                }
                pendingQueue.removeFirst().also { activeRequest = it }.also { publishLocked() }
            }
            Log.i(PANEL_TAG, "[scheduler] grant key=${next.key} title=${next.title}")
            next.gate.complete(true)
            withTimeoutOrNull(SINGLE_PANEL_TIMEOUT_MS) { next.done.await() }
            synchronized(lock) {
                if (pumpJob !== owner) return
                if (activeRequest === next) activeRequest = null
                publishLocked()
            }
            delay(INTER_PANEL_COOLDOWN_MS)
        }
    }
}
