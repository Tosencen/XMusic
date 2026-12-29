package com.xmgo.music.presentation.screens.home

import android.content.Context
import android.graphics.Color as AndroidColor
import android.util.LruCache
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.materialkolor.ktx.themeColorOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 榜单封面取色：对齐 myMusic 的 `CoverSeedRepository`。
 *
 * 从榜单封面图请求一张 128px 软件位图，用 MaterialKolor 的 `themeColorOrNull()`
 * 提取主导色作为 seed，LruCache(64) 按封面地址缓存。
 */
private object ChartCoverSeedRepository {
    private val cache = LruCache<String, Int>(64)

    fun cached(url: String): Int? = if (url.isBlank()) null else cache.get(url)

    suspend fun seedFor(context: Context, url: String): Int? {
        if (url.isBlank()) return null
        cache.get(url)?.let { return it }
        val request = ImageRequest.Builder(context)
            .data(url)
            .size(128)
            .allowHardware(false)
            .memoryCacheKey("$url#color")
            .build()
        val result = SingletonImageLoader.get(context).execute(request) as? SuccessResult ?: return null
        val seed = withContext(Dispatchers.Default) {
            runCatching {
                result.image.toBitmap().asImageBitmap().themeColorOrNull()?.toArgb()
            }.getOrNull()
        } ?: return null
        cache.put(url, seed)
        return seed
    }
}

/**
 * 每个榜单一套自己的同色系渐变（深→浅或浅→深，色相相近）。
 *
 * 色相优先取封面主导色；封面是无彩色（黑底艺术字/灰底）或取不到时，
 * 按榜单 key 稳定散列出一个色相，保证不同榜单卡片颜色互不相同。
 */
private fun buildChartGradient(seed: Color?, key: String, dark: Boolean): List<Color> {
    var hue: Float? = null
    if (seed != null) {
        val hsv = FloatArray(3)
        AndroidColor.colorToHSV(seed.toArgb(), hsv)
        // 只有饱和度够高才用封面色相；灰/黑/白封面会落回 key 散列
        if (hsv[1] >= 0.22f && hsv[2] >= 0.15f) hue = hsv[0]
    }
    if (hue == null) {
        hue = ((key.hashCode() and 0x7fffffff) % 360).toFloat()
    }
    fun h(offset: Int) = ((hue + offset) % 360f + 360f) % 360f
    return if (dark) {
        listOf(
            Color.hsl(h(0), 0.56f, 0.42f),
            Color.hsl(h(18), 0.50f, 0.30f),
            Color.hsl(h(-18), 0.46f, 0.22f)
        )
    } else {
        listOf(
            Color.hsl(h(0), 0.58f, 0.82f),
            Color.hsl(h(18), 0.50f, 0.74f),
            Color.hsl(h(-18), 0.46f, 0.64f)
        )
    }
}

/** 返回榜单卡片/详情页用的一组同色系渐变色（带平滑过渡）。 */
@Composable
fun rememberChartGradient(url: String?, key: String): List<Color> {
    val context = LocalContext.current
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    var seed by remember(url, key) { mutableStateOf<Color?>(null) }
    LaunchedEffect(url, key) {
        val cached = url?.let { ChartCoverSeedRepository.cached(it) }
        seed = cached?.let(::Color) ?: if (!url.isNullOrBlank()) {
            ChartCoverSeedRepository.seedFor(context, url)?.let(::Color)
        } else null
    }
    val target = remember(seed, key, dark) { buildChartGradient(seed, key, dark) }
    val c0 by animateColorAsState(target[0], tween(420), label = "chartC0")
    val c1 by animateColorAsState(target[1], tween(420), label = "chartC1")
    val c2 by animateColorAsState(target[2], tween(420), label = "chartC2")
    return listOf(c0, c1, c2)
}

/** 榜单 key：首页卡片与详情页用同一份，保证两处配色一致。 */
fun chartAccentKey(kind: String, id: String, name: String): String = "$kind:$id:$name"
