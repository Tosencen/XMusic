package com.xmgo.music.presentation.navigation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeChild

/** 底部四 tab。 */
val TabRootScreens: List<Screen> = listOf(
    Screen.Home,
    Screen.OnlinePlaylists,
    Screen.Search,
    Screen.Library
)

private data class TabItem(val screen: Screen, val label: String, val icon: ImageVector)

private val TabItems = listOf(
    TabItem(Screen.Home, "推荐", Icons.Rounded.TrendingUp),
    TabItem(Screen.OnlinePlaylists, "歌单", Icons.Rounded.QueueMusic),
    TabItem(Screen.Search, "搜索", Icons.Rounded.Search),
    TabItem(Screen.Library, "我的", Icons.Rounded.LibraryMusic)
)

/** tab 的稳定 id（与 TabItems 顺序一致，用于 AnimatedBottomNav 的选中态）。 */
private fun tabIdOf(screen: Screen?): Int = when (screen) {
    Screen.Home -> 0
    Screen.OnlinePlaylists -> 1
    Screen.Search -> 2
    Screen.Library -> 3
    else -> 0
}

/**
 * 底栏整体占用高度（悬浮胶囊形态：胶囊 80dp + 离底 32dp）。
 *
 * MiniPlayer 需要抬到这个高度之上，二者共用此常量，避免各处硬编码不一致。
 */
val BottomTabBarHeight = 112.dp

/**
 * 底部导航（XMSLEEP 风格：滑入式胶囊 + 悬浮毛玻璃）。
 *
 * 对齐 XMSLEEP 的 `AnimatedBottomNav`：
 * - **滑入式胶囊**：选中项展开为「图标 + 文字」，胶囊底（primaryContainer）
 *   跟随选中项平滑滑动；未选中项只留图标（文字透明度 0）。
 * - **悬浮毛玻璃容器**：Android 12+ 且非风险机型时用 Haze 毛玻璃
 *   （blurRadius 10dp + noise 0.16 + 0.5dp 渐变描边）；
 *   能力不足时降级为贴底实心 `surfaceContainerHigh`（顶部 28dp 圆角 + 10dp 阴影），
 *   两种形态各自成立，不会出现「一块实心色像坏掉」的效果。
 *
 * 关键修复：**不再区分「有歌在播 / 无歌在播」两种形态**。
 * 旧实现播放时切到 `ShortNavigationBar(containerColor = Color.Transparent)`，
 * 容器透明导致底栏没有背景、条目外观也与另一态不一致；
 * 现在任何时候都是同一套胶囊形态，永远有背景。
 *
 * @param hazeState 内容层的 Haze 采样源（由 Nav 层提供），毛玻璃模式下用于采样背后内容。
 */
@Composable
fun BottomTabBar(
    current: Screen?,
    onSelect: (Screen) -> Unit,
    hazeState: HazeState? = null
) {
    val blurEnabled = BlurCapability.isSupported && hazeState != null
    val navBarShape = if (blurEnabled) {
        RoundedCornerShape(40.dp)
    } else {
        RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    }
    val navBarBackgroundColor = MaterialTheme.colorScheme.surface

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (blurEnabled) {
                    Modifier
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(horizontal = 22.dp)
                        .padding(bottom = 32.dp)
                        .clip(RoundedCornerShape(40.dp))
                        .hazeChild(
                            state = hazeState!!
                        ) {
                            blurRadius = 10.dp
                            noiseFactor = 0.16f
                            backgroundColor = navBarBackgroundColor
                        }
                } else {
                    Modifier
                }
            ),
        color = if (blurEnabled) {
            Color.Transparent
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        shape = navBarShape,
        border = if (blurEnabled) {
            BorderStroke(
                width = 0.5.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.surfaceVariant,
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                    )
                )
            )
        } else {
            null
        },
        shadowElevation = if (blurEnabled) 0.dp else 10.dp
    ) {
        AnimatedBottomNav(
            items = remember {
                TabItems.mapIndexed { index, item ->
                    AnimatedNavItem(id = index, icon = item.icon, label = item.label)
                }
            },
            selectedId = remember(current) { tabIdOf(current) },
            onItemSelected = { id ->
                TabItems.getOrNull(id)?.let { onSelect(it.screen) }
            },
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (blurEnabled) {
                        Modifier
                    } else {
                        // 贴底形态：导航栏本体延伸到屏幕底部，内容避开系统导航条
                        Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                    }
                )
                .height(80.dp),
            selectedColor = MaterialTheme.colorScheme.onPrimaryContainer,
            unselectedColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
            pillColor = MaterialTheme.colorScheme.primaryContainer,
            textColor = MaterialTheme.colorScheme.onPrimaryContainer,
            iconSize = 20.dp,
            iconMargin = 4.dp,
            itemPadding = 16.dp,
            pillHeight = 48.dp,
            textSize = 10.sp,
            sideMargins = 16.dp,
            minSpacing = 4.dp,
            durationMillis = 220
        )
    }
}
