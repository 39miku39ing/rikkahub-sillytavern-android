package me.rerere.rikkahub.ui.components.ai

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.graphics.shapes.RoundedPolygon
import kotlinx.coroutines.flow.drop
import me.rerere.ai.core.ReasoningLevel
import me.rerere.hugeicons.HugeIcons
import me.rerere.rikkahub.data.model.ThemeIconSet
import me.rerere.rikkahub.ui.components.ui.ThemedIcon
import me.rerere.hugeicons.stroke.Idea
import me.rerere.hugeicons.stroke.Idea01
import me.rerere.rikkahub.R
import me.rerere.rikkahub.ui.theme.isGlass
import me.rerere.ui.components.ToggleSurface
import me.rerere.ui.icons.ReasoningHigh
import me.rerere.ui.icons.ReasoningLow
import me.rerere.ui.icons.ReasoningMedium
import kotlin.math.roundToInt

private val levels = ReasoningLevel.entries
private val levelCount = levels.size
private val levelShapes = levels.map { it.shape() }

@Composable
fun ReasoningButton(
    modifier: Modifier = Modifier,
    onlyIcon: Boolean = false,
    reasoningLevel: ReasoningLevel,
    themeIcons: ThemeIconSet = ThemeIconSet(),
    onUpdateReasoningLevel: (ReasoningLevel) -> Unit,
    // WebView 工具条代理点击：外部要求打开原生选择器
    forceShow: Boolean = false,
    onForceShowHandled: () -> Unit = {},
    onOpenStateChange: (Boolean) -> Unit = {},
) {
    var showPicker by remember { mutableStateOf(false) }

    fun setPickerOpen(open: Boolean) {
        showPicker = open
        onOpenStateChange(open)
    }

    LaunchedEffect(forceShow) {
        if (forceShow) {
            setPickerOpen(true)
            onForceShowHandled()
        }
    }

    if (showPicker) {
        ReasoningPicker(
            reasoningLevel = reasoningLevel,
            onDismissRequest = { setPickerOpen(false) },
            onUpdateReasoningLevel = onUpdateReasoningLevel
        )
    }

    ToggleSurface(
        checked = reasoningLevel.isEnabled,
        onClick = { setPickerOpen(true) },
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier.size(30.dp),
                contentAlignment = Alignment.Center
            ) {
                val isGlassBtn = me.rerere.rikkahub.ui.theme.LocalMaterialMode.current.isGlass
                if (isGlassBtn) {
                    // Opus 5.5 Round 3：去除未激活浅蓝圆底，改用 SF 风格 21dp 线性图标，开启后才露 #007AFF α 0.12 底色；同时尊重酒馆主题自定义图标/色/缩放
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .then(
                                if (reasoningLevel.isEnabled) {
                                    Modifier.background(
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                        CircleShape,
                                    )
                                } else Modifier
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        ThemedIcon(
                            imageVector = reasoningLevel.icon(),
                            contentDescription = null,
                            imageUrl = themeIcons.effectiveReasoningImageUrl,
                            tint = themeIcons.effectiveReasoningTint?.let { Color(it) }
                                ?: if (reasoningLevel.isEnabled) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.60f)
                                },
                            scale = themeIcons.effectiveReasoningScale,
                            baseSize = 21.dp,
                        )
                    }
                } else {
                    ReasoningIcon(reasoningLevel, themeIcons)
                }
            }
            if (!onlyIcon) Text(stringResource(R.string.setting_provider_page_reasoning))
        }
    }
}

