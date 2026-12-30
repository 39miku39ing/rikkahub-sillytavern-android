package me.rerere.rikkahub.ui.components.ui

import me.rerere.rikkahub.ui.theme.pageCardGlass
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastForEachIndexed
import me.rerere.rikkahub.data.datastore.DisplayMaterialMode
import me.rerere.rikkahub.ui.context.LocalDisplaySettings
import me.rerere.rikkahub.ui.theme.CustomColors
import me.rerere.rikkahub.ui.theme.LiquidGlassIconBadge
import me.rerere.rikkahub.ui.theme.LocalDarkMode
import me.rerere.rikkahub.ui.theme.readableText
import me.rerere.rikkahub.ui.theme.LocalMaterialMode
import me.rerere.rikkahub.ui.theme.hasMaterialBorder
import me.rerere.rikkahub.ui.theme.isGlass
import me.rerere.rikkahub.ui.theme.liquidGlassPressScale

private val CardGroupCorner = 22.dp
private val CardGroupItemSpacing = 3.dp
private val CardGroupInnerCorner = 6.dp

private data class CardGroupItem(
    val onClick: (() -> Unit)?,
    val modifier: Modifier,
    val overlineContent: (@Composable () -> Unit)?,
    val headlineContent: (@Composable () -> Unit)?,
    val supportingContent: (@Composable () -> Unit)?,
    val leadingContent: (@Composable () -> Unit)?,
    val trailingContent: (@Composable () -> Unit)?,
    val colors: ListItemColors?,
    // 不为空时是表单项，标题行下方接这块内容
    val formContent: (@Composable ColumnScope.() -> Unit)? = null,
)

@DslMarker
private annotation class CardGroupDsl

@CardGroupDsl
interface CardGroupScope {
    fun item(
        onClick: (() -> Unit)? = null,
        modifier: Modifier = Modifier,
        overlineContent: (@Composable () -> Unit)? = null,
        supportingContent: (@Composable () -> Unit)? = null,
        leadingContent: (@Composable () -> Unit)? = null,
        trailingContent: (@Composable () -> Unit)? = null,
        colors: ListItemColors? = null,
        headlineContent: @Composable () -> Unit,
    )

    // 表单项：标题行下方带一块自定义内容（输入框、滑块等），不传标题时整项都是自定义内容
    fun formItem(
        modifier: Modifier = Modifier,
        headlineContent: (@Composable () -> Unit)? = null,
        supportingContent: (@Composable () -> Unit)? = null,
        leadingContent: (@Composable () -> Unit)? = null,
        trailingContent: (@Composable () -> Unit)? = null,
        content: @Composable ColumnScope.() -> Unit,
    )
}

private class CardGroupScopeImpl : CardGroupScope {
    val items = mutableListOf<CardGroupItem>()

    override fun item(
        onClick: (() -> Unit)?,
        modifier: Modifier,
        overlineContent: (@Composable () -> Unit)?,
        supportingContent: (@Composable () -> Unit)?,
        leadingContent: (@Composable () -> Unit)?,
        trailingContent: (@Composable () -> Unit)?,
        colors: ListItemColors?,
        headlineContent: @Composable () -> Unit,
    ) {
        items.add(
            CardGroupItem(
                onClick = onClick,
                modifier = modifier,
                overlineContent = overlineContent,
                headlineContent = headlineContent,
                supportingContent = supportingContent,
                leadingContent = leadingContent,
                trailingContent = trailingContent,
                colors = colors,
            )
        )
    }

    override fun formItem(
        modifier: Modifier,
        headlineContent: (@Composable () -> Unit)?,
        supportingContent: (@Composable () -> Unit)?,
        leadingContent: (@Composable () -> Unit)?,
        trailingContent: (@Composable () -> Unit)?,
        content: @Composable ColumnScope.() -> Unit,
    ) {
        items.add(
            CardGroupItem(
                onClick = null,
                modifier = modifier,
                overlineContent = null,
                headlineContent = headlineContent,
                supportingContent = supportingContent,
                leadingContent = leadingContent,
                trailingContent = trailingContent,
                colors = null,
                formContent = content,
            )
        )
    }
}

