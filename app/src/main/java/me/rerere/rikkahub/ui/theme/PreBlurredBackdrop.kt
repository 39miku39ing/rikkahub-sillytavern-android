package me.rerere.rikkahub.ui.theme

import android.app.ActivityManager
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * 静态壁纸一次预模糊后的 GPU Shader 状态：
 * 设置页等静态背景页面仅在壁纸加载时离线预模糊一次，滚动时卡片直接用自定义 AGSL
 * 按窗口坐标偏移采样并做边缘水晶透镜位移折射与色散，0 实时模糊开销。
 */
data class PreBlurredBackdropState(
    val shader: BitmapShader,
    val bitmapWidth: Float,
    val bitmapHeight: Float,
    val viewportWidth: Float,
    val viewportHeight: Float,
    val blend: State<Float>? = null,
)

val LocalPreBlurredBackdrop = compositionLocalOf<PreBlurredBackdropState?> { null }

private val pendingTexture by lazy {
    val bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
    PreBlurredBackdropState(BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP), 1f, 1f, 1f, 1f)
}

val LocalSceneShown = compositionLocalOf { true }

/** 标识当前路由是否处于返回栈最顶层（非顶层页面禁用 BackHandler 避免抢占上层返回键）。 */
val LocalSceneTopActive = compositionLocalOf { true }

private data class BackdropCacheKey(
    val path: String,
    val width: Int,
    val height: Int,
    val overlayArgb: Int,
    val ambientDark: Boolean?,
)

private object PreBlurredBackdropCache {
    private const val MAX_ITEMS = 2
    private val cache = object : LinkedHashMap<BackdropCacheKey, PreBlurredBackdropState>(MAX_ITEMS, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<BackdropCacheKey, PreBlurredBackdropState>?): Boolean {
            return size > MAX_ITEMS
        }
    }

    @Synchronized
    fun get(key: BackdropCacheKey): PreBlurredBackdropState? = cache[key]

    private val buildLock = Mutex()

    suspend fun load(context: android.content.Context, key: BackdropCacheKey) = buildLock.withLock {
        get(key) ?: withContext(Dispatchers.Default) {
            buildPreBlurredBackdrop(context, key.path, key.width, key.height, key.overlayArgb, key.ambientDark)
        }?.also { synchronized(this) { cache[key] = it } }
    }
}

/**
 * 在主界面空闲时后台预热设置页壁纸：
 * 1) 预解码原始壁纸进入 Coil 内存缓存（确保点开设置第 1 帧即刻显示，零解码延迟）；
 * 2) 离线生成 1/2 分辨率预模糊图并写入 [PreBlurredBackdropCache]（供转场动画阶段第 1 帧同步命中）。
 */
suspend fun warmUpSettingBackdrop(
    context: android.content.Context,
    imagePath: String,
    viewportWidth: Int,
    viewportHeight: Int,
    overlayArgb: Int,
    ambientDark: Boolean? = null,
) {
    if ((imagePath.isBlank() && ambientDark == null) || viewportWidth < 16 || viewportHeight < 16) return
    // 预热 Coil 内存缓存（原图显示）
    if (ambientDark == null) runCatching {
        val fullReq = ImageRequest.Builder(context)
            .data(imagePath)
            .size(viewportWidth, viewportHeight)
            .build()
        SingletonImageLoader.get(context).execute(fullReq)
    }
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val key = BackdropCacheKey(imagePath, viewportWidth, viewportHeight, overlayArgb, ambientDark)
    if (PreBlurredBackdropCache.get(key) != null) return
    PreBlurredBackdropCache.load(context, key)
}

