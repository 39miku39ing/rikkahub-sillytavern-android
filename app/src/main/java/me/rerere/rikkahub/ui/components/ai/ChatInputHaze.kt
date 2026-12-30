package me.rerere.rikkahub.ui.components.ai

import android.os.Build
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.blur.material3.Material3
import me.rerere.rikkahub.data.datastore.BackgroundEffectType
import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.ui.theme.LocalDarkMode
import me.rerere.rikkahub.ui.theme.LocalMaterialMode
import me.rerere.rikkahub.ui.theme.iosLiquidGlass
import me.rerere.rikkahub.ui.theme.isGlass

// 输入框容器的背景效果（模糊或 iOS 26 液态玻璃），未开启时原样返回。
@Composable
internal fun Modifier.chatInputHaze(
    hazeState: HazeState?,
    displaySetting: DisplaySetting,
    containerColor: Color,
    shape: RoundedCornerShape,
    enableLiveHaze: Boolean = true,
): Modifier {
    if (!displaySetting.enableBlurEffect) return this

    val effectiveLiveHaze = enableLiveHaze && hazeState != null
    val isGlassTheme = LocalMaterialMode.current.isGlass
    val dark = LocalDarkMode.current
    val useLiquidGlass = displaySetting.backgroundEffectType == BackgroundEffectType.GLASS
    val vnMode = isGlassTheme && displaySetting.visualNovelMode
    return if (useLiquidGlass) {
        // 默认 inputEffectAlpha = 0.22f 时对标 iOS 26 高通透水晶透镜（常规浅色 0.28 / 深色 0.34，VN 0.24 / 0.30），
        // 让滚动经过输入框下方的聊天消息和壁纸产生肉眼清晰可见的实时光学折射；
        // 无实时采样源静态降级时抬升至 0.86 / 0.80 保证输入文字可读性；同时支持设置页滑块 (0.1f..1.0f) 连续平滑调节
        val baseCrystalAlpha = when {
            !effectiveLiveHaze && dark -> 0.80f
            !effectiveLiveHaze -> 0.86f
            vnMode && !dark -> 0.24f
            vnMode && dark -> 0.30f
            dark -> 0.34f
            else -> 0.28f
        }
        val userAlpha = displaySetting.inputEffectAlpha.coerceIn(0.1f, 1f)
        val crystalTintAlpha = if (userAlpha <= 0.22f) {
            val t = ((userAlpha - 0.1f) / 0.12f).coerceIn(0f, 1f)
            val minAlpha = if (!effectiveLiveHaze) 0.55f else 0.18f
            minAlpha + (baseCrystalAlpha - minAlpha) * t
        } else {
            val t = ((userAlpha - 0.22f) / 0.78f).coerceIn(0f, 1f)
            baseCrystalAlpha + (1f - baseCrystalAlpha) * t
        }.coerceIn(0.1f, 1f)
        val baseTint = when {
            displaySetting.inputFieldColor != null -> containerColor
            dark -> Color(0xFF2C2C2E)
            else -> Color.White
        }
        this.iosLiquidGlass(
            shape = shape,
            hazeState = hazeState,
            tintColor = baseTint,
            accentStrength = if (displaySetting.inputFieldColor != null) 0.28f else 0f,
            elevated = true,
            blurRadius = if (vnMode) 16.dp else 14.dp,
            backdropDepth = 0.74f,
            bodyAlphaOverride = crystalTintAlpha,
            enableLiveHaze = effectiveLiveHaze,
            frostedBlurOnly = false,
            minBlurRadius = 10.dp,
        )
    } else if (effectiveLiveHaze && hazeState != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        hazeBlur(
            input = HazeInput.Sources(hazeState),
            style = HazeBlurStyle.Material3 {
                blurRadius(14.dp)
            },
        )
    } else {
        this
    }
}
