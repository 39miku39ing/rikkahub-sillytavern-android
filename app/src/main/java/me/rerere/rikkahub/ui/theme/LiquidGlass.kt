package me.rerere.rikkahub.ui.theme

import android.graphics.Paint
import android.graphics.RuntimeShader
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.LocalHazePerformanceMode
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.blur.material3.Material3
import dev.chrisbanes.haze.glass.GlassDefaults
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.OpticalSizeValue
import dev.chrisbanes.haze.glass.hazeGlass
import dev.chrisbanes.haze.glass.material3.Material3
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import me.rerere.rikkahub.data.datastore.DisplayMaterialMode
import me.rerere.rikkahub.ui.components.richtext.LocalMessageRenderPolicy
import me.rerere.rikkahub.ui.components.richtext.LocalScopedWebViewPresence
import me.rerere.rikkahub.ui.components.richtext.WebViewPresence
import me.rerere.rikkahub.ui.components.richtext.isCurrentScopeWebViewActive
import kotlin.math.cos
import kotlin.math.min

val DisplayMaterialMode.hasMaterialBorder: Boolean
    get() = this == DisplayMaterialMode.TRANSLUCENT || this == DisplayMaterialMode.GLASS

val DisplayMaterialMode.isGlass: Boolean
    get() = this == DisplayMaterialMode.GLASS

val DisplayMaterialMode.isTranslucent: Boolean
    get() = this == DisplayMaterialMode.TRANSLUCENT

/**
 * Three-tier Apple iOS 26 Liquid Glass hierarchy tokens:
 * - [L0_CHROME]: Floating app shells (TopBar, Input Capsule, Drawer Shell, Jumper Orb, Context Menu).
 *                Rim token = 0.22 (directional 120° top-left arc), live Haze refraction, light-mode drop shadow.
 * - [L1_CARD]:   Inset grouped cards (Settings CardGroup containers).
 *                Rim token = 0.10 (whisper-thin directional arc), minimal dark shadow.
 * - [L2_CONTROL]: Controls nested inside L0/L1 glass containers (segmented tracks, drawer dock items, chips).
 *                 Rim token = 0.00 (no border, no refraction — pure vibrancy fill to prevent glass-on-glass).
 */
enum class GlassTier(val rimToken: Float) {
    L0_CHROME(0.22f),
    L1_CARD(0.10f),
    L2_CONTROL(0.00f),
}

val LocalHazeState = compositionLocalOf<HazeState?> { null }

/**
 * 仅采样纯背景层（不含 WebView 硬件层）的独立 HazeState：
 * 当页面存在真实 WebView（前端卡 / Mermaid / HTML 预览）时，顶栏/底栏/浮层玻璃
 * 自动优先采样该纯背景源，继续享受真 GPU 液态玻璃折射且彻底避开 WebView 闪退。
 */
val LocalBackdropOnlyHazeState = compositionLocalOf<HazeState?> { null }

/** 标识当前宿主页面是否被上层全屏 OverlayScene 完全遮盖，用于在 Draw 阶段跳过绘制并暂停后台动画。 */
val LocalSceneCovered = compositionLocalOf<State<Boolean>> { mutableStateOf(false) }

@Immutable
data class LiquidGlassOptics(
    val frost: Float = 0.42f,
    val bend: Float = 0.88f,
    val shine: Float = 0.96f,
    val prism: Boolean = true,
)

val LocalLiquidGlassOptics = compositionLocalOf { LiquidGlassOptics() }

@Composable
fun materialModeBorderStroke(width: Dp = 0.5.dp): BorderStroke? =
    if (LocalMaterialMode.current.hasMaterialBorder) {
        BorderStroke(
            width,
            if (LocalDarkMode.current) Color.White.copy(alpha = 0.08f)
            else Color.Black.copy(alpha = 0.06f),
        )
    } else {
        null
    }

/**
 * Pure vibrancy fill for L2 controls nested inside glass containers (no border, no refraction).
 * Dark mode: white@7% (pressed 14%); Light mode: black@4.5% (pressed 9%).
 */
@Composable
fun Modifier.vibrancyFill(
    shape: Shape = CircleShape,
    pressed: Boolean = false,
    tint: Color = Color.Unspecified,
): Modifier {
    val dark = LocalDarkMode.current
    val fill = when {
        tint != Color.Unspecified -> tint.copy(alpha = if (pressed) 0.24f else 0.15f)
        dark -> Color.White.copy(alpha = if (pressed) 0.14f else 0.075f)
        else -> Color.Black.copy(alpha = if (pressed) 0.09f else 0.045f)
    }
    return this
        .clip(shape)
        .background(fill, shape)
}

/**
 * iOS 26 Liquid Glass unified surface modifier:
 * 1. Light-mode grounding drop shadow (dark mode keeps shadow ultra-subtle, relying on directional rim & luminance)
 * 2. Live GPU backdrop refraction via Haze 2.0 `hazeGlass` (L0/L1 only; L2 uses pure vibrancy)
 * 3. Directional AGSL fallback when hazeGlass is unavailable.
 */
