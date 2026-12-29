package com.xmgo.music.presentation.screens.online

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.xmgo.music.plugin.PluginManager
import com.xmgo.music.plugin.model.HomeContent
import com.xmgo.music.plugin.model.OnlinePlaylist
import com.xmgo.music.presentation.shared_components.EmptyState
import com.xmgo.music.presentation.shared_components.MiniPlayerBottomReserve
import com.xmgo.music.presentation.shared_components.ProviderChipsRow
import com.xmgo.music.presentation.shared_components.SongRowSegmentGap
import org.koin.compose.getKoin
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.TextButton
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import com.xmgo.music.presentation.shared_components.AppLoading

/** 歌单页（第二个 tab）：在线歌单浏览 —— 分组横向货架 + 推荐歌单两列网格。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnlinePlaylistsScreen(
    onOpenPlaylist: (sourceId: String, playlist: OnlinePlaylist) -> Unit
) {
    val pluginManager: PluginManager = getKoin().get()
    val plugins by pluginManager.pluginsFlow.collectAsState()
    // 可切换的音源：只有带 home 能力的插件能拉歌单
    val selectable = plugins.filter { pluginManager.hasCapability(it.id, "home") }
    var selectedSourceId by remember { mutableStateOf<String?>(null) }
    val primary = selectable.firstOrNull { it.id == selectedSourceId } ?: selectable.firstOrNull()

    var content by remember { mutableStateOf<HomeContent?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    // 「换一批」：递增即重新拉一次 home 内容
    var refreshCount by remember { mutableStateOf(0) }

    LaunchedEffect(primary?.id, refreshCount) {
        if (primary == null) {
            loading = false
            return@LaunchedEffect
        }
        loading = true
        error = null
        runCatching { pluginManager.providerFor(primary.id).home(limit = 24) }
            .onSuccess { fetched ->
                // 「换一批」：插件通常返回同一份推荐，本地再轮流换头并打散，保证每次点击有变化
                fun <T> List<T>.rotate(by: Int): List<T> =
                    if (isEmpty()) this else drop(by % size) + take(by % size)
                content = if (refreshCount == 0) fetched else fetched.copy(
                    playlists = fetched.playlists.shuffled().rotate(refreshCount),
                    sections = fetched.sections.map { section ->
                        section.copy(playlists = section.playlists.shuffled().rotate(refreshCount))
                    }
                )
            }
            .onFailure { error = it.message ?: it.toString() }
        loading = false
    }

    val topBarScrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(topBarScrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            LargeFlexibleTopAppBar(
                title = {
                    Text(
                        text = "歌单",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                subtitle = {
                    Text(
                        text = primary?.let { "${it.name} · 推荐与分类" } ?: "未安装音源插件",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer
                ),
                scrollBehavior = topBarScrollBehavior
            )
        }
    ) { padding ->
        val data = content
        when {
            loading && data == null -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) { AppLoading(contained = true) }

            data == null -> EmptyState(
                icon = Icons.Rounded.QueueMusic,
                title = error?.let { "加载失败：$it" } ?: "暂无歌单内容",
                hint = "在 设置 → 插件管理 安装音源插件后，这里会显示在线歌单",
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            )

            else -> LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(
                    start = 12.dp,
                    end = 12.dp,
                    bottom = MiniPlayerBottomReserve
                ),
                verticalArrangement = Arrangement.spacedBy(SongRowSegmentGap)
            ) {
                // 音源切换 chips（对齐 myMusic 歌单页的音源行）
                item(key = "chips") {
                    ProviderChipsRow(
                        plugins = selectable,
                        selectedId = primary?.id,
                        onSelect = { id -> selectedSourceId = id }
                    )
                }

                // 「随便听听」大卡：随机打开一张推荐歌单（对齐 myMusic 的随机播放入口）
                if (data.playlists.isNotEmpty()) {
                    item(key = "shuffle") {
                        val random = remember(data.playlists) { data.playlists.random() }
                        ShuffleBannerCard(
                            title = "随便听听",
                            subtitle = "随机来一张「${random.name}」",
                            onClick = { primary?.let { onOpenPlaylist(it.id, random) } }
                        )
                    }
                }

                // 「编辑推荐」全宽大图卡 + 换一批
                if (data.playlists.isNotEmpty()) {
                    item(key = "featured_hdr") {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 4.dp, top = 16.dp, bottom = 8.dp)
                        ) {
                            Text(
                                text = "编辑推荐",
                                style = MaterialTheme.typography.titleMedium
                                    .copy(fontWeight = FontWeight.Bold),
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { refreshCount++ }) {
                                Text("换一批", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                    item(key = "featured") {
                        FeaturedPlaylistCard(data.playlists.first()) {
                            primary?.let { onOpenPlaylist(it.id, data.playlists.first()) }
                        }
                    }
                }

                data.sections.forEach { section ->
                    item(key = "hdr_${section.title}") {
                        Text(
                            text = section.title,
                            style = MaterialTheme.typography.titleMedium
                                .copy(fontWeight = FontWeight.Bold),
                            modifier = Modifier.padding(start = 4.dp, top = 16.dp, bottom = 8.dp)
                        )
                    }
                    item(key = "row_${section.title}") {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(section.playlists, key = { it.id }) { playlist ->
                                PlaylistGridCard(playlist) {
                                    primary?.let { onOpenPlaylist(it.id, playlist) }
                                }
                            }
                        }
                    }
                }

                if (data.playlists.isNotEmpty()) {
                    item(key = "hdr_推荐歌单") {
                        Text(
                            text = "推荐歌单",
                            style = MaterialTheme.typography.titleMedium
                                .copy(fontWeight = FontWeight.Bold),
                            modifier = Modifier.padding(start = 4.dp, top = 16.dp, bottom = 8.dp)
                        )
                    }
                    items(
                        data.playlists.chunked(2),
                        key = { chunk -> chunk.first().id }
                    ) { chunk ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            chunk.forEach { playlist ->
                                Box(modifier = Modifier.weight(1f)) {
                                    PlaylistGridCard(playlist) {
                                        primary?.let { onOpenPlaylist(it.id, playlist) }
                                    }
                                }
                            }
                            if (chunk.size == 1) Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

/**
 * 「随便听听」大卡：柔和渐变底 + 28dp 圆角 + 圆形图标底 + 右侧圆形播放键。
 *
 * 对齐 myMusic 歌单页的「随便听听」入口卡。
 */