// 带开关的项，点整行也能切换
fun CardGroupScope.switchItem(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    supportingContent: (@Composable () -> Unit)? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    headlineContent: @Composable () -> Unit,
) = item(
    onClick = if (enabled) {
        { onCheckedChange(!checked) }
    } else null,
    modifier = modifier,
    supportingContent = supportingContent,
    leadingContent = leadingContent,
    trailingContent = {
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    },
    headlineContent = headlineContent,
)

// 分组里第 index 项的形状，给不方便走 CardGroup 的列表（比如可拖拽排序的）用
fun cardGroupItemShape(index: Int, count: Int): RoundedCornerShape {
    val top = if (index == 0) CardGroupCorner else CardGroupInnerCorner
    val bottom = if (index == count - 1) CardGroupCorner else CardGroupInnerCorner
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

// 列表项开头带圆形底色的图标（液态玻璃模式下自动加工为 iOS 26 晶块方圆玻璃徽章）
@Composable
fun CardGroupIcon(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
) {
    val isGlass = LocalMaterialMode.current.isGlass
    val dark = LocalDarkMode.current
    val animatedContainerColor by animateColorAsState(
        targetValue = containerColor,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
    )
    val animatedContentColor by animateColorAsState(
        targetValue = contentColor,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
    )
    if (isGlass) {
        // Opus 5.5 Round 3：30dp 圆角 8dp 晶块徽章；尊重调用方传入的语义色（如 SettingPage 彩色图标、error 色等）并自动匹配对比前景
        val iconShape = RoundedCornerShape(8.dp)
        val scheme = MaterialTheme.colorScheme
        val isDefaultThemePair =
            (containerColor == scheme.secondaryContainer && contentColor == scheme.onSecondaryContainer) ||
                (containerColor == scheme.primaryContainer && contentColor == scheme.onPrimaryContainer) ||
                (containerColor == scheme.tertiaryContainer && contentColor == scheme.onTertiaryContainer)
        val badgeAccent = when {
            containerColor == scheme.errorContainer ||
                contentColor == scheme.error ||
                contentColor == scheme.onErrorContainer -> scheme.error

            contentColor != scheme.onSecondaryContainer &&
                contentColor != scheme.onPrimaryContainer &&
                contentColor != scheme.onTertiaryContainer &&
                contentColor != scheme.onSurface &&
                contentColor != scheme.onSurfaceVariant &&
                contentColor != Color.Unspecified -> animatedContentColor

            !isDefaultThemePair &&
                containerColor != scheme.secondaryContainer &&
                containerColor != scheme.primaryContainer &&
                containerColor != scheme.tertiaryContainer &&
                containerColor != scheme.surfaceBright &&
                containerColor != scheme.surfaceContainer &&
                containerColor != Color.Unspecified -> animatedContainerColor

            containerColor == scheme.tertiaryContainer -> scheme.tertiary
            else -> scheme.primary
        }
        val badgeLum = 0.299f * badgeAccent.red + 0.587f * badgeAccent.green + 0.114f * badgeAccent.blue
        val iconTint = if (badgeLum > 0.62f) Color(0xFF1C1C1E) else Color.White
        val badgeBrush = Brush.verticalGradient(
            colors = listOf(
                badgeAccent.copy(alpha = 0.88f),
                badgeAccent,
            )
        )
        Box(
            modifier = modifier
                .size(30.dp)
                .clip(iconShape)
                .background(badgeBrush, iconShape)
                .border(
                    width = 0.5.dp,
                    brush = Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.48f), Color.Transparent)
                    ),
                    shape = iconShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(17.dp),
                tint = iconTint,
            )
        }
    } else {
        Box(
            modifier = modifier
                .size(40.dp)
                .background(animatedContainerColor, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = animatedContentColor,
            )
        }
    }
}

