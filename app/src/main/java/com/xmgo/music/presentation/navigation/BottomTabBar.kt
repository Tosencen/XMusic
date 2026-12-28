package com.xmgo.music.presentation.navigation

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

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

/**
 * 底栏整体高度（卡片 60dp + 底部留白 6dp）。
 *
 * MiniPlayer 需要抬到这个高度之上，二者共用此常量，避免各处硬编码不一致。
 */
val BottomTabBarHeight = 66.dp

/** 单个 tab 卡片的固定高度。 */
private val TabCardHeight = 60.dp

/** 卡片之间的间距（XMSLEEP 独立小卡风格：卡间距 4~6dp）。 */
private val TabSpacing = 6.dp

/** 底栏左右边距。 */
private val TabHorizontalMargin = 12.dp

/** 图标徽章尺寸（XMSLEEP 条目徽章为 40dp 圆角方块；底栏纵向排布，缩到 36dp）。 */
private val BadgeSize = 36.dp

/** 徽章圆角。 */
private val BadgeCorner = 12.dp

/**
 * 底部导航（XMSLEEP 风格）。
 *
 * 与项目内其余 XMSLEEP 风格部件（设置条目卡、插件条目卡）保持同一套视觉语言：
 * - 每个 tab 是**独立的小圆角卡片**，互不拼接，卡间距 6dp；
 * - 卡片底色为 `surfaceVariant` 30%（未选中）/ `primaryContainer`（选中），**无阴影**；
 * - 卡内是「圆角方块图标徽章 + 文字」的竖排结构，
 *   徽章底为 `primary` 10%、图标为 `primary` 90%（选中时反色为 onPrimary）。
 *
 * 关键修复：**不再区分「有歌在播 / 无歌在播」两种形态**。
 * 旧实现里播放时切到 `ShortNavigationBar(containerColor = Color.Transparent)`，
 * 容器透明导致底栏没有背景，条目外观也和胶囊态不一致；现在两态共用同一套卡片，
 * 任何时候都有背景、样式不变。
 */
@Composable
fun BottomTabBar(
    current: Screen?,
    onSelect: (Screen) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            // 底衬：整条底栏铺一层不透明背景，卡片自身的半透明底色叠加在它上面，
            // 结果仍是实心——列表内容滚到底时不会从卡片「透」出来（老陈反馈的
            // 「播放音乐时底 tab 没有背景」就是这种透底）。
            .background(MaterialTheme.colorScheme.surface)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = TabHorizontalMargin)
            .padding(bottom = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(TabSpacing)
        ) {
            TabItems.forEach { item ->
                TabCard(
                    item = item,
                    selected = current == item.screen,
                    onClick = { onSelect(item.screen) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

/**
 * 单个 tab 卡片。
 *
 * 选中态用 `primaryContainer` 底 + 徽章反色实心 `primary`；
 * 未选中态用 `surfaceVariant` 30% 底 + 徽章 `primary` 10% 底。
 */
@Composable
private fun TabCard(
    item: TabItem,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        },
        label = "tabContainer"
    )
    val badgeColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
        },
        label = "tabBadge"
    )
    val iconTint by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onPrimary
        } else {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.9f)
        },
        label = "tabIcon"
    )
    val labelColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        label = "tabLabel"
    )
    val badgeSize by animateDpAsState(
        targetValue = if (selected) BadgeSize else BadgeSize - 2.dp,
        label = "tabBadgeSize"
    )

    val interactionSource = remember { MutableInteractionSource() }
    Column(
        modifier = modifier
            .height(TabCardHeight)
            .clip(RoundedCornerShape(20.dp))
            .background(containerColor)
            .selectable(
                selected = selected,
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                role = Role.Tab,
                onClick = onClick
            )
            .padding(vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(badgeSize)
                .clip(RoundedCornerShape(BadgeCorner))
                .background(badgeColor),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = item.icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(22.dp)
            )
        }
        Text(
            text = item.label,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            color = labelColor,
            modifier = Modifier.padding(top = 2.dp)
        )
    }
}
