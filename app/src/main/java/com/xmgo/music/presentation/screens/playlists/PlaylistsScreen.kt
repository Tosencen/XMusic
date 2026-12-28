package com.xmgo.music.presentation.screens.playlists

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xmgo.music.data.local.entity.PlaylistEntity
import com.xmgo.music.data.playlists.PlaylistRepository
import com.xmgo.music.presentation.shared_components.EmptyState
import com.xmgo.music.presentation.shared_components.SongRowSegmentGap
import com.xmgo.music.presentation.shared_components.songRowSegmentShape
import kotlinx.coroutines.launch
import org.koin.compose.getKoin

/** 自建歌单列表：分段卡片 + 新建 / 重命名 / 删除。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistsScreen(
    onNavigateUp: () -> Unit,
    onOpenPlaylist: (String) -> Unit,
    showBackButton: Boolean = true
) {
    val repository: PlaylistRepository = getKoin().get()
    val playlists by repository.observePlaylists().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()

    var menuPlaylist by remember { mutableStateOf<PlaylistEntity?>(null) }
    var dialogMode by remember { mutableStateOf<DialogMode?>(null) }
    var nameInput by remember { mutableStateOf("") }

    fun openCreate() {
        nameInput = ""
        dialogMode = DialogMode.Create
    }

    fun openRename(playlist: PlaylistEntity) {
        nameInput = playlist.name
        dialogMode = DialogMode.Rename(playlist.id)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "自建歌单",
                        style = MaterialTheme.typography.headlineLarge
                            .copy(fontWeight = FontWeight.Bold)
                    )
                },
                navigationIcon = {
                    if (showBackButton) {
                        IconButton(onClick = onNavigateUp) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "返回"
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { openCreate() }) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "新建歌单"
                        )
                    }
                }
            )
        }
    ) { padding ->
        if (playlists.isEmpty()) {
            EmptyState(
                icon = Icons.Rounded.PlaylistAdd,
                title = "还没有自建歌单",
                hint = "在任意歌曲的三点菜单里选「添加到歌单」，或点右上角新建",
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(SongRowSegmentGap)
            ) {
                itemsIndexed(playlists, key = { _, it -> it.id }) { index, playlist ->
                    Box {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 64.dp)
                                .clip(songRowSegmentShape(index, playlists.size))
                                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                .clickable { onOpenPlaylist(playlist.id) }
                                .padding(start = 16.dp, end = 2.dp, top = 8.dp, bottom = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlaylistAdd,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = playlist.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = playlist.description.ifBlank { "自建歌单" },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { menuPlaylist = playlist },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = "更多操作：${playlist.name}",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (menuPlaylist?.id == playlist.id) {
                            DropdownMenu(
                                expanded = true,
                                onDismissRequest = { menuPlaylist = null },
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                DropdownMenuItem(
                                    text = { Text("重命名") },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.Edit, contentDescription = null)
                                    },
                                    onClick = {
                                        menuPlaylist = null
                                        openRename(playlist)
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
                                        menuPlaylist = null
                                        dialogMode = DialogMode.Delete(playlist.id, playlist.name)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    when (val mode = dialogMode) {
        is DialogMode.Create -> NameDialog(
            title = "新建歌单",
            value = nameInput,
            onValueChange = { nameInput = it },
            confirmLabel = "创建",
            onConfirm = {
                val name = nameInput.trim()
                if (name.isNotBlank()) {
                    scope.launch {
                        val id = repository.create(name)
                        dialogMode = null
                        onOpenPlaylist(id)
                    }
                }
            },
            onDismiss = { dialogMode = null }
        )

        is DialogMode.Rename -> NameDialog(
            title = "重命名歌单",
            value = nameInput,
            onValueChange = { nameInput = it },
            confirmLabel = "保存",
            onConfirm = {
                val name = nameInput.trim()
                if (name.isNotBlank()) {
                    scope.launch { repository.rename(mode.id, name) }
                    dialogMode = null
                }
            },
            onDismiss = { dialogMode = null }
        )

        is DialogMode.Delete -> AlertDialog(
            onDismissRequest = { dialogMode = null },
            title = { Text("删除歌单") },
            text = { Text("确定删除「${mode.name}」？只删除歌单本身，不会删除本地文件或缓存。") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch { repository.delete(mode.id) }
                    dialogMode = null
                }) { Text("删除") }
            },
            dismissButton = {
                TextButton(onClick = { dialogMode = null }) { Text("取消") }
            }
        )

        null -> Unit
    }
}

private sealed interface DialogMode {
    data object Create : DialogMode
    data class Rename(val id: String) : DialogMode
    data class Delete(val id: String, val name: String) : DialogMode
}

@Composable
private fun NameDialog(
    title: String,
    value: String,
    onValueChange: (String) -> Unit,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                label = { Text("歌单名称") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}
