package me.rerere.rikkahub.ui.theme.presets

import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import me.rerere.rikkahub.R
import me.rerere.rikkahub.ui.theme.PresetTheme
import me.rerere.rikkahub.ui.theme.LIQUID_GLASS_THEME_ID

/**
 * iOS 26 液态玻璃主题：通透蓝晶色板 + 光学折射材质，
 * 浅色如日光冰晶，深色如极光暮蓝，配合 Qyin AGSL 与 Haze 实时折射呈现 iOS 26 空间玻璃质感。
 */
val LiquidGlassThemePreset by lazy {
    PresetTheme(
        id = LIQUID_GLASS_THEME_ID,
        name = {
            Text(stringResource(id = R.string.theme_palette_sky))
        },
        standardLight = lightScheme,
        standardDark = darkScheme,
    )
}

// iOS 26 Spatial Glass Light Palette
private val primaryLight = Color(0xFF007AFF)
private val onPrimaryLight = Color(0xFFFFFFFF)
private val primaryContainerLight = Color(0xFFD6EBFF)
private val onPrimaryContainerLight = Color(0xFF00244D)
private val secondaryLight = Color(0xFF3E6385)
private val onSecondaryLight = Color(0xFFFFFFFF)
private val secondaryContainerLight = Color(0xFFDCEBF8)
private val onSecondaryContainerLight = Color(0xFF0B2238)
private val tertiaryLight = Color(0xFF0A84A8)
private val onTertiaryLight = Color(0xFFFFFFFF)
private val tertiaryContainerLight = Color(0xFFCCF2FA)
private val onTertiaryContainerLight = Color(0xFF00232E)
private val errorLight = Color(0xFFFF3B30)
private val onErrorLight = Color(0xFFFFFFFF)
private val errorContainerLight = Color(0xFFFFDAD6)
private val onErrorContainerLight = Color(0xFF410002)
private val backgroundLight = Color(0xFFEAF2FC)
private val onBackgroundLight = Color(0xFF0D1520)
private val surfaceLight = Color(0xFFF0F6FF)
private val onSurfaceLight = Color(0xFF0D1520)
private val surfaceVariantLight = Color(0xFFDCE6F4)
private val onSurfaceVariantLight = Color(0xFF3D4B5E)
private val outlineLight = Color(0xFF7B8CA3)
private val outlineVariantLight = Color(0xFFC5D2E3)
private val scrimLight = Color(0xFF000000)
private val inverseSurfaceLight = Color(0xFF1C2430)
private val inverseOnSurfaceLight = Color(0xFFF0F5FC)
private val inversePrimaryLight = Color(0xFF7CC0FF)
private val surfaceDimLight = Color(0xFFD6E0EE)
private val surfaceBrightLight = Color(0xFFFFFFFF)
private val surfaceContainerLowestLight = Color(0xFFFFFFFF)
private val surfaceContainerLowLight = Color(0xFFF4F8FF)
private val surfaceContainerLight = Color(0xFFECF3FC)
private val surfaceContainerHighLight = Color(0xFFE3ECF8)
private val surfaceContainerHighestLight = Color(0xFFD9E5F4)

// iOS 26 Spatial Glass Dark Palette
private val primaryDark = Color(0xFF0A84FF)
private val onPrimaryDark = Color(0xFFFFFFFF)
private val primaryContainerDark = Color(0xFF0B4A8F)
private val onPrimaryContainerDark = Color(0xFFDCEEFF)
private val secondaryDark = Color(0xFFA8C8EA)
private val onSecondaryDark = Color(0xFF12283E)
private val secondaryContainerDark = Color(0xFF213A54)
private val onSecondaryContainerDark = Color(0xFFDCEBF8)
private val tertiaryDark = Color(0xFF5CE1E6)
private val onTertiaryDark = Color(0xFF002F36)
private val tertiaryContainerDark = Color(0xFF004B56)
private val onTertiaryContainerDark = Color(0xFFCCF6F8)
private val errorDark = Color(0xFFFF6961)
private val onErrorDark = Color(0xFF590005)
private val errorContainerDark = Color(0xFF8C1414)
private val onErrorContainerDark = Color(0xFFFFDAD6)
private val backgroundDark = Color(0xFF070C16)
private val onBackgroundDark = Color(0xFFF0F5FC)
private val surfaceDark = Color(0xFF09101E)
private val onSurfaceDark = Color(0xFFF0F5FC)
private val surfaceVariantDark = Color(0xFF263347)
private val onSurfaceVariantDark = Color(0xFFB5C4D8)
private val outlineDark = Color(0xFF6B7D96)
private val outlineVariantDark = Color(0xFF2B3A50)
private val scrimDark = Color(0xFF000000)
private val inverseSurfaceDark = Color(0xFFEBF2FC)
private val inverseOnSurfaceDark = Color(0xFF18202C)
private val inversePrimaryDark = Color(0xFF007AFF)
private val surfaceDimDark = Color(0xFF060A12)
private val surfaceBrightDark = Color(0xFF1F2B3D)
private val surfaceContainerLowestDark = Color(0xFF05080F)
private val surfaceContainerLowDark = Color(0xFF0E1626)
private val surfaceContainerDark = Color(0xFF131D30)
private val surfaceContainerHighDark = Color(0xFF1A273D)
private val surfaceContainerHighestDark = Color(0xFF22314A)

