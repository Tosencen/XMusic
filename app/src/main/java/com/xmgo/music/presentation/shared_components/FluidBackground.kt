package com.xmgo.music.presentation.shared_components

import android.net.Uri
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.xmgo.music.data.datastore.rememberAppTheme
import com.xmgo.music.utils.XmgoTheme

/**
 * 播放页背景：有封面时铺满模糊封面 + 主题自适应压暗 scrim；
 * 无封面回退主题色纵向渐变（顶部主色 → 底部纯黑）。
 *
 * [lyricsMode] 对应参考项目歌词页更暗的 `BackdropScrim.PhoneLyrics`，
 * 满屏歌词可读；切歌单/歌词时逐项插值，不硬跳。
 */
@Composable
fun FluidBackground(
    artworkUri: Uri?,
    fallbackColors: List<Color>,
    lyricsMode: Boolean = false,
    modifier: Modifier = Modifier
) {
    val theme by rememberAppTheme()
    val systemDark = isSystemInDarkTheme()
    val appDark = remember(theme, systemDark) { XmgoTheme.isDark(theme, systemDark) }
    // 参考 myMusic `BackdropScrim.Phone` 的三段式（顶轻、46% 处中等、底重）：
    // 原来顶 0.40/0.55、半屏就 0.72/0.85、底压到纯黑，中段就把模糊封面压死，
    // 下半屏看起来是一整块纯黑，还放大了封面光晕硬边的对比。
    val scrimTop by animateFloatAsState(
        if (lyricsMode) 0.36f else if (appDark) 0.15f else 0.12f,
        label = "scrimTop"
    )
    val scrimMid by animateFloatAsState(
        if (lyricsMode) 0.46f else if (appDark) 0.40f else 0.34f,
        label = "scrimMid"
    )
    val scrimBottom by animateFloatAsState(
        if (lyricsMode) 0.89f else if (appDark) 0.88f else 0.85f,
        label = "scrimBottom"
    )

    Box(modifier = modifier.fillMaxSize()) {
        val top = fallbackColors.getOrElse(0) { Color(0xFF3D5A80) }.copy(alpha = 1f)
        val mid = fallbackColors.getOrElse(1) { top }.copy(alpha = 1f)
        if (artworkUri == null) {
            // 无封面：主题色纵向渐变兜底
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(top, mid, Color.Black),
                            startY = 0f,
                            endY = 2992f
                        )
                    )
            )
        } else {
            // 有封面：纯黑打底——模糊封面的羽化边缘会透出下层颜色，形成"多一层"的光晕
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
            )
            // 放大溢出：把 blur 的羽化边推出裁切区，消除边缘渐隐
            AsyncImage(
                model = artworkUri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = 1.25f
                        scaleY = 1.25f
                    }
                    .blur(48.dp)
            )
        }

        // 主题自适应压暗层
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0f to Color.Black.copy(alpha = scrimTop),
                            0.46f to Color.Black.copy(alpha = scrimMid),
                            1f to Color.Black.copy(alpha = scrimBottom),
                        )
                    )
                )
        )
    }
}