// 标题行右侧显示当前取值的小标签，比如滑块的数值
@Composable
fun CardGroupValue(
    text: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            // 等宽数字，拖动滑块时标签宽度不跳
            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
            maxLines = 1,
        )
    }
}

@Composable
private fun CardGroupFormItem(
    item: CardGroupItem,
    formContent: @Composable ColumnScope.() -> Unit,
    count: Int,
    index: Int,
) {
    val materialMode = LocalMaterialMode.current
    val isGlass = materialMode.isGlass
    val shape = cardGroupItemShape(index, count)
    val surfaceAlpha =
        (LocalDisplaySettings.current.interfaceSurfaceOpacity / 100f).coerceIn(0f, 0.95f)
    val base = CustomColors.listItemColors.containerColor
    val containerColor = when {
        isGlass -> Color.Transparent
        materialMode == DisplayMaterialMode.FLAT -> base
        else -> base.copy(alpha = surfaceAlpha)
    }

    Surface(
        modifier = item.modifier.fillMaxWidth(),
        shape = if (isGlass) RoundedCornerShape(0.dp) else shape,
        color = containerColor,
        border = if (!isGlass && materialMode.hasMaterialBorder) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f))
        } else null,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (item.headlineContent != null || item.leadingContent != null || item.trailingContent != null) {
                Row(
                    // 和 ListItem 一致：带说明文字时，两侧内容靠上对齐
                    verticalAlignment = if (item.supportingContent != null) Alignment.Top else Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    item.leadingContent?.invoke()
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        item.headlineContent?.let { headline ->
                            ProvideTextStyle(MaterialTheme.typography.bodyLarge, headline)
                        }
                        item.supportingContent?.let { supporting ->
                            CompositionLocalProvider(
                                LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant
                            ) {
                                ProvideTextStyle(MaterialTheme.typography.bodyMedium, supporting)
                            }
                        }
                    }
                    item.trailingContent?.invoke()
                }
            }
            formContent()
        }
    }
}

