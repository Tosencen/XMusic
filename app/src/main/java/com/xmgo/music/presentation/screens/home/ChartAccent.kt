package com.xmgo.music.presentation.screens.home

import android.content.Context
import android.util.LruCache
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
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
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.ktx.themeColorOrNull
import com.materialkolor.rememberDynamicColorScheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 榜单封面取色：对齐 myMusic 的 `CoverSeedRepository` + `rememberCoverTint`。
 *
 * 从榜单封面图请求一张 128px 软件位图，用 MaterialKolor 的 `themeColorOrNull()`
 * 提取主导色作为 seed，LruCache(64) 按封面地址缓存；再由 TonalSpot 动态配色生成
 * 与当前明暗一致的 `primaryContainer` 作为「更多榜单」卡片的背景色。
 *
 * 取色失败（黑底白字艺术字封面、无封面或网络失败）时回退到主题 `primaryContainer`，
 * 保证卡片始终有柔和的主题色底，不会出现一大片深灰。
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

/** 返回封面对应的容器背景色（带平滑过渡，绘制阶段读值避免配色变化时重组整页）。 */
@Composable
fun rememberChartCoverTint(url: String?): State<Color> {
    val context = LocalContext.current
    var seed by remember(url) { mutableStateOf(url?.let { ChartCoverSeedRepository.cached(it) }) }
    LaunchedEffect(url) {
        seed = if (url.isNullOrBlank()) null else ChartCoverSeedRepository.seedFor(context, url)
    }
    val fallback = MaterialTheme.colorScheme.primaryContainer
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val scheme = rememberDynamicColorScheme(
        seedColor = seed?.let(::Color) ?: fallback,
        isDark = dark,
        isAmoled = false,
        style = PaletteStyle.TonalSpot,
        contrastLevel = 0.0,
        specVersion = ColorSpec.SpecVersion.SPEC_2025
    )
    val target = if (seed != null) scheme.primaryContainer else fallback
    return animateColorAsState(target, tween(420), label = "chartCoverTint")
}
