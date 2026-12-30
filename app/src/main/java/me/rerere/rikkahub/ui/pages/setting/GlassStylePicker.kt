package me.rerere.rikkahub.ui.pages.setting

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.datastore.GlassStylePreference

@Composable
internal fun GlassStylePicker(selected: GlassStylePreference, active: Boolean, onSelect: (GlassStylePreference) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(20.dp)
    Column(Modifier.padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!active) Text(stringResource(R.string.glass_style_inactive), style = MaterialTheme.typography.bodySmall)
        Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (style in GlassStylePreference.entries) {
                val classic = style == GlassStylePreference.CLASSIC
                val chosen = style == selected
                Column(
                    Modifier.weight(1f).clip(shape).background(colors.surfaceContainer)
                        .border(2.dp, if (chosen) colors.primary else Color.Transparent, shape)
                        .selectable(chosen, role = Role.RadioButton) { onSelect(style) }.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    // Illustrate transmission against the same palette, even while glass is disabled.
                    Box(Modifier.fillMaxWidth().height(64.dp).clip(shape)
                        .background(Brush.linearGradient(listOf(colors.primary, colors.tertiary, colors.secondary)))
                        .padding(8.dp).border(if (classic) 2.dp else 1.dp, Color.White.copy(if (classic) .88f else .42f), shape)
                        .background(colors.surface.copy(alpha = if (classic) .14f else .68f), shape))
                    Text(stringResource(if (classic) R.string.theme_name_classic_glass else R.string.theme_name_liquid_glass),
                        style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
                    Text(stringResource(if (classic) R.string.theme_glass_classic_detail else R.string.theme_glass_frosted_detail),
                        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
            }
        }
    }
}
