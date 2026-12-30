package me.rerere.rikkahub.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import me.rerere.rikkahub.R

/**
 * 开源思源黑体（Noto Sans SC，SIL OFL 1.1）全局字体族：Regular / Medium / SemiBold 三档原生字重。
 * 公开版移除苹果专有苹方字体，改用无衬线开源字体保证合法再分发与干净的中文观感。
 */
val HuadengSansFontFamily = FontFamily(
    Font(R.font.noto_sans_sc_regular, weight = FontWeight.Light),
    Font(R.font.noto_sans_sc_regular, weight = FontWeight.Normal),
    Font(R.font.noto_sans_sc_medium, weight = FontWeight.Medium),
    Font(R.font.noto_sans_sc_semibold, weight = FontWeight.SemiBold),
    Font(R.font.noto_sans_sc_semibold, weight = FontWeight.Bold),
    Font(R.font.noto_sans_sc_semibold, weight = FontWeight.ExtraBold),
)

private val base = Typography()

val Typography = Typography(
    displayLarge = base.displayLarge.copy(fontFamily = HuadengSansFontFamily),
    displayMedium = base.displayMedium.copy(fontFamily = HuadengSansFontFamily),
    displaySmall = base.displaySmall.copy(fontFamily = HuadengSansFontFamily),
    headlineLarge = base.headlineLarge.copy(fontFamily = HuadengSansFontFamily),
    headlineMedium = base.headlineMedium.copy(fontFamily = HuadengSansFontFamily),
    headlineSmall = base.headlineSmall.copy(fontFamily = HuadengSansFontFamily),
    titleLarge = base.titleLarge.copy(fontFamily = HuadengSansFontFamily),
    titleMedium = base.titleMedium.copy(fontFamily = HuadengSansFontFamily),
    titleSmall = base.titleSmall.copy(fontFamily = HuadengSansFontFamily),
    bodyLarge = base.bodyLarge.copy(fontFamily = HuadengSansFontFamily),
    bodyMedium = base.bodyMedium.copy(fontFamily = HuadengSansFontFamily),
    bodySmall = base.bodySmall.copy(fontFamily = HuadengSansFontFamily),
    labelLarge = base.labelLarge.copy(fontFamily = HuadengSansFontFamily),
    labelMedium = base.labelMedium.copy(fontFamily = HuadengSansFontFamily),
    labelSmall = base.labelSmall.copy(fontFamily = HuadengSansFontFamily),
    displayLargeEmphasized = base.displayLargeEmphasized.copy(fontFamily = HuadengSansFontFamily),
    displayMediumEmphasized = base.displayMediumEmphasized.copy(fontFamily = HuadengSansFontFamily),
    displaySmallEmphasized = base.displaySmallEmphasized.copy(fontFamily = HuadengSansFontFamily),
    headlineLargeEmphasized = base.headlineLargeEmphasized.copy(fontFamily = HuadengSansFontFamily),
    headlineMediumEmphasized = base.headlineMediumEmphasized.copy(fontFamily = HuadengSansFontFamily),
    headlineSmallEmphasized = base.headlineSmallEmphasized.copy(fontFamily = HuadengSansFontFamily),
    titleLargeEmphasized = base.titleLargeEmphasized.copy(fontFamily = HuadengSansFontFamily),
    titleMediumEmphasized = base.titleMediumEmphasized.copy(fontFamily = HuadengSansFontFamily),
    titleSmallEmphasized = base.titleSmallEmphasized.copy(fontFamily = HuadengSansFontFamily),
    bodyLargeEmphasized = base.bodyLargeEmphasized.copy(fontFamily = HuadengSansFontFamily),
    bodyMediumEmphasized = base.bodyMediumEmphasized.copy(fontFamily = HuadengSansFontFamily),
    bodySmallEmphasized = base.bodySmallEmphasized.copy(fontFamily = HuadengSansFontFamily),
    labelLargeEmphasized = base.labelLargeEmphasized.copy(fontFamily = HuadengSansFontFamily),
    labelMediumEmphasized = base.labelMediumEmphasized.copy(fontFamily = HuadengSansFontFamily),
    labelSmallEmphasized = base.labelSmallEmphasized.copy(fontFamily = HuadengSansFontFamily),
)

fun buildAppTypography(fontFamily: FontFamily): Typography {
    if (fontFamily == HuadengSansFontFamily) return Typography
    return Typography(
        displayLarge = base.displayLarge.copy(fontFamily = fontFamily),
        displayMedium = base.displayMedium.copy(fontFamily = fontFamily),
        displaySmall = base.displaySmall.copy(fontFamily = fontFamily),
        headlineLarge = base.headlineLarge.copy(fontFamily = fontFamily),
        headlineMedium = base.headlineMedium.copy(fontFamily = fontFamily),
        headlineSmall = base.headlineSmall.copy(fontFamily = fontFamily),
        titleLarge = base.titleLarge.copy(fontFamily = fontFamily),
        titleMedium = base.titleMedium.copy(fontFamily = fontFamily),
        titleSmall = base.titleSmall.copy(fontFamily = fontFamily),
        bodyLarge = base.bodyLarge.copy(fontFamily = fontFamily),
        bodyMedium = base.bodyMedium.copy(fontFamily = fontFamily),
        bodySmall = base.bodySmall.copy(fontFamily = fontFamily),
        labelLarge = base.labelLarge.copy(fontFamily = fontFamily),
        labelMedium = base.labelMedium.copy(fontFamily = fontFamily),
        labelSmall = base.labelSmall.copy(fontFamily = fontFamily),
        displayLargeEmphasized = base.displayLargeEmphasized.copy(fontFamily = fontFamily),
        displayMediumEmphasized = base.displayMediumEmphasized.copy(fontFamily = fontFamily),
        displaySmallEmphasized = base.displaySmallEmphasized.copy(fontFamily = fontFamily),
        headlineLargeEmphasized = base.headlineLargeEmphasized.copy(fontFamily = fontFamily),
        headlineMediumEmphasized = base.headlineMediumEmphasized.copy(fontFamily = fontFamily),
        headlineSmallEmphasized = base.headlineSmallEmphasized.copy(fontFamily = fontFamily),
        titleLargeEmphasized = base.titleLargeEmphasized.copy(fontFamily = fontFamily),
        titleMediumEmphasized = base.titleMediumEmphasized.copy(fontFamily = fontFamily),
        titleSmallEmphasized = base.titleSmallEmphasized.copy(fontFamily = fontFamily),
        bodyLargeEmphasized = base.bodyLargeEmphasized.copy(fontFamily = fontFamily),
        bodyMediumEmphasized = base.bodyMediumEmphasized.copy(fontFamily = fontFamily),
        bodySmallEmphasized = base.bodySmallEmphasized.copy(fontFamily = fontFamily),
        labelLargeEmphasized = base.labelLargeEmphasized.copy(fontFamily = fontFamily),
        labelMediumEmphasized = base.labelMediumEmphasized.copy(fontFamily = fontFamily),
        labelSmallEmphasized = base.labelSmallEmphasized.copy(fontFamily = fontFamily),
    )
}

@OptIn(ExperimentalTextApi::class)
val JetbrainsMono = FontFamily(
    Font(
        R.font.jetbrains_mono,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(FontWeight.Normal.weight),
        )
    )
)
