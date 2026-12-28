package com.xmgo.music.presentation.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.rememberDynamicColorScheme
import com.xmgo.music.data.datastore.rememberContrast
import com.xmgo.music.data.datastore.rememberPlayerPaletteStyle
import com.xmgo.music.playback.ArtworkSeed
import com.xmgo.music.utils.toPaletteStyle

/**
 * 播放页专用配色：**固定深色** + 更鲜明的彩度（默认 Vibrant）。
 *
 * 对齐 myMusic 的 `PlayerTheme`：浏览页用 TonalSpot（柔和），播放页用 Vibrant（鲜明），
 * 两者共用同一个种子色与对比度档位，只有风格和明暗不同。
 *
 * 种子色取当前播放封面的主导色（[ArtworkSeed]），取不到时回退到 App 主题的主色。
 */
@Composable
fun PlayerTheme(content: @Composable () -> Unit) {
    val playerStyle by rememberPlayerPaletteStyle()
    val contrast by rememberContrast()
    val artworkSeed by ArtworkSeed.seed.collectAsState()
    // 回退种子取 App 主题主色（PlayerTheme 嵌在 App 主题内，读到的是浏览页那套）
    val fallbackSeed = MaterialTheme.colorScheme.primary
    val seed: Color = artworkSeed ?: fallbackSeed

    val scheme = rememberDynamicColorScheme(
        seedColor = seed,
        isDark = true,
        isAmoled = false,
        style = playerStyle.toPaletteStyle(),
        contrastLevel = contrast.toDouble(),
        specVersion = ColorSpec.SpecVersion.SPEC_2025
    )

    MaterialTheme(colorScheme = scheme, content = content)
}
