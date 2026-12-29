package com.xmgo.music.presentation.shared_components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.dp

/**
 * 骨架屏流光进度（0→1 线性循环，1400ms），对齐 myMusic 的 `SkeletonRows` 共享流光。
 * 返回值在绘制阶段读取：逐帧只失效绘制，不触发骨架屏所在页面重组。
 */
@Composable
fun rememberSkeletonPulse(): State<Float> {
    val transition = rememberInfiniteTransition(label = "skeletonShimmer")
    return transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400),
            repeatMode = RepeatMode.Restart
        ),
        label = "skeletonShimmerProgress"
    )
}

/**
 * 骨架占位块：低对比度流光扫过（对齐 myMusic 的 `Skeleton`）。
 * 用法：[alpha] 传 [rememberSkeletonPulse] 的返回值，整屏占位块共享一条流光。
 */
@Composable
fun SkeletonBlock(
    alpha: State<Float>,
    modifier: Modifier = Modifier,
    shape: CornerBasedShape = RoundedCornerShape(8.dp)
) {
    val base = MaterialTheme.colorScheme.surfaceContainerHigh
    val shine = MaterialTheme.colorScheme.surfaceContainerHighest
    Box(
        modifier = modifier
            .clip(shape)
            .background(base)
            .drawWithCache {
                // 渐变只与颜色、波段宽度有关；缓存一次，逐帧只做平移，不重建 Brush
                val band = (size.width * 0.55f).coerceAtLeast(1f)
                val brush = Brush.horizontalGradient(
                    0f to base,
                    0.5f to shine,
                    1f to base,
                    startX = 0f,
                    endX = band
                )
                onDrawBehind {
                    withTransform({
                        translate(-band + alpha.value * (size.width + band), 0f)
                    }) {
                        drawRect(brush, size = Size(band, size.height))
                    }
                }
            }
    )
}