@Composable
private fun CardGroupListItem(
    item: CardGroupItem,
    count: Int,
    index: Int,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val materialMode = LocalMaterialMode.current
    if (materialMode.isGlass) {
        // Opus 5.5 Round 3：紧凑原生 iOS 设置行高（单行 52dp / 双行 64dp，上下 11dp），浅色加白色微光阴影防花窗壁纸吃字
        // 同步尊重用户显式设置的 globalTextColor 以及调用方传入的 item.colors
        val dark = LocalDarkMode.current
        val lightHalo = if (!dark) Shadow(color = Color.White.copy(alpha = 0.60f), offset = Offset(0f, 0.5f), blurRadius = 2.5f) else null
        val explicitGlobalText = LocalDisplaySettings.current.globalTextColor?.toComposeColor()?.readableText(LocalDarkMode.current)
        val defaultTitleColor = explicitGlobalText
            ?: if (dark) Color.White.copy(alpha = 0.92f) else Color.Black.copy(alpha = 0.88f)
        val defaultSubColor = explicitGlobalText?.copy(alpha = 0.74f)
            ?: if (dark) Color(0xFFEBEBF5).copy(alpha = 0.68f) else Color(0xFF3C3C43).copy(alpha = 0.68f)
        val titleColor = item.colors?.headlineColor?.takeIf { it != Color.Unspecified } ?: defaultTitleColor
        val subColor = item.colors?.supportingTextColor?.takeIf { it != Color.Unspecified } ?: defaultSubColor
        val overlineColor = item.colors?.overlineColor?.takeIf { it != Color.Unspecified } ?: subColor
        val explicitTrailingColor = item.colors?.trailingIconColor?.takeIf { it != Color.Unspecified }
        Row(
            modifier = item.modifier
                .fillMaxWidth()
                .heightIn(min = if (item.supportingContent != null) 62.dp else 50.dp)
                .then(
                    if (item.onClick != null) {
                        Modifier.clickable(
                            interactionSource = interactionSource,
                            indication = LocalIndication.current,
                            onClick = item.onClick,
                        )
                    } else Modifier
                )
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item.leadingContent?.invoke()
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                item.overlineContent?.let { overline ->
                    CompositionLocalProvider(LocalContentColor provides overlineColor) {
                        ProvideTextStyle(
                            MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.sp,
                                shadow = lightHalo,
                            ),
                            overline,
                        )
                    }
                }
                item.headlineContent?.let { headline ->
                    CompositionLocalProvider(LocalContentColor provides titleColor) {
                        ProvideTextStyle(
                            MaterialTheme.typography.bodyLarge.copy(
                                fontSize = 17.sp,
                                lineHeight = 22.sp,
                                fontWeight = FontWeight.Medium,
                                shadow = lightHalo,
                            ),
                            headline,
                        )
                    }
                }
                item.supportingContent?.let { supporting ->
                    CompositionLocalProvider(LocalContentColor provides subColor) {
                        ProvideTextStyle(
                            MaterialTheme.typography.bodySmall.copy(
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                                shadow = lightHalo,
                            ),
                            supporting,
                        )
                    }
                }
            }
            if (explicitTrailingColor != null) {
                CompositionLocalProvider(LocalContentColor provides explicitTrailingColor) {
                    item.trailingContent?.invoke()
                }
            } else {
                item.trailingContent?.invoke()
            }
        }
        return
    }

    val isFirst = index == 0
    val isLast = index == count - 1

    val isPressed by interactionSource.collectIsPressedAsState()

    val showBorder = materialMode.hasMaterialBorder
    val surfaceAlpha =
        (LocalDisplaySettings.current.interfaceSurfaceOpacity / 100f).coerceIn(0f, 0.95f)

    val topCorner by animateDpAsState(
        targetValue = if (isPressed || count == 1 || isFirst) CardGroupCorner else CardGroupInnerCorner,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
    )
    val bottomCorner by animateDpAsState(
        targetValue = if (isPressed || count == 1 || isLast) CardGroupCorner else CardGroupInnerCorner,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
    )

    val dynamicShape = RoundedCornerShape(
        topStart = topCorner,
        topEnd = topCorner,
        bottomStart = bottomCorner,
        bottomEnd = bottomCorner,
    )
    val baseColors = item.colors ?: CustomColors.listItemColors
    val containerColor =
        if (showBorder) baseColors.containerColor.copy(alpha = surfaceAlpha)
        else baseColors.containerColor

    ListItem(
        headlineContent = item.headlineContent ?: {},
        modifier = item.modifier
            .fillMaxWidth()
            .clip(dynamicShape)
            .then(
                if (showBorder) {
                    Modifier.border(
                        BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f)),
                        dynamicShape,
                    )
                } else Modifier
            )
            .then(
                if (item.onClick != null) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = LocalIndication.current,
                        onClick = item.onClick,
                    )
                } else Modifier
            ),
        overlineContent = item.overlineContent,
        supportingContent = item.supportingContent,
        leadingContent = item.leadingContent,
        trailingContent = item.trailingContent,
        colors = baseColors.copy(containerColor = containerColor),
    )
}

