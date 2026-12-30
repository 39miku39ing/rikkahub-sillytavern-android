package me.rerere.rikkahub.ui.pages.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.getCurrentAssistant
import me.rerere.rikkahub.data.model.Avatar
import me.rerere.rikkahub.ui.components.ui.toComposeColor
import me.rerere.rikkahub.ui.hooks.rememberAmoledDarkMode
import me.rerere.rikkahub.ui.theme.LiquidGlassAmbientBackdrop
import me.rerere.rikkahub.ui.theme.LocalChatBackground
import me.rerere.rikkahub.ui.theme.LocalMaterialMode
import me.rerere.rikkahub.ui.theme.isGlass

@Composable
fun AssistantBackground(setting: Settings, modifier: Modifier) {
    val assistant = setting.getCurrentAssistant()
    val vnMode = LocalMaterialMode.current.isGlass && setting.displaySetting.visualNovelMode
    val safeBackground = MaterialTheme.colorScheme.background.takeIf { it.alpha > 0.5f }
        ?: MaterialTheme.colorScheme.surface

    // 全局聊天背景图（酒馆主题导入或外观自定义页设置），优先于助手背景
    if (setting.displaySetting.chatBackgroundImagePath.isNotBlank()) {
        val scrimColor = LocalChatBackground.current
            ?: setting.displaySetting.chatBackgroundColor?.toComposeColor()
            ?: safeBackground
        Box(modifier = modifier) {
            AsyncImage(
                model = setting.displaySetting.chatBackgroundImagePath,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            // VN 模式下上半屏保持立绘清透，仅底部渐暗衬托剧情卡
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        if (vnMode) {
                            Brush.verticalGradient(
                                0f to scrimColor.copy(alpha = 0f),
                                0.55f to scrimColor.copy(alpha = 0.08f),
                                1f to scrimColor.copy(alpha = 0.42f),
                            )
                        } else {
                            Brush.verticalGradient(
                                colors = listOf(scrimColor.copy(alpha = 0.45f), scrimColor.copy(alpha = 0.45f))
                            )
                        }
                    )
            )
        }
        return
    }
    // VN 视觉小说沉浸模式下优先全清晰展示角色卡壁纸（即使助手勾选了渐变背景或低不透明度）
    if (vnMode) {
        val vnArtwork = assistant.background ?: (assistant.avatar as? Avatar.Image)?.url
        if (vnArtwork != null) {
            val backgroundColor = safeBackground
            Box(modifier = modifier) {
                AsyncImage(
                    model = vnArtwork,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0f to backgroundColor.copy(alpha = 0.08f),
                                0.45f to backgroundColor.copy(alpha = 0f),
                                0.72f to backgroundColor.copy(alpha = 0.22f),
                                1f to backgroundColor.copy(alpha = 0.52f),
                            )
                        )
                )
            }
            return
        }
    }
    if (assistant.useGradientBackground) {
        MeshGradientBackground(modifier = modifier)
        return
    }
    if (assistant.background != null) {
        val backgroundColor = safeBackground
        val backgroundOpacity = assistant.backgroundOpacity.coerceIn(0f, 1f)
        Box(modifier = modifier) {
            AsyncImage(
                model = assistant.background,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(backgroundOpacity)
            )

            // 全屏渐变遮罩
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                backgroundColor.copy(alpha = 0.2f),
                                backgroundColor.copy(alpha = 0.5f)
                            )
                        )
                    )
            )
        }
        return
    }
    // iOS 26 液态玻璃默认空间极光背景：让顶栏胶囊、输入框与悬浮抽屉实时折射柔和光感
    val effectiveAmoled = me.rerere.rikkahub.ui.theme.LocalDarkMode.current && rememberAmoledDarkMode().value
    if (LocalMaterialMode.current.isGlass && !effectiveAmoled && !hasEffectiveChatBackgroundColor(setting)) {
        LiquidGlassAmbientBackdrop(modifier = modifier)
    }
}

@Composable
internal fun hasEffectiveChatBackgroundColor(setting: Settings): Boolean {
    val requested = setting.displaySetting.chatBackgroundColor?.toComposeColor() ?: return false
    val resolved = LocalChatBackground.current ?: return true
    // 与 resolveChatBackground 使用相同底色合成，避免把半透明背景误判为被拒绝。
    return requested.compositeOver(MaterialTheme.colorScheme.background.copy(alpha = 1f)) == resolved
}
