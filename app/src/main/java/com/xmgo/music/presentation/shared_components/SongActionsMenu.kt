package com.xmgo.music.presentation.shared_components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.xmgo.music.data.cache.CachedMusicStore
import com.xmgo.music.data.datastore.FavoritesStore
import com.xmgo.music.data.local.entity.LocalSongEntity
import com.xmgo.music.data.playlists.PlaylistAnchor
import com.xmgo.music.data.playlists.PlaylistRepository
import com.xmgo.music.playback.AggregatedTrack
import com.xmgo.music.playback.CloudTrack
import com.xmgo.music.playback.PlayableEntry
import com.xmgo.music.playback.PlayerController
import com.xmgo.music.playback.SourceResolver
import com.xmgo.music.playback.toMediaItem
import com.xmgo.music.plugin.model.Song
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.compose.getKoin

/**
 * 歌曲行菜单弹窗：由行尾常驻的三点按钮（SongRow.onMoreClick）触发，保留长按触发。
 * 统一提供「下一首播放 / 添加到歌单 / 收藏 / 缓存 / 从此歌单移除」。
 * 缓存进行中时行底部叠加一条细进度条，列表页无需单独接入。
 *
 * 列表页维护 `var actionsAnchor by remember { mutableStateOf<PlaylistAnchor?>(null) }`，
 * 用本组件包住每一行并显示 `expanded = actionsAnchor?.mediaId == anchor.mediaId`。
 */
@Composable
fun SongActionsMenu(
    song: Song,
    expanded: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    SongActionsMenu(
        anchor = PlaylistAnchor.Plugin(song),
        expanded = expanded,
        onDismiss = onDismiss,
        modifier = modifier,
        content = content
    )
}

/** 任意来源（本地 / 插件 / 网盘）的统一三点菜单；anchor 为 null 时仅提供「从此歌单移除」。 */
@Composable
fun SongActionsMenu(
    anchor: PlaylistAnchor?,
    expanded: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    inPlaylistId: String? = null,
    onRemovedFromPlaylist: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val cachedMusicStore: CachedMusicStore = getKoin().get()
    val progress by cachedMusicStore.progress.collectAsState()
    val playlistRepository: PlaylistRepository = getKoin().get()
    val playerController: PlayerController = getKoin().get()
    var showAddSheet by remember { mutableStateOf(false) }
    var showSourceSheet by remember { mutableStateOf<List<Song>?>(null) }
    val cachePct = if (anchor is PlaylistAnchor.Plugin) {
        progress[anchor.mediaId]?.fraction
    } else null

    Box(modifier = modifier) {
        content()
        if (cachePct != null) {
            LinearProgressIndicator(
                progress = { if (cachePct >= 0f) cachePct else 0.5f },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(3.dp)
            )
        }
        if (expanded) {
            // 菜单锚到行尾（三点按钮一侧）：放在 TopEnd 对齐的 Box 里，
            // 弹出位置贴着右侧三点按钮，而不是行首。
            Box(modifier = Modifier.align(Alignment.TopEnd)) {
                SongActionsDropdown(
                    anchor = anchor,
                    onDismiss = onDismiss,
                    onAddToPlaylist = { showAddSheet = true },
                    onPickSource = { candidates -> showSourceSheet = candidates },
                    inPlaylistId = inPlaylistId,
                    onRemovedFromPlaylist = onRemovedFromPlaylist
                )
            }
        }
    }
    if (showAddSheet && anchor != null) {
        AddToPlaylistSheet(
            anchor = anchor,
            playlistRepository = playlistRepository,
            onDismiss = { showAddSheet = false }
        )
    }
    if (showSourceSheet != null) {
        SourcePickerSheet(
            track = AggregatedTrack(
                key = "sources",
                title = showSourceSheet!!.firstOrNull()?.name.orEmpty(),
                artist = showSourceSheet!!.firstOrNull()?.artists?.joinToString(" / ").orEmpty(),
                candidates = showSourceSheet!!
            ),
            sourceLabels = emptyMap(),
            onPick = { song ->
                showSourceSheet = null
                playerController.switchCurrentSource(song)
            },
            onDismiss = { showSourceSheet = null }
        )
    }
}