@Composable
fun PreBlurredBackdropHost(
    imagePath: String,
    overlayColor: Color,
    liveHazeState: HazeState?,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.(backdropReady: Boolean) -> Unit,
) {
    val context = LocalContext.current
    val windowSize = LocalWindowInfo.current.containerSize
    var viewportSize by remember(windowSize) { mutableStateOf(windowSize) }
    val ambientDark = if (imagePath.isBlank()) LocalDarkMode.current else null
    val key = BackdropCacheKey(imagePath, viewportSize.width, viewportSize.height, overlayColor.toArgb(), ambientDark)
    val supported = Build.VERSION.SDK_INT >= 33 && key.width >= 16 && key.height >= 16
    val hit = remember(key) { PreBlurredBackdropCache.get(key) }
    val blend = remember(key) { if (supported && hit == null) Animatable(0f) else null }
    var backdropState by remember(key) { mutableStateOf(hit) }
    if (blend != null) {
        LaunchedEffect(key) {
            backdropState = PreBlurredBackdropCache.load(context, key) ?: return@LaunchedEffect
            blend.animateTo(1f, tween(180))
        }
    }
    // Keep the same lens, rim and tint while the sampled background fades in.
    // Never put the temporary texture or transition progress into the shared LRU.
    val texture = remember(backdropState, blend) {
        if (blend == null) backdropState else (backdropState ?: pendingTexture).copy(blend = blend.asState())
    }
    CompositionLocalProvider(LocalPreBlurredBackdrop provides texture) {
        Box(modifier.fillMaxSize().onSizeChanged { if (it.width > 0 && it.height > 0) viewportSize = it }) {
            val source = if (liveHazeState == null) Modifier else Modifier.hazeSource(liveHazeState)
            if (ambientDark != null) {
                LiquidGlassAmbientBackdrop(modifier = source)
            } else {
                Box(Modifier.fillMaxSize().then(source)) {
                    AsyncImage(model = imagePath, contentDescription = null, contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize())
                    Box(Modifier.fillMaxSize().background(overlayColor))
                }
            }
            content(backdropState != null)
        }
    }
}

private fun backdropSampleSize(width: Int, height: Int, lowRam: Boolean): IntSize {
    // 两轴共用缩放比例，让折叠屏、分屏下的居中裁剪与原壁纸一致。
    val scale = minOf(0.5, 760.0 / width, 1600.0 / height)
    // 低内存设备：ARGB 位图和 StackBlur 的四个 IntArray 合计最多约 7.3 MiB。
    val sampleScale = if (lowRam) min(scale, sqrt(384_000.0 / width / height)) else scale
    return IntSize(
        (width * sampleScale).toInt().coerceAtLeast(1),
        (height * sampleScale).toInt().coerceAtLeast(1),
    )
}

private suspend fun buildPreBlurredBackdrop(
    context: android.content.Context,
    imagePath: String,
    viewportWidth: Int,
    viewportHeight: Int,
    overlayArgb: Int,
    ambientDark: Boolean?,
): PreBlurredBackdropState? = runCatching {
    if (ambientDark != null) {
        val width = (viewportWidth / 8).coerceAtLeast(2)
        val height = (viewportHeight / 8).coerceAtLeast(2)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val size = androidx.compose.ui.geometry.Size(width.toFloat(), height.toFloat())
        androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(
            androidx.compose.ui.unit.Density(1f), androidx.compose.ui.unit.LayoutDirection.Ltr,
            androidx.compose.ui.graphics.Canvas(bitmap.asImageBitmap()), size, auroraPainter(size, ambientDark, false),
        )
        stackBlurInPlace(bitmap, radius = 4)
        return@runCatching PreBlurredBackdropState(
            BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP), size.width, size.height,
            viewportWidth.toFloat(), viewportHeight.toFloat(),
        )
    }
    val lowRam = context.getSystemService(ActivityManager::class.java)?.isLowRamDevice == true
    val (targetW, targetH) = backdropSampleSize(viewportWidth, viewportHeight, lowRam)

    val request = ImageRequest.Builder(context)
        .data(imagePath)
        .size(targetW, targetH)
        .allowHardware(false)
        .build()
    val result = SingletonImageLoader.get(context).execute(request)
    val decoded = result.image?.toBitmap() ?: return null
    val cropped = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(cropped)

    // 精确匹配 ContentScale.Crop 居中裁剪
    val scale = max(targetW.toFloat() / decoded.width, targetH.toFloat() / decoded.height)
    val dx = (targetW - decoded.width * scale) * 0.5f
    val dy = (targetH - decoded.height * scale) * 0.5f
    val matrix = Matrix().apply {
        setScale(scale, scale)
        postTranslate(dx, dy)
    }
    canvas.drawBitmap(decoded, matrix, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))

    // 叠加上层半透明背景色雾，与屏幕呈现的真实底图一致
    canvas.drawColor(overlayArgb)

    // 高质量快速 StackBlur（在 1/2 分辨率下半径 14px ≈ 全屏晶透 14dp 柔焦，保留花窗细节又让文字清晰）
    stackBlurInPlace(cropped, radius = 14)

    val shader = BitmapShader(cropped, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    PreBlurredBackdropState(
        shader = shader,
        bitmapWidth = targetW.toFloat(),
        bitmapHeight = targetH.toFloat(),
        viewportWidth = viewportWidth.toFloat(),
        viewportHeight = viewportHeight.toFloat(),
    )
}.getOrNull()

