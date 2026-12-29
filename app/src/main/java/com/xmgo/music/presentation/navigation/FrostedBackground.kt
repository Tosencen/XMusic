package com.xmgo.music.presentation.navigation

import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeChild

/**
 * 磨砂容器背景：对齐 myMusic 的 `Modifier.frosted` + `HazeMaterials.regular`。
 *
 * 有 Haze 采样源且设备支持时套用 Regular 材质（24dp 模糊半径、无噪点，
 * 浅色容器 tint alpha 0.73 / 深色 0.80，按容器明度自适应）；
 * 否则退回实色 [color]，保证低版本/风险机型仍有一致的底色。
 *
 * 注意：Haze 1.7.3 的 `hazeChild` 样式 lambda 不是 @Composable 上下文，
 * 颜色与 tint 必须在组合阶段先算好再传入。
 */
@Composable
fun Modifier.frostedBackground(
    color: Color,
    shape: Shape,
    hazeState: HazeState? = null
): Modifier {
    val blurEnabled = BlurCapability.isSupported && hazeState != null
    val tintAlpha = if (color.luminance() > 0.5f) 0.73f else 0.8f
    val tint = HazeTint(color.copy(alpha = tintAlpha))
    return this.clip(shape).then(
        if (blurEnabled) {
            Modifier.hazeChild(state = hazeState) {
                blurRadius = 24.dp
                noiseFactor = 0f
                backgroundColor = color
                tints = listOf(tint)
            }
        } else {
            Modifier.background(color, shape)
        }
    )
}