@Composable
fun ReasoningPicker(
    reasoningLevel: ReasoningLevel,
    onDismissRequest: () -> Unit = {},
    onUpdateReasoningLevel: (ReasoningLevel) -> Unit,
) {
    val currentIndex = levels.indexOf(reasoningLevel).coerceAtLeast(0)
    val sliderState = remember {
        SliderState(
            value = currentIndex.toFloat(),
            trackRange = 0f..(levelCount - 1).toFloat(),
            steps = levelCount - 2,
        )
    }
    val interactionSource = remember { MutableInteractionSource() }
    val hapticFeedback = LocalHapticFeedback.current
    // 拖动过程中就跟随滑块预览，松手后才真正提交
    val previewLevel = levels[sliderState.value.roundToInt().coerceIn(0, levelCount - 1)]

    LaunchedEffect(currentIndex) {
        sliderState.value = currentIndex.toFloat()
    }

    LaunchedEffect(sliderState) {
        snapshotFlow { sliderState.value.roundToInt() }
            .drop(1)
            .collect { hapticFeedback.performHapticFeedback(HapticFeedbackType.SegmentTick) }
    }

    val isGlass = me.rerere.rikkahub.ui.theme.LocalMaterialMode.current.isGlass
    val dark = me.rerere.rikkahub.ui.theme.LocalDarkMode.current
    // 单一主题色浓度递进：关闭=纯净冰晶，自动/轻度/中度/深度/极限=由浅到深的主题晶蓝，零杂色
    val primary = MaterialTheme.colorScheme.primary
    val glassHeroAccent = when (previewLevel) {
        ReasoningLevel.OFF -> if (dark) Color(0xFF64748B) else Color(0xFF94A3B8)
        ReasoningLevel.AUTO -> primary.copy(alpha = 0.72f)
        ReasoningLevel.LOW -> primary.copy(alpha = 0.78f)
        ReasoningLevel.MEDIUM -> primary.copy(alpha = 0.86f)
        ReasoningLevel.HIGH -> primary.copy(alpha = 0.94f)
        ReasoningLevel.XHIGH, ReasoningLevel.MAX -> primary
    }

    me.rerere.rikkahub.ui.theme.LiquidGlassModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            PickerValueHeader(
                title = stringResource(R.string.reasoning_picker_title),
                value = previewLevel,
                hint = stringResource(R.string.reasoning_picker_hint),
                label = { it.label() },
            ) {
                PickerHero(
                    shapes = levelShapes,
                    index = levels.indexOf(previewLevel),
                    icon = previewLevel.icon(),
                    containerColor = if (isGlass) glassHeroAccent else when {
                        !previewLevel.isEnabled -> MaterialTheme.colorScheme.surfaceContainerHighest
                        previewLevel >= ReasoningLevel.HIGH -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.primaryContainer
                    },
                    contentColor = if (isGlass) {
                        if (dark) Color.White else if (previewLevel.isEnabled) primary else MaterialTheme.colorScheme.onSurfaceVariant
                    } else when {
                        !previewLevel.isEnabled -> MaterialTheme.colorScheme.onSurfaceVariant
                        previewLevel >= ReasoningLevel.HIGH -> MaterialTheme.colorScheme.onPrimary
                        else -> MaterialTheme.colorScheme.onPrimaryContainer
                    },
                )
            }

            Slider(
                state = sliderState,
                onValueChange = { sliderState.value = it },
                onValueChangeFinished = {
                    val snappedIndex = sliderState.value.roundToInt().coerceIn(0, levelCount - 1)
                    sliderState.value = snappedIndex.toFloat()
                    onUpdateReasoningLevel(levels[snappedIndex])
                },
                modifier = Modifier.fillMaxWidth(),
                interactionSource = interactionSource,
                thumb = {
                    if (isGlass) {
                        // Opus 5.5：28dp 白色圆形拖钮（带柔和立体阴影），经典 iOS 原生滑块手感
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .shadow(
                                    elevation = 6.dp,
                                    shape = CircleShape,
                                    clip = false,
                                    ambientColor = Color.Black.copy(alpha = 0.22f),
                                    spotColor = Color.Black.copy(alpha = 0.26f),
                                )
                                .background(Color.White, CircleShape)
                                .border(
                                    width = 0.5.dp,
                                    color = if (dark) Color.White.copy(alpha = 0.35f) else Color.Black.copy(alpha = 0.08f),
                                    shape = CircleShape,
                                ),
                        )
                    } else {
                        SliderDefaults.Thumb(
                            interactionSource = interactionSource,
                            isVertical = false,
                            thumbSize = DpSize(4.dp, 52.dp),
                        )
                    }
                },
                track = { sState ->
                    if (isGlass) {
                        val activeTrackColor = MaterialTheme.colorScheme.primary
                        val inactiveTrackColor = if (dark) {
                            Color.White.copy(alpha = 0.16f)
                        } else {
                            Color.Black.copy(alpha = 0.10f)
                        }
                        val tickColor = if (dark) {
                            Color.White.copy(alpha = 0.28f)
                        } else {
                            Color.Black.copy(alpha = 0.28f)
                        }
                        val activeTickColor = Color.White.copy(alpha = 0.65f)
                        val fraction = (sState.value / (levelCount - 1).coerceAtLeast(1).toFloat())
                            .coerceIn(0f, 1f)
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(28.dp),
                        ) {
                            val isRtl = layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl
                            val trackHeight = 4.dp.toPx()
                            val trackY = (size.height - trackHeight) / 2f
                            val trackCorner = CornerRadius(trackHeight / 2f, trackHeight / 2f)
                            val activeWidth = (size.width * fraction).coerceIn(0f, size.width)
                            // 未选轨道
                            drawRoundRect(
                                color = inactiveTrackColor,
                                topLeft = Offset(0f, trackY),
                                size = Size(size.width, trackHeight),
                                cornerRadius = trackCorner,
                            )
                            // 已选主色轨道（RTL 从右侧向左延伸，与 Slider Thumb 对齐）
                            if (activeWidth > 0.5f) {
                                val activeLeft = if (isRtl) size.width - activeWidth else 0f
                                drawRoundRect(
                                    color = activeTrackColor,
                                    topLeft = Offset(activeLeft, trackY),
                                    size = Size(activeWidth, trackHeight),
                                    cornerRadius = trackCorner,
                                )
                            }
                            // 4dp 刻度点（α 0.3）
                            val tickRadius = 2.dp.toPx()
                            val pad = tickRadius + 2.dp.toPx()
                            val usableW = (size.width - pad * 2f).coerceAtLeast(1f)
                            for (i in 0 until levelCount) {
                                val stepFrac = i.toFloat() / (levelCount - 1).coerceAtLeast(1)
                                val cx = if (isRtl) size.width - (pad + usableW * stepFrac) else pad + usableW * stepFrac
                                drawCircle(
                                    color = if (stepFrac <= fraction) activeTickColor else tickColor,
                                    radius = tickRadius,
                                    center = Offset(cx, size.height / 2f),
                                )
                            }
                        }
                    } else {
                        SliderDefaults.Track(
                            sliderState = sState,
                            trackCornerSize = 12.dp,
                            modifier = Modifier.height(40.dp),
                        )
                    }
                }
            )

            // Opus 5.5 Round 3：补齐滑块两端「关闭 / 最深」11sp tertiaryLabel 与居中档位简述，合理利用底部留白
            if (isGlass) {
                val tertiaryLabel = if (dark) Color(0xFFEBEBF5).copy(alpha = 0.42f) else Color(0xFF3C3C43).copy(alpha = 0.42f)
                val tierSummary = when (previewLevel) {
                    ReasoningLevel.OFF -> "直接回复，不启用额外推理预算"
                    ReasoningLevel.AUTO -> "按问题复杂度自动调节推理深度"
                    ReasoningLevel.LOW -> "轻量推理，兼顾响应速度"
                    ReasoningLevel.MEDIUM -> "均衡深度，适合日常复杂对话"
                    ReasoningLevel.HIGH -> "深入推演，适合逻辑与创作任务"
                    ReasoningLevel.XHIGH -> "极深推理，充分展开多步推演"
                    ReasoningLevel.MAX -> "拉满推理预算，追求极致质量"
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "关闭",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = tertiaryLabel,
                        maxLines = 1,
                        softWrap = false,
                    )
                    Text(
                        text = tierSummary,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp),
                        color = if (dark) Color(0xFFEBEBF5).copy(alpha = 0.58f) else Color(0xFF3C3C43).copy(alpha = 0.58f),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "最深",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = tertiaryLabel,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

@Composable
private fun ReasoningIcon(level: ReasoningLevel, themeIcons: ThemeIconSet = ThemeIconSet()) {
    val vector = when (level) {
        ReasoningLevel.OFF -> HugeIcons.Idea
        ReasoningLevel.AUTO -> HugeIcons.Idea01
        ReasoningLevel.LOW -> ReasoningLow
        ReasoningLevel.MEDIUM -> ReasoningMedium
        ReasoningLevel.HIGH -> ReasoningHigh
        ReasoningLevel.XHIGH -> ReasoningHigh
        ReasoningLevel.MAX -> ReasoningHigh
    }
    // 主题可换图/换色/换尺寸（官方推理强度入口无固定 id，取候选集合）
    ThemedIcon(
        imageVector = vector,
        contentDescription = null,
        imageUrl = themeIcons.effectiveReasoningImageUrl,
        tint = themeIcons.effectiveReasoningTint?.let { Color(it) },
        scale = themeIcons.effectiveReasoningScale,
    )
}

private fun ReasoningLevel.icon(): ImageVector = when (this) {
    ReasoningLevel.OFF -> HugeIcons.Idea
    ReasoningLevel.AUTO -> HugeIcons.Idea01
    ReasoningLevel.LOW -> ReasoningLow
    ReasoningLevel.MEDIUM -> ReasoningMedium
    ReasoningLevel.HIGH -> ReasoningHigh
    ReasoningLevel.XHIGH -> ReasoningHigh
    ReasoningLevel.MAX -> ReasoningHigh
}

private fun ReasoningLevel.shape(): RoundedPolygon = when (this) {
    ReasoningLevel.OFF -> MaterialShapes.Circle
    ReasoningLevel.AUTO -> MaterialShapes.Cookie4Sided
    ReasoningLevel.LOW -> MaterialShapes.Cookie6Sided
    ReasoningLevel.MEDIUM -> MaterialShapes.Cookie7Sided
    ReasoningLevel.HIGH -> MaterialShapes.Cookie9Sided
    ReasoningLevel.XHIGH -> MaterialShapes.Cookie12Sided
    ReasoningLevel.MAX -> MaterialShapes.SoftBurst
}

@Composable
internal fun ReasoningLevel.label(): String = when (this) {
    ReasoningLevel.OFF -> stringResource(R.string.reasoning_off)
    ReasoningLevel.AUTO -> stringResource(R.string.reasoning_auto)
    ReasoningLevel.LOW -> stringResource(R.string.reasoning_light)
    ReasoningLevel.MEDIUM -> stringResource(R.string.reasoning_medium)
    ReasoningLevel.HIGH -> stringResource(R.string.reasoning_heavy)
    ReasoningLevel.XHIGH -> stringResource(R.string.reasoning_xhigh)
    ReasoningLevel.MAX -> stringResource(R.string.reasoning_max)
}

@Composable
@Preview(showBackground = true)
private fun ReasoningPickerPreview() {
    MaterialTheme {
        var level by remember { mutableStateOf(ReasoningLevel.AUTO) }
        ReasoningPicker(
            reasoningLevel = level,
            onUpdateReasoningLevel = { level = it }
        )
    }
}