/**
 * 经典线性时间 StackBlur（O(W*H)，与半径无关）：在 720x1560 位图上仅需 ~12ms。
 */
private fun stackBlurInPlace(bitmap: Bitmap, radius: Int) {
    if (radius < 1) return
    val w = bitmap.width
    val h = bitmap.height
    val pix = IntArray(w * h)
    bitmap.getPixels(pix, 0, w, 0, 0, w, h)

    val wm = w - 1
    val hm = h - 1
    val wh = w * h
    val div = radius + radius + 1

    val r = IntArray(wh)
    val g = IntArray(wh)
    val b = IntArray(wh)
    val vmin = IntArray(max(w, h))

    var divsum = (div + 1) shr 1
    divsum *= divsum
    val dv = IntArray(256 * divsum)
    for (i in dv.indices) dv[i] = i / divsum

    var yw = 0
    var yi = 0
    val stack = Array(div) { IntArray(3) }
    val r1 = radius + 1

    for (y in 0 until h) {
        var rsum = 0
        var gsum = 0
        var bsum = 0
        var routsum = 0
        var goutsum = 0
        var boutsum = 0
        var rinsum = 0
        var ginsum = 0
        var binsum = 0

        for (i in -radius..radius) {
            val p = pix[yi + min(wm, max(i, 0))]
            val sir = stack[i + radius]
            sir[0] = (p and 0xff0000) shr 16
            sir[1] = (p and 0x00ff00) shr 8
            sir[2] = p and 0x0000ff
            val rbs = r1 - abs(i)
            rsum += sir[0] * rbs
            gsum += sir[1] * rbs
            bsum += sir[2] * rbs
            if (i > 0) {
                rinsum += sir[0]
                ginsum += sir[1]
                binsum += sir[2]
            } else {
                routsum += sir[0]
                goutsum += sir[1]
                boutsum += sir[2]
            }
        }
        var stackpointer = radius
        for (x in 0 until w) {
            r[yi] = dv[rsum]
            g[yi] = dv[gsum]
            b[yi] = dv[bsum]
            rsum -= routsum
            gsum -= goutsum
            bsum -= boutsum
            val stackstart = stackpointer - radius + div
            val sir = stack[stackstart % div]
            routsum -= sir[0]
            goutsum -= sir[1]
            boutsum -= sir[2]
            if (y == 0) vmin[x] = min(x + radius + 1, wm)
            val p = pix[yw + vmin[x]]
            sir[0] = (p and 0xff0000) shr 16
            sir[1] = (p and 0x00ff00) shr 8
            sir[2] = p and 0x0000ff
            rinsum += sir[0]
            ginsum += sir[1]
            binsum += sir[2]
            rsum += rinsum
            gsum += ginsum
            bsum += binsum
            stackpointer = (stackpointer + 1) % div
            val sirNext = stack[stackpointer % div]
            routsum += sirNext[0]
            goutsum += sirNext[1]
            boutsum += sirNext[2]
            rinsum -= sirNext[0]
            ginsum -= sirNext[1]
            binsum -= sirNext[2]
            yi++
        }
        yw += w
    }

    for (x in 0 until w) {
        var rsum = 0
        var gsum = 0
        var bsum = 0
        var routsum = 0
        var goutsum = 0
        var boutsum = 0
        var rinsum = 0
        var ginsum = 0
        var binsum = 0
        var yp = -radius * w
        for (i in -radius..radius) {
            yi = max(0, yp) + x
            val sir = stack[i + radius]
            sir[0] = r[yi]
            sir[1] = g[yi]
            sir[2] = b[yi]
            val rbs = r1 - abs(i)
            rsum += r[yi] * rbs
            gsum += g[yi] * rbs
            bsum += b[yi] * rbs
            if (i > 0) {
                rinsum += sir[0]
                ginsum += sir[1]
                binsum += sir[2]
            } else {
                routsum += sir[0]
                goutsum += sir[1]
                boutsum += sir[2]
            }
            if (i < hm) yp += w
        }
        yi = x
        var stackpointer = radius
        for (y in 0 until h) {
            pix[yi] = (0xff000000.toInt()) or (dv[rsum] shl 16) or (dv[gsum] shl 8) or dv[bsum]
            rsum -= routsum
            gsum -= goutsum
            bsum -= boutsum
            val stackstart = stackpointer - radius + div
            val sir = stack[stackstart % div]
            routsum -= sir[0]
            goutsum -= sir[1]
            boutsum -= sir[2]
            if (x == 0) vmin[y] = min(y + r1, hm) * w
            val p = x + vmin[y]
            sir[0] = r[p]
            sir[1] = g[p]
            sir[2] = b[p]
            rinsum += sir[0]
            ginsum += sir[1]
            binsum += sir[2]
            rsum += rinsum
            gsum += ginsum
            bsum += binsum
            stackpointer = (stackpointer + 1) % div
            val sirNext = stack[stackpointer]
            routsum += sirNext[0]
            goutsum += sirNext[1]
            boutsum += sirNext[2]
            rinsum -= sirNext[0]
            ginsum -= sirNext[1]
            binsum -= sirNext[2]
            yi += w
        }
    }
    bitmap.setPixels(pix, 0, w, 0, 0, w, h)
}

