package com.xmgo.music.presentation.screens.playlists

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xmgo.music.data.cache.CachedMusicStore
import com.xmgo.music.data.playlists.PlaylistRepository
import com.xmgo.music.data.playlists.ResolvedPlaylistEntry
import com.xmgo.music.playback.PlayerController
import com.xmgo.music.playback.playEntriesStaged
import com.xmgo.music.plugin.PluginManager
import com.xmgo.music.presentation.shared_components.MiniPlayerBottomReserve
import com.xmgo.music.presentation.shared_components.SongActionsMenu
import com.xmgo.music.presentation.shared_components.SongRow
import com.xmgo.music.presentation.shared_components.SongRowSegmentGap
import com.xmgo.music.presentation.shared_components.anchorOf
import com.xmgo.music.presentation.shared_components.formatDuration
import kotlinx.coroutines.launch
import org.koin.compose.getKoin

/** 自建歌单详情：锚点列表离线可读，点击按来源实时解析起播。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistDetailScreen(
    playlistId: String,
    onNavigateUp: () -> Unit,
    onDeleted: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repository: PlaylistRepository = getKoin().get()
    val playerController: PlayerController = getKoin().get()
    val pluginManager: PluginManager = getKoin().get()
    val cachedMusicStore: CachedMusicStore = getKoin().get()

    val playlists by repository.observePlaylists().collectAsState(initial = emptyList())
    val playlist = playlists.firstOrNull { it.id == playlistId }
    val songs by repository.observeSongs(playlistId).collectAsState(initial = emptyList())
    val playerState by playerController.ui.collectAsState()

    var resolved by remember { mutableStateOf<List<ResolvedPlaylistEntry>>(emptyList()) }
    var resolving by remember { mutableStateOf(false) }
    var actionsMediaId by remember { mutableStateOf<String?>(null) }
    var showPlaylistMenu by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf(false) }
    var renameInput by remember { mutableStateOf("") }

    LaunchedEffect(playlistId, songs) {
        resolved = repository.resolve(playlistId)
    }

    fun playAt(index: Int) {
        val target = resolved.getOrNull(index) ?: return
        val entry = target.entry
        if (entry == null) {
            Toast.makeText(context, target.unavailableReason ?: "该曲目来源不可用", Toast.LENGTH_SHORT).show()
            return
        }
        val playable = resolved.mapNotNull { it.entry }
        val playableIndex = playable.indexOfFirst { it.mediaId == entry.mediaId }
        if (playableIndex < 0) return
        scope.launch {
            resolving = true
            val ok = playEntriesStaged(
                entries = playable,
                index = playableIndex,
                pluginManager = pluginManager,
                playerController = playerController,
                cache = cachedMusicStore,
                onStarted = { resolving = false }
            )
            resolving = false
            if (!ok) {
                Toast.makeText(context, "解析播放地址失败", Toast.LENGTH_SHORT).show()
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("歌单") },
                navigationIcon = {
                    IconButton(onClick = onNavigateUp) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "返回"
                        )
                    }
                },
                actions = {
                    Box {
                        IconButton(onClick = { showPlaylistMenu = true }) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "歌单操作"
                            )
                        }
                        if (showPlaylistMenu) {
                            DropdownMenu(
                                expanded = true,
                                onDismissRequest = { showPlaylistMenu = false },
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                DropdownMenuItem(
                                    text = { Text("重命名") },
                                    leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                                    onClick = {
                                        showPlaylistMenu = false
                                        renameInput = playlist?.name.orEmpty()
                                        showRename = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("删除歌单") },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Rounded.DeleteOutline,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    },
                                    onClick = {
                                        showPlaylistMenu = false
                                        scope.launch { repository.delete(playlistId) }
                                        onDeleted()
                                    }
                                )
                            }
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (resolving) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Text(
                    text = playlist?.name ?: "自建歌单",
                    style = MaterialTheme.typography.headlineMedium
                        .copy(fontWeight = FontWeight.Bold),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${resolved.size} 首 · 可混排本地 / 插件 / 网盘",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
                if (resolved.isNotEmpty()) {
                    Spacer(Modifier.height(16.dp))
                    FilledTonalButton(onClick = { playAt(0) }) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                        Text("播放全部", modifier = Modifier.padding(start = 6.dp))
                    }
                }
            }

            if (resolved.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = MiniPlayerBottomReserve),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Rounded.PlaylistAdd,
                            contentDescription = null,
                            modifier = Modifier.size(56.dp),
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                        )
                        Text(
                            text = "歌单还是空的",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(top = 12.dp)
                        )
                        Text(
                            text = "在任意歌曲的三点菜单里选「添加到歌单」",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 12.dp,
                        end = 12.dp,
                        bottom = MiniPlayerBottomReserve
                    ),
                    verticalArrangement = Arrangement.spacedBy(SongRowSegmentGap)
                ) {
                    itemsIndexed(resolved, key = { _, it -> it.anchor.mediaId }) { index, item ->
                        val anchor = item.entry?.let(::anchorOf)
                        val subtitle = buildList {
                            if (item.anchor.artist.isNotBlank()) add(item.anchor.artist)
                            if (item.anchor.album != null) add(item.anchor.album)
                            if (item.entry == null) add(item.unavailableReason ?: "来源不可用")
                        }.joinToString(" · ")
                        val row: @Composable () -> Unit = {
                            SongRow(
                                title = item.anchor.title,
                                artworkUrl = item.anchor.artworkUri,
                                subtitle = subtitle,
                                useDefaultCover = item.anchor.kind == com.xmgo.music.data.local.entity.PlaylistSongEntity.KIND_LOCAL,
                                isCurrent = playerState.current?.mediaId == item.anchor.mediaId,
                                isPlaying = playerState.isPlaying &&
                                    playerState.current?.mediaId == item.anchor.mediaId,
                                index = index,
                                count = resolved.size,
                                dimmed = item.entry == null,
                                onMoreClick = { actionsMediaId = item.anchor.mediaId },
                                onClick = { playAt(index) }
                            )
                        }
                        SongActionsMenu(
                            anchor = anchor,
                            expanded = actionsMediaId == item.anchor.mediaId,
                            onDismiss = { actionsMediaId = null },
                            inPlaylistId = playlistId,
                            onRemovedFromPlaylist = { actionsMediaId = null },
                            content = row
                        )
                    }
                }
            }
        }
    }

    if (showRename) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showRename = false },
            title = { Text("重命名歌单") },
            text = {
                androidx.compose.material3.OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    label = { Text("歌单名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    val name = renameInput.trim()
                    if (name.isNotBlank()) {
                        scope.launch { repository.rename(playlistId, name) }
                    }
                    showRename = false
                }) { Text("保存") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { showRename = false }) {
                    Text("取消")
                }
            }
        )
    }
}
