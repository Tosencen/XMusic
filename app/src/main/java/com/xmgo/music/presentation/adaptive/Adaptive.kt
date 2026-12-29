package com.xmgo.music.presentation.adaptive

import android.app.Activity
import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** 设备形态：平板宽屏、折叠屏书本姿态、电视。 */
data class AdaptiveLayout(
    val widthDp: Int,
    /** 宽度 >= 840dp（平板/横屏大屏），使用双栏布局。 */
    val isWide: Boolean,
    /** 折叠屏半折成书本姿态（竖向折痕 + HALF_OPENED）。 */
    val isBookPosture: Boolean,
    /** 电视（UiModeManager 报 TV）。 */
    val isTv: Boolean
)

@Composable
fun rememberAdaptiveLayout(): AdaptiveLayout {
    val configuration = LocalConfiguration.current
    val context = LocalContext.current
    val widthDp = configuration.screenWidthDp

    var bookPosture by remember { mutableStateOf(false) }
    LaunchedEffect(context) {
        val activity = context.findActivity() ?: return@LaunchedEffect
        runCatching {
            WindowInfoTracker.getOrCreate(context)
                .windowLayoutInfo(activity)
                .map { info ->
                    info.displayFeatures.any { feature ->
                        feature is FoldingFeature &&
                            feature.state == FoldingFeature.State.HALF_OPENED &&
                            feature.orientation == FoldingFeature.Orientation.VERTICAL
                    }
                }
                .distinctUntilChanged()
                .collect { bookPosture = it }
        }
    }

    val isTv = remember(context) {
        runCatching {
            (context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager)
                ?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
        }.getOrDefault(false)
    }

    return AdaptiveLayout(
        widthDp = widthDp,
        isWide = widthDp >= 840,
        isBookPosture = bookPosture,
        isTv = isTv
    )
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is android.content.ContextWrapper -> baseContext.findActivity()
    else -> null
}
