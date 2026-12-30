package me.rerere.rikkahub.ui.components.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.rerere.rikkahub.ui.theme.LocalDarkMode
import me.rerere.rikkahub.ui.theme.LocalMaterialMode
import me.rerere.rikkahub.ui.theme.extendColors
import me.rerere.rikkahub.ui.theme.isGlass

enum class TagType {
    DEFAULT,
    SUCCESS,
    ERROR,
    WARNING,
    INFO
}

@Composable
fun Tag(
    modifier: Modifier = Modifier,
    type: TagType = TagType.DEFAULT,
    onClick: (() -> Unit)? = null,
    children: @Composable RowScope.() -> Unit
) {
    val isGlass = LocalMaterialMode.current.isGlass
    val dark = LocalDarkMode.current
    val background = if (isGlass) {
        when (type) {
            TagType.ERROR -> MaterialTheme.colorScheme.error.copy(alpha = if (dark) 0.22f else 0.12f)
            TagType.INFO -> MaterialTheme.colorScheme.primary.copy(alpha = if (dark) 0.20f else 0.10f)
            // Opus 5.5：统一 11sp Medium + 浅色 #000 α 0.05 / 深色 #FFF α 0.08
            else -> if (dark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.05f)
        }
    } else {
        when (type) {
            TagType.SUCCESS -> MaterialTheme.extendColors.green2
            TagType.ERROR -> MaterialTheme.extendColors.red2
            TagType.WARNING -> MaterialTheme.extendColors.orange2
            TagType.INFO -> MaterialTheme.extendColors.blue2
            else -> MaterialTheme.colorScheme.tertiaryContainer
        }
    }
    val textColor = if (isGlass) {
        when (type) {
            TagType.ERROR -> MaterialTheme.colorScheme.error
            TagType.INFO -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f)
        }
    } else {
        when (type) {
            TagType.SUCCESS -> MaterialTheme.extendColors.gray8
            TagType.ERROR -> MaterialTheme.extendColors.red8
            TagType.WARNING -> MaterialTheme.extendColors.orange8
            TagType.INFO -> MaterialTheme.extendColors.blue8
            else -> MaterialTheme.colorScheme.onTertiaryContainer
        }
    }
    ProvideTextStyle(
        if (isGlass) {
            MaterialTheme.typography.labelSmall.copy(
                color = textColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
            )
        } else {
            MaterialTheme.typography.labelSmall.copy(color = textColor)
        }
    ) {
        Row(
            modifier = modifier
                .clip(RoundedCornerShape(50))
                .background(background)
                .let {
                    if (onClick != null) {
                        it.clickable { onClick() }
                    } else {
                        it
                    }
                }
                .padding(horizontal = if (isGlass) 7.dp else 6.dp, vertical = if (isGlass) 2.dp else 1.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            children()
        }
    }
}

@Composable
@Preview(showBackground = true)
private fun TagPreview() {
    Column(
        modifier = Modifier.padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Tag(type = TagType.SUCCESS) {
            Text("测试")
        }
        Tag(type = TagType.ERROR) {
            Text("测试")
        }
        Tag(type = TagType.WARNING) {
            Text("测试")
        }
        Tag(type = TagType.INFO) {
            Text("测试")
        }
        Tag(type = TagType.DEFAULT) {
            Text("测试")
        }
    }
}