@Composable
fun Modifier.iosLiquidGlass(
    shape: RoundedCornerShape = RoundedCornerShape(24.dp),
    tier: GlassTier = GlassTier.L0_CHROME,
    hazeState: HazeState? = LocalHazeState.current,
    tintColor: Color = Color.Unspecified,
    accentStrength: Float = 0f,
    elevated: Boolean = tier == GlassTier.L0_CHROME,
    smoothing: Float = -1f,
    blurRadius: Dp = 20.dp,
    backdropDepth: Float = 0.58f,
    bodyAlphaOverride: Float = -1f,
    shineMultiplier: Float = 1f,
    motionFactor: Float = 0.5f,
    enableLiveHaze: Boolean = tier != GlassTier.L2_CONTROL,
    frostedBlurOnly: Boolean = false,
    allowLowStaticAlpha: Boolean = false,
    minBlurRadius: Dp = 14.dp,
): Modifier {
    if (tier == GlassTier.L2_CONTROL) {
        return this.vibrancyFill(
            shape = shape,
            tint = if (accentStrength > 0.01f) tintColor else Color.Unspecified,
        )
    }

    val dark = LocalDarkMode.current
    val optics = LocalLiquidGlassOptics.current
    val backdropOnlyHaze = LocalBackdropOnlyHazeState.current
    val effectiveHazeState = if (isCurrentScopeWebViewActive()) backdropOnlyHaze else hazeState
    val canLiveHaze = enableLiveHaze && effectiveHazeState != null

    // 单层精致阴影（合并原双层 .shadow 以减少一半硬件阴影 RenderNode 开销；L1_CARD 用更轻的 4dp 投影）
    val shadowMod = if (elevated) {
        val shadowElevation = if (tier == GlassTier.L1_CARD) 4.dp else 12.dp
        if (dark) {
            Modifier.shadow(
                elevation = shadowElevation,
                shape = shape,
                clip = false,
                ambientColor = Color.Black.copy(alpha = if (tier == GlassTier.L1_CARD) 0.24f else 0.38f),
                spotColor = Color.Black.copy(alpha = if (tier == GlassTier.L1_CARD) 0.28f else 0.44f),
            )
        } else {
            Modifier.shadow(
                elevation = shadowElevation,
                shape = shape,
                clip = false,
                ambientColor = Color.Black.copy(alpha = if (tier == GlassTier.L1_CARD) 0.06f else 0.09f),
                spotColor = Color(0xFF0A1E38).copy(alpha = if (tier == GlassTier.L1_CARD) 0.08f else 0.12f),
            )
        }
    } else {
        Modifier
    }

    val classic = LocalClassicGlass.current
    val hazeMod = if (canLiveHaze && effectiveHazeState != null) {
        val baseContainer = if (tintColor != Color.Unspecified) {
            tintColor
        } else if (dark) {
            Color(0xFF121A2A)
        } else {
            Color(0xFFFFFFFF)
        }
        val liveTintAlpha = when {
            bodyAlphaOverride >= 0f -> bodyAlphaOverride
            accentStrength > 0.01f -> (0.24f + 0.34f * accentStrength).coerceIn(0.20f, 0.58f)
            // Light mode: airy crystal tint (28–42%) so live lens refraction, aurora & artwork shine through!
            !dark -> (0.26f + 0.18f * optics.frost).coerceIn(0.22f, 0.44f)
            tier == GlassTier.L1_CARD -> (0.38f + 0.16f * optics.frost).coerceIn(0.32f, 0.58f)
            else -> (0.30f + 0.16f * optics.frost).coerceIn(0.26f, 0.50f)
        }
        val glassAlpha = if (classic && bodyAlphaOverride < 0f) liveTintAlpha * 0.62f else liveTintAlpha
        val effBlur = (blurRadius.value * (0.68f + 0.78f * optics.frost)).coerceIn(minBlurRadius.value, 36.dp.value).dp
        val perfMode = LocalHazePerformanceMode.current
        if (frostedBlurOnly && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // Large sidebar/drawer surface: real GPU Gaussian blur + single translucent veil (never double-tinted!)
            Modifier
                .hazeBlur(
                    input = HazeInput.Sources(effectiveHazeState),
                    style = HazeBlurStyle.Material3 {
                        blurRadius(effBlur)
                    },
                    performanceMode = perfMode,
                )
                .background(baseContainer.copy(alpha = glassAlpha), shape)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Modifier.hazeGlass(
                input = HazeInput.Sources(effectiveHazeState),
                performanceMode = perfMode,
                style = GlassStyle.Material3(
                    containerColor = baseContainer,
                    tint = baseContainer.copy(alpha = glassAlpha),
                ) {
                    if (dark) {
                        specularIntensity(0.20f * optics.shine * (tier.rimToken / 0.22f))
                        edgeShadow(Color.Black.copy(alpha = 0.20f))
                        ambientResponse(0.08f)
                        contrast(0.06f)
                        whitePoint(-0.10f)
                        chromaMultiplier(1.16f)
                    } else {
                        // Light mode iOS 26 Crystal Glass: rich chromatic refraction + crisp specular + cool glass edge
                        specularIntensity(0.44f * optics.shine * (tier.rimToken / 0.22f))
                        edgeShadow(Color(0xFF10243E).copy(alpha = 0.11f))
                        ambientResponse(0.16f)
                        contrast(0.06f)
                        whitePoint(0.05f)
                        chromaMultiplier(1.24f)
                    }
                    if (optics.prism && tier == GlassTier.L0_CHROME) {
                        chromaticAberrationStrength(if (dark) 0.32f else 0.42f)
                    } else {
                        chromaticAberrationStrength(0f)
                    }
                    optics(
                        GlassDefaults.optics.copy(
                            blurRadius = OpticalSizeValue.Fixed(effBlur),
                            depth = OpticalSizeValue.Fixed(
                                (backdropDepth * optics.bend * (0.62f + 0.42f * motionFactor)).coerceIn(0.24f, 0.94f)
                            ),
                        )
                    )
                    shape(shape)
                },
            )
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Modifier
                .hazeBlur(
                    input = HazeInput.Sources(effectiveHazeState),
                    style = HazeBlurStyle.Material3 {
                        blurRadius(effBlur)
                    },
                )
                .background(baseContainer.copy(alpha = glassAlpha), shape)
        } else {
            Modifier
        }
    } else {
        Modifier
    }

    val effectiveAccent = if (tintColor != Color.Unspecified && accentStrength > 0.01f) tintColor else Color.Transparent

    val hasLiveBackdropNow = canLiveHaze && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    // When Haze already applied the live tinted backdrop, do NOT double-paint bodyAlphaOverride in AGSL!
    // When live backdrop is unavailable (e.g. real WebView active), lift low translucent overrides so
    // underlying scrolling text doesn't bleed sharply through unblurred glass capsules.
    val agslBodyAlpha = when {
        hasLiveBackdropNow -> 0.02f
        bodyAlphaOverride >= 0f && allowLowStaticAlpha -> bodyAlphaOverride
        bodyAlphaOverride >= 0f -> bodyAlphaOverride.coerceAtLeast(if (dark) 0.80f else 0.84f)
        else -> bodyAlphaOverride
    }

    // 当 API 33+ 已启用 Haze 2.0 原生 hazeGlass 时，hazeGlass 自身已包含完整的 GPU 模糊、
    // 透镜折射、镜面高光、边缘阴影与色散；跳过冗余的第二层全尺寸 qyinGlassOverlay AGSL
    // 顶部高光描边由 topSheenRimMod 保留。
    val skipOpticalOverlay = canLiveHaze && !frostedBlurOnly &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    // 顶部 0-24dp 弧面内侧反光 + 1dp 线性渐变顶部高光描边（从上到下 #FFF 0.65 -> 0.08@40% -> 0.0；深色 0.22 -> 0）
    val topSheenRimMod = Modifier.liquidGlassTopSheenRim(shape = shape, dark = dark)

    // 仅在需要 qyinGlassOverlay 时才编译并缓存 RuntimeShader
    val cachedShader = remember(skipOpticalOverlay) {
        if (!skipOpticalOverlay && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            RuntimeShader(QYIN_DIRECTIONAL_GLASS_AGSL)
        } else {
            null
        }
    }

    return this
        .then(shadowMod)
        .clip(shape)
        .then(hazeMod)
        .then(
            if (skipOpticalOverlay) {
                Modifier
            } else {
                Modifier.qyinGlassOverlay(
                    shape = shape,
                    dark = dark,
                    hasLiveBackdrop = hasLiveBackdropNow,
                    rimToken = tier.rimToken * shineMultiplier,
                    material = optics.frost,
                    bend = optics.bend * (0.55f + 0.45f * motionFactor),
                    shine = optics.shine,
                    prismOn = optics.prism && tier == GlassTier.L0_CHROME,
                    smoothing = smoothing,
                    accentColor = effectiveAccent,
                    accentStrength = accentStrength,
                    bodyAlphaOverride = agslBodyAlpha,
                    cachedShader = cachedShader,
                )
            }
        )
        .then(topSheenRimMod)
}

/**
 * Opus 5.5 Round 3 液态玻璃三层光感中的前两层：
 * 1) 顶部 0–24dp 内侧弧面反光（#FFF α 0.18 -> 0；深色 α 0.09 -> 0）
 * 2) 1dp 顶部高光渐变描边（浅色 #FFF α 0.65 -> 0.08@40% -> 0.0；深色 α 0.22 -> 0.0）
 */
fun Modifier.liquidGlassTopSheenRim(
    shape: Shape,
    dark: Boolean,
    sheenHeight: Dp = 24.dp,
): Modifier {
    val rimBrush = if (dark) {
        Brush.verticalGradient(
            0.0f to Color.White.copy(alpha = 0.22f),
            0.48f to Color.White.copy(alpha = 0.04f),
            1.0f to Color.Transparent,
        )
    } else {
        Brush.verticalGradient(
            0.0f to Color.White.copy(alpha = 0.65f),
            0.40f to Color.White.copy(alpha = 0.08f),
            1.0f to Color.Transparent,
        )
    }
    return this
        .drawWithCache {
            val hPx = sheenHeight.toPx().coerceAtMost(size.height * 0.6f).coerceAtLeast(1f)
            val sheenBrush = Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = if (dark) 0.09f else 0.18f),
                    Color.Transparent,
                ),
                startY = 0f,
                endY = hPx,
            )
            onDrawWithContent {
                drawContent()
                drawRect(brush = sheenBrush, size = Size(size.width, hPx))
            }
        }
        .border(width = 1.dp, brush = rimBrush, shape = shape)
}

/**
 * Directional 120° top-left specular arc AGSL optical layer:
 * - No uniform full-perimeter neon border!
 * - Top-left 120° arc fades smoothly from 0.35 -> 0 scaled by [rimToken] (L0=0.22, L1=0.10, L2=0.0)
 * - Bottom-right 0.06 subtle dark edge gives physical glass thickness
 * - Light mode adds 0.5dp outer black@6% hairline + bright inner top-left highlight
 * - Rolled-lip dispersion confined cleanly to outer 6–8dp.
 */