@Composable
private fun SongActionsDropdown(
    anchor: PlaylistAnchor?,
    onDismiss: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onPickSource: (List<Song>) -> Unit,
    inPlaylistId: String?,
    onRemovedFromPlaylist: (() -> Unit)?
) {
    val favoritesStore: FavoritesStore = getKoin().get()
    val cachedMusicStore: CachedMusicStore = getKoin().get()
    val playlistRepository: PlaylistRepository = getKoin().get()
    val playerController: PlayerController = getKoin().get()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val favorites by favoritesStore.favorites.collectAsState(initial = emptyList())
    val progress by cachedMusicStore.progress.collectAsState()

    val pluginSong = (anchor as? PlaylistAnchor.Plugin)?.song
    val mediaId = anchor?.mediaId.orEmpty()
    val isFavorite = pluginSong?.let { s ->
        favorites.any { it.sourceId == s.sourceId && it.rawId == s.rawId }
    } == true
    val isCached = pluginSong != null && cachedMusicStore.isCached(mediaId)
    val cacheProgress = if (pluginSong != null) progress[mediaId] else null
    val isCaching = cacheProgress != null

    DropdownMenu(
        expanded = true,
        onDismissRequest = onDismiss,
        modifier = Modifier.width(220.dp),
        offset = DpOffset(x = (-12).dp, y = 60.dp),
        shape = RoundedCornerShape(16.dp)
    ) {
        if (anchor != null) {
        DropdownMenuItem(
            text = { Text("下一首播放") },
            leadingIcon = { MenuIcon(Icons.Rounded.PlaylistPlay) },
            onClick = {
                when (anchor) {
                    is PlaylistAnchor.Local -> playerController.playNextItem(anchor.song.toMediaItem())
                    is PlaylistAnchor.Plugin -> playerController.playNext(anchor.song)
                    is PlaylistAnchor.Cloud -> playerController.playNextItem(anchor.track.toMediaItem())
                }
                showToast(context, "已添加到下一首播放")
                onDismiss()
            }
        )
        if (pluginSong != null) {
            DropdownMenuItem(
                text = { Text(if (isFavorite) "取消收藏" else "收藏") },
                leadingIcon = {
                    Icon(
                        imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = null,
                        tint = if (isFavorite) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurface
                    )
                },
                onClick = {
                    // NonCancellable：菜单关闭后 rememberCoroutineScope 会取消，
                    // 避免 DataStore 写入被中途取消
                    scope.launch {
                        withContext(NonCancellable) {
                            favoritesStore.setFavorite(pluginSong, !isFavorite)
                        }
                    }
                    onDismiss()
                }
            )
            DropdownMenuItem(
                text = {
                    Column {
                        Text(
                            text = when {
                                isCaching -> {
                                    val pct = cacheProgress.fraction
                                    if (pct >= 0f) "缓存中 ${"%.0f".format(pct * 100)}%"
                                    else "缓存中…"
                                }
                                isCached -> "已下载"
                                else -> "下载到本地"
                            }
                        )
                        if (isCaching) {
                            val pct = cacheProgress.fraction
                            LinearProgressIndicator(
                                progress = { if (pct >= 0f) pct else 0.5f },
                                modifier = Modifier
                                    .padding(top = 4.dp)
                                    .width(140.dp)
                                    .height(4.dp)
                            )
                        }
                    }
                },
                leadingIcon = {
                    if (isCaching) {
                        CircularProgressIndicator(
                            modifier = Modifier.width(20.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = if (isCached) Icons.Rounded.DownloadDone else Icons.Rounded.Download,
                            contentDescription = null,
                            tint = if (isCached) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurface
                        )
                    }
                },
                enabled = !isCached && !isCaching,
                onClick = {
                    cachedMusicStore.cacheAsync(pluginSong)
                    onDismiss()
                }
            )
        }
        DropdownMenuItem(
            text = { Text("添加到歌单") },
            leadingIcon = { MenuIcon(Icons.Rounded.PlaylistAdd) },
            onClick = {
                onDismiss()
                onAddToPlaylist()
            }
        )
        val candidates = if (anchor != null) SourceResolver.candidatesOf(mediaId) else emptyList()
        if (candidates.size > 1) {
            DropdownMenuItem(
                text = { Text("换源（${candidates.size} 个音源）") },
                leadingIcon = { MenuIcon(Icons.Rounded.SwapHoriz) },
                onClick = {
                    onDismiss()
                    onPickSource(candidates)
                }
            )
        }
        }
        if (inPlaylistId != null && onRemovedFromPlaylist != null && mediaId.isNotBlank()) {
            DropdownMenuItem(
                text = { Text("从此歌单移除") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error
                    )
                },
                onClick = {
                    scope.launch {
                        withContext(NonCancellable) {
                            playlistRepository.remove(inPlaylistId, listOf(mediaId))
                        }
                    }
                    onRemovedFromPlaylist()
                    onDismiss()
                }
            )
        }
    }
}

