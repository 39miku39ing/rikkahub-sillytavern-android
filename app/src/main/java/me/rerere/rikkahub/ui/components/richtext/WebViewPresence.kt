package me.rerere.rikkahub.ui.components.richtext

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos

// 统一 Haze 多源层级常量：背景底图永远位于聊天消息之下
internal const val HAZE_Z_BACKGROUND = 0f
internal const val HAZE_Z_MESSAGE = 1f

// 存活中的 WebView 全局计数（兜底供无页面作用域的全局层使用）
object WebViewPresence {
    private val counter = mutableIntStateOf(0)
    private val globalUnsafeHosts = mutableIntStateOf(0)

    val active: Boolean get() = counter.intValue > 0
    val unsafeHostCount: Int get() = globalUnsafeHosts.intValue

    fun enter() {
        counter.intValue++
    }

    fun exit() {
        counter.intValue = (counter.intValue - 1).coerceAtLeast(0)
    }

    fun enterUnsafeHost() {
        globalUnsafeHosts.intValue++
    }

    fun exitUnsafeHost() {
        globalUnsafeHosts.intValue = (globalUnsafeHosts.intValue - 1).coerceAtLeast(0)
    }
}

/**
 * 页面/表面作用域级的 WebView 挂载与父层安全确认计数器：
 * - [count] 记录已申请挂载 WebView 的子组件数量；
 * - [unsafeHostCount] 记录本作用域内仍挂着危险 `hazeSource` 或 `CompositingStrategy.Offscreen` 的父层数量；
 * 将 WebView 隔离精确限定在当前页面/列表子树内，同时提供真实的父层安全确认屏障。
 */
@Stable
class ScopedWebViewPresenceCounter {
    var count by mutableIntStateOf(0)
        private set

    var unsafeHostCount by mutableIntStateOf(0)
        private set

    val active: Boolean get() = count > 0

    fun enter() {
        count++
    }

    fun exit() {
        count = (count - 1).coerceAtLeast(0)
    }

    fun enterUnsafeHost() {
        unsafeHostCount++
    }

    fun exitUnsafeHost() {
        unsafeHostCount = (unsafeHostCount - 1).coerceAtLeast(0)
    }
}

val LocalScopedWebViewPresence = compositionLocalOf<ScopedWebViewPresenceCounter?> { null }

/**
 * 返回当前页面作用域是否包含存活 WebView；若未显式提供作用域则回退全局 [WebViewPresence.active]。
 */
@Composable
fun isCurrentScopeWebViewActive(): Boolean {
    val scoped = LocalScopedWebViewPresence.current
    return scoped?.active ?: WebViewPresence.active
}

/**
 * 由实际持有危险 `hazeSource` 或 `CompositingStrategy.Offscreen` 的父层调用，
 * 向作用域或全局安全协议如实申报当前是否仍挂载着危险修饰符。
 */
@Composable
fun TrackUnsafeHazeHost(attached: Boolean, global: Boolean = false) {
    val scoped = if (global) null else LocalScopedWebViewPresence.current
    DisposableEffect(attached, scoped) {
        if (attached) {
            scoped?.enterUnsafeHost() ?: WebViewPresence.enterUnsafeHost()
        }
        onDispose {
            if (attached) {
                scoped?.exitUnsafeHost() ?: WebViewPresence.exitUnsafeHost()
            }
        }
    }
}

/**
 * 单条消息作用域内的 WebView 挂载计数器：
 * 让 ChatMessage 直接依据实际挂载的 WebView（包括原始 HTML 卡、正则动态生成的 HTML 前端卡、Mermaid 等）
 * 精确禁用父层多分支横滑手势，避免原始文本正则猜测漏判正则生成卡或误伤普通 HTML 代码示例。
 */
@Stable
internal class MessageWebViewPresenceCounter {
    var count by mutableIntStateOf(0)
        private set

    val hasWebView: Boolean get() = count > 0

    fun enter() {
        count++
    }

    fun exit() {
        count = (count - 1).coerceAtLeast(0)
    }
}

internal val LocalMessageWebViewPresence = compositionLocalOf<MessageWebViewPresenceCounter?> { null }

@Composable
fun TrackWebViewPresence() {
    val scopedCounter = LocalScopedWebViewPresence.current
    val localCounter = LocalMessageWebViewPresence.current
    DisposableEffect(scopedCounter, localCounter) {
        WebViewPresence.enter()
        scopedCounter?.enter()
        localCounter?.enter()
        onDispose {
            localCounter?.exit()
            scopedCounter?.exit()
            WebViewPresence.exit()
        }
    }
}

/**
 * WebView 统一安全挂载门控协议：
 * 配合 [TrackWebViewPresence] 与父层 [TrackUnsafeHazeHost] 使用：
 * 1. 绝不凭 `active` 快速放行，也不在无作用域时直接放行；
 * 2. 安全依据是父层摘除危险修饰符、结束离屏过渡后，全局及当前作用域的 `unsafeHostCount` 均归零；
 * 3. `withFrameNanos {}` 仅提供一个 Compose 帧时钟周期的额外缓冲，不代表 GPU 已完成提交或释放旧图层。
 */
@Composable
fun rememberSafeWebViewMountReady(): Boolean {
    val scopedCounter = LocalScopedWebViewPresence.current
    val hostSafeNow = WebViewPresence.active &&
        WebViewPresence.unsafeHostCount == 0 &&
        (scopedCounter == null || (scopedCounter.active && scopedCounter.unsafeHostCount == 0))
    var frameConfirmed by remember(scopedCounter) { mutableStateOf(false) }
    LaunchedEffect(scopedCounter, hostSafeNow) {
        if (hostSafeNow) {
            if (!frameConfirmed) {
                withFrameNanos { }
                frameConfirmed = true
            }
        } else {
            frameConfirmed = false
        }
    }
    return frameConfirmed && hostSafeNow
}
