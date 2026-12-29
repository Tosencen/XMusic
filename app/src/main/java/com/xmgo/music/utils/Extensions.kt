package com.xmgo.music.utils

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import com.materialkolor.PaletteStyle

val Context.appVersion: String
    get() = try {
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            packageManager.getPackageInfo(packageName, 0)
        }
        info.versionName ?: ""
    } catch (e: PackageManager.NameNotFoundException) {
        ""
    }

val Context.appVersionCode: Long
    get() = try {
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            packageManager.getPackageInfo(packageName, 0)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
    } catch (e: PackageManager.NameNotFoundException) {
        0L
    }

@Composable
fun anyDarkColorScheme(): ColorScheme {
    // 动态取色每次调用都会查询系统并生成整套 ColorScheme，remember 避免重组频繁重建
    val context = LocalContext.current
    return remember(context) { context.systemDarkColorScheme() }
}

fun Context.systemLightColorScheme(): ColorScheme =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        dynamicLightColorScheme(this)
    } else {
        lightColorScheme()
    }

fun Context.systemDarkColorScheme(): ColorScheme =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        dynamicDarkColorScheme(this)
    } else {
        darkColorScheme()
    }

fun String.toPaletteStyle(): PaletteStyle = when (this) {
    // 莫奈：跟随当前封面取色。风格用 TonalSpot（柔和）而不是 Fidelity（保真）——
    // Fidelity 会把种子色的高饱和度原样带进 container 色，浅色主题下 primaryContainer
    // 会变成刺眼的深红。myMusic 默认也是 TonalSpot。
    XmgoPaletteStyle.MONET -> PaletteStyle.TonalSpot
    XmgoPaletteStyle.EXPRESSIVE -> PaletteStyle.Expressive
    XmgoPaletteStyle.FIDELITY -> PaletteStyle.Fidelity
    XmgoPaletteStyle.TONAL_SPOT -> PaletteStyle.TonalSpot
    XmgoPaletteStyle.NEUTRAL -> PaletteStyle.Neutral
    XmgoPaletteStyle.VIBRANT -> PaletteStyle.Vibrant
    XmgoPaletteStyle.MONOCHROME -> PaletteStyle.Monochrome
    XmgoPaletteStyle.FRUIT_SALAD -> PaletteStyle.FruitSalad
    else -> throw IllegalArgumentException("Not a valid palette: $this")
}

/**
 * 页面切换统一配方（对齐 XMSLEEP 的 NavHost 转场）：
 * 新页从 0.94 倍「从小放大 + 淡入」出现，旧页缩小到 0.94 倍淡出，220ms FastOutSlowInEasing。
 * 不带左右方向，主页 tab 切换与进入/返回次级页面共用同一份动画。
 */
private const val NAV_SCALE = 0.94f
private val navScaleTween = tween<Float>(durationMillis = 220, easing = FastOutSlowInEasing)

private val navScaleEnter = scaleIn(initialScale = NAV_SCALE, animationSpec = navScaleTween) +
    fadeIn(navScaleTween)

private val navScaleExit = scaleOut(targetScale = NAV_SCALE, animationSpec = navScaleTween) +
    fadeOut(navScaleTween)

val navPushTransform = ContentTransform(
    targetContentEnter = navScaleEnter,
    initialContentExit = navScaleExit
)

val navPopTransform = ContentTransform(
    targetContentEnter = navScaleEnter,
    initialContentExit = navScaleExit
)

val navPredictivePopTransform: (Int) -> ContentTransform = { _ -> navPopTransform }

fun NavBackStack<NavKey>.navigateBack() {
    if (size == 1) return
    removeLastOrNull()
}
