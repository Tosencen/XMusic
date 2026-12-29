package com.xmgo.music.presentation.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import com.xmgo.music.playback.CloudSourceManager
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.ManageAccounts
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.xmgo.music.R
import com.xmgo.music.presentation.navigation.Screen
import com.xmgo.music.presentation.screens.settings.components.SettingsScaffold
import com.xmgo.music.presentation.screens.settings.components.SettingsWithTitle
import com.xmgo.music.presentation.screens.settings.components.XmsSettingsItem
import com.xmgo.music.utils.appVersion
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.sp
import com.xmgo.music.data.cache.CachedMusicStore
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.runtime.rememberCoroutineScope
import android.widget.Toast
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun SettingsScreen(
    onNavigateUp: () -> Unit,
    onNavigate: (Screen) -> Unit
) {
    val context = LocalContext.current
    var showCloudSheet by remember { mutableStateOf(false) }
    val cloudSources by CloudSourceManager.sources.collectAsState()
    val primary by CloudSourceManager.primary
    val flowMode by CloudSourceManager.flowMode.collectAsState()
    val anyCloudLoggedIn = cloudSources.any { it.loggedIn }
    val cachedMusicStore: CachedMusicStore = org.koin.compose.getKoin().get()
    val cacheLimitMb by cachedMusicStore.limitMb.collectAsState()
    val cachedEntries by cachedMusicStore.cached.collectAsState()
    var showCacheLimit by remember { mutableStateOf(false) }
    var showClearCache by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val cacheUsedMb = cachedEntries.sumOf { it.sizeBytes.coerceAtLeast(0) } / 1024.0 / 1024.0
    // 主音源的登录态直接写在「网盘音乐」副标题上，不点进去就知道有没有登
    val primaryState = cloudSources.firstOrNull { it.type == primary }
    val cloudMusicDesc = if (primaryState != null) {
        primaryState.type.displayName + (primaryState.nickname?.let { " · $it" } ?: "")
    } else "未登录网盘音源"

    SettingsScaffold(
        title = stringResource(R.string.settings),
        onNavigateUp = onNavigateUp
    ) {
        // 网盘三件套：去哪听（网盘音乐）→ 用哪个账号（音源管理）→ 怎么听（流畅模式）。
        // 三者都只作用于云盘曲目，拆到「音乐库」里会让「省流量」看起来跟网盘毫无关系。
        SettingsWithTitle(title = R.string.cloud_resource) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                XmsSettingsItem(
                    icon = Icons.Rounded.Cloud,
                    title = "网盘音乐",
                    description = cloudMusicDesc,
                    topDp = 24.dp,
                    bottomDp = 6.dp,
                    onClick = { onNavigate(Screen.CloudMusic) }
                )
                XmsSettingsItem(
                    icon = Icons.Rounded.ManageAccounts,
                    title = "网盘音源管理",
                    description = "登录网盘账号、切换主音源",
                    topDp = 6.dp,
                    bottomDp = 6.dp,
                    onClick = { showCloudSheet = true },
                    trailing = {
                        // 已登录角标（原先挂在顶部工具栏云图标上，入口合并后搬到这里）
                        if (anyCloudLoggedIn) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary)
                            )
                        }
                    }
                )
                // 流畅模式：云盘曲目走阿里服务端转码流（128kbps MP3，可流式/拖动/硬解/省流量），
                // 代价是二次有损。拿不到转码流会自动回落 FFmpeg 直解，不影响播放。
                XmsSettingsItem(
                    icon = Icons.Rounded.Bolt,
                    title = "流畅模式（省流量）",
                    description = "转码播放：秒开、省流量约 6 成，音质有损；关闭则原码率直解。",
                    topDp = 6.dp,
                    bottomDp = 24.dp,
                    // 左侧留 16dp：条目组件不给文字/trailing 间距，不留会文字贴到开关上
                    trailing = {
                        Box(Modifier.padding(start = 16.dp)) {
                            Switch(checked = flowMode, onCheckedChange = CloudSourceManager::setFlowMode)
                        }
                    }
                )
            }
        }

        SettingsWithTitle(title = R.string.look_and_feel) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                XmsSettingsItem(
                    icon = Icons.Rounded.Palette,
                    title = stringResource(R.string.theme),
                    description = stringResource(R.string.look_and_feel_desc),
                    topDp = 24.dp,
                    bottomDp = 6.dp,
                    onClick = { onNavigate(Screen.SettingsLookAndFeel) }
                )
                XmsSettingsItem(
                    icon = Icons.Rounded.Subtitles,
                    title = stringResource(R.string.overlay_lyric),
                    description = stringResource(R.string.overlay_lyric_entry_desc),
                    topDp = 6.dp,
                    bottomDp = 24.dp,
                    onClick = { onNavigate(Screen.OverlayLyricSettings) }
                )
            }
        }

        SettingsWithTitle(title = R.string.playback) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                XmsSettingsItem(
                    icon = Icons.Rounded.Equalizer,
                    title = stringResource(R.string.equalizer),
                    description = stringResource(R.string.equalizer_desc),
                    topDp = 24.dp,
                    bottomDp = 6.dp,
                    onClick = { onNavigate(Screen.Equalizer) }
                )
                XmsSettingsItem(
                    icon = Icons.Rounded.GraphicEq,
                    title = stringResource(R.string.preferred_source),
                    description = stringResource(R.string.preferred_source_desc),
                    topDp = 6.dp,
                    bottomDp = 24.dp,
                    onClick = { onNavigate(Screen.SourcePreference) }
                )
            }
        }

        SettingsWithTitle(title = R.string.plugins) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                XmsSettingsItem(
                    icon = Icons.Rounded.Extension,
                    title = stringResource(R.string.plugins),
                    description = stringResource(R.string.plugins_desc),
                    topDp = 24.dp,
                    bottomDp = 6.dp,
                    onClick = { onNavigate(Screen.Plugins) }
                )
                XmsSettingsItem(
                    icon = Icons.Rounded.Link,
                    title = stringResource(R.string.lx_sources),
                    description = stringResource(R.string.lx_sources_desc),
                    topDp = 6.dp,
                    bottomDp = 24.dp,
                    onClick = { onNavigate(Screen.LxSources) }
                )
            }
        }

        SettingsWithTitle(title = R.string.storage) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                XmsSettingsItem(
                    icon = Icons.Rounded.Storage,
                    title = "下载缓存上限",
                    description = "当前占用 ${String.format(Locale.US, "%.1f", cacheUsedMb)} MB，超出后自动清理最旧的缓存",
                    topDp = 24.dp,
                    bottomDp = 6.dp,
                    trailing = {
                        Text(
                            text = "$cacheLimitMb MB",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    onClick = { showCacheLimit = true }
                )
                XmsSettingsItem(
                    icon = Icons.Rounded.DeleteSweep,
                    title = "清理缓存",
                    description = if (cachedEntries.isEmpty()) "暂无缓存"
                    else "已缓存 ${cachedEntries.size} 首，占用 ${String.format(Locale.US, "%.1f", cacheUsedMb)} MB",
                    topDp = 6.dp,
                    bottomDp = 24.dp,
                    onClick = {
                        if (cachedEntries.isEmpty()) {
                            Toast.makeText(context, "暂无缓存", Toast.LENGTH_SHORT).show()
                        } else {
                            showClearCache = true
                        }
                    }
                )
            }
        }

        SettingsWithTitle(title = R.string.about) {
            XmsSettingsItem(
                icon = Icons.Rounded.Info,
                title = stringResource(R.string.app_name),
                description = context.appVersion,
                topDp = 24.dp,
                bottomDp = 24.dp,
                onClick = { onNavigate(Screen.About) }
            )
        }
    }

    // 网盘音源管理弹窗
    if (showCloudSheet) {
        CloudSourceSheet(onDismiss = { showCloudSheet = false })
    }

    // 清理缓存确认
    if (showClearCache) {
        AlertDialog(
            onDismissRequest = { showClearCache = false },
            title = { Text("清理缓存") },
            text = {
                Text(
                    "确定清理全部 ${cachedEntries.size} 首缓存（约 " +
                        "${String.format(Locale.US, "%.1f", cacheUsedMb)} MB）？" +
                        "清理后离线播放需要重新缓存，自建歌单里的歌曲不受影响。"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        val n = cachedMusicStore.clearAll()
                        showClearCache = false
                        Toast.makeText(context, "已清理 $n 首缓存", Toast.LENGTH_SHORT).show()
                    }
                }) { Text("清理", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showClearCache = false }) { Text("取消") }
            }
        )
    }

    // 下载缓存上限选择
    if (showCacheLimit) {
        val options = listOf(128, 256, 512, 1024)
        AlertDialog(
            onDismissRequest = { showCacheLimit = false },
            title = { Text("下载缓存上限") },
            text = {
                Column {
                    options.forEach { mb ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    cachedMusicStore.setLimitMb(mb)
                                    showCacheLimit = false
                                }
                                .padding(vertical = 4.dp)
                        ) {
                            RadioButton(
                                selected = cacheLimitMb == mb,
                                onClick = {
                                    cachedMusicStore.setLimitMb(mb)
                                    showCacheLimit = false
                                }
                            )
                            Text(text = "$mb MB")
                        }
                    }
                    Text(
                        text = "调低后立即按最旧的缓存开始清理。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showCacheLimit = false }) { Text("关闭") }
            }
        )
    }
}

