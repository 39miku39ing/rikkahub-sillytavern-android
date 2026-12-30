package me.rerere.rikkahub.ui.components.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import me.rerere.rikkahub.ui.theme.LocalMaterialMode
import me.rerere.rikkahub.ui.theme.isGlass
import me.rerere.rikkahub.ui.theme.liquidGlassPressScale
import me.rerere.rikkahub.ui.theme.vibrancyFill
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastForEachIndexed
import kotlin.math.roundToInt

// 连接式单选按钮组，选中项更宽；选项不多（两到四个）时用来代替下拉框
@Composable
fun <T> ConnectedChoiceButtons(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    // 未选中按钮的底色，要和所在容器的底色拉开
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    minHeight: Dp = 48.dp,
    content: @Composable (option: T, selected: Boolean) -> Unit,
) {
    ConnectedButtons(
        options = options,
        isSelected = { it == selected },
        onClick = { option, isSelected -> if (!isSelected) onSelect(option) },
        role = Role.RadioButton,
        growSelected = true,
        modifier = modifier.selectableGroup(),
        containerColor = containerColor,
        minHeight = minHeight,
        content = content,
    )
}

// 连接式多选按钮组，每个按钮各自开关
@Composable
fun <T> ConnectedMultiChoiceButtons(
    options: List<T>,
    selected: Collection<T>,
    onToggle: (option: T, checked: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    minHeight: Dp = 48.dp,
    content: @Composable (option: T, selected: Boolean) -> Unit,
) {
    ConnectedButtons(
        options = options,
        isSelected = { it in selected },
        onClick = { option, isSelected -> onToggle(option, !isSelected) },
        role = Role.Checkbox,
        // 多选时可能同时选中好几个，都变宽没有意义
        growSelected = false,
        modifier = modifier,
        containerColor = containerColor,
        minHeight = minHeight,
        content = content,
    )
}

@Composable
private fun <T> ConnectedButtons(
    options: List<T>,
    isSelected: (T) -> Boolean,
    onClick: (option: T, isSelected: Boolean) -> Unit,
    role: Role,
    growSelected: Boolean,
    modifier: Modifier,
    containerColor: Color,
    minHeight: Dp,
    content: @Composable (option: T, selected: Boolean) -> Unit,
) {
    val isGlass = LocalMaterialMode.current.isGlass
    if (isGlass && growSelected) {
        // L2 单选分段控件：外轨道无边框 vibrancy 填充 + 背景层连续滑动液态蓝胶囊
        val accent = MaterialTheme.colorScheme.primary
        val density = LocalDensity.current
        val selectedIndex = options.indexOfFirst { isSelected(it) }
        val slotLefts = remember(options.size) {
            mutableStateListOf<Float>().apply { repeat(options.size) { add(0f) } }
        }
        val slotWidths = remember(options.size) {
            mutableStateListOf<Float>().apply { repeat(options.size) { add(0f) } }
        }
        val targetX = if (selectedIndex in options.indices) slotLefts[selectedIndex] else 0f
        val targetWidth = if (selectedIndex in options.indices) slotWidths[selectedIndex] else 0f
        val hasMeasuredTarget = selectedIndex in options.indices && targetWidth > 0f

        Box(
            modifier = modifier
                .fillMaxWidth()
                .vibrancyFill(shape = CircleShape)
                .padding(4.dp),
        ) {
            if (hasMeasuredTarget) {
                val indicatorX by animateFloatAsState(
                    targetValue = targetX,
                    animationSpec = spring(dampingRatio = 0.78f, stiffness = 480f),
                    label = "ConnectedChoiceIndicatorX",
                )
                val indicatorWidth by animateFloatAsState(
                    targetValue = targetWidth,
                    animationSpec = spring(dampingRatio = 0.78f, stiffness = 480f),
                    label = "ConnectedChoiceIndicatorWidth",
                )
                Box(
                    modifier = Modifier.matchParentSize(),
                    contentAlignment = AbsoluteAlignment.TopLeft,
                ) {
                    Box(
                        modifier = Modifier
                            .absoluteOffset { IntOffset(indicatorX.roundToInt(), 0) }
                            .width(with(density) { indicatorWidth.coerceAtLeast(0f).toDp() })
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .background(accent, CircleShape)
                            .drawBehind {
                                drawRect(
                                    brush = Brush.verticalGradient(
                                        0f to Color.White.copy(alpha = 0.24f),
                                        0.45f to Color.Transparent,
                                        1f to Color.Black.copy(alpha = 0.10f),
                                    )
                                )
                            },
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                options.fastForEachIndexed { index, option ->
                    val isItemSelected = isSelected(option)
                    val targetWeight = if (isItemSelected && options.size < 5) 1.24f else 1f
                    val weight by animateFloatAsState(
                        targetValue = targetWeight,
                        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                    )
                    val interactionSource = remember { MutableInteractionSource() }
                    val contentColor by animateColorAsState(
                        targetValue = if (isItemSelected) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        animationSpec = spring(dampingRatio = 0.85f, stiffness = 480f),
                        label = "ConnectedChoiceContentColor",
                    )
                    Box(
                        modifier = Modifier
                            .weight(weight)
                            .heightIn(min = (minHeight - 6.dp).coerceAtLeast(38.dp))
                            .onGloballyPositioned { coords ->
                                val x = coords.positionInParent().x
                                val w = coords.size.width.toFloat()
                                if (index < slotLefts.size) {
                                    if (slotLefts[index] != x) slotLefts[index] = x
                                    if (slotWidths[index] != w) slotWidths[index] = w
                                }
                            }
                            .liquidGlassPressScale(interactionSource, pressedScale = 0.96f)
                            .clip(CircleShape)
                            // 首帧尚未完成测量时为选中槽位提供静态蓝底，消除 1 帧白字贴浅灰底闪烁
                            .then(
                                if (!hasMeasuredTarget && isItemSelected) {
                                    Modifier.background(accent, CircleShape)
                                } else {
                                    Modifier
                                }
                            )
                            .semantics { this.selected = isItemSelected }
                            .clickable(
                                interactionSource = interactionSource,
                                indication = null,
                                role = role,
                                onClick = { onClick(option, isItemSelected) },
                            )
                            .padding(horizontal = if (options.size >= 5) 4.dp else 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CompositionLocalProvider(LocalContentColor provides contentColor) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                content(option, isItemSelected)
                            }
                        }
                    }
                }
            }
        }
        return
    }
    if (isGlass) {
        // L2 控件：外轨道采用无边框 vibrancy 填充（杜绝玻璃叠玻璃），选中段采用实色 accent + 轻微内高光
        val accent = MaterialTheme.colorScheme.primary
        Row(
            modifier = modifier
                .fillMaxWidth()
                .vibrancyFill(shape = CircleShape)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            options.fastForEachIndexed { _, option ->
                val isItemSelected = isSelected(option)
                val weight by animateFloatAsState(
                    targetValue = if (isItemSelected && growSelected) 1.24f else 1f,
                    animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                )
                val interactionSource = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .weight(weight)
                        .heightIn(min = (minHeight - 6.dp).coerceAtLeast(38.dp))
                        .liquidGlassPressScale(interactionSource, pressedScale = 0.96f)
                        .then(
                            if (isItemSelected) {
                                Modifier
                                    .clip(CircleShape)
                                    .background(accent, CircleShape)
                                    .drawBehind {
                                        drawRect(
                                            brush = Brush.verticalGradient(
                                                0f to Color.White.copy(alpha = 0.24f),
                                                0.45f to Color.Transparent,
                                                1f to Color.Black.copy(alpha = 0.10f),
                                            )
                                        )
                                    }
                            } else Modifier.clip(CircleShape)
                        )
                        .then(
                            if (role == Role.Checkbox) {
                                Modifier.toggleable(
                                    value = isItemSelected,
                                    interactionSource = interactionSource,
                                    indication = null,
                                    role = Role.Checkbox,
                                    onValueChange = { onClick(option, isItemSelected) },
                                )
                            } else {
                                Modifier
                                    .semantics { this.selected = isItemSelected }
                                    .clickable(
                                        interactionSource = interactionSource,
                                        indication = null,
                                        role = role,
                                        onClick = { onClick(option, isItemSelected) },
                                    )
                            }
                        )
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    val contentColor = if (isItemSelected) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                    CompositionLocalProvider(LocalContentColor provides contentColor) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            content(option, isItemSelected)
                        }
                    }
                }
            }
        }
        return
    }
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        options.fastForEachIndexed { index, option ->
            val selected = isSelected(option)
            val weight by animateFloatAsState(
                targetValue = if (selected && growSelected) 1.3f else 1f,
                animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
            )
            ToggleButton(
                checked = selected,
                onCheckedChange = { onClick(option, selected) },
                modifier = Modifier
                    .weight(weight)
                    .heightIn(min = minHeight)
                    .semantics { this.role = role },
                shapes = when (index) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                colors = ToggleButtonDefaults.colors(containerColor = containerColor),
                contentPadding = PaddingValues(horizontal = 8.dp),
            ) {
                content(option, selected)
            }
        }
    }
}

// 按钮组里的一行文字，选中时前面带图标
@Composable
fun ConnectedChoiceLabel(
    text: String,
    selected: Boolean,
    icon: ImageVector? = null,
) {
    if (icon != null) {
        AnimatedVisibility(
            visible = selected,
            enter = expandHorizontally(MaterialTheme.motionScheme.fastSpatialSpec()) + fadeIn(),
            exit = shrinkHorizontally(MaterialTheme.motionScheme.fastSpatialSpec()) + fadeOut(),
        ) {
            Row {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(ToggleButtonDefaults.IconSize),
                )
                Spacer(Modifier.width(ToggleButtonDefaults.IconSpacing))
            }
        }
    }
    Text(
        text = text,
        // 几个按钮并排时较长的译文放不下，自动缩小字号
        autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = 14.sp),
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
    )
}