@Composable
private fun ShuffleBannerCard(
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(
                Brush.horizontalGradient(
                    listOf(
                        MaterialTheme.colorScheme.primaryContainer,
                        MaterialTheme.colorScheme.secondaryContainer
                    )
                )
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 16.dp)
    ) {
        val contentColor = MaterialTheme.colorScheme.onPrimaryContainer
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(contentColor.copy(alpha = 0.12f))
        ) {
            Icon(
                imageVector = Icons.Rounded.Headphones,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
                tint = contentColor
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = contentColor
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = contentColor.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(10.dp))
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(contentColor)
        ) {
            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = "随便听听",
                modifier = Modifier.size(24.dp),
                tint = MaterialTheme.colorScheme.primaryContainer
            )
        }
    }
}

/**
 * 全宽大图歌单卡：封面铺满 + 底部渐变遮罩 + 歌单名 + 副标。
 *
 * 对齐 myMusic 歌单页的「编辑推荐」大图卡（28dp 圆角）。
 */
@Composable
private fun FeaturedPlaylistCard(playlist: OnlinePlaylist, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(196.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
    ) {
        if (playlist.artworkUrl != null) {
            AsyncImage(
                model = playlist.artworkUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        // 底部渐变遮罩，保证文字可读
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.45f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.72f)
                    )
                )
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(16.dp)
        ) {
            Text(
                text = playlist.name,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = playlist.description.ifBlank {
                    listOfNotNull(
                        playlist.ownerName,
                        playlist.trackCount.takeIf { it > 0 }?.let { "$it 首" },
                        playlist.playCount.takeIf { it > 0 }?.let { "$it 次播放" }
                    ).joinToString(" · ").ifBlank { "推荐歌单" }
                },
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PlaylistGridCard(playlist: OnlinePlaylist, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            if (playlist.artworkUrl != null) {
                AsyncImage(
                    model = playlist.artworkUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.QueueMusic,
                    contentDescription = null,
                    modifier = Modifier
                        .size(44.dp)
                        .align(Alignment.Center),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = playlist.name,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = playlist.description.ifBlank {
                playlist.ownerName ?: listOfNotNull(
                    playlist.trackCount.takeIf { it > 0 }?.let { "$it 首" },
                    playlist.playCount.takeIf { it > 0 }?.let { "$it 次播放" }
                ).joinToString(" · ").ifBlank { "歌单" }
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