fun Modifier.qyinGlassOverlay(
    shape: CornerBasedShape = RoundedCornerShape(24.dp),
    dark: Boolean = false,
    hasLiveBackdrop: Boolean = true,
    rimToken: Float = GlassTier.L0_CHROME.rimToken,
    material: Float = 0.42f,
    bend: Float = 0.72f,
    shine: Float = 0.96f,
    prismOn: Boolean = true,
    smoothing: Float = -1f,
    accentColor: Color = Color.Transparent,
    accentStrength: Float = 0f,
    bodyAlphaOverride: Float = -1f,
    cachedShader: RuntimeShader? = null,
): Modifier = drawWithCache {
    val w = size.width
    val h = size.height
    if (w < 4f || h < 4f) {
        return@drawWithCache onDrawBehind {}
    }
    val dpx = density.coerceAtLeast(1f)
    val maxR = minOf(w, h) * 0.5f
    val cTL = shape.topStart.toPx(size, this).coerceIn(0f, maxR) / dpx
    val cTR = shape.topEnd.toPx(size, this).coerceIn(0f, maxR) / dpx
    val cBR = shape.bottomEnd.toPx(size, this).coerceIn(0f, maxR) / dpx
    val cBL = shape.bottomStart.toPx(size, this).coerceIn(0f, maxR) / dpx

    val minHalfDp = maxR / dpx
    val isPillOrCircle = cTL >= minHalfDp * 0.90f &&
        cTR >= minHalfDp * 0.90f &&
        cBR >= minHalfDp * 0.90f &&
        cBL >= minHalfDp * 0.90f
    val resolvedSmoothing = if (smoothing >= 0f) smoothing else if (isPillOrCircle) 0.0f else 0.58f

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val shader = cachedShader ?: RuntimeShader(QYIN_DIRECTIONAL_GLASS_AGSL)
        shader.setFloatUniform("uSize", w, h)
        shader.setFloatUniform("uCornersDp", cTL, cTR, cBR, cBL)
        shader.setFloatUniform("uDensity", dpx)
        shader.setFloatUniform("uHasLiveBackdrop", if (hasLiveBackdrop) 1f else 0f)
        shader.setFloatUniform("uRimToken", rimToken.coerceIn(0f, 0.45f))
        shader.setFloatUniform("uMaterial", material.coerceIn(0f, 1f))
        shader.setFloatUniform("uBend", bend.coerceIn(0.2f, 1.3f))
        shader.setFloatUniform("uShine", shine.coerceIn(0.2f, 1.3f))
        shader.setFloatUniform("uPrismOn", if (prismOn) 1f else 0f)
        shader.setFloatUniform("uDarkTheme", if (dark) 1f else 0f)
        shader.setFloatUniform("uSmoothing", resolvedSmoothing)
        shader.setFloatUniform("uBodyAlphaOverride", bodyAlphaOverride)
        val argb = accentColor.toArgb()
        val ar = ((argb ushr 16) and 0xFF) / 255f
        val ag = ((argb ushr 8) and 0xFF) / 255f
        val ab = (argb and 0xFF) / 255f
        shader.setFloatUniform("uAccentTint", ar, ag, ab, accentStrength.coerceIn(0f, 1f))

        val fallbackTint = if (accentStrength > 0.01f) {
            accentColor.copy(alpha = (0.28f + 0.36f * accentStrength).coerceIn(0.20f, 0.78f))
        } else if (dark) {
            Color(0xFF121A2A).copy(alpha = if (bodyAlphaOverride >= 0f) bodyAlphaOverride else 0.72f)
        } else {
            Color.White.copy(alpha = if (bodyAlphaOverride >= 0f) bodyAlphaOverride else 0.72f)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.shader = shader
        }
        onDrawBehind {
            drawIntoCanvas { canvas ->
                if (canvas.nativeCanvas.isHardwareAccelerated) {
                    canvas.nativeCanvas.drawRect(0f, 0f, size.width, size.height, paint)
                } else {
                    drawRect(fallbackTint)
                }
            }
        }
    } else {
        val baseTint = if (accentStrength > 0.01f) {
            accentColor.copy(alpha = (0.28f + 0.36f * accentStrength).coerceIn(0.20f, 0.78f))
        } else if (dark) {
            Color(0xFF121A2A).copy(alpha = if (hasLiveBackdrop) 0.24f else 0.84f)
        } else {
            Color.White.copy(alpha = if (hasLiveBackdrop) 0.56f else 0.90f)
        }
        onDrawBehind { drawRect(baseTint) }
    }
}

private val LiquidGlassPressSpringSpec = spring<Float>(
    dampingRatio = Spring.DampingRatioMediumBouncy,
    stiffness = Spring.StiffnessMedium,
)

fun Modifier.liquidGlassPressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.95f,
): Modifier = this then LiquidGlassPressScaleElement(
    interactionSource = interactionSource,
    pressedScale = pressedScale,
)

private data class LiquidGlassPressScaleElement(
    val interactionSource: MutableInteractionSource,
    val pressedScale: Float,
) : ModifierNodeElement<LiquidGlassPressScaleNode>() {
    override fun create(): LiquidGlassPressScaleNode = LiquidGlassPressScaleNode(
        interactionSource = interactionSource,
        pressedScale = pressedScale,
    )

    override fun update(node: LiquidGlassPressScaleNode) {
        node.update(interactionSource, pressedScale)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "liquidGlassPressScale"
        properties["interactionSource"] = interactionSource
        properties["pressedScale"] = pressedScale
    }
}

private class LiquidGlassPressScaleNode(
    private var interactionSource: MutableInteractionSource,
    private var pressedScale: Float,
) : Modifier.Node(), LayoutModifierNode {
    private val scaleAnim = Animatable(1f)
    private var collectJob: Job? = null
    private var animJob: Job? = null
    private var isPressed = false
    private val pressInteractions = mutableListOf<PressInteraction.Press>()

    override fun onAttach() {
        startCollectingInteractions()
    }

    override fun onDetach() {
        collectJob?.cancel()
        collectJob = null
        animJob?.cancel()
        animJob = null
        pressInteractions.clear()
        isPressed = false
    }

    override fun onReset() {
        // 节点在 ReusableContent / Lazy 列表原地复用时只重置按压与缩放，保留或可自动恢复交互监听
        animJob?.cancel()
        animJob = null
        pressInteractions.clear()
        isPressed = false
        if (isAttached) {
            coroutineScope.launch { scaleAnim.snapTo(1f) }
        }
    }

    fun update(
        newInteractionSource: MutableInteractionSource,
        newPressedScale: Float,
    ) {
        val sourceChanged = interactionSource != newInteractionSource
        val scaleChanged = pressedScale != newPressedScale
        interactionSource = newInteractionSource
        pressedScale = newPressedScale
        if (sourceChanged) {
            collectJob?.cancel()
            collectJob = null
            pressInteractions.clear()
            val wasPressed = isPressed
            isPressed = false
            if (isAttached) {
                if (wasPressed) {
                    animateScale(1f)
                }
                startCollectingInteractions()
            }
        } else {
            if (isAttached && collectJob?.isActive != true) {
                startCollectingInteractions()
            }
            if (scaleChanged && isPressed && isAttached) {
                animateScale(pressedScale)
            }
        }
    }

    private fun startCollectingInteractions() {
        collectJob?.cancel()
        collectJob = coroutineScope.launch {
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> pressInteractions.add(interaction)
                    is PressInteraction.Release -> pressInteractions.remove(interaction.press)
                    is PressInteraction.Cancel -> pressInteractions.remove(interaction.press)
                }
                val nowPressed = pressInteractions.isNotEmpty()
                if (nowPressed != isPressed) {
                    isPressed = nowPressed
                    animateScale(if (nowPressed) pressedScale else 1f)
                }
            }
        }
    }

    private fun animateScale(target: Float) {
        animJob?.cancel()
        animJob = coroutineScope.launch {
            scaleAnim.animateTo(
                targetValue = target,
                animationSpec = LiquidGlassPressSpringSpec,
            )
        }
    }

    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints,
    ): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            placeable.placeWithLayer(0, 0) {
                val s = scaleAnim.value
                scaleX = s
                scaleY = s
            }
        }
    }
}

