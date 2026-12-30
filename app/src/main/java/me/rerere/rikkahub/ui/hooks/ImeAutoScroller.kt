package me.rerere.rikkahub.ui.hooks

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalDensity

@Composable
fun ImeLazyListAutoScroller(
    lazyListState: LazyListState,
) {
    val ime = WindowInsets.ime
    val navBars = WindowInsets.navigationBars
    val density = LocalDensity.current
    LaunchedEffect(lazyListState) {
        // ChatInput 底部应用 max(ime, navigationBars)，真实顶起高度为超出导航栏的部分
        var prevEffectiveIme =
            (ime.getBottom(density) - navBars.getBottom(density)).coerceAtLeast(0)
        snapshotFlow {
            (ime.getBottom(density) - navBars.getBottom(density)).coerceAtLeast(0)
        }.collect { effectiveIme ->
            val delta = effectiveIme - prevEffectiveIme
            prevEffectiveIme = effectiveIme
            if (delta > 0) {
                // 键盘弹出时向上推进列表，保持末条消息紧贴输入框上方；
                // 键盘收起（delta < 0）交由 LazyColumn 的 contentPadding.bottom 收缩在同一布局帧自然夹紧回落，
                // 避免与底部夹紧重复负滚造成脱节空洞，同时 prevEffectiveIme 在归零时正确重置。
                lazyListState.scrollBy(delta.toFloat())
            }
        }
    }
}
