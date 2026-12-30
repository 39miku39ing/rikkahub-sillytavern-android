package me.rerere.rikkahub.ui.pages.extensions

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import me.rerere.rikkahub.ui.theme.pageCardGlass
import me.rerere.rikkahub.ui.theme.LocalMaterialMode
import me.rerere.rikkahub.ui.theme.isGlass

@Composable
internal fun Modifier.extensionCardGlass(shape: Shape = RoundedCornerShape(20.dp)): Modifier {
    if (!LocalMaterialMode.current.isGlass) return this
    val corners = shape as? RoundedCornerShape ?: RoundedCornerShape(0.dp)
    val base = if (shape is RoundedCornerShape) this else clip(shape)
    return base.pageCardGlass(corners)
}

@Composable
internal fun Color.extensionCardFill(alpha: Float = 0f): Color =
    if (LocalMaterialMode.current.isGlass) copy(alpha = alpha) else this