/**
 * 同 Window 内二级液态玻璃浮层宿主状态：
 * 让二级弹窗（思考深度/模型选择/网络搜索/助手选择/附件更多/消息菜单）直接在主 Activity Window 内渲染，
 * 直连 Haze 2.0 真实 GPU 高斯模糊与折射（取代三星 One UI 上柔焦偏弱的独立 Dialog Window）。
 */
internal class LiquidGlassSheetEntry(
    val id: Int,
    onDismissRequest: () -> Unit,
    backdropOnlyHaze: HazeState?,
    content: @Composable ColumnScope.() -> Unit,
) {
    var onDismissRequest by mutableStateOf(onDismissRequest)
    var backdropOnlyHaze by mutableStateOf(backdropOnlyHaze)
    var content by mutableStateOf(content)
    private var dismissDispatched = false

    fun dispatchDismissOnce() {
        if (dismissDispatched) return
        dismissDispatched = true
        onDismissRequest()
    }
}

class LiquidGlassSheetHostState {
    internal val entries = mutableStateListOf<LiquidGlassSheetEntry>()
    private var nextId = 1

    internal fun createEntry(
        onDismissRequest: () -> Unit,
        backdropOnlyHaze: HazeState?,
        content: @Composable ColumnScope.() -> Unit,
    ): LiquidGlassSheetEntry = LiquidGlassSheetEntry(nextId++, onDismissRequest, backdropOnlyHaze, content)

    internal fun attach(entry: LiquidGlassSheetEntry) {
        if (entry !in entries) {
            entries.add(entry)
        }
    }

    internal fun unregister(entry: LiquidGlassSheetEntry) {
        entries.remove(entry)
    }
}

val LocalLiquidGlassSheetHost = compositionLocalOf<LiquidGlassSheetHostState?> { null }

/**
 * 挂载在 RouteActivity 根部的同 Window 液态玻璃弹窗渲染层（位于主内容 hazeSource 之上）。
 * 严格遵循 Opus 5.5 Round 2 光学参数：
 * - 全屏 Scrim：浅色 #000 α 0.18 / 深色 α 0.40 + 背景 24dp 真 Haze 虚化
 * - 悬浮面板：32dp 圆角、左右 12dp 外边距、40dp Haze 模糊、浅色 #FFF α 0.72 (饱和度 1.7) / 深色 #1C1C1E α 0.70 (饱和度 1.4)
 * - 描边与投影：浅色外 0.5dp #FFF α 0.60 + 内 0.5dp #000 α 0.06；深色 0.5dp #FFF α 0.14
 */
@Composable
fun LiquidGlassSheetOverlayHost(
    hostState: LiquidGlassSheetHostState,
    backdropHazeState: HazeState,
    modifier: Modifier = Modifier,
) {
    val entries = hostState.entries
    if (entries.isEmpty()) return

    val dark = LocalDarkMode.current
    val webViewActive = WebViewPresence.active

    Box(modifier = modifier.fillMaxSize()) {
        val lastIdx = entries.lastIndex
        entries.forEachIndexed { index, entry ->
            key(entry.id) {
                val isTopSheet = index == lastIdx
                val effectiveBackdropHaze = if (webViewActive) entry.backdropOnlyHaze else backdropHazeState
                // 多层嵌套 Sheet 时仅最顶层启用实时 Haze，底层自动静态降级避免多层叠加模糊
                val canLiveHaze = isTopSheet && effectiveBackdropHaze != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                LiquidGlassSheetOverlayItem(
                    entry = entry,
                    backdropHazeState = effectiveBackdropHaze,
                    dark = dark,
                    canLiveHaze = canLiveHaze,
                    isTopSheet = isTopSheet,
                )
            }
        }
    }
}

private enum class SheetMotionPhase {
    Entering,
    Visible,
    Dragging,
    Settling,
    Dismissing,
    Removed,
}

private enum class SheetDragOwner {
    Direct,
    Nested,
}

