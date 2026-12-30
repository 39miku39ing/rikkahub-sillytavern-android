package me.rerere.rikkahub.ui.theme

import me.rerere.rikkahub.ui.context.LocalDisplaySettings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/** Single card policy: one cached backdrop per page, static glass during cache misses. */
@Composable
internal fun Modifier.pageCardGlass(shape: RoundedCornerShape, tint: Color = Color.Unspecified): Modifier {
    if (!LocalMaterialMode.current.isGlass) return this
    val backdrop = LocalPreBlurredBackdrop.current
    val dark = LocalDarkMode.current
    val opacity = LocalDisplaySettings.current.interfaceSurfaceOpacity.coerceIn(0f, 95f)
    val base = if (dark) 0.34f else 0.24f
    val film = (base + LocalLiquidGlassOptics.current.frost * 0.16f) * if (LocalClassicGlass.current) 0.62f else 1f
    val alpha = if (opacity <= 66f) (film * opacity / 66f).coerceAtLeast(0.06f)
        else film + (0.86f - film) * ((opacity - 66f) / 29f)
    val strength = if (tint == Color.Unspecified) 0f else 0.22f
    return if (backdrop != null) {
        preBlurredLiquidGlassCard(backdrop, shape, elevated = false, tintColor = tint,
            accentStrength = strength, bodyAlphaOverride = alpha)
    } else {
        iosLiquidGlass(shape = shape, tier = GlassTier.L1_CARD, elevated = false,
            tintColor = tint, accentStrength = strength, enableLiveHaze = false,
            bodyAlphaOverride = alpha, allowLowStaticAlpha = true)
    }
}

/** Shared by standalone page cards. CardGroup already supplies its own glass layer. */
@Composable
internal fun GlassPageCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    shape: Shape = CardDefaults.shape,
    colors: CardColors = CardDefaults.cardColors(),
    border: BorderStroke? = null,
    glassTint: Color = Color.Unspecified,
    content: @Composable ColumnScope.() -> Unit,
) {
    val glass = LocalMaterialMode.current.isGlass
    val cardShape = if (glass) shape as? RoundedCornerShape ?: RoundedCornerShape(20.dp) else shape
    val surface = if (glass && cardShape is RoundedCornerShape) {
        modifier.pageCardGlass(cardShape, glassTint)
    } else modifier
    val ink = if (glass) colors.copy(containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onSurface) else colors
    if (onClick == null) {
        Card(modifier = surface, shape = cardShape, colors = ink, border = border, content = content)
    } else {
        Card(onClick = onClick, modifier = surface, shape = cardShape, colors = ink, border = border, content = content)
    }
}
