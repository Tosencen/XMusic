package com.xmgo.music.presentation.screens.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xmgo.music.data.cache.CachedMusicStore
import com.xmgo.music.data.datastore.FavoritesStore
import com.xmgo.music.data.datastore.RecentStore
import com.xmgo.music.data.local.dao.RecentPlayDao
import com.xmgo.music.presentation.navigation.Screen
import com.xmgo.music.presentation.shared_components.MiniPlayerBottomReserve
import com.xmgo.music.presentation.shared_components.SongRowSegmentGap
import com.xmgo.music.presentation.shared_components.songRowSegmentShape
import org.koin.compose.getKoin

/** 「我的」：音乐库总入口（喜欢 / 最近 / 缓存卡片 + 分段列表），对齐 myMusic 的信息密度。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    onNavigate: (Screen) -> Unit
) {
    val favoritesStore: FavoritesStore = getKoin().get()
    val recentStore: RecentStore = getKoin().get()
    val recentPlayDao: RecentPlayDao = getKoin().get()
    val cachedMusicStore: CachedMusicStore = getKoin().get()
    val playlistRepository: com.xmgo.music.data.playlists.PlaylistRepository = getKoin().get()

    val favorites by favoritesStore.favorites.collectAsState(initial = emptyList())
    val onlineRecents by recentStore.recents.collectAsState(initial = emptyList())
    val cloudRecents by recentStore.cloudRecents.collectAsState(initial = emptyList())
    val localRecents by recentPlayDao.observeCount().collectAsState(initial = 0)
    val cached by cachedMusicStore.cached.collectAsState()
    val playlists by playlistRepository.observePlaylists().collectAsState(initial = emptyList())
    val recentCount = localRecents + onlineRecents.size + cloudRecents.size
    val playlistCount = playlists.size

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "我的",
                            style = MaterialTheme.typography.headlineLarge
                                .copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = "本机音乐库 · 未连接同步",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { onNavigate(Screen.CloudMusic) }) {
                        Icon(Icons.Rounded.Cloud, contentDescription = "网盘音乐")
                    }
                    IconButton(onClick = { onNavigate(Screen.Settings) }) {
                        Icon(Icons.Rounded.Settings, contentDescription = "设置")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = 8.dp,
                bottom = MiniPlayerBottomReserve
            ),
            verticalArrangement = Arrangement.spacedBy(SongRowSegmentGap)
        ) {
            item {
                // 2×2 彩色卡片矩阵（对齐 myMusic「我的」页的 shape-by-type 卡片）
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        StatCard(
                            title = "最近播放",
                            subtitle = "今天 $recentCount 首",
                            gradient = listOf(
                                MaterialTheme.colorScheme.tertiaryContainer,
                                MaterialTheme.colorScheme.surfaceContainer
                            ),
                            modifier = Modifier.weight(1f),
                            onClick = { onNavigate(Screen.Recent) }
                        )
                        StatCard(
                            title = "云端音乐",
                            subtitle = "未连接",
                            gradient = listOf(
                                MaterialTheme.colorScheme.surfaceContainerHighest,
                                MaterialTheme.colorScheme.surfaceContainer
                            ),
                            modifier = Modifier.weight(1f),
                            onClick = { onNavigate(Screen.CloudMusic) }
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        StatCard(
                            title = "喜欢的歌",
                            subtitle = "首喜欢的歌",
                            value = favorites.size.toString(),
                            icon = Icons.Rounded.Favorite,
                            gradient = listOf(
                                MaterialTheme.colorScheme.primaryContainer,
                                MaterialTheme.colorScheme.surfaceContainer
                            ),
                            modifier = Modifier.weight(1f),
                            onClick = { onNavigate(Screen.Favorites) }
                        )
                        StatCard(
                            title = "下载",
                            subtitle = if (cached.isEmpty()) "还没有下载" else "已缓存 ${cached.size} 首",
                            tall = true,
                            gradient = listOf(
                                MaterialTheme.colorScheme.secondaryContainer,
                                MaterialTheme.colorScheme.surfaceContainer
                            ),
                            modifier = Modifier.weight(1f),
                            onClick = { onNavigate(Screen.CachedMusic) }
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
            }

            val rows = listOf(
                LibraryRow("本地音乐", "扫描手机里的音乐", Icons.Rounded.Folder) { onNavigate(Screen.Local) },
                LibraryRow("网盘音乐", "阿里云盘直连播放", Icons.Rounded.Cloud, trailing = "未连接") { onNavigate(Screen.CloudMusic) },
                LibraryRow("自建歌单", "混排本地、插件与网盘", Icons.Rounded.PlaylistAdd, trailing = "${playlistCount} 个") { onNavigate(Screen.Playlists) },
                LibraryRow("下载与缓存", "离线歌曲与分组", Icons.Rounded.Download, trailing = "${cached.size} 首") { onNavigate(Screen.CachedMusic) },
                LibraryRow("均衡器", "预设与频段增益", Icons.Rounded.Equalizer) { onNavigate(Screen.Equalizer) },
                LibraryRow("历史", "最近播放记录", Icons.Rounded.History, trailing = "$recentCount 首") { onNavigate(Screen.Recent) },
                LibraryRow("设置", "外观、插件与关于", Icons.Rounded.Settings) { onNavigate(Screen.Settings) }
            )
            items(rows.size) { index ->
                val row = rows[index]
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 64.dp)
                        .clip(songRowSegmentShape(index, rows.size))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .clickable(onClick = row.onClick)
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.secondaryContainer)
                    ) {
                        Icon(
                            imageVector = row.icon,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp),
                            tint = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = row.title,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = row.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (row.trailing != null) {
                        Text(
                            text = row.trailing,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}


/**
 * 「我的」页的统计卡：柔和渐变底 + 28dp 圆角。
 *
 * 两种形态对齐 myMusic：
 * - 紧凑卡（无 value / icon）：标题 + 副标，用于「最近播放」「云端音乐」。
 * - 主卡（有 value / icon）：标题 + 异形图标底 + 大数值 + 副标，用于「喜欢的歌」。
 *
 * 异形图标底用 Material3 Expressive 的 [MaterialShapes.Cookie9Sided]，
 * 与 myMusic 的 ShapeIcon 同源。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StatCard(
    title: String,
    subtitle: String,
    gradient: List<androidx.compose.ui.graphics.Color>,
    modifier: Modifier = Modifier,
    value: String? = null,
    icon: ImageVector? = null,
    tall: Boolean = false,
    onClick: () -> Unit
) {
    val onCard = MaterialTheme.colorScheme.onSurface
    Column(
        modifier = modifier
            .height(if (value != null || tall) 176.dp else 92.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(Brush.verticalGradient(gradient))
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = onCard,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (value != null) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (icon != null) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(MaterialShapes.Cookie9Sided.toShape())
                            .background(MaterialTheme.colorScheme.onSurface)
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
                Text(
                    text = value,
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                    color = onCard,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = onCard.copy(alpha = 0.75f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = onCard.copy(alpha = 0.8f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private data class LibraryRow(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val trailing: String? = null,
    val onClick: () -> Unit
)
