package me.rerere.rikkahub.ui.components.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.svg.css
import me.rerere.rikkahub.R
import me.rerere.rikkahub.ui.hooks.rememberAvatarShape
import me.rerere.rikkahub.ui.theme.LiquidGlassMediaBadge
import me.rerere.rikkahub.ui.theme.LocalDarkMode
import me.rerere.rikkahub.ui.theme.LocalMaterialMode
import me.rerere.rikkahub.ui.theme.isGlass
import me.rerere.rikkahub.utils.computeAIIconByName
import me.rerere.rikkahub.utils.toCssHex

private val GLASS_ICON_STEMS = setOf(
    "anthropic", "bytedance-color", "claude-color", "cohere-color",
    "deepseek-color", "doubao-color", "gemini-color", "gemma-color",
    "github", "google-color", "grok", "hunyuan-color", "kimi-color",
    "meta-color", "minimax-color", "mistral-color", "moonshot",
    "nvidia-color", "ollama", "openai", "openrouter", "perplexity-color",
    "qwen-color", "siliconflow", "stepfun-color", "xai", "zhipu-color",
)

private val DARK_OBSIDIAN_GLASS_STEMS = setOf(
    "anthropic", "github", "grok", "kimi-color", "moonshot",
    "ollama", "openai", "openrouter", "xai",
)

@Composable
private fun AIIcon(
    path: String,
    name: String,
    modifier: Modifier = Modifier,
    loading: Boolean = false,
    color: Color = MaterialTheme.colorScheme.secondaryContainer,
) {
    val isGlass = LocalMaterialMode.current.isGlass
    val dark = LocalDarkMode.current
    val contentColor = LocalContentColor.current
    val context = LocalContext.current
    val stem = remember(path) { path.substringBeforeLast('.') }
    val hasGlassAsset = isGlass && stem in GLASS_ICON_STEMS

    val model = remember(path, contentColor, context, hasGlassAsset) {
        if (hasGlassAsset) {
            ImageRequest.Builder(context)
                .data("file:///android_asset/icons_glass/$stem.png")
                .build()
        } else {
            ImageRequest.Builder(context)
                .data("file:///android_asset/icons/$path")
                .css(
                    """
                    svg {
                      fill: ${contentColor.toCssHex()};
                    }
                """.trimIndent()
                )
                .build()
        }
    }
    if (isGlass) {
        // 优先使用 Flow Nano Banana 3 重绘的透明液态玻璃模型图标；深色下黑曜石系图标给轻微冰白微光底衬托轮廓
        val needsDarkLift = dark && hasGlassAsset && stem in DARK_OBSIDIAN_GLASS_STEMS
        LiquidGlassMediaBadge(
            modifier = modifier.size(28.dp),
            accentColor = if (needsDarkLift) Color.White else Color.Unspecified,
            tintStrength = if (needsDarkLift) 0.42f else 0f,
            shape = rememberAvatarShape(loading),
        ) {
            AsyncImage(
                model = model,
                contentDescription = name,
                modifier = Modifier.padding(if (hasGlassAsset) 2.5.dp else 4.dp)
            )
        }
    } else {
        Surface(
            modifier = modifier.size(24.dp),
            shape = rememberAvatarShape(loading),
            color = color,
        ) {
            AsyncImage(
                model = model,
                contentDescription = name,
                modifier = Modifier.padding(4.dp)
            )
        }
    }
}

@Composable
fun AutoAIIcon(
    name: String,
    modifier: Modifier = Modifier,
    loading: Boolean = false,
    color: Color = MaterialTheme.colorScheme.secondaryContainer,
) {
    val path = remember(name) { computeAIIconByName(name) } ?: run {
        TextAvatar(text = name, modifier = modifier, loading = loading, color = color)
        return
    }
    AIIcon(
        path = path,
        name = name,
        modifier = modifier,
        loading = loading,
        color = color,
    )
}

@Preview
@Composable
private fun PreviewAutoAIIcon() {
    Column {
        AutoAIIcon("测试")
    }
}

@Composable
fun SiliconFlowPowerByIcon(modifier: Modifier = Modifier) {
    val darkMode = LocalDarkMode.current
    if (!darkMode) {
        AsyncImage(model = R.drawable.siliconflow_light, contentDescription = null, modifier = modifier)
    } else {
        AsyncImage(model = R.drawable.siliconflow_dark, contentDescription = null, modifier = modifier)
    }
}