private class CardWindowOriginRef {
    // 仅在 drawBehind (Draw 阶段) 读取，绝不在 Composition 阶段读取：滚动时零重组并自动触发重绘更新 uCardOriginPx
    var offset by mutableStateOf(Offset.Zero)
}

/**
 * 预模糊壁纸 + 自定义 AGSL 真·液态玻璃水晶透镜折射修饰符：
 * - 单 Pass GPU Shader，0 实时高斯模糊，0 Haze 坐标追踪开销；
 * - 卡片窗口偏移在 Draw 阶段直接读取，绝不触发滚动重组；
 * - 完整保留边缘弯曲位移折射、微弱 RGB 色散、120° 弧面高光与顶部高光描边。
 */
@Composable
fun Modifier.preBlurredLiquidGlassCard(
    backdrop: PreBlurredBackdropState,
    shape: RoundedCornerShape = RoundedCornerShape(24.dp),
    elevated: Boolean = true,
    bodyAlphaOverride: Float = -1f,
    tintColor: Color = Color.Unspecified,
    accentStrength: Float = 0f,
): Modifier {
    val dark = LocalDarkMode.current
    val optics = LocalLiquidGlassOptics.current
    val density = LocalDensity.current.density
    val originRef = remember { CardWindowOriginRef() }
    val shader = remember(backdrop.shader) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            RuntimeShader(PREBLURRED_LIQUID_GLASS_REFRACTION_AGSL).apply {
                setInputShader("uBackdrop", backdrop.shader)
            }
        } else null
    }
    val paint = remember(shader) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shader != null) {
            Paint(Paint.ANTI_ALIAS_FLAG).apply { this.shader = shader }
        } else null
    }

    val shadowMod = if (elevated) {
        if (dark) {
            Modifier.shadow(
                elevation = 4.dp,
                shape = shape,
                clip = false,
                ambientColor = Color.Black.copy(alpha = 0.24f),
                spotColor = Color.Black.copy(alpha = 0.28f),
            )
        } else {
            Modifier.shadow(
                elevation = 4.dp,
                shape = shape,
                clip = false,
                ambientColor = Color.Black.copy(alpha = 0.06f),
                spotColor = Color(0xFF0A1E38).copy(alpha = 0.08f),
            )
        }
    } else Modifier

    val effectiveBodyAlpha = when {
        bodyAlphaOverride >= 0f -> bodyAlphaOverride
        dark -> (0.34f + 0.14f * optics.frost).coerceIn(0.28f, 0.52f)
        else -> (0.24f + 0.16f * optics.frost).coerceIn(0.20f, 0.40f)
    }
    val effectiveTint = if (tintColor != Color.Unspecified && accentStrength > 0.01f) {
        tintColor
    } else if (dark) {
        Color(0xFF121A2A)
    } else {
        Color.White
    }

    return this
        .then(shadowMod)
        .clip(shape)
        .onGloballyPositioned { coords ->
            val pos = coords.positionInWindow()
            if (pos != originRef.offset) {
                originRef.offset = pos
            }
        }
        .drawBehind {
            val w = size.width
            val h = size.height
            if (w < 4f || h < 4f) return@drawBehind
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shader != null && paint != null) {
                val dpx = density.coerceAtLeast(1f)
                val maxR = min(w, h) * 0.5f
                val cTL = shape.topStart.toPx(size, this).coerceIn(0f, maxR) / dpx
                val cTR = shape.topEnd.toPx(size, this).coerceIn(0f, maxR) / dpx
                val cBR = shape.bottomEnd.toPx(size, this).coerceIn(0f, maxR) / dpx
                val cBL = shape.bottomStart.toPx(size, this).coerceIn(0f, maxR) / dpx

                shader.setFloatUniform("uBlend", backdrop.blend?.value ?: 1f)
                shader.setFloatUniform("uSize", w, h)
                shader.setFloatUniform("uCornersDp", cTL, cTR, cBR, cBL)
                shader.setFloatUniform("uDensity", dpx)
                shader.setFloatUniform("uCardOriginPx", originRef.offset.x, originRef.offset.y)
                shader.setFloatUniform("uViewportPx", backdrop.viewportWidth, backdrop.viewportHeight)
                shader.setFloatUniform("uBackdropSizePx", backdrop.bitmapWidth, backdrop.bitmapHeight)
                shader.setFloatUniform("uBend", optics.bend.coerceIn(0.25f, 1.3f))
                shader.setFloatUniform("uShine", optics.shine.coerceIn(0.2f, 1.3f))
                shader.setFloatUniform("uPrismOn", if (optics.prism) 1f else 0f)
                shader.setFloatUniform("uDarkTheme", if (dark) 1f else 0f)
                shader.setFloatUniform("uBodyAlpha", effectiveBodyAlpha)

                val argb = effectiveTint.toArgb()
                val tr = ((argb ushr 16) and 0xFF) / 255f
                val tg = ((argb ushr 8) and 0xFF) / 255f
                val tb = (argb and 0xFF) / 255f
                shader.setFloatUniform("uTint", tr, tg, tb, accentStrength.coerceIn(0f, 1f))

                drawIntoCanvas { canvas ->
                    if (canvas.nativeCanvas.isHardwareAccelerated) {
                        canvas.nativeCanvas.drawRect(0f, 0f, w, h, paint)
                    } else {
                        drawRect(effectiveTint.copy(alpha = effectiveBodyAlpha))
                    }
                }
            } else {
                drawRect(effectiveTint.copy(alpha = effectiveBodyAlpha))
            }
        }
        .liquidGlassTopSheenRim(shape = shape, dark = dark)
}

