package com.xmgo.music.presentation.screens.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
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
import androidx.compose.ui.unit.dp
import com.xmgo.music.data.lx.LxPlatform
import com.xmgo.music.data.lx.LxSources
import com.xmgo.music.presentation.shared_components.SongRowSegmentGap
import com.xmgo.music.presentation.shared_components.songRowSegmentShape
import kotlinx.coroutines.launch
import org.koin.compose.getKoin

/**
 * 落雪自定义音源管理页。
 *
 * 落雪（洛雪）音源是第三方脚本：一个脚本声明自己能取哪些平台的流，
 * 装上之后可以给对应平台的歌换一条解析路径（跨源聚合时的额外候选）。
 *
 * 交互对齐参考项目的落雪音源设置：
 * - 在线导入（脚本 URL）/ 本地导入（.js 文件）；
 * - 每条音源可启停、上下调序（顺序即取流优先级）、删除、更新；
 * - 展示脚本声明支持哪些平台。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LxSourcesScreen(onNavigateUp: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val records by LxSources.records.collectAsState()

    var showImportDialog by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val resolver = context.contentResolver
        busy = true
        error = null
        scope.launch {
            val result = runCatching {
                val text = resolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                requireNotNull(text) { "无法读取所选文件" }
                LxSources.importLocal(text)
            }
            busy = false
            result.fold(
                onSuccess = { message = "音源「${it.name}」已添加" },
                onFailure = { error = it.message ?: it.toString() }
            )
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "落雪音源",
                        style = MaterialTheme.typography.headlineLarge
                            .copy(fontWeight = FontWeight.Bold)
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateUp) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "返回"
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { showImportDialog = true }, enabled = !busy) {
                        Icon(imageVector = Icons.Rounded.Add, contentDescription = "导入音源")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(SongRowSegmentGap)
        ) {
            item {
                Column(modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
                    Text(
                        text = "落雪音源是第三方脚本，可为对应平台提供额外的取流线路。" +
                            "列表顺序即优先级，播放时从上往下依次尝试。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    message?.let {
                        Spacer(Modifier.size(8.dp))
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    error?.let {
                        Spacer(Modifier.size(8.dp))
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            if (records.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 40.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "还没有导入落雪音源",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.size(12.dp))
                        TextButton(onClick = { showImportDialog = true }) { Text("导入音源") }
                    }
                }
            }

            itemsIndexed(records) { index, record ->
                LxSourceRow(
                    index = index,
                    count = records.size,
                    name = record.name,
                    description = record.description.ifBlank { record.author },
                    platforms = record.capabilities.keys.mapNotNull { LxPlatform.labels[it] },
                    enabled = record.enabled,
                    canMoveUp = index > 0,
                    canMoveDown = index < records.lastIndex,
                    canUpdate = record.sourceUrl.isNotBlank(),
                    busy = busy,
                    onToggle = { scope.launch { LxSources.setEnabled(record.id, it) } },
                    onMoveUp = { scope.launch { LxSources.move(record.id, -1) } },
                    onMoveDown = { scope.launch { LxSources.move(record.id, 1) } },
                    onUpdate = {
                        busy = true
                        error = null
                        scope.launch {
                            val result = runCatching { LxSources.update(record) }
                            busy = false
                            result.fold(
                                onSuccess = { message = "音源「${it.name}」已更新" },
                                onFailure = { error = it.message ?: it.toString() }
                            )
                        }
                    },
                    onDelete = { scope.launch { LxSources.delete(record.id) } }
                )
            }
        }
    }

    if (showImportDialog) {
        LxImportDialog(
            busy = busy,
            onDismiss = { showImportDialog = false },
            onImportUrl = { url ->
                busy = true
                error = null
                scope.launch {
                    val result = runCatching { LxSources.importOnline(url) }
                    busy = false
                    showImportDialog = false
                    result.fold(
                        onSuccess = { message = "音源「${it.name}」已添加" },
                        onFailure = { error = it.message ?: it.toString() }
                    )
                }
            },
            onPickFile = {
                showImportDialog = false
                filePicker.launch(arrayOf("*/*"))
            }
        )
    }
}

@Composable
private fun LxSourceRow(
    index: Int,
    count: Int,
    name: String,
    description: String,
    platforms: List<String>,
    enabled: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    canUpdate: Boolean,
    busy: Boolean,
    onToggle: (Boolean) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onUpdate: () -> Unit,
    onDelete: () -> Unit
) {
    var confirmDelete by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .clip(songRowSegmentShape(index, count))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium
                )
                if (description.isNotBlank()) {
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (platforms.isNotEmpty()) {
                    Text(
                        text = platforms.joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Switch(checked = enabled, onCheckedChange = onToggle)
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End,
            modifier = Modifier.fillMaxWidth()
        ) {
            IconButton(onClick = onMoveUp, enabled = canMoveUp && !busy) {
                Icon(
                    imageVector = Icons.Rounded.ArrowUpward,
                    contentDescription = "上移",
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(onClick = onMoveDown, enabled = canMoveDown && !busy) {
                Icon(
                    imageVector = Icons.Rounded.ArrowDownward,
                    contentDescription = "下移",
                    modifier = Modifier.size(18.dp)
                )
            }
            if (canUpdate) {
                IconButton(onClick = onUpdate, enabled = !busy) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "更新",
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            IconButton(onClick = { confirmDelete = true }, enabled = !busy) {
                Icon(
                    imageVector = Icons.Rounded.Delete,
                    contentDescription = "删除",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除音源") },
            text = { Text("确定删除「$name」？该音源的脚本会一并移除。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onDelete()
                }) { Text("删除") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun LxImportDialog(
    busy: Boolean,
    onDismiss: () -> Unit,
    onImportUrl: (String) -> Unit,
    onPickFile: () -> Unit
) {
    var url by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        icon = { Icon(imageVector = Icons.Rounded.Link, contentDescription = null) },
        title = { Text("导入落雪音源") },
        text = {
            Column {
                Text(
                    text = "粘贴音源脚本的在线地址，或从本地导入 .js 文件。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.size(12.dp))
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("脚本地址") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onImportUrl(url.trim()) },
                enabled = !busy && url.isNotBlank()
            ) {
                if (busy) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                else Text("从网络导入")
            }
        },
        dismissButton = {
            TextButton(onClick = onPickFile, enabled = !busy) { Text("从文件导入") }
        }
    )
}