@Composable
fun CardGroup(
    modifier: Modifier = Modifier,
    title: (@Composable () -> Unit)? = null,
    content: CardGroupScope.() -> Unit,
) {
    val scope = CardGroupScopeImpl()
    scope.content()

    val isGlass = LocalMaterialMode.current.isGlass
    val dark = LocalDarkMode.current
    val displaySettings = LocalDisplaySettings.current
    Column(modifier = modifier) {
        if (title != null) {
            if (isGlass) {
                // Opus 5.5 Round 3：分组标题 13sp Semibold #3C3C43 α 0.75 + 浅色白色微光阴影，左边距对齐卡片文字
                val explicitGlobalText = displaySettings.globalTextColor?.toComposeColor()?.readableText(LocalDarkMode.current)
                val sectionTitleColor = explicitGlobalText?.copy(alpha = 0.80f) ?: if (dark) {
                    Color(0xFFEBEBF5).copy(alpha = 0.75f)
                } else {
                    Color(0xFF3C3C43).copy(alpha = 0.75f)
                }
                val titleHalo = if (!dark) Shadow(color = Color.White.copy(alpha = 0.65f), offset = Offset(0f, 0.5f), blurRadius = 3f) else null
                CompositionLocalProvider(LocalContentColor provides sectionTitleColor) {
                    ProvideTextStyle(
                        MaterialTheme.typography.labelMedium.copy(
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.3.sp,
                            shadow = titleHalo,
                        )
                    ) {
                        Box(modifier = Modifier.padding(start = 18.dp, top = 8.dp, bottom = 7.dp)) {
                            title()
                        }
                    }
                }
            } else {
                CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.primary) {
                    ProvideTextStyle(MaterialTheme.typography.titleSmallEmphasized) {
                        Box(modifier = Modifier.padding(start = 6.dp, top = 8.dp, bottom = 8.dp)) {
                            title()
                        }
                    }
                }
            }
        }
        val count = scope.items.size
        if (isGlass && count > 0) {
            // 保持用户偏好的设置页高通透液态玻璃卡片，同时让深/浅色卡片都响应 interfaceSurfaceOpacity（默认 66% 精确映射到原始默认值）
            val groupShape = RoundedCornerShape(24.dp)
            val dividerColor = if (dark) Color.White.copy(alpha = 0.12f) else Color(0xFF3C3C43).copy(alpha = 0.18f)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .pageCardGlass(groupShape),
            ) {
                scope.items.fastForEachIndexed { index, item ->
                    val formContent = item.formContent
                    if (formContent != null) {
                        CardGroupFormItem(item = item, formContent = formContent, count = count, index = index)
                    } else {
                        CardGroupListItem(item = item, count = count, index = index)
                    }
                    if (index != count - 1) {
                        // Opus 5.5 Round 3：0.5dp 分隔线左缩进 58dp 精准对齐文字起点
                        val startIndent = if (item.leadingContent != null) 58.dp else 14.dp
                        HorizontalDivider(
                            modifier = Modifier.padding(start = startIndent, end = 14.dp),
                            thickness = 0.5.dp,
                            color = dividerColor,
                        )
                    }
                }
            }
        } else {
            scope.items.fastForEachIndexed { index, item ->
                val formContent = item.formContent
                if (formContent != null) {
                    CardGroupFormItem(item = item, formContent = formContent, count = count, index = index)
                } else {
                    CardGroupListItem(item = item, count = count, index = index)
                }
                if (index != count - 1) {
                    Spacer(modifier = Modifier.height(CardGroupItemSpacing))
                }
            }
        }
    }
}

@Preview(showBackground = true, showSystemUi = true)
@Composable
private fun CardGroupPreview() {
    Scaffold(
        topBar = {
            LargeFlexibleTopAppBar(
                title = {
                    Text("Card Group")
                },
                colors = CustomColors.topBarColors,
            )
        },
        containerColor = CustomColors.topBarColors.containerColor,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
        ) {
            CardGroup(
                modifier = Modifier.padding(horizontal = 16.dp),
                title = { Text("About") },
            ) {
                item(
                    headlineContent = { Text("第一项") },
                )
                item(
                    headlineContent = { Text("第二项") },
                    supportingContent = { Text("支持文本") },
                )
                item(
                    onClick = {},
                    headlineContent = { Text("第三项") },
                    trailingContent = { Text("→") },
                )
            }
        }
    }
}
