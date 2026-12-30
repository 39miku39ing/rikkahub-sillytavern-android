package me.rerere.rikkahub.ui.theme

import android.content.Context
import android.graphics.Typeface
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import me.rerere.rikkahub.data.datastore.ChatFontFamily
import me.rerere.rikkahub.data.datastore.DisplaySetting
import java.io.File

val LocalChatFontFamily = staticCompositionLocalOf<FontFamily?> { null }

internal const val MAX_CUSTOM_FONT_BYTES = 32L * 1024L * 1024L

private data class CustomFontCacheKey(
    val canonicalPath: String,
    val lastModified: Long,
    val length: Long,
)

private object CustomFontFamilyCache {
    private const val MAX_ITEMS = 4
    private val cache = object : LinkedHashMap<CustomFontCacheKey, FontFamily>(MAX_ITEMS, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<CustomFontCacheKey, FontFamily>?): Boolean =
            size > MAX_ITEMS
    }

    @Synchronized
    fun get(key: CustomFontCacheKey): FontFamily? = cache[key]

    @Synchronized
    fun put(key: CustomFontCacheKey, family: FontFamily) {
        cache[key] = family
    }
}

/**
 * 校验并加载自定义字体文件：
 * 1) 校验文件大小（<= 32MB）及 TrueType/OpenType/TTC 魔数头，直接拦截 .txt/.png/.woff2 等非字体文件；
 * 2) Android 10+ 使用 Typeface.Builder(file).setFallback("").build()，解析失败返回 null 而非静默回退 Typeface.DEFAULT。
 */
internal fun validateAndLoadTypeface(file: File): Typeface? {
    if (!file.isFile) return null
    val len = file.length()
    if (len < 12L || len > MAX_CUSTOM_FONT_BYTES) return null

    val header = ByteArray(4)
    val read = runCatching {
        file.inputStream().use { it.read(header) }
    }.getOrDefault(0)
    if (read < 4) return null

    val isSfntTrueType = header[0] == 0x00.toByte() && header[1] == 0x01.toByte() &&
        header[2] == 0x00.toByte() && header[3] == 0x00.toByte()
    val tag = String(header, Charsets.US_ASCII)
    val validMagic = isSfntTrueType || tag == "OTTO" || tag == "true" || tag == "ttcf"
    if (!validMagic) return null

    val typeface = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Typeface.Builder(file).setFallback("").build()
        } else {
            Typeface.createFromFile(file)
        }
    }.getOrNull() ?: return null

    return typeface.takeIf { it !== Typeface.DEFAULT }
}

/**
 * 系统原生中文衬线体（思源宋体 NotoSerifCJK）：
 * Android / One UI 默认的 `FontFamily.Serif` 仅对拉丁字母生效、中文直接回退到无衬线黑体，
 * 因此优先显式加载系统自带 `NotoSerifCJK-Regular.ttc` 的简体中文（SC）字形，找不到时回退 `FontFamily.Serif`。
 */
val SystemChineseSerifFontFamily: FontFamily by lazy {
    val candidates = listOf(
        "/system/fonts/NotoSerifCJK-Regular.ttc",
        "/system/fonts/NotoSerifCJKsc-Regular.otf",
        "/product/fonts/NotoSerifCJK-Regular.ttc",
    )
    val loaded = candidates.firstNotNullOfOrNull { path ->
        val file = File(path)
        if (!file.isFile) return@firstNotNullOfOrNull null
        runCatching {
            val typeface = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && path.endsWith(".ttc")) {
                // NotoSerifCJK TTC 索引顺序通常为 0:JP, 1:KR, 2:SC, 3:TC；优先取 SC(2) 失败则回退 0
                runCatching {
                    Typeface.Builder(file).setTtcIndex(2).build()
                }.getOrNull() ?: Typeface.Builder(file).setTtcIndex(0).build()
            } else {
                Typeface.createFromFile(file)
            }
            typeface?.let { FontFamily(it) }
        }.getOrNull()
    }
    loaded ?: FontFamily.Serif
}

@Composable
fun ChatFontProvider(
    displaySetting: DisplaySetting,
    content: @Composable () -> Unit,
) {
    val chatFontFamily = rememberChatFontFamily(displaySetting)
    CompositionLocalProvider(LocalChatFontFamily provides chatFontFamily) {
        content()
    }
}

@Composable
fun rememberChatFontFamily(displaySetting: DisplaySetting): FontFamily {
    val context = LocalContext.current
    return remember(
        displaySetting.chatFontFamily,
        displaySetting.chatCustomFontPath,
    ) {
        displaySetting.resolveChatFontFamily(context)
    }
}

@Composable
internal fun rememberImportedCustomFontFamily(relativePath: String): FontFamily {
    val context = LocalContext.current
    return remember(relativePath) {
        loadCustomFontFamily(context, relativePath) ?: HuadengSansFontFamily
    }
}

fun DisplaySetting.resolveChatFontFamily(context: Context): FontFamily = when (chatFontFamily) {
    ChatFontFamily.DEFAULT -> HuadengSansFontFamily
    ChatFontFamily.SYSTEM -> FontFamily.Default
    ChatFontFamily.SERIF -> SystemChineseSerifFontFamily
    ChatFontFamily.MONOSPACE -> JetbrainsMono
    ChatFontFamily.CUSTOM -> loadCustomFontFamily(context, chatCustomFontPath) ?: HuadengSansFontFamily
}

private fun loadCustomFontFamily(context: Context, relativePath: String): FontFamily? {
    val file = resolveFilesDirFile(context, relativePath) ?: return null
    if (!file.isFile) return null
    val key = CustomFontCacheKey(
        canonicalPath = file.path,
        lastModified = file.lastModified(),
        length = file.length(),
    )
    CustomFontFamilyCache.get(key)?.let { return it }
    val typeface = validateAndLoadTypeface(file) ?: return null
    return FontFamily(typeface).also { CustomFontFamilyCache.put(key, it) }
}

private fun resolveFilesDirFile(context: Context, relativePath: String): File? {
    if (relativePath.isBlank()) return null
    val filesDir = runCatching { context.filesDir.canonicalFile }.getOrNull() ?: return null
    val file = runCatching { File(filesDir, relativePath).canonicalFile }.getOrNull() ?: return null
    return file.takeIf { it.path.startsWith("${filesDir.path}${File.separator}") }
}