@Composable
private fun LiquidGlassSheetOverlayItem(
    entry: LiquidGlassSheetEntry,
    backdropHazeState: HazeState?,
    dark: Boolean,
    canLiveHaze: Boolean,
    isTopSheet: Boolean,
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    // 单一归一化隐藏进度（0f = 完全展开，1f = 完全滑出屏幕底部）：
    // - 拖拽期间由同步更新的 dragFraction 作为唯一权威（零逐帧协程调度），并严格区分 Direct / Nested 所有权；
    // - 入场 / 回弹 / 惯性退场由 hiddenFractionAnim 驱动，且仅在 snapTo 同步完成后交接控制权，零首帧闪现与零跳帧。
    val hiddenFractionAnim = remember { Animatable(1f) }
    var phase by remember { mutableStateOf(SheetMotionPhase.Entering) }
    var useDragFraction by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var dragOwner by remember { mutableStateOf<SheetDragOwner?>(null) }
    var sheetHeightPx by remember { mutableFloatStateOf(0f) }
    var anyPointerPressed by remember { mutableStateOf(false) }
    var motionJob by remember { mutableStateOf<Job?>(null) }
    var motionGen by remember { mutableStateOf(0) }

    val shadowBufferPx = remember(density) { with(density) { 24.dp.toPx() } }
    val dismissThresholdMaxPx = remember(density) { with(density) { 88.dp.toPx() } }
    val flingDownThresholdPxPerSec = remember(density) { with(density) { 300.dp.toPx() } }
    val flingUpCancelThresholdPxPerSec = remember(density) { with(density) { -250.dp.toPx() } }

    fun currentHiddenFraction(): Float =
        (if (useDragFraction) dragFraction else hiddenFractionAnim.value).coerceIn(0f, 1f)

    fun sheetTravelPx(): Float = sheetHeightPx + shadowBufferPx

    fun effectiveTravelPx(): Float = sheetTravelPx().coerceAtLeast(1f)

    fun beginDrag(owner: SheetDragOwner): Boolean {
        if (phase == SheetMotionPhase.Dismissing || phase == SheetMotionPhase.Removed) return false
        if (phase == SheetMotionPhase.Dragging) {
            return dragOwner == owner
        }
        val current = currentHiddenFraction()
        dragFraction = current
        useDragFraction = true
        dragOwner = owner
        phase = SheetMotionPhase.Dragging
        motionGen++
        motionJob?.cancel()
        motionJob = null
        return true
    }

    fun applyDragDeltaPx(deltaPx: Float, owner: SheetDragOwner): Float {
        if (!beginDrag(owner)) return 0f
        val travel = effectiveTravelPx()
        val prev = dragFraction
        val next = (prev + deltaPx / travel).coerceIn(0f, 1f)
        dragFraction = next
        return (next - prev) * travel
    }

    fun animateToOpen(initialVelocityPxPerSec: Float, targetPhase: SheetMotionPhase) {
        if (phase == SheetMotionPhase.Dismissing || phase == SheetMotionPhase.Removed) return
        val startFraction = currentHiddenFraction()
        val gen = ++motionGen
        dragOwner = null
        phase = targetPhase
        motionJob?.cancel()
        motionJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            hiddenFractionAnim.snapTo(startFraction)
            if (motionGen != gen) return@launch
            useDragFraction = false
            val fractionVelocity = (initialVelocityPxPerSec / effectiveTravelPx()).coerceIn(-12f, 12f)
            val spec = if (targetPhase == SheetMotionPhase.Entering) {
                spring(
                    dampingRatio = 0.90f,
                    stiffness = 420f,
                    visibilityThreshold = 0.001f,
                )
            } else {
                spring(
                    dampingRatio = 0.88f,
                    stiffness = 480f,
                    visibilityThreshold = 0.001f,
                )
            }
            hiddenFractionAnim.animateTo(
                targetValue = 0f,
                initialVelocity = fractionVelocity,
                animationSpec = spec,
            )
            if (motionGen == gen && phase == targetPhase) {
                phase = SheetMotionPhase.Visible
            }
        }
    }

    fun snapOpenAtRest() {
        if (phase == SheetMotionPhase.Dismissing || phase == SheetMotionPhase.Removed) return
        val gen = ++motionGen
        dragOwner = null
        phase = SheetMotionPhase.Visible
        motionJob?.cancel()
        motionJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            hiddenFractionAnim.snapTo(0f)
            if (motionGen == gen) {
                useDragFraction = false
            }
        }
    }

    fun requestDismiss(initialVelocityPxPerSec: Float = 0f) {
        if (phase == SheetMotionPhase.Dismissing || phase == SheetMotionPhase.Removed) return
        val startFraction = currentHiddenFraction()
        val gen = ++motionGen
        dragOwner = null
        phase = SheetMotionPhase.Dismissing
        motionJob?.cancel()
        motionJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            hiddenFractionAnim.snapTo(startFraction)
            if (motionGen != gen) return@launch
            useDragFraction = false
            if (sheetHeightPx > 0f && startFraction < 0.999f) {
                val fractionVelocity = (initialVelocityPxPerSec / effectiveTravelPx()).coerceIn(0f, 12f)
                hiddenFractionAnim.animateTo(
                    targetValue = 1f,
                    initialVelocity = fractionVelocity,
                    animationSpec = spring(
                        dampingRatio = 1f,
                        stiffness = 400f,
                        visibilityThreshold = 0.001f,
                    ),
                )
            }
            if (motionGen == gen && phase == SheetMotionPhase.Dismissing) {
                phase = SheetMotionPhase.Removed
                entry.dispatchDismissOnce()
            }
        }
    }

    fun settleDrag(velocityPxPerSec: Float) {
        if (phase == SheetMotionPhase.Dismissing || phase == SheetMotionPhase.Removed) return
        val fraction = currentHiddenFraction()
        val travel = effectiveTravelPx()
        val currentOffsetPx = fraction * travel
        val dismissThresholdPx = min(dismissThresholdMaxPx, travel * 0.35f)
        val shouldDismiss = when {
            velocityPxPerSec <= flingUpCancelThresholdPxPerSec -> false
            velocityPxPerSec >= flingDownThresholdPxPerSec -> true
            else -> currentOffsetPx > dismissThresholdPx
        }
        if (shouldDismiss) {
            requestDismiss(initialVelocityPxPerSec = velocityPxPerSec)
        } else {
            animateToOpen(initialVelocityPxPerSec = velocityPxPerSec, targetPhase = SheetMotionPhase.Settling)
        }
    }

    fun recoverInterruptedNestedDrag(expectedGen: Int) {
        if (
            !anyPointerPressed &&
            motionGen == expectedGen &&
            phase == SheetMotionPhase.Dragging &&
            dragOwner == SheetDragOwner.Nested
        ) {
            animateToOpen(
                initialVelocityPxPerSec = 0f,
                targetPhase = SheetMotionPhase.Settling,
            )
        }
    }

    // 高度首次有效测量后再启动入场动画，彻底避免等待测量/内容期间首帧闪现或动画空跑
    LaunchedEffect(Unit) {
        snapshotFlow { sheetHeightPx }.first { it > 0f }
        if (phase == SheetMotionPhase.Entering) {
            animateToOpen(initialVelocityPxPerSec = 0f, targetPhase = SheetMotionPhase.Entering)
        }
    }

    // 仅栈顶 Sheet 拦截返回键（且退场期间保持拦截，防止二次按返回穿透到下层页面）
    BackHandler(enabled = isTopSheet) {
        requestDismiss(initialVelocityPxPerSec = 0f)
    }

    val sheetShape = RoundedCornerShape(32.dp)
    val optics = LocalLiquidGlassOptics.current
    val perfMode = LocalHazePerformanceMode.current
    val cachedSheetShader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            RuntimeShader(QYIN_DIRECTIONAL_GLASS_AGSL)
        } else null
    }
    // 单层真·磨砂液态玻璃（物理磨砂玻璃光学配方）：
    // - 18-22dp 物理磨砂散射半径：既彻底打散底层文字不可辨认，又保留柔和色块与隐约段落层次，绝不糊成平白纸板；
    // - 饱和度提纯 1.48x + 真实喷砂微粒 noiseFactor(0.075f) + 冷调冰透薄雾 #EBF1FA @ 0.22f（深色 #121826 @ 0.38f）；
    // - 叠加 qyinGlassOverlay 120° 弧面高光 + 6-8dp 边缘微色散 + 外缘冷玻璃厚边。
    val panelBase = if (dark) Color(0xFF121826) else Color(0xFFEBF1FA)
    val panelTintAlpha = if (dark) 0.38f else 0.22f
    val vibrancyFilter = remember(dark) {
        ColorFilter.colorMatrix(
            ColorMatrix().apply { setToSaturation(if (dark) 1.32f else 1.48f) }
        )
    }
    val effBlur = (19f * (0.85f + 0.30f * optics.frost)).coerceIn(16f, 24f).dp
    val panelBackdropMod = when {
        canLiveHaze && backdropHazeState != null -> {
            Modifier
                .hazeBlur(
                    input = HazeInput.Sources(backdropHazeState),
                    style = HazeBlurStyle {
                        blurRadius(effBlur)
                        noiseFactor(0.075f)
                        colorEffects(
                            listOf(
                                HazeColorEffect.colorFilter(vibrancyFilter),
                                HazeColorEffect.tint(panelBase.copy(alpha = panelTintAlpha)),
                            )
                        )
                    },
                    performanceMode = perfMode,
                )
                .qyinGlassOverlay(
                    shape = sheetShape,
                    dark = dark,
                    hasLiveBackdrop = true,
                    rimToken = GlassTier.L0_CHROME.rimToken * 1.25f,
                    material = optics.frost,
                    bend = optics.bend * 1.05f,
                    shine = optics.shine * 1.15f,
                    prismOn = optics.prism,
                    bodyAlphaOverride = 0.0f,
                    cachedShader = cachedSheetShader,
                )
        }
        else -> {
            Modifier
                .background(
                    panelBase.copy(alpha = if (dark) 0.90f else 0.92f),
                    sheetShape,
                )
                .qyinGlassOverlay(
                    shape = sheetShape,
                    dark = dark,
                    hasLiveBackdrop = false,
                    rimToken = GlassTier.L0_CHROME.rimToken,
                    material = optics.frost,
                    bend = optics.bend * 0.7f,
                    shine = optics.shine,
                    prismOn = false,
                    bodyAlphaOverride = 0.04f,
                    cachedShader = cachedSheetShader,
                )
        }
    }

    // 单层精致环境阴影
    val shadowMod = Modifier.shadow(
        elevation = 16.dp,
        shape = sheetShape,
        clip = false,
        ambientColor = Color.Black.copy(alpha = if (dark) 0.42f else 0.10f),
        spotColor = Color.Black.copy(alpha = if (dark) 0.46f else 0.12f),
    )

    val borderMod = Modifier
        .liquidGlassTopSheenRim(shape = sheetShape, dark = dark, sheenHeight = 24.dp)
        .then(
            if (!dark) {
                Modifier.drawWithContent {
                    drawContent()
                    val inset = 0.75.dp.toPx()
                    val radius = (32.dp.toPx() - inset).coerceAtLeast(0f)
                    drawRoundRect(
                        color = Color.Black.copy(alpha = 0.055f),
                        topLeft = Offset(inset, inset),
                        size = Size(size.width - inset * 2f, size.height - inset * 2f),
                        cornerRadius = CornerRadius(radius, radius),
                        style = Stroke(width = 0.5.dp.toPx()),
                    )
                }
            } else Modifier
        )

    val sheetNestedScroll = remember(entry, density) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (phase == SheetMotionPhase.Dismissing || phase == SheetMotionPhase.Removed) {
                    return Offset.Zero
                }
                val delta = available.y
                return if (
                    delta < 0f &&
                    anyPointerPressed &&
                    (phase == SheetMotionPhase.Dragging || phase == SheetMotionPhase.Settling) &&
                    currentHiddenFraction() > 0f &&
                    source == NestedScrollSource.UserInput
                ) {
                    val consumed = applyDragDeltaPx(delta, SheetDragOwner.Nested)
                    Offset(0f, consumed)
                } else {
                    Offset.Zero
                }
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (phase == SheetMotionPhase.Dismissing || phase == SheetMotionPhase.Removed) {
                    return Offset.Zero
                }
                // 仅响应真实触摸按压下的 UserInput：防止内部列表惯性 fling 撞顶或鼠标滚轮误触拉下 Sheet
                return if (
                    available.y > 0f &&
                    anyPointerPressed &&
                    source == NestedScrollSource.UserInput
                ) {
                    val consumedY = applyDragDeltaPx(available.y, SheetDragOwner.Nested)
                    Offset(0f, consumedY)
                } else {
                    Offset.Zero
                }
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (
                    phase != SheetMotionPhase.Dragging ||
                    dragOwner != SheetDragOwner.Nested
                ) {
                    return Velocity.Zero
                }
                val f = currentHiddenFraction()
                dragOwner = null
                // 已完全展开时无论速度正负均交还列表，避免反向滚动内部列表时被误吞速度或误关闭
                if (f <= 0.0001f) {
                    snapOpenAtRest()
                    return Velocity.Zero
                }
                settleDrag(available.y)
                return Velocity(0f, available.y)
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // 1. 纯色渐暗 Scrim：与 hiddenFraction 单一物理进度实时 1:1 联动（零重组，下拉越远背景实时变亮）
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = 1f - currentHiddenFraction()
                }
                .background(Color.Black.copy(alpha = if (dark) 0.44f else 0.24f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) {
                    requestDismiss(initialVelocityPxPerSec = 0f)
                },
        )

        // 2. 顶部留空与键盘避让容器：使内层平移容器底边精确贴合键盘顶缘或屏幕底缘
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .imePadding()
                .padding(top = 10.dp),
            contentAlignment = Alignment.BottomCenter,
        ) {
            // 3. 单一 Layer 平移容器（位于玻璃与阴影节点外层，首帧 hiddenFraction=1f 零闪现）
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .onSizeChanged { intSize ->
                        sheetHeightPx = intSize.height.toFloat()
                    }
                    .graphicsLayer {
                        val f = currentHiddenFraction()
                        val travel = size.height + shadowBufferPx
                        translationY = f * travel
                        alpha = if (f >= 0.999f) 0f else 1f
                    }
                    .navigationBarsPadding()
                    .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(shadowMod)
                        .clip(sheetShape)
                        .then(panelBackdropMod)
                        .then(borderMod)
                        // 只观察不消费的指针生命周期监听（Initial 阶段先于子列表 Main 阶段更新 anyPointerPressed，
                        // 确保屏蔽无按压滚轮输入；最后一只手指抬起/取消后，若子滚动节点被销毁导致
                        // onPreFling 缺失，下一帧按当次 motionGen 兜底弹性回弹，防止 Sheet 悬停在半展开态）
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    val pressed = event.changes.any { it.pressed }
                                    val wasPressed = anyPointerPressed
                                    anyPointerPressed = pressed
                                    if (
                                        wasPressed &&
                                        !pressed &&
                                        phase == SheetMotionPhase.Dragging &&
                                        dragOwner == SheetDragOwner.Nested
                                    ) {
                                        val expectedGen = motionGen
                                        scope.launch {
                                            withFrameNanos { }
                                            recoverInterruptedNestedDrag(expectedGen)
                                        }
                                    }
                                }
                            }
                        }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {}
                        .nestedScroll(sheetNestedScroll)
                        .draggable(
                            orientation = Orientation.Vertical,
                            state = rememberDraggableState { delta ->
                                applyDragDeltaPx(delta, SheetDragOwner.Direct)
                            },
                            onDragStarted = {
                                beginDrag(SheetDragOwner.Direct)
                            },
                            onDragStopped = { velocity ->
                                if (
                                    phase == SheetMotionPhase.Dragging &&
                                    dragOwner == SheetDragOwner.Direct
                                ) {
                                    dragOwner = null
                                    settleDrag(velocity)
                                }
                            },
                        )
                        .padding(bottom = 10.dp),
                ) {
                    // 苹果居中胶囊拖拽视觉指示条（整块头部与非滚动区域以及列表顶下拉均支持顺手拖拽关闭）
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp, bottom = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(38.dp)
                                .height(4.5.dp)
                                .clip(CircleShape)
                                .background(
                                    if (dark) Color.White.copy(alpha = 0.28f)
                                    else Color.Black.copy(alpha = 0.18f)
                                ),
                        )
                    }

                    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                        entry.content(this)
                    }
                }
            }
        }
    }
}

