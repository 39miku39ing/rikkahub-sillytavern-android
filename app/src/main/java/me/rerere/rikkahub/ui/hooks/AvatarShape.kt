package me.rerere.rikkahub.ui.hooks

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Shape
import me.rerere.rikkahub.ui.context.LocalDisplaySettings
import kotlin.math.roundToInt

@Composable
fun rememberAvatarShape(loading: Boolean): Shape {
    // 主题里可切回圆形头像，此时不参与花瓣旋转动画
    if (LocalDisplaySettings.current.circleAvatar) return CircleShape
    // 非加载态直接返回静态花朵形状：避免所有静止头像无条件运行 120Hz 无限动画导致全页空转重组
    if (!loading) return MaterialShapes.Cookie6Sided.toShape(0)

    val infiniteTransition = rememberInfiniteTransition(label = "avatarShapeSpin")
    val spin by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = 3000,
                easing = LinearEasing,
            ),
        ),
        label = "avatarShapeAngle",
    )
    return MaterialShapes.Cookie6Sided.toShape(spin.roundToInt())
}
