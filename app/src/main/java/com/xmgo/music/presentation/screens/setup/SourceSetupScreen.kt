package com.xmgo.music.presentation.screens.setup

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.xmgo.music.plugin.setup.SourceSetupCoordinator
import com.xmgo.music.plugin.setup.SourceSetupItem
import com.xmgo.music.plugin.setup.SourceSetupState

/**
 * 首启音源准备页。
 *
 * 参考项目（myMusic）的音乐源是内置的，首启即开箱可用；我方走插件制，
 * 所以首启先把核心音源自动装好，装完直接进应用。
 *
 * 三种终局：
 * - 全部成功 → 自动进入应用（[onFinished]）；
 * - 部分失败 → 列出失败项，可重试或跳过；
 * - 目录都拉不到 → 提示网络问题，可重试或跳过（本地音乐仍可用）。
 */
@Composable
fun SourceSetupScreen(
    coordinator: SourceSetupCoordinator,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by coordinator.state.collectAsState()

    LaunchedEffect(Unit) { coordinator.start() }

    // 全部装好：稍等一下让用户看清结果再进应用
    LaunchedEffect(state) {
        val finished = state as? SourceSetupState.Finished ?: return@LaunchedEffect
        if (finished.failed == 0 && finished.succeeded > 0) {
            kotlinx.coroutines.delay(600)
            onFinished()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Rounded.LibraryMusic,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(56.dp)
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = "正在准备音乐源",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "首次使用需要下载音源插件，之后即可离线使用已装音源。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(28.dp))

            when (val current = state) {
                is SourceSetupState.FetchingCatalog -> {
                    FetchingRow()
                }

                is SourceSetupState.Installing -> {
                    val progress = if (current.total == 0) 0f else current.done.toFloat() / current.total
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp),
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                    )
                    Spacer(Modifier.height(16.dp))
                    current.items.forEach { item ->
                        SourceItemRow(item)
                    }
                }

                is SourceSetupState.Finished -> {
                    if (current.failed > 0) {
                        Text(
                            text = "${current.succeeded} 个音源已就绪，${current.failed} 个失败",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                        Spacer(Modifier.height(12.dp))
                    }
                    current.items.forEach { item ->
                        SourceItemRow(item)
                    }
                    Spacer(Modifier.height(20.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (current.failed > 0) {
                            OutlinedButton(onClick = { coordinator.retry() }) { Text("重试") }
                        }
                        TextButton(onClick = { onFinished() }) { Text("继续使用") }
                    }
                }

                is SourceSetupState.CatalogFailed -> {
                    Text(
                        text = current.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(20.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedButton(onClick = { coordinator.retry() }) { Text("重试") }
                        TextButton(onClick = { onFinished() }) { Text("跳过") }
                    }
                }
            }
        }
    }
}

@Composable
private fun FetchingRow() {
    val transition = rememberInfiniteTransition(label = "catalogSync")
    val rotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(700, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "rotation"
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = Icons.Rounded.CloudDownload,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .size(20.dp)
                .rotate(rotation)
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = "正在获取音源列表…",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SourceItemRow(item: SourceSetupItem) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = item.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(12.dp))
            StatusIcon(item.state)
        }
    }
}

@Composable
private fun StatusIcon(state: SourceSetupItem.State) {
    when (state) {
        SourceSetupItem.State.Pending -> CircularProgressIndicator(
            modifier = Modifier.size(18.dp),
            strokeWidth = 2.dp
        )

        SourceSetupItem.State.Installing -> CircularProgressIndicator(
            modifier = Modifier.size(18.dp),
            strokeWidth = 2.dp
        )

        SourceSetupItem.State.Done -> Icon(
            imageVector = Icons.Rounded.CheckCircle,
            contentDescription = "已就绪",
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp)
        )

        SourceSetupItem.State.Failed -> Icon(
            imageVector = Icons.Rounded.ErrorOutline,
            contentDescription = "失败",
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(20.dp)
        )
    }
}