/**
 * iOS 26 液态玻璃悬浮二级弹窗：
 * - 液态玻璃模式下自动路由至同 Window 的 [LiquidGlassSheetOverlayHost]，直连真 Haze 2.0 24dp 背景虚化 + 40dp 面板折射；
 * - 非液态玻璃模式或无宿主时自动退回原生 Material3 ModalBottomSheet。
 */
@Composable
fun LiquidGlassModalBottomSheet(
    onDismissRequest: () -> Unit,
    sheetState: SheetState = rememberModalBottomSheetState(),
    content: @Composable ColumnScope.() -> Unit,
) {
    val isGlass = LocalMaterialMode.current.isGlass
    val sheetHost = LocalLiquidGlassSheetHost.current
    // 宿主可能延迟组合；只桥接消息策略和页面计数器，保留弹层窗口自己的 View 和 Context。
    val callerPolicy by rememberUpdatedState(LocalMessageRenderPolicy.current)
    val callerPresence by rememberUpdatedState(LocalScopedWebViewPresence.current)
    val sheetContent: @Composable ColumnScope.() -> Unit = {
        CompositionLocalProvider(
            LocalMessageRenderPolicy provides callerPolicy,
            LocalScopedWebViewPresence provides callerPresence,
        ) {
            content()
        }
    }
    if (!isGlass || sheetHost == null) {
        ModalBottomSheet(
            onDismissRequest = onDismissRequest,
            sheetState = sheetState,
            content = sheetContent,
        )
        return
    }

    val callerHazeState = LocalHazeState.current
    val callerBackdropOnlyHaze = LocalBackdropOnlyHazeState.current
    val callerPreBlurred = LocalPreBlurredBackdrop.current
    val callerSettingsBackdropActive = LocalSettingsBackdropActive.current
    val callerOptics = LocalLiquidGlassOptics.current
    val callerVmStoreOwner = LocalViewModelStoreOwner.current

    val wrappedContent: @Composable ColumnScope.() -> Unit = {
        val baseProviders = arrayOf(
            LocalHazeState provides callerHazeState,
            LocalBackdropOnlyHazeState provides callerBackdropOnlyHaze,
            LocalPreBlurredBackdrop provides callerPreBlurred,
            LocalSettingsBackdropActive provides callerSettingsBackdropActive,
            LocalLiquidGlassOptics provides callerOptics,
        )
        if (callerVmStoreOwner != null) {
            CompositionLocalProvider(
                *baseProviders,
                LocalViewModelStoreOwner provides callerVmStoreOwner,
            ) {
                sheetContent()
            }
        } else {
            CompositionLocalProvider(*baseProviders) {
                sheetContent()
            }
        }
    }

    val entry = remember(sheetHost) {
        sheetHost.createEntry(
            onDismissRequest = onDismissRequest,
            backdropOnlyHaze = callerBackdropOnlyHaze,
            content = wrappedContent,
        )
    }
    SideEffect {
        entry.onDismissRequest = onDismissRequest
        entry.backdropOnlyHaze = callerBackdropOnlyHaze
        entry.content = wrappedContent
    }
    DisposableEffect(sheetHost, entry) {
        sheetHost.attach(entry)
        onDispose {
            sheetHost.unregister(entry)
        }
    }
}

/**
 * Reusable iOS 26 Floating Liquid Glass Circular Orb Button (L0 Chrome).
 */
