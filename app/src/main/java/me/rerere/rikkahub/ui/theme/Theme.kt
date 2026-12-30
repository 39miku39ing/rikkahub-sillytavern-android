package me.rerere.rikkahub.ui.theme

import android.os.Build
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import kotlinx.serialization.Serializable
import me.rerere.rikkahub.data.datastore.DisplayMaterialMode
import me.rerere.rikkahub.ui.components.ui.toComposeColor
import me.rerere.rikkahub.ui.context.LocalDisplaySettings
import me.rerere.rikkahub.ui.hooks.rememberAmoledDarkMode
import me.rerere.rikkahub.ui.hooks.rememberCurrentColorMode
import me.rerere.rikkahub.ui.hooks.rememberUserSettingsState
import me.rerere.rikkahub.utils.getActivity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazePerformanceMode
import dev.chrisbanes.haze.LocalHazePerformanceMode

private val ExtendLightColors = lightExtendColors()
private val ExtendDarkColors = darkExtendColors()
val LocalExtendColors = compositionLocalOf { ExtendLightColors }

val LocalDarkMode = compositionLocalOf { false }

private const val MIN_TEXT_CONTRAST = 4.5f
private val DarkInk = Color(0xFF1C1C1E)

internal val LocalChatBackground = compositionLocalOf<Color?> { null }

// WCAG relative luminance; compare the visible foreground after alpha blending.
internal fun Color.contrastOn(background: Color): Float {
    val fg = compositeOver(background).luminance()
    val bg = background.luminance()
    return (maxOf(fg, bg) + 0.05f) / (minOf(fg, bg) + 0.05f)
}

private fun Color.contrastingForeground(): Color =
    if (Color.White.contrastOn(this) > Color.Black.contrastOn(this)) Color.White else Color.Black

internal fun Color.readableText(background: Color): Color = when {
    contrastOn(background) >= MIN_TEXT_CONTRAST -> this
    DarkInk.contrastOn(background) >= MIN_TEXT_CONTRAST -> DarkInk
    else -> background.contrastingForeground()
}

internal fun Color.readableText(dark: Boolean): Color {
    val luma = red * .299f + green * .587f + blue * .114f
    return when {
        dark && luma < .5f -> Color.White
        !dark && luma > .72f -> DarkInk
        else -> this
    }
}

val LocalMaterialMode = compositionLocalOf { DisplayMaterialMode.FOLLOW_THEME }

// 设置页背景图生效时置位，页面可据此让自身底色透明以露出背景图
val LocalSettingsBackdropActive = compositionLocalOf { false }

const val LIQUID_GLASS_THEME_ID = "liquid_glass"
internal val LocalClassicGlass = compositionLocalOf { false }

private val AMOLED_DARK_BACKGROUND = Color(0xFF000000)

// AMOLED 下让容器也贴近纯黑，否则设置页卡片仍是深灰，开关看上去没反应
private val AMOLED_DARK_CONTAINER_LOW = Color(0xFF000000)
private val AMOLED_DARK_CONTAINER = Color(0xFF000000)
private val AMOLED_DARK_CONTAINER_HIGH = Color(0xFF101010)
private val AMOLED_DARK_CONTAINER_HIGHEST = Color(0xFF161616)

@Serializable
enum class ColorMode {
    SYSTEM,
    LIGHT,
    DARK
}

internal fun resolveDarkTheme(
    colorMode: ColorMode,
    systemDark: Boolean,
    isChatRoute: Boolean,
    chatBg: Color?,
): Boolean = when (colorMode) {
    ColorMode.LIGHT -> false
    ColorMode.DARK -> true
    ColorMode.SYSTEM -> if (isChatRoute && chatBg != null && chatBg.alpha > 0f) {
        0.299f * chatBg.red + 0.587f * chatBg.green + 0.114f * chatBg.blue < 0.5f
    } else {
        systemDark
    }
}