@Composable
private fun MenuIcon(icon: ImageVector) {
    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface)
}

private fun showToast(context: android.content.Context, text: String) {
    android.widget.Toast.makeText(context, text, android.widget.Toast.LENGTH_SHORT).show()
}

/** 歌单选择底部弹层：勾选已有歌单或新建歌单后加入。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddToPlaylistSheet(
    anchor: PlaylistAnchor,
    playlistRepository: PlaylistRepository,
    onDismiss: () -> Unit
) {
    val playlists by playlistRepository.observePlaylists().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var creating by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }

    fun addTo(playlistId: String, name: String) {
        scope.launch {
            withContext(NonCancellable) {
                playlistRepository.add(playlistId, listOf(anchor))
            }
        }
        showToast(context, "已添加到「$name」")
        onDismiss()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Text("添加到歌单", style = MaterialTheme.typography.titleLarge)
            Text(
                text = anchor.title,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            if (creating) {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("歌单名称") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp)
                )
                TextButton(
                    onClick = {
                        val name = newName.trim()
                        if (name.isBlank()) return@TextButton
                        scope.launch {
                            val id = withContext(NonCancellable) {
                                playlistRepository.create(name)
                            }
                            addTo(id, name)
                        }
                    },
                    modifier = Modifier.align(Alignment.End)
                ) { Text("创建并添加") }
                TextButton(
                    onClick = { creating = false },
                    modifier = Modifier.align(Alignment.End)
                ) { Text("取消") }
            } else {
                playlists.forEach { playlist ->
                    DropdownMenuItem(
                        text = { Text(playlist.name) },
                        leadingIcon = { MenuIcon(Icons.Rounded.PlaylistPlay) },
                        onClick = { addTo(playlist.id, playlist.name) }
                    )
                }
                DropdownMenuItem(
                    text = { Text("新建歌单") },
                    leadingIcon = { MenuIcon(Icons.Rounded.Add) },
                    onClick = { creating = true }
                )
            }
        }
    }
}

/** 从播放条目构造锚点（本地 / 插件 / 网盘统一）。 */
fun anchorOf(entry: PlayableEntry): PlaylistAnchor? = when (entry) {
    is PlayableEntry.Local -> PlaylistAnchor.Local(entry.song)
    is PlayableEntry.Online -> PlaylistAnchor.Plugin(entry.song)
    is PlayableEntry.Cloud -> PlaylistAnchor.Cloud(entry.track)
}

fun LocalSongEntity.toPlaylistAnchor(): PlaylistAnchor = PlaylistAnchor.Local(this)
fun Song.toPlaylistAnchor(): PlaylistAnchor = PlaylistAnchor.Plugin(this)
fun CloudTrack.toPlaylistAnchor(): PlaylistAnchor = PlaylistAnchor.Cloud(this)
