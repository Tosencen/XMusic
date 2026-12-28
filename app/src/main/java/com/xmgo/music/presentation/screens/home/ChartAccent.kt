package com.xmgo.music.presentation.screens.home

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import kotlin.math.abs

/**
 * 榜单配色：按榜单 id 生成一组**稳定且互相不同**的渐变色。
 *
 * 为什么不直接用平台官方榜单封面？
 * QQ 音乐的榜单封面（`pic_h5`）官方就是「黑底白字」的艺术字图（如「巅峰榜·内地」），
 * 一屏十几张卡放下来大半是深灰色，看着像没背景色。
 * 参考项目 myMusic 的做法是给每个榜单一个自己的颜色 —— 这里照做：
 * 以主题主色的色相为基准，按 id 哈希做偏移，得到同色系但可区分的渐变。
 *
 * 色相偏移限制在 ±90° 内，保证整体仍与主题协调；再叠加轻微的饱和度/明度差异，
 * 让相邻两张卡也能一眼分开。哈希取自 id，**同一榜单每次进入颜色一致**（不会重排变色）。
 */
@Composable
fun chartAccentColors(chartId: String): Pair<Color, Color> {
    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    return remember(chartId, primary, tertiary) {
        computeChartAccentColors(chartId, primary, tertiary)
    }
}

private fun computeChartAccentColors(
    chartId: String,
    primary: Color,
    tertiary: Color
): Pair<Color, Color> {
    // FNV-1a：短 id 也能稳定散列，且分布均匀
    var hash = -2128831035L // 2166136261 的有符号表示
    for (ch in chartId) {
        hash = (hash xor ch.code.toLong()) * 16777619L
    }
    val h = hash and 0xFFFFFFFFL
    val bucket = h % 7L                    // 0..6
    val fine = ((h shr 8) % 100L) / 100f    // 0..1 的小数扰动

    val ph = rgbToHue(primary)
    val ps = rgbToSaturation(primary)
    val pl = rgbToLightness(primary)
    val th = rgbToHue(tertiary)
    val ts = rgbToSaturation(tertiary)
    val tl = rgbToLightness(tertiary)

    // 起点色：从主色出发，在 ±90° 内按桶偏移
    val startHue = wrapHue(ph + (bucket - 3) * 26f + (fine - 0.5f) * 10f)
    val startSat = (ps * (0.86f + (bucket % 3) * 0.08f)).coerceIn(0.15f, 0.85f)
    val startLight = (pl * (0.92f + (bucket % 4) * 0.05f)).coerceIn(0.22f, 0.72f)

    // 终点色：向 tertiary 靠拢一点，形成同色系渐变
    val endHue = wrapHue(startHue + 18f + (th - ph) * 0.25f)
    val endSat = (ts * (0.9f + (bucket % 2) * 0.06f)).coerceIn(0.15f, 0.85f)
    val endLight = (tl * (0.9f + (bucket % 3) * 0.05f)).coerceIn(0.18f, 0.62f)

    return hslToColor(startHue, startSat, startLight) to
        hslToColor(endHue, endSat, endLight)
}

/** 色相环绕到 [0, 360)。 */
private fun wrapHue(h: Float): Float {
    val m = h % 360f
    return if (m < 0f) m + 360f else m
}

private fun rgbToHue(c: Color): Float {
    val r = c.red
    val g = c.green
    val b = c.blue
    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    val delta = max - min
    if (delta == 0f) return 0f
    return when (max) {
        r -> 60f * (((g - b) / delta) % 6f)
        g -> 60f * (((b - r) / delta) + 2f)
        else -> 60f * (((r - g) / delta) + 4f)
    }
}

private fun rgbToSaturation(c: Color): Float {
    val max = maxOf(c.red, c.green, c.blue)
    val min = minOf(c.red, c.green, c.blue)
    if (max == 0f) return 0f
    return (max - min) / max
}

private fun rgbToLightness(c: Color): Float = (maxOf(c.red, c.green, c.blue) + minOf(c.red, c.green, c.blue)) / 2f

/** HSL → Color（sRGB）。 */
private fun hslToColor(h: Float, s: Float, l: Float): Color {
    val c = (1f - abs(2f * l - 1f)) * s
    val hp = h / 60f
    val x = c * (1f - abs(hp % 2f - 1f))
    val (r1, g1, b1) = when (hp.toInt()) {
        0 -> Triple(c, x, 0f)
        1 -> Triple(x, c, 0f)
        2 -> Triple(0f, c, x)
        3 -> Triple(0f, x, c)
        4 -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    val m = l - c / 2f
    return Color(
        red = (r1 + m).coerceIn(0f, 1f),
        green = (g1 + m).coerceIn(0f, 1f),
        blue = (b1 + m).coerceIn(0f, 1f),
        alpha = 1f
    )
}