private val lightScheme = lightColorScheme(
    primary = primaryLight,
    onPrimary = onPrimaryLight,
    primaryContainer = primaryContainerLight,
    onPrimaryContainer = onPrimaryContainerLight,
    secondary = secondaryLight,
    onSecondary = onSecondaryLight,
    secondaryContainer = secondaryContainerLight,
    onSecondaryContainer = onSecondaryContainerLight,
    tertiary = tertiaryLight,
    onTertiary = onTertiaryLight,
    tertiaryContainer = tertiaryContainerLight,
    onTertiaryContainer = onTertiaryContainerLight,
    error = errorLight,
    onError = onErrorLight,
    errorContainer = errorContainerLight,
    onErrorContainer = onErrorContainerLight,
    background = backgroundLight,
    onBackground = onBackgroundLight,
    surface = surfaceLight,
    onSurface = onSurfaceLight,
    surfaceVariant = surfaceVariantLight,
    onSurfaceVariant = onSurfaceVariantLight,
    outline = outlineLight,
    outlineVariant = outlineVariantLight,
    scrim = scrimLight,
    inverseSurface = inverseSurfaceLight,
    inverseOnSurface = inverseOnSurfaceLight,
    inversePrimary = inversePrimaryLight,
    surfaceDim = surfaceDimLight,
    surfaceBright = surfaceBrightLight,
    surfaceContainerLowest = surfaceContainerLowestLight,
    surfaceContainerLow = surfaceContainerLowLight,
    surfaceContainer = surfaceContainerLight,
    surfaceContainerHigh = surfaceContainerHighLight,
    surfaceContainerHighest = surfaceContainerHighestLight,
)

private val darkScheme = darkColorScheme(
    primary = primaryDark,
    onPrimary = onPrimaryDark,
    primaryContainer = primaryContainerDark,
    onPrimaryContainer = onPrimaryContainerDark,
    secondary = secondaryDark,
    onSecondary = onSecondaryDark,
    secondaryContainer = secondaryContainerDark,
    onSecondaryContainer = onSecondaryContainerDark,
    tertiary = tertiaryDark,
    onTertiary = onTertiaryDark,
    tertiaryContainer = tertiaryContainerDark,
    onTertiaryContainer = onTertiaryContainerDark,
    error = errorDark,
    onError = onErrorDark,
    errorContainer = errorContainerDark,
    onErrorContainer = onErrorContainerDark,
    background = backgroundDark,
    onBackground = onBackgroundDark,
    surface = surfaceDark,
    onSurface = onSurfaceDark,
    surfaceVariant = surfaceVariantDark,
    onSurfaceVariant = onSurfaceVariantDark,
    outline = outlineDark,
    outlineVariant = outlineVariantDark,
    scrim = scrimDark,
    inverseSurface = inverseSurfaceDark,
    inverseOnSurface = inverseOnSurfaceDark,
    inversePrimary = inversePrimaryDark,
    surfaceDim = surfaceDimDark,
    surfaceBright = surfaceBrightDark,
    surfaceContainerLowest = surfaceContainerLowestDark,
    surfaceContainerLow = surfaceContainerLowDark,
    surfaceContainer = surfaceContainerDark,
    surfaceContainerHigh = surfaceContainerHighDark,
    surfaceContainerHighest = surfaceContainerHighestDark,
)