@Composable
fun LiquidGlassOrbButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    enabled: Boolean = true,
    tier: GlassTier = GlassTier.L0_CHROME,
    tintColor: Color = Color.Unspecified,
    accentStrength: Float = 0f,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    hazeState: HazeState? = LocalHazeState.current,
    elevated: Boolean = tier == GlassTier.L0_CHROME,
    blurRadius: Dp = 22.dp,
    bodyAlphaOverride: Float = -1f,
    frostedBlurOnly: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .size(size)
            .liquidGlassPressScale(interactionSource, pressedScale = 1.06f)
            .iosLiquidGlass(
                shape = CircleShape,
                tier = tier,
                hazeState = hazeState,
                tintColor = tintColor,
                accentStrength = accentStrength,
                elevated = elevated,
                smoothing = 0f,
                blurRadius = blurRadius,
                bodyAlphaOverride = bodyAlphaOverride,
                frostedBlurOnly = frostedBlurOnly,
            )
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides contentColor) {
            content()
        }
    }
}

/**
 * iOS 26 Spatial Ambient Aurora Backdrop.
 * 默认使用静态缓存渐变绘制：当作为 Haze 2.0 `hazeSource` 底层时，避免每 66ms 持续标脏
 * 导致全屏所有实时玻璃每秒 15 次反复离屏重模糊；所有 RadialGradient 均在 drawWithCache 内缓存，零每帧分配。
 */
@Composable
fun LiquidGlassAmbientBackdrop(
    modifier: Modifier = Modifier,
    subtle: Boolean = false,
) {
    val dark = LocalDarkMode.current
    Box(modifier.fillMaxSize().drawWithCache {
        val paint = auroraPainter(size, dark, subtle)
        onDrawBehind { paint() }
    })
}

internal fun auroraPainter(size: androidx.compose.ui.geometry.Size, dark: Boolean, subtle: Boolean): DrawScope.() -> Unit {
    val baseStops = if (dark) {
        arrayOf(
            0.0f to Color(0xFF0A1426),
            0.35f to Color(0xFF070E1C),
            0.72f to Color(0xFF060A14),
            1.0f to Color(0xFF080D1A),
        )
    } else {
        arrayOf(
            0.0f to Color(0xFFD2E6FF),
            0.35f to Color(0xFFE5EFFC),
            0.70f to Color(0xFFEDF2FA),
            1.0f to Color(0xFFDFEAFA),
        )
    }
    val baseBrush = Brush.verticalGradient(colorStops = baseStops)
    val intensity = if (subtle) 0.72f else 1.0f
    val cAzure = if (dark) Color(0xFF1D6CE0) else Color(0xFF5FA8F8)
    val cCyan = if (dark) Color(0xFF0FA8B8) else Color(0xFF6CDCE4)
    val cViolet = if (dark) Color(0xFF5D46C9) else Color(0xFFA796F8)
    val cCoral = if (dark) Color(0xFF9C4B8B) else Color(0xFFF5A9C4)

    val w = size.width
    val h = size.height
    val r = maxOf(w, h).coerceAtLeast(1f)
    val o1Center = Offset(w * 0.22f, h * 0.20f)
    val o1Radius = r * 0.44f
    val o1Alpha = (if (dark) 0.34f else 0.44f) * intensity
    val o1Brush = Brush.radialGradient(
        0f to cAzure.copy(alpha = o1Alpha),
        0.45f to cAzure.copy(alpha = o1Alpha * 0.42f),
        1f to Color.Transparent,
        center = o1Center,
        radius = o1Radius,
    )
    val o2Center = Offset(w * 0.98f, h * 0.24f)
    val o2Radius = r * 0.38f
    val o2Alpha = (if (dark) 0.26f else 0.36f) * intensity
    val o2Brush = Brush.radialGradient(
        0f to cCyan.copy(alpha = o2Alpha),
        0.45f to cCyan.copy(alpha = o2Alpha * 0.42f),
        1f to Color.Transparent,
        center = o2Center,
        radius = o2Radius,
    )
    val o3Center = Offset(w * 0.31f, h * 0.62f)
    val o3Radius = r * 0.40f
    val o3Alpha = (if (dark) 0.24f else 0.30f) * intensity
    val o3Brush = Brush.radialGradient(
        0f to cViolet.copy(alpha = o3Alpha),
        0.45f to cViolet.copy(alpha = o3Alpha * 0.42f),
        1f to Color.Transparent,
        center = o3Center,
        radius = o3Radius,
    )
    val o4Center = Offset(w * 0.94f, h * 0.94f)
    val o4Radius = r * 0.42f
    val o4Alpha = (if (dark) 0.22f else 0.32f) * intensity
    val o4Brush = Brush.radialGradient(
        0f to cCoral.copy(alpha = o4Alpha),
        0.45f to cCoral.copy(alpha = o4Alpha * 0.42f),
        1f to Color.Transparent,
        center = o4Center,
        radius = o4Radius,
    )
    return {
        drawRect(baseBrush)
        drawCircle(brush = o1Brush, radius = o1Radius, center = o1Center)
        drawCircle(brush = o2Brush, radius = o2Radius, center = o2Center)
        drawCircle(brush = o3Brush, radius = o3Radius, center = o3Center)
        drawCircle(brush = o4Brush, radius = o4Radius, center = o4Center)
    }
}

// Backward-compatible helpers kept subtle & directional
fun Modifier.liquidGlassHighlight(
    intensity: Float = 1f,
    shape: CornerBasedShape = RoundedCornerShape(20.dp),
): Modifier = composed {
    val dark = LocalDarkMode.current
    val optics = LocalLiquidGlassOptics.current
    this.qyinGlassOverlay(
        shape = shape,
        dark = dark,
        hasLiveBackdrop = true,
        rimToken = GlassTier.L1_CARD.rimToken * intensity,
        material = optics.frost * 0.4f,
        bend = optics.bend * 0.5f,
        shine = optics.shine * intensity,
        prismOn = false,
        bodyAlphaOverride = 0f,
    )
}

fun Modifier.liquidGlassFill(
    tint: Color,
    intensity: Float = 1f,
    shape: CornerBasedShape = RoundedCornerShape(20.dp),
): Modifier = composed {
    val dark = LocalDarkMode.current
    val optics = LocalLiquidGlassOptics.current
    this.qyinGlassOverlay(
        shape = shape,
        dark = dark,
        hasLiveBackdrop = false,
        rimToken = GlassTier.L1_CARD.rimToken * intensity,
        material = optics.frost,
        bend = optics.bend * 0.5f,
        shine = optics.shine * intensity,
        prismOn = false,
        accentColor = tint,
        accentStrength = (0.50f * intensity).coerceIn(0.12f, 0.80f),
    )
}

