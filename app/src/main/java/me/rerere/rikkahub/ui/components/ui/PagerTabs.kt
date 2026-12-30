package me.rerere.rikkahub.ui.components.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import me.rerere.rikkahub.ui.theme.LocalDarkMode
import me.rerere.rikkahub.ui.theme.LocalMaterialMode
import me.rerere.rikkahub.ui.theme.isGlass
import me.rerere.rikkahub.ui.theme.liquidGlassPressScale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastForEachIndexed
import kotlinx.coroutines.launch
import kotlin.math.abs

internal interface PagerTab {
    val icon: ImageVector
    val label: String
        @Composable get
}

// 分页切换：可横向滚动的切换按钮，选中项带图标；tabs 的顺序要和 pager 的页一一对应
@Composable
internal fun PagerTabs(
    pagerState: PagerState,
    tabs: List<PagerTab>,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    val scope = rememberCoroutineScope()
    // 用 targetPage 而不是 currentPage，跨多页跳转时中间的按钮不会依次闪过
    val selectedIndex = pagerState.targetPage
    val requesters = remember(tabs) { tabs.map { BringIntoViewRequester() } }

    // 滑动翻页后，把选中的按钮滚进可视范围
    LaunchedEffect(selectedIndex, requesters) {
        requesters.getOrNull(selectedIndex)?.bringIntoView()
    }

    val isGlass = LocalMaterialMode.current.isGlass
    if (isGlass) {
        val accent = MaterialTheme.colorScheme.primary
        val dark = LocalDarkMode.current
        val vibrancyColor = if (dark) {
            Color.White.copy(alpha = 0.075f)
        } else {
            Color.Black.copy(alpha = 0.045f)
        }
        val scrollState = rememberScrollState()
        val tabLefts = remember(tabs.size) { FloatArray(tabs.size) }
        val tabWidths = remember(tabs.size) { FloatArray(tabs.size) }
        val layoutRevision = remember { mutableIntStateOf(0) }

        Box(
            modifier = modifier
                .fillMaxWidth()
                .horizontalScroll(scrollState)
                .padding(contentPadding),
        ) {
            Row(
                modifier = Modifier
                    .drawBehind {
                        // 仅在 draw 阶段读取 layoutRevision 与 pagerState 进度，滑动期间零重组
                        @Suppress("UNUSED_VARIABLE")
                        val rev = layoutRevision.intValue
                        val count = tabs.size
                        if (count == 0 || size.height <= 0f) return@drawBehind
                        val cornerRadius = CornerRadius(size.height * 0.5f, size.height * 0.5f)

                        // 底层未选中胶囊 vibrancy 背景，始终位于滑动蓝胶囊之下
                        for (i in 0 until count) {
                            val w = tabWidths[i]
                            if (w > 0f) {
                                drawRoundRect(
                                    color = vibrancyColor,
                                    topLeft = Offset(tabLefts[i], 0f),
                                    size = Size(w, size.height),
                                    cornerRadius = cornerRadius,
                                )
                            }
                        }

                        val currentPage = pagerState.currentPage.coerceIn(0, count - 1)
                        val rawOffset = pagerState.currentPageOffsetFraction
                        val targetPage = when {
                            rawOffset > 0f -> (currentPage + 1).coerceAtMost(count - 1)
                            rawOffset < 0f -> (currentPage - 1).coerceAtLeast(0)
                            else -> currentPage
                        }
                        val startWidth = tabWidths[currentPage]
                        val endWidth = tabWidths[targetPage]
                        if (startWidth <= 0f || endWidth <= 0f) return@drawBehind

                        val fraction = abs(rawOffset).coerceIn(0f, 1f)
                        val startLeft = tabLefts[currentPage]
                        val endLeft = tabLefts[targetPage]
                        val baseLeft = startLeft + (endLeft - startLeft) * fraction
                        val baseWidth = startWidth + (endWidth - startWidth) * fraction
                        // 中点 |offset|=0.5 时施加 +4% 轻微横向液态弹性拉伸，跨页翻转点 C1 连续无跳变
                        val stretchFactor = if (targetPage != currentPage) {
                            4f * fraction * (1f - fraction)
                        } else {
                            0f
                        }
                        val extraWidth = baseWidth * (0.04f * stretchFactor)
                        val pillLeft = baseLeft - extraWidth * 0.5f
                        val pillWidth = baseWidth + extraWidth

                        val pillTopLeft = Offset(pillLeft, 0f)
                        val pillSize = Size(pillWidth, size.height)
                        drawRoundRect(
                            color = accent,
                            topLeft = pillTopLeft,
                            size = pillSize,
                            cornerRadius = cornerRadius,
                        )
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                0f to Color.White.copy(alpha = 0.24f),
                                0.45f to Color.Transparent,
                                1f to Color.Black.copy(alpha = 0.10f),
                                startY = 0f,
                                endY = size.height,
                            ),
                            topLeft = pillTopLeft,
                            size = pillSize,
                            cornerRadius = cornerRadius,
                        )
                    }
                    .selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tabs.fastForEachIndexed { index, tab ->
                    val isTabSelected = index == selectedIndex
                    val isVisuallyCovered = index == pagerState.currentPage.coerceIn(0, (tabs.size - 1).coerceAtLeast(0))
                    val interactionSource = remember { MutableInteractionSource() }
                    val contentColor by animateColorAsState(
                        targetValue = if (isVisuallyCovered) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        animationSpec = spring(dampingRatio = 0.85f, stiffness = 480f),
                        label = "PagerTabContentColor",
                    )
                    val hasMeasuredTab = layoutRevision.intValue > 0 && index < tabWidths.size && tabWidths[index] > 0f
                    Box(
                        modifier = Modifier
                            .bringIntoViewRequester(requesters[index])
                            .onGloballyPositioned { coords ->
                                val x = coords.positionInParent().x
                                val w = coords.size.width.toFloat()
                                if (index < tabLefts.size && (tabLefts[index] != x || tabWidths[index] != w)) {
                                    tabLefts[index] = x
                                    tabWidths[index] = w
                                    layoutRevision.intValue++
                                }
                            }
                            .liquidGlassPressScale(interactionSource, pressedScale = 0.96f)
                            .clip(CircleShape)
                            // 首帧尚未完成测量时为选中 Tab 提供静态蓝底，消除 1 帧白字贴底闪烁
                            .then(
                                if (!hasMeasuredTab && isTabSelected) {
                                    Modifier.background(accent, CircleShape)
                                } else {
                                    Modifier
                                }
                            )
                            .semantics { this.selected = isTabSelected }
                            .clickable(
                                interactionSource = interactionSource,
                                indication = null,
                                role = Role.Tab,
                                onClick = {
                                    if (!isTabSelected) scope.launch { pagerState.animateScrollToPage(index) }
                                },
                            )
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CompositionLocalProvider(LocalContentColor provides contentColor) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                AnimatedVisibility(
                                    visible = isTabSelected,
                                    enter = expandHorizontally(MaterialTheme.motionScheme.fastSpatialSpec()) + fadeIn(),
                                    exit = shrinkHorizontally(MaterialTheme.motionScheme.fastSpatialSpec()) + fadeOut(),
                                ) {
                                    Row {
                                        Icon(
                                            imageVector = tab.icon,
                                            contentDescription = null,
                                            modifier = Modifier.size(ToggleButtonDefaults.IconSize),
                                        )
                                        Spacer(Modifier.width(ToggleButtonDefaults.IconSpacing))
                                    }
                                }
                                Text(
                                    text = tab.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }
            }
        }
        return
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(contentPadding)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        tabs.fastForEachIndexed { index, tab ->
            val selected = index == selectedIndex
            ToggleButton(
                checked = selected,
                onCheckedChange = {
                    if (!selected) scope.launch { pagerState.animateScrollToPage(index) }
                },
                modifier = Modifier
                    .bringIntoViewRequester(requesters[index])
                    .semantics { role = Role.Tab },
                colors = ToggleButtonDefaults.colors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                ),
            ) {
                AnimatedVisibility(
                    visible = selected,
                    enter = expandHorizontally(MaterialTheme.motionScheme.fastSpatialSpec()) + fadeIn(),
                    exit = shrinkHorizontally(MaterialTheme.motionScheme.fastSpatialSpec()) + fadeOut(),
                ) {
                    Row {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = null,
                            modifier = Modifier.size(ToggleButtonDefaults.IconSize),
                        )
                        Spacer(Modifier.width(ToggleButtonDefaults.IconSpacing))
                    }
                }
                Text(
                    text = tab.label,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}
