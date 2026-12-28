package com.xmgo.music.presentation.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 底部四 tab（myMusic 风格：图标胶囊 + 文字，选中态胶囊高亮）。 */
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

/** 导航条容器最小高度（对齐 myMusic 的 NavBarHeight）。 */
private val NavBarHeight = 64.dp

/** 胶囊里每一项的固定宽度：4 项约 304dp。 */
private val PillItemWidth = 72.dp

private val PillPadding = 8.dp

/** 没歌在播时，浮动导航条离屏幕底边（手势条上沿）和左右边的距离。 */
private val FloatingMargin = 16.dp

/**
 * 底部导航。
 *
 * 对齐 myMusic 的 PhoneBottomBar：
 * - **没歌在播**：悬浮胶囊 —— 全圆角、Level 2 阴影（3dp）、surfaceContainer 88%、
 *   浅色主题再加一圈 1dp outlineVariant 40% 描边（压在白列表上也看得出是浮着的），
 *   离底边与左右各 16dp，整条居中。
 * - **有歌在播**：贴底 ShortNavigationBar（容器透明，由上层做磨砂）。
 *
 * 两态都用 M3 Expressive 的 [ShortNavigationBarItem]：24dp 图标放在 56×32 的指示器里、
 * 下面 12sp 字，选中是实心图标加 secondaryContainer 指示器，水波纹只铺在指示器上。
 */
@Composable
fun BottomTabBar(
    current: Screen?,
    onSelect: (Screen) -> Unit,
    docked: Boolean = false
) {
    if (docked) {
        ShortNavigationBar(
            containerColor = Color.Transparent,
            windowInsets = WindowInsets.navigationBars
        ) {
            TabItems.forEach { item ->
                TabItemContent(item, current == item.screen) { onSelect(item.screen) }
            }
        }
    } else {
        val container = MaterialTheme.colorScheme.surfaceContainer
        val shape = RoundedCornerShape(percent = 50)
        // 跟着外壳配色走，不看系统深浅色
        val light = MaterialTheme.colorScheme.surface.luminance() > 0.5f
        val outline = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = FloatingMargin)
                .padding(bottom = FloatingMargin),
            contentAlignment = Alignment.Center
        ) {
            Row(
                modifier = Modifier
                    .shadow(3.dp, shape)
                    .clip(shape)
                    .background(container.copy(alpha = 0.88f), shape)
                    .then(if (light) Modifier.border(1.dp, outline, shape) else Modifier)
                    .heightIn(min = NavBarHeight)
                    .padding(horizontal = PillPadding)
                    .selectableGroup(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TabItems.forEach { item ->
                    TabItemContent(item, current == item.screen) { onSelect(item.screen) }
                }
            }
        }
    }
}

/** 单个导航项：官方 ShortNavigationBarItem 负责指示器、水波纹与选中态。 */
@Composable
private fun TabItemContent(
    item: TabItem,
    selected: Boolean,
    onClick: () -> Unit
) {
    ShortNavigationBarItem(
        selected = selected,
        onClick = onClick,
        icon = {
            Icon(
                imageVector = item.icon,
                contentDescription = null,
                modifier = Modifier.size(24.dp)
            )
        },
        label = {
            Text(
                text = item.label,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        modifier = Modifier.width(PillItemWidth)
    )
}