// Directional 120° Top-Left Specular Arc + Bottom-Right Thickness Edge + 6-8dp Rolled-Lip Optics
private const val QYIN_DIRECTIONAL_GLASS_AGSL = """
uniform float2 uSize;              // width, height (px)
uniform float4 uCornersDp;         // TL, TR, BR, BL (dp)
uniform float uDensity;
uniform float uHasLiveBackdrop;    // 1 = live Haze glass blur behind, 0 = standalone surface
uniform float uRimToken;           // L0 = 0.22, L1 = 0.10, L2 = 0.00
uniform float uMaterial;           // 0 = crystal clear, 1 = frosted
uniform float uBend;               // optical rolled-lip curvature intensity
uniform float uShine;              // user specular shine slider
uniform float uPrismOn;            // 1 = subtle chromatic edge dispersion (L0 only)
uniform float uDarkTheme;          // 1 = dark theme, 0 = light theme
uniform float uSmoothing;          // 0 = pure circular pill/circle, ~0.58 = iOS squircle
uniform float uBodyAlphaOverride;  // >= 0 overrides crystal body fill alpha
uniform float4 uAccentTint;        // rgb = jewel accent color, a = accent strength

float qySq(float a) { return a * a; }
float qySat(float a) { return clamp(a, 0.0, 1.0); }
float qyBand(float x, float w) { return exp(-qySq(x / max(w, 0.0001))); }

half4 main(float2 fragCoord) {
    float dpx = max(uDensity, 1.0);
    float pixel = 1.0 / dpx;
    float2 halfSize = (uSize * 0.5) / dpx;
    float2 centerPx = uSize * 0.5;
    float2 local = (fragCoord - centerPx) / dpx;

    float rMin = min(halfSize.x, halfSize.y);
    float4 cR = min(uCornersDp, float4(rMin));
    float2 q = local + halfSize;
    float2 gap = halfSize - abs(local);
    float d = min(gap.x, gap.y);
    float2 normal = gap.x < gap.y ? float2(sign(local.x), 0.0) : float2(0.0, sign(local.y));

    float rad = -1.0;
    float2 delta = float2(0.0);
    if (q.x < cR.x && q.y < cR.x) {
        rad = cR.x; delta = q - float2(rad);
    } else if (2.0 * halfSize.x - q.x < cR.y && q.y < cR.y) {
        rad = cR.y; delta = q - float2(2.0 * halfSize.x - rad, rad);
    } else if (2.0 * halfSize.x - q.x < cR.z && 2.0 * halfSize.y - q.y < cR.z) {
        rad = cR.z; delta = q - 2.0 * halfSize + float2(rad);
    } else if (q.x < cR.w && 2.0 * halfSize.y - q.y < cR.w) {
        rad = cR.w; delta = q - float2(rad, 2.0 * halfSize.y - rad);
    }

    if (rad > 0.0) {
        float dist = length(delta);
        normal = delta;
        if (uSmoothing > 0.0) {
            float2 v = delta / max(rad, 0.0001);
            float n4 = sqrt(sqrt(dot(v * v, v * v)));
            normal = mix(delta / max(dist, 0.00001), (v * v * v) / max(n4 * n4 * n4, 0.00001), uSmoothing);
            dist = mix(dist, rad * n4, uSmoothing);
        }
        d = rad - dist;
        normal /= max(length(normal), 0.00001);
    }

    float aa = 0.65 * pixel;
    if (d < -aa) {
        return half4(0.0);
    }
    float shapeAlpha = smoothstep(-aa, aa, d);
    float dIn = max(d, 0.0);

    // Rolled-lip strictly confined to outer 6–8dp per Opus 5.5 spec
    float height = min(0.32 * rMin, 7.5);
    float t = qySat(1.0 - dIn / max(height, 1.0));
    float arc = t * (1.0 + 0.30 * (1.0 - t));
    float roll = 1.0 - sqrt(max(0.0, 1.0 - arc * arc));

    // Directional top-left key light (~120° illuminated arc, NO full-perimeter neon ring!)
    float2 sun = normalize(float2(-0.68, -0.73));
    float cosine = dot(normal, sun);
    float head = max(cosine, 0.0);
    float tail = max(-cosine, 0.0);
    // cos(60°) = 0.50 -> smooth ~120° directional specular arc fading 0.35 -> 0
    float arc120 = smoothstep(0.18, 0.96, head);
    float arcSoft = smoothstep(-0.10, 0.95, head);
    float bottomRightArc = smoothstep(0.20, 0.92, tail);

    float2 u = local / max(halfSize, float2(1.0));
    float sheen = max(0.0, dot(u, sun));
    float tilt = dot(normal, float2(-sun.y, sun.x));

    // Crisp 0.75dp outer rim & subtle inner bevel inside 6-8dp lip
    float outerRim = qyBand(dIn - 0.55, aa + 0.36);
    float innerRim = qyBand(dIn - 1.25, aa + 0.55);
    float meniscus = qyBand(dIn - height * 0.38, height * 0.28);

    // Body crystal veil
    float3 neutralBody = mix(float3(0.99, 0.995, 1.0), float3(0.09, 0.14, 0.23), uDarkTheme);
    float3 bodyCol = neutralBody;
    if (uAccentTint.a > 0.01) {
        float3 jewel = mix(uAccentTint.rgb, clamp(uAccentTint.rgb * 1.08 + float3(0.04), 0.0, 1.0), 0.30);
        bodyCol = mix(neutralBody, jewel, qySat(uAccentTint.a * 1.15));
    }

    float defaultBodyA;
    if (uHasLiveBackdrop > 0.5) {
        // Light mode: crisp 0.24-0.38 overlay on top of Haze's 0.48-0.64 white tint -> solid 55-65% crispness
        // Dark mode: airy 0.08-0.18 translucent veil
        defaultBodyA = mix(0.14 + 0.16 * uMaterial, 0.08 + 0.12 * uMaterial, uDarkTheme);
        if (uAccentTint.a > 0.01) {
            defaultBodyA = max(defaultBodyA, 0.26 + 0.48 * uAccentTint.a);
        }
    } else {
        defaultBodyA = mix(0.62 + 0.20 * uMaterial, 0.52 + 0.24 * uMaterial, uDarkTheme);
        if (uAccentTint.a > 0.01) {
            defaultBodyA = max(defaultBodyA, 0.58 + 0.36 * uAccentTint.a);
        }
    }
    float bodyA = uBodyAlphaOverride >= 0.0 ? uBodyAlphaOverride : defaultBodyA;

    // Gentle top-left internal luminance gradient
    bodyCol = clamp(bodyCol * (1.0 + 0.08 * sheen), 0.0, 1.0);

    // Subtle 6-8dp prismatic edge dispersion (confined strictly to top-left/edge lip)
    float3 prismCol = float3(0.0);
    if (uPrismOn > 0.5 && uRimToken > 0.01) {
        float edgeBand = (innerRim * 0.50 + meniscus * 0.35) * roll * uBend * (0.25 + 0.75 * arcSoft);
        float rShift = qySat(0.5 + 0.5 * tilt);
        float bShift = qySat(0.5 - 0.5 * tilt);
        float gShift = 1.0 - abs(tilt) * 0.6;
        prismCol = float3(0.45 + 0.55 * rShift, 0.62 + 0.38 * gShift, 0.50 + 0.50 * bShift)
                 * edgeBand * (uRimToken * 0.75);
    }

    // Directional Specular Highlight:
    // Dark mode: 0.35 max on top-left 120° arc, side/bottom drop to 0.05 (scaled by uRimToken / 0.22)
    // Light mode: crisp inner white top-left highlight + 0.5dp outer black@6% edge so glass never fades out
    float rimScale = (uRimToken / 0.22) * uShine;
    float3 specTint = mix(float3(1.0, 1.0, 1.0), float3(0.92, 0.97, 1.0), uDarkTheme);
    if (uAccentTint.a > 0.01) {
        specTint = mix(specTint, clamp(uAccentTint.rgb * 0.25 + float3(0.80), 0.0, 1.0), uAccentTint.a * 0.55);
    }

    float darkTopLeftSpec = (outerRim * (0.045 + 0.34 * arc120) + innerRim * 0.16 * arc120 + meniscus * 0.07 * arcSoft) * rimScale;
    float lightTopLeftSpec = (outerRim * (0.16 + 0.48 * arc120) + innerRim * (0.20 + 0.54 * arc120) + meniscus * 0.14 * arcSoft) * rimScale;
    float specA = mix(lightTopLeftSpec, darkTopLeftSpec, uDarkTheme);
    specA += mix(0.08, 0.045, uDarkTheme) * sheen * sheen * rimScale;
    specA = clamp(specA, 0.0, mix(0.76, 0.44, uDarkTheme));

    // Bottom-right thickness shadow edge (dark mode: 0.065 on BR arc; light mode: crisp cool glass rim + BR thickness)
    float darkThickness = uDarkTheme * outerRim * bottomRightArc * 0.065;
    float lightOuterEdge = (1.0 - uDarkTheme) * qyBand(dIn - 0.40, aa + 0.32) * (0.095 + 0.065 * bottomRightArc);
    float darkEdgeA = darkThickness + lightOuterEdge;

    // Premultiplied compositing
    float outA = clamp(bodyA + specA * (1.0 - bodyA * 0.5) + darkEdgeA, 0.0, 0.96) * shapeAlpha;
    float3 rgbPremul = bodyCol * bodyA * (1.0 - darkEdgeA * 0.85) + specTint * specA + prismCol;
    float3 finalRgb = clamp(rgbPremul / max(outA / max(shapeAlpha, 0.0001), 0.0001), 0.0, 1.0);

    return half4(half3(finalRgb * outA), half(outA));
}
"""
