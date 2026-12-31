package com.xmgo.music.presentation.screens.cloud

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.widget.Toast
import com.xmgo.music.playback.CloudScanManager
import com.xmgo.music.playback.CloudSourceManager
import com.xmgo.music.playback.CloudStream
import com.xmgo.music.playback.CloudTrack
import com.xmgo.music.playback.PlayerController
import com.xmgo.music.playback.toMediaItem
import com.xmgo.music.data.playlists.PlaylistAnchor
import com.xmgo.music.presentation.shared_components.MiniPlayerBottomReserve
import com.xmgo.music.presentation.shared_components.SongActionsMenu
import com.xmgo.music.presentation.shared_components.SongRow
import com.xmgo.music.presentation.shared_components.SongRowSegmentGap
import com.xmgo.music.presentation.shared_components.toPlaylistAnchor
import kotlinx.coroutines.launch
import org.koin.compose.getKoin

/**
 * 网盘音乐列表页（主音源的音频文件）：
 * 扫描主音源根目录 → 列表 → 点击/播放全部 → staged（取直链→播放器）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CloudMusicScreen(
    onNavigateUp: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val result by CloudScanManager.result.collectAsState()
    val scanning by CloudScanManager.scanning.collectAsState()
    val scanError by CloudScanManager.error.collectAsState()
    val primary by CloudSourceManager.primary
    val playerController: PlayerController = getKoin().get()
    val playerState by playerController.ui.collectAsState()
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()

    // 定位到正在播放：注意列表前面还有 folders.size 个文件夹项，
    // 歌曲在 LazyColumn 里的 index = 文件夹数 + 它在 tracks 里的下标。
    val tracksInList = result?.tracks.orEmpty()
    val foldersInList = result?.folders.orEmpty()
    val currentMediaId = playerState.current?.mediaId
    val currentIndex = remember(tracksInList, currentMediaId) {
        val i = tracksInList.indexOfFirst { CloudStream.mediaIdOf(it) == currentMediaId }
        if (i < 0) -1 else foldersInList.size + i
    }
    var locatePulse by remember { mutableStateOf(false) }
    var actionsAnchor by remember { mutableStateOf<PlaylistAnchor?>(null) }

    /**
     * 起播：网盘直链是懒解析（见 [com.xmgo.music.playback.CloudResolvingDataSource]），
     * 构造队列不需要网络，所以整份队列一次交给播放器，点哪首就从哪首起播。
     *
     * 只把 [CloudScanManager.PLAYABLE_EXT] 里的歌交给播放器：WMA/APE/DSD 等
     * ExoPlayer 没有解封装器，送进去只会在播放器里报 Source error 而且**毫无提示**。
     */
    fun playFrom(tracks: List<CloudTrack>, index: Int) {
        if (tracks.isEmpty()) return
        val start = tracks.getOrNull(index)
        if (start != null && !CloudScanManager.isPlayable(start.name)) {
            val ext = start.name.substringAfterLast('.', "").uppercase()
            Toast.makeText(context, "「${start.name.substringBeforeLast('.')}」是 $ext 格式，暂不支持播放", Toast.LENGTH_LONG).show()
            return
        }
        val playable = tracks.filter { CloudScanManager.isPlayable(it.name) }
        if (playable.isEmpty()) {
            Toast.makeText(context, "该目录下的音频格式暂不支持播放", Toast.LENGTH_LONG).show()
            return
        }
        if (playable.size < tracks.size) {
            Toast.makeText(context, "已跳过 ${tracks.size - playable.size} 首暂不支持的格式", Toast.LENGTH_SHORT).show()
        }
        playerController.playQueue(playable.map { it.toMediaItem() }, startIndex = playable.indexOf(start))
    }

    // 进入页面自动扫描：无结果、或缓存结果属于另一个网盘时重新扫
    LaunchedEffect(primary) {
        val current = CloudScanManager.result.value
        if (!CloudScanManager.scanning.value && (current == null || current.sourceType != primary)) {
            CloudScanManager.scanRoot()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text("${primary?.displayName ?: "网盘"}音乐", fontWeight = FontWeight.Bold)
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateUp) {
                        Icon(Icons.Rounded.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = { scope.launch { CloudScanManager.scanRoot() } }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "刷新")
                    }
                }
            )
        },
        floatingActionButton = {
            androidx.compose.foundation.layout.Column(
                horizontalAlignment = Alignment.End,
                modifier = Modifier.padding(bottom = 196.dp)
            ) {
                com.xmgo.music.presentation.shared_components.ScrollToCurrentButton(
                    listState = listState,
                    currentIndex = currentIndex,
                    onLocated = {
                        scope.launch {
                            locatePulse = true
                            kotlinx.coroutines.delay(1200)
                            locatePulse = false
                        }
                    }
                )
                Spacer(modifier = Modifier.height(10.dp))
                com.xmgo.music.presentation.shared_components.ScrollToTopButton(
                    listState = listState
                )
            }
        }
    ) { padding ->
        Column(modifier = Modifier.padding(padding)) {
            when {
                scanning -> {
                    com.xmgo.music.presentation.shared_components.AppLoading(contained = true)
                }
                result == null -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                Icons.Rounded.CloudOff,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(40.dp)
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = if (primary == null) "未登录网盘音源"
                                else scanError ?: "暂无网盘音乐",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 32.dp)
                            )
                            if (primary == null) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "请到 设置 → 网盘音源管理 登录网盘账号",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                Spacer(Modifier.height(8.dp))
                                TextButton(onClick = { scope.launch { CloudScanManager.scanRoot() } }) {
                                    Text("重新扫描")
                                }
                            }
                        }
                    }
                }
                else -> {
                    val r = result!!
                    val tracks = r.tracks
                    val folders = r.folders
                    // 播放全部 + 面包屑（下钻位置）。
                    // 根目录下常常只有子文件夹、没有散落的音频文件，此时不该给「播放全部 (0)」。
                    if (tracks.isNotEmpty() || !r.isRoot) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            if (tracks.isNotEmpty()) {
                                FilledTonalButton(onClick = { playFrom(tracks, 0) }) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("播放全部 (${tracks.size})")
                                }
                            }
                            Spacer(Modifier.weight(1f))
                            if (!r.isRoot) {
                                TextButton(onClick = { scope.launch { CloudScanManager.scanRoot() } }) {
                                    Text("↑ 返回根目录", fontSize = 12.sp)
                                }
                            }
                        }
                    }
                    if (tracks.isEmpty() && folders.isEmpty()) {
                        // 空目录：给出可读提示（而不是一片空白）
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .padding(32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                Icons.Rounded.FolderOff,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(40.dp)
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                "「${r.folderName}」里没有找到音频文件",
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "可识别 ${CloudScanManager.AUDIO_EXT.joinToString("、")}",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                "其中 DSD(dsf/dff) 暂不支持播放",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                    LazyColumn(
                        state = listState,
                        // 悬浮 MiniPlayer 会挡住列表底部，滚动到底时最后一项必须能完整露出
                        contentPadding = PaddingValues(
                            start = 12.dp,
                            end = 12.dp,
                            bottom = MiniPlayerBottomReserve
                        ),
                        verticalArrangement = Arrangement.spacedBy(SongRowSegmentGap)
                    ) {
                        // 文件夹（下钻）
                        items(folders.size) { i ->
                            val folder = folders[i]
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 64.dp)
                                    .clip(
                                        com.xmgo.music.presentation.shared_components
                                            .songRowSegmentShape(i, folders.size + tracks.size)
                                    )
                                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                    .clickable {
                                        scope.launch { CloudScanManager.scanFolder(folder.fileId, folder.name) }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                        )
                                ) {
                                    Icon(
                                        Icons.Rounded.Folder,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    text = folder.name,
                                    fontSize = 15.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(Modifier.weight(1f))
                                Icon(
                                    Icons.Rounded.ChevronRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        // 音频文件（统一 SongRow + 三点菜单）
                        itemsIndexed(tracks) { index, track ->
                            val mediaId = CloudStream.mediaIdOf(track)
                            val anchor = track.toPlaylistAnchor()
                            SongActionsMenu(
                                anchor = anchor,
                                expanded = actionsAnchor?.mediaId == mediaId,
                                onDismiss = { actionsAnchor = null }
                            ) {
                                SongRow(
                                    title = track.name.substringBeforeLast('.'),
                                    subtitle = "${track.sourceType.displayName} · ${formatSize(track.size)}",
                                    isCurrent = mediaId == currentMediaId,
                                    highlightPulse = locatePulse,
                                    isPlaying = playerState.isPlaying && mediaId == currentMediaId,
                                    index = folders.size + index,
                                    count = folders.size + tracks.size,
                                    onMoreClick = { actionsAnchor = anchor },
                                    onClick = { playFrom(tracks, index) }
                                )
                            }
                        }
                    }
                    }
                }
            }
        }
    }
}

private fun formatSize(bytes: Long): String = when {
    bytes > 1_048_576 -> "%.1f MB".format(bytes / 1_048_576.0)
    bytes > 1024 -> "%.0f KB".format(bytes / 1024.0)
    else -> "$bytes B"
}
