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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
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
import com.xmgo.music.presentation.shared_components.SongRowSegmentGap
import org.koin.compose.getKoin

/** 歌单页（第二个 tab）：在线歌单浏览 —— 分组横向货架 + 推荐歌单两列网格。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnlinePlaylistsScreen(
    onOpenPlaylist: (sourceId: String, playlist: OnlinePlaylist) -> Unit
) {
    val pluginManager: PluginManager = getKoin().get()
    val plugins by pluginManager.pluginsFlow.collectAsState()
    val primary = plugins.firstOrNull { pluginManager.hasCapability(it.id, "home") }
        ?: plugins.firstOrNull()

    var content by remember { mutableStateOf<HomeContent?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(primary?.id) {
        if (primary == null) {
            loading = false
            return@LaunchedEffect
        }
        loading = true
        error = null
        runCatching { pluginManager.providerFor(primary.id).home(limit = 24) }
            .onSuccess { content = it }
            .onFailure { error = it.message ?: it.toString() }
        loading = false
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "歌单",
                            style = MaterialTheme.typography.displaySmall
                                .copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = primary?.let { "${it.name} · 推荐与分类" } ?: "未安装音源插件",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            )
        }
    ) { padding ->
        val data = content
        when {
            loading && data == null -> Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) { Text("加载中…", color = MaterialTheme.colorScheme.onSurfaceVariant) }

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