private const val PREBLURRED_LIQUID_GLASS_REFRACTION_AGSL = """
uniform shader uBackdrop;
uniform float uBlend;
uniform float2 uSize;
uniform float4 uCornersDp;
uniform float uDensity;
uniform float2 uCardOriginPx;
uniform float2 uViewportPx;
uniform float2 uBackdropSizePx;
uniform float uBend;
uniform float uShine;
uniform float uPrismOn;
uniform float uDarkTheme;
uniform float uBodyAlpha;
uniform float4 uTint;

float pbSq(float a) { return a * a; }
float pbSat(float a) { return clamp(a, 0.0, 1.0); }
float pbBand(float x, float w) { return exp(-pbSq(x / max(w, 0.0001))); }

half4 main(float2 fragCoord) {
    float dpx = max(uDensity, 1.0);
    float pixel = 1.0 / dpx;
    float2 halfSize = (uSize * 0.5) / dpx;
    float2 local = (fragCoord - uSize * 0.5) / dpx;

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
        normal = delta / max(dist, 0.00001);
        d = rad - dist;
    }

    float aa = 0.65 * pixel;
    if (d < -aa) return half4(0.0);
    float shapeAlpha = smoothstep(-aa, aa, d);
    float dIn = max(d, 0.0);

    // 边缘水晶凸面透镜折射（0~24dp 渐进光学位移，保留真实液态玻璃折射弯曲感）
    float lensBand = pbSat(1.0 - dIn / 24.0);
    float lensCurve = lensBand * lensBand * (1.0 + 0.40 * lensBand);
    float2 winPos = uCardOriginPx + fragCoord;
    float2 refractPx = -normal * (lensCurve * 18.0 * uBend * dpx);
    float2 uvScale = uBackdropSizePx / max(uViewportPx, float2(1.0));
    float2 samplePos = clamp((winPos + refractPx) * uvScale, float2(0.5), uBackdropSizePx - float2(0.5));

    // 微弱真实棱镜色散（仅沿边缘折射带出现，增强 iOS 26 晶透观感）
    float3 refractedRgb;
    if (uPrismOn > 0.5 && lensBand > 0.05) {
        float2 disp = normal * (lensCurve * 2.2 * uBend * dpx) * uvScale;
        float2 pR = clamp(samplePos + disp, float2(0.5), uBackdropSizePx - float2(0.5));
        float2 pB = clamp(samplePos - disp, float2(0.5), uBackdropSizePx - float2(0.5));
        float rCh = uBackdrop.eval(pR).r;
        float gCh = uBackdrop.eval(samplePos).g;
        float bCh = uBackdrop.eval(pB).b;
        refractedRgb = float3(rCh, gCh, bCh);
    } else {
        refractedRgb = uBackdrop.eval(samplePos).rgb;
    }

    // 轻微提纯折射色彩饱和度（模拟 iOS 26 vibrancy chromaMultiplier ~1.18）
    float luma = dot(refractedRgb, float3(0.299, 0.587, 0.114));
    refractedRgb = clamp(mix(float3(luma), refractedRgb, mix(1.20, 1.12, uDarkTheme)), 0.0, 1.0);

    // 叠加晶莹白/深色玻璃体遮罩
    float3 tintRgb = uTint.rgb;
    float bodyA = uBodyAlpha;
    if (uTint.a > 0.01) {
        bodyA = max(bodyA, 0.24 + 0.32 * uTint.a);
    }
    float3 baseCol = mix(refractedRgb, tintRgb, bodyA);

    // 方向性 120° 左上镜面高光 + 右下极细物理边缘暗线
    float2 sun = normalize(float2(-0.68, -0.73));
    float cosine = dot(normal, sun);
    float head = max(cosine, 0.0);
    float tail = max(-cosine, 0.0);
    float arc120 = smoothstep(0.18, 0.96, head);
    float bottomRightArc = smoothstep(0.20, 0.92, tail);

    float outerRim = pbBand(dIn - 0.55, aa + 0.36);
    float innerRim = pbBand(dIn - 1.30, aa + 0.60);
    float rimScale = 0.52 * uShine;

    float specA = mix(
        (outerRim * (0.14 + 0.38 * arc120) + innerRim * (0.12 + 0.34 * arc120)) * rimScale,
        (outerRim * (0.05 + 0.24 * arc120) + innerRim * 0.12 * arc120) * rimScale,
        uDarkTheme
    );
    float edgeDark = mix(
        pbBand(dIn - 0.40, aa + 0.32) * (0.08 + 0.05 * bottomRightArc),
        outerRim * bottomRightArc * 0.07,
        uDarkTheme
    );

    float3 finalCol = clamp(baseCol * (1.0 - edgeDark) + float3(1.0) * specA, 0.0, 1.0);
    float3 film = clamp(tintRgb * bodyA * (1.0 - edgeDark) + float3(specA), 0.0, 1.0);
    float filmAlpha = clamp(bodyA + edgeDark + specA, 0.0, 1.0);
    return half4(mix(float4(film, filmAlpha), float4(finalCol, 1.0), uBlend) * shapeAlpha);
}
"""
