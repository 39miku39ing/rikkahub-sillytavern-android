package me.rerere.rikkahub.ui.pages.setting

import me.rerere.rikkahub.ui.theme.pageCardGlass
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import me.rerere.rikkahub.ui.theme.LocalMaterialMode
import me.rerere.rikkahub.ui.theme.isGlass

// 仅用于独立卡片；CardGroup 和卡片内部的子项由外层提供玻璃背景。
@Composable
internal fun SettingCard(
    colors: CardColors,
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape? = null,
    onClick: (() -> Unit)? = null,
    preserveContainer: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val glass = LocalMaterialMode.current.isGlass && !preserveContainer
    val glassShape = shape ?: RoundedCornerShape(20.dp)
    val cardShape = if (glass) glassShape else shape ?: CardDefaults.shape
    val cardModifier = if (glass) {
        modifier.pageCardGlass(glassShape)
    } else modifier
    val cardColors = if (glass) {
        CardDefaults.cardColors(containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onSurface)
    } else colors
    if (onClick == null) {
        Card(modifier = cardModifier, shape = cardShape, colors = cardColors, content = content)
    } else {
        Card(onClick = onClick, modifier = cardModifier, shape = cardShape, colors = cardColors, content = content)
    }
}
