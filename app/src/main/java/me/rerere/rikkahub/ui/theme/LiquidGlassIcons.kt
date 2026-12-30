package me.rerere.rikkahub.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * iOS 26 纯净透明（Clear Look）液态玻璃图标光学加工模块：
 * 严守克制配色纪律——默认采用无杂色纯净水晶玻璃体（浅色晶白冰透 / 深色曜石微光），
 * 仅在激活态或警示态轻叠单一主题强调色，彻底杜绝彩虹糖果色堆砌。
 */

/**
 * 3D 纯净液态玻璃容器壳：包裹任意 SVG / Logo / 矢量图标（如 `AutoAIIcon` 预设模型图标），
 * 叠加左上 120° 镜面高光斜角描边 + 顶层弯月弧面反光 + 柔和接地阴影。
 *
 * [accentColor] 为 [Color.Unspecified] 时呈现纯净无色水晶玻璃；传入主题色时仅作克制微染色。
 */
@Composable
fun LiquidGlassMediaBadge(
    modifier: Modifier = Modifier,
    accentColor: Color = Color.Unspecified,
    tintStrength: Float = 0f,
    shape: Shape = RoundedCornerShape(10.dp),
    size: Dp? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val dark = LocalDarkMode.current
    val hasTint = accentColor != Color.Unspecified && tintStrength > 0.01f
    val s = tintStrength.coerceIn(0f, 1f)

    val bodyBrush = if (dark) {
        if (hasTint) {
            Brush.linearGradient(
                colorStops = arrayOf(
                    0.0f to accentColor.copy(alpha = 0.34f * s + 0.10f),
                    0.52f to accentColor.copy(alpha = 0.18f * s + 0.06f),
                    1.0f to Color(0xFF0A1324).copy(alpha = 0.56f),
                ),
                start = Offset(0f, 0f),
                end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY),
            )
        } else {
            Brush.linearGradient(
                colorStops = arrayOf(
                    0.0f to Color.White.copy(alpha = 0.18f),
                    0.48f to Color.White.copy(alpha = 0.08f),
                    1.0f to Color(0xFF091120).copy(alpha = 0.44f),
                ),
                start = Offset(0f, 0f),
                end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY),
            )
        }
    } else {
        if (hasTint) {
            Brush.linearGradient(
                colorStops = arrayOf(
                    0.0f to Color.White.copy(alpha = 0.90f),
                    0.45f to accentColor.copy(alpha = 0.14f * s + 0.04f),
                    1.0f to accentColor.copy(alpha = 0.22f * s + 0.06f),
                ),
                start = Offset(0f, 0f),
                end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY),
            )
        } else {
            Brush.linearGradient(
                colorStops = arrayOf(
                    0.0f to Color.White.copy(alpha = 0.88f),
                    0.50f to Color(0xFFF3F7FC).copy(alpha = 0.56f),
                    1.0f to Color(0xFFE3ECF6).copy(alpha = 0.48f),
                ),
                start = Offset(0f, 0f),
                end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY),
            )
        }
    }

    // 120° 左上镜面高光弧 + 右下玻璃厚度微暗边
    val rimBrush = Brush.linearGradient(
        colorStops = arrayOf(
            0.0f to Color.White.copy(alpha = if (dark) 0.56f else 0.98f),
            0.36f to if (hasTint) accentColor.copy(alpha = 0.26f * s + 0.08f) else Color.White.copy(alpha = if (dark) 0.18f else 0.48f),
            0.76f to if (dark) Color.White.copy(alpha = 0.05f) else Color.Black.copy(alpha = 0.055f),
            1.0f to if (dark) Color.Black.copy(alpha = 0.26f) else Color.Black.copy(alpha = 0.11f),
        ),
        start = Offset(0f, 0f),
        end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY),
    )

    val shadowMod = if (!dark) {
        Modifier.shadow(
            elevation = 3.dp,
            shape = shape,
            clip = false,
            ambientColor = Color(0xFF0A1D36).copy(alpha = 0.10f),
            spotColor = Color(0xFF0A1D36).copy(alpha = 0.14f),
        )
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .then(if (size != null) Modifier.size(size) else Modifier)
            .then(shadowMod)
            .clip(shape)
            .background(bodyBrush, shape)
            .border(width = 0.85.dp, brush = rimBrush, shape = shape),
        contentAlignment = Alignment.Center,
    ) {
        if (hasTint) {
            Canvas(modifier = Modifier.matchParentSize()) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            accentColor.copy(alpha = (if (dark) 0.28f else 0.16f) * s),
                            Color.Transparent,
                        ),
                        center = Offset(this.size.width * 0.78f, this.size.height * 0.84f),
                        radius = this.size.minDimension * 0.65f,
                    ),
                )
            }
        }

        content()

        // 顶层左上弯月弧面玻璃反光
        Canvas(modifier = Modifier.matchParentSize()) {
            drawOval(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = if (dark) 0.24f else 0.56f),
                        Color.White.copy(alpha = 0f),
                    ),
                    startY = 0f,
                    endY = this.size.height * 0.44f,
                ),
                topLeft = Offset(this.size.width * 0.08f, this.size.height * 0.04f),
                size = Size(this.size.width * 0.84f, this.size.height * 0.38f),
            )
        }
    }
}

/**
 * 液态玻璃方圆/圆形晶块图标徽章（默认纯净透明水晶，仅在激活态/警示态轻染单一主题色）。
 */