// Chat text also uses onSurface (e.g. transparent assistant bubbles). Keep the
// manual palette intact and reject only a conflicting backdrop for this frame.
internal fun resolveChatBackground(
    colorMode: ColorMode,
    chatBg: Color?,
    background: Color,
    onBackground: Color,
    onSurface: Color,
): Color {
    val base = background.copy(alpha = 1f)
    val visible = chatBg?.compositeOver(base) ?: return base
    if (colorMode == ColorMode.SYSTEM) return visible
    return if (onBackground.contrastOn(visible) >= MIN_TEXT_CONTRAST &&
        onSurface.contrastOn(visible) >= MIN_TEXT_CONTRAST
    ) visible else base
}

@Composable
fun RikkahubTheme(
    colorMode: ColorMode = rememberCurrentColorMode(),
    isChatRoute: Boolean = false,
    content: @Composable () -> Unit
) {
    val settings by rememberUserSettingsState()

    val chatBg = settings.displaySetting.chatBackgroundColor?.toComposeColor()
    val darkTheme = resolveDarkTheme(
        colorMode = colorMode,
        systemDark = isSystemInDarkTheme(),
        isChatRoute = isChatRoute,
        chatBg = chatBg,
    )
    val amoledDarkMode by rememberAmoledDarkMode()

    val materialMode = settings.resolvedMaterialMode()
    val classicGlass = materialMode.isGlass && settings.displaySetting.glassStyle == me.rerere.rikkahub.data.datastore.GlassStylePreference.CLASSIC

    // 液态玻璃模式将壁纸动态取色开关独立为 liquidGlassFollowWallpaper（默认关闭以防动态取色冲淡通透质感），
    // 关闭动态取色后仍完整尊重用户所选 themeId（默认对应 iOS 晴空蓝 LiquidGlassThemePreset）。
    val useDynamicColor = settings.dynamicPalette

    val colorScheme = when {
        useDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        materialMode.isGlass -> {
            val theme = findThemeById(settings.themeId, settings.customThemes)
                ?: findPresetTheme(LIQUID_GLASS_THEME_ID)
            theme.getColorScheme(dark = darkTheme)
        }
        else -> {
            val theme = findThemeById(settings.themeId, settings.customThemes)
                ?: findPresetTheme(settings.themeId)
            theme.getColorScheme(dark = darkTheme)
        }
    }
    val colorSchemeConverted = remember(darkTheme, amoledDarkMode, colorScheme) {
        if (darkTheme && amoledDarkMode) {
            colorScheme.copy(
                background = AMOLED_DARK_BACKGROUND,
                surface = AMOLED_DARK_BACKGROUND,
                surfaceDim = AMOLED_DARK_BACKGROUND,
                surfaceContainerLowest = AMOLED_DARK_BACKGROUND,
                surfaceContainerLow = AMOLED_DARK_CONTAINER_LOW,
                surfaceContainer = AMOLED_DARK_CONTAINER,
                surfaceContainerHigh = AMOLED_DARK_CONTAINER_HIGH,
                surfaceContainerHighest = AMOLED_DARK_CONTAINER_HIGHEST,
                surfaceBright = AMOLED_DARK_CONTAINER_HIGHEST,
                surfaceVariant = AMOLED_DARK_CONTAINER_HIGH,
            )
        } else {
            colorScheme
        }
    }
    val extendColors = if (darkTheme) ExtendDarkColors else ExtendLightColors

    // 聊天外观自定义覆盖层：在 dynamicColor/themeId 色板之上最后 copy() 覆盖
    val finalColorScheme = remember(
        colorSchemeConverted,
        darkTheme,
        isChatRoute,
        colorMode,
        chatBg,
        settings.displaySetting.primaryColor,
        settings.displaySetting.globalTextColor,
    ) {
        var scheme = colorSchemeConverted
        settings.displaySetting.primaryColor?.let { pc ->
            val primaryColor = pc.toComposeColor()
            val luminance = 0.299f * primaryColor.red + 0.587f * primaryColor.green + 0.114f * primaryColor.blue
            val onPrimary = if (luminance > 0.5f) Color.Black else Color.White
            scheme = scheme.copy(
                primary = primaryColor,
                onPrimary = onPrimary,
            )
        }
        settings.displaySetting.globalTextColor?.let { gtc ->
            val textColor = gtc.toComposeColor().readableText(darkTheme)
            val guardChat = isChatRoute && colorMode != ColorMode.SYSTEM && chatBg != null && chatBg.alpha > 0f
            scheme = scheme.copy(
                onBackground = if (guardChat) textColor.readableText(scheme.background) else textColor,
                onSurface = if (guardChat) textColor.readableText(scheme.surface) else textColor,
                onSurfaceVariant = if (guardChat) textColor.readableText(scheme.surfaceVariant) else textColor,
            )
        }
        scheme
    }

    // The chat can already be composing before the navigation stack publishes its top route.
    val chatBackground = resolveChatBackground(
        colorMode, chatBg, finalColorScheme.background, finalColorScheme.onBackground, finalColorScheme.onSurface,
    )

    // 更新状态栏图标颜色
    val view = LocalView.current
    val activity = view.context.getActivity()
    // 浮窗可能使用 Application Context，没有可更新系统栏的 Activity。
    if (!view.isInEditMode && activity != null) {
        DisposableEffect(view, activity, darkTheme) {
            val window = activity.window
            val controller = WindowCompat.getInsetsController(window, view)
            val previousLightStatusBars = controller.isAppearanceLightStatusBars
            val previousLightNavigationBars = controller.isAppearanceLightNavigationBars
            controller.apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
            onDispose {
                // 嵌套主题（如终端的深色主题）退出时恢复原有系统栏图标颜色。
                controller.isAppearanceLightStatusBars = previousLightStatusBars
                controller.isAppearanceLightNavigationBars = previousLightNavigationBars
            }
        }
    }

    val glassOptics = remember(
        classicGlass,
        settings.displaySetting.glassFrost,
        settings.displaySetting.glassBend,
        settings.displaySetting.glassShine,
        settings.displaySetting.glassPrism,
    ) {
        LiquidGlassOptics(
            frost = settings.displaySetting.glassFrost * if (classicGlass) 0.35f else 1f,
            bend = settings.displaySetting.glassBend * if (classicGlass) 1.35f else 1f,
            shine = settings.displaySetting.glassShine * if (classicGlass) 1.3f else 1f,
            prism = settings.displaySetting.glassPrism,
        )
    }

    val themeShapes = remember(materialMode) {
        if (materialMode.isGlass) {
            Shapes(
                extraSmall = RoundedCornerShape(10.dp),
                small = RoundedCornerShape(14.dp),
                medium = RoundedCornerShape(18.dp),
                large = RoundedCornerShape(24.dp),
                extraLarge = RoundedCornerShape(28.dp),
            )
        } else {
            Shapes(
                extraSmall = RoundedCornerShape(4.dp),
                small = RoundedCornerShape(6.dp),
                medium = RoundedCornerShape(8.dp),
                large = RoundedCornerShape(12.dp),
                extraLarge = RoundedCornerShape(16.dp),
            )
        }
    }

    val appTypography = if (settings.displaySetting.applyChatFontToGlobalUi) {
        val resolvedFont = rememberChatFontFamily(settings.displaySetting)
        remember(resolvedFont) { buildAppTypography(resolvedFont) }
    } else {
        Typography
    }

    CompositionLocalProvider(
        LocalDarkMode provides darkTheme,
        LocalChatBackground provides chatBackground,
        LocalExtendColors provides extendColors,
        LocalMaterialMode provides materialMode,
        LocalLiquidGlassOptics provides glassOptics,
        LocalDisplaySettings provides settings.displaySetting,
        LocalClassicGlass provides classicGlass,
        LocalHazePerformanceMode provides if (classicGlass) HazePerformanceMode.Quality else HazePerformanceMode.Balanced,
        LocalOverscrollFactory provides null,
    ) {
        MaterialExpressiveTheme(
            colorScheme = finalColorScheme,
            typography = appTypography,
            shapes = themeShapes,
            content = {
                CompositionLocalProvider(
                    LocalContentColor provides finalColorScheme.onBackground,
                    content = content,
                )
            },
            motionScheme = MotionScheme.expressive()
        )
    }
}

val MaterialTheme.extendColors
    @Composable
    @ReadOnlyComposable
    get() = LocalExtendColors.current