@Composable
fun LiquidGlassIconBadge(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    accentColor: Color = Color.Unspecified,
    tintStrength: Float = 0f,
    contentColor: Color = Color.Unspecified,
    size: Dp = 36.dp,
    iconSize: Dp = (size.value * 0.52f).dp,
    cornerRadius: Dp = (size.value * 0.30f).dp,
    circular: Boolean = false,
    contentDescription: String? = null,
) {
    val dark = LocalDarkMode.current
    val shape: Shape = if (circular) CircleShape else RoundedCornerShape(cornerRadius)
    val hasTint = accentColor != Color.Unspecified && tintStrength > 0.01f
    // Opus 5.5：浅色下 Clear Look 图标保留纯净水晶外形，内部线条改为主色 α 0.9（深色用纯白），提升可点感知
    val resolvedGlyph = when {
        contentColor != Color.Unspecified -> contentColor
        hasTint && accentColor == MaterialTheme.colorScheme.error -> accentColor
        hasTint && !dark -> accentColor.copy(alpha = 0.92f)
        dark -> Color.White.copy(alpha = 0.92f)
        else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.90f)
    }

    LiquidGlassMediaBadge(
        modifier = modifier,
        accentColor = accentColor,
        tintStrength = tintStrength,
        shape = shape,
        size = size,
    ) {
        LiquidGlassSymbol(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(iconSize),
            tint = resolvedGlyph,
        )
    }
}

/**
 * 液态玻璃晶面矢量图标：
 * 用离屏合成 + 斜向晶面光泽渐变（SrcIn）加工普通线条图标，呈现通透微光层次。
 */
@Composable
fun LiquidGlassSymbol(
    imageVector: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) {
    val isGlass = LocalMaterialMode.current.isGlass
    val dark = LocalDarkMode.current
    if (!isGlass) {
        Icon(
            imageVector = imageVector,
            contentDescription = contentDescription,
            modifier = modifier,
            tint = tint,
        )
        return
    }

    val topGleam = if (dark) {
        Color(
            red = (tint.red + 0.18f).coerceAtMost(1f),
            green = (tint.green + 0.20f).coerceAtMost(1f),
            blue = (tint.blue + 0.24f).coerceAtMost(1f),
            alpha = tint.alpha,
        )
    } else {
        Color(
            red = (tint.red + 0.10f).coerceAtMost(1f),
            green = (tint.green + 0.10f).coerceAtMost(1f),
            blue = (tint.blue + 0.12f).coerceAtMost(1f),
            alpha = tint.alpha,
        )
    }
    val bottomDepth = if (dark) {
        tint.copy(alpha = (tint.alpha * 0.82f).coerceIn(0.55f, 1f))
    } else {
        tint.copy(alpha = (tint.alpha * 0.92f).coerceIn(0.65f, 1f))
    }

    Icon(
        imageVector = imageVector,
        contentDescription = contentDescription,
        tint = tint,
        modifier = modifier
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .drawWithCache {
                val sheenBrush = Brush.linearGradient(
                    colorStops = arrayOf(
                        0.0f to topGleam,
                        0.45f to tint,
                        1.0f to bottomDepth,
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(size.width, size.height),
                )
                onDrawWithContent {
                    drawContent()
                    drawRect(brush = sheenBrush, blendMode = BlendMode.SrcIn)
                }
            },
    )
}

/**
 * 纯绘制层着色版本的 [LiquidGlassSymbol]：
 * - 通过 [tintProvider] 将颜色读取延迟到 Draw 阶段，使颜色动画在 120Hz 下零重组；
 * - 固定几何明暗光泽 Brush 缓存在 `drawWithCache` 中，且按需复用上一次 `ColorFilter`，避免逐帧 Brush/Array/Shader 分配。
 */
@Composable
fun LiquidGlassSymbol(
    imageVector: ImageVector,
    contentDescription: String?,
    tintProvider: () -> Color,
    modifier: Modifier = Modifier,
) {
    val isGlass = LocalMaterialMode.current.isGlass
    val dark = LocalDarkMode.current
    val painter = rememberVectorPainter(imageVector)
    val semanticsModifier = if (contentDescription != null) {
        Modifier.semantics {
            this.contentDescription = contentDescription
            this.role = Role.Image
        }
    } else {
        Modifier
    }

    if (!isGlass) {
        Box(
            modifier = modifier
                .then(semanticsModifier)
                .drawWithCache {
                    var lastTint = Color.Unspecified
                    var cachedFilter: ColorFilter? = null
                    onDrawBehind {
                        val tint = tintProvider()
                        if (tint != lastTint || cachedFilter == null) {
                            lastTint = tint
                            cachedFilter = ColorFilter.tint(tint)
                        }
                        with(painter) {
                            draw(
                                size = size,
                                colorFilter = cachedFilter,
                            )
                        }
                    }
                },
        )
        return
    }

    Box(
        modifier = modifier
            .then(semanticsModifier)
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .drawWithCache {
                // 仅依赖尺寸与暗亮主题的固定明暗调制层，颜色动画期间零 Brush / Array / Shader 分配
                val sheenOverlayBrush = Brush.linearGradient(
                    colorStops = arrayOf(
                        0.0f to Color.White.copy(alpha = if (dark) 0.22f else 0.14f),
                        0.45f to Color.Transparent,
                        1.0f to Color.Black.copy(alpha = if (dark) 0.18f else 0.08f),
                    ),
                    start = Offset.Zero,
                    end = Offset(size.width, size.height),
                )
                var lastTint = Color.Unspecified
                var cachedFilter: ColorFilter? = null
                onDrawBehind {
                    val tint = tintProvider()
                    if (tint != lastTint || cachedFilter == null) {
                        lastTint = tint
                        cachedFilter = ColorFilter.tint(tint)
                    }
                    with(painter) {
                        draw(
                            size = size,
                            colorFilter = cachedFilter,
                        )
                    }
                    drawRect(
                        brush = sheenOverlayBrush,
                        blendMode = BlendMode.SrcAtop,
                    )
                }
            },
    )
}
