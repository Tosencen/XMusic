package com.xmgo.music.presentation.screens.player

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xmgo.music.lyrics.LrcParser
import com.xmgo.music.lyrics.LyricLine
import com.xmgo.music.playback.KaraokeRuntime
import com.xmgo.music.playback.KaraokeScorer
import com.xmgo.music.playback.PlayerController
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

private val VOCAL_OPTIONS = listOf(100 to "原唱", 30 to "导唱", 0 to "伴奏")

/**
 * K 歌演唱页：KTV 双行歌词（当前句高亮 + 下一句提示）+ 伴唱（去人声比例）与升降调。
 * 打分需要麦克风音高检测与参考旋律，暂未实现。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KaraokeStage(
    title: String?,
    artist: String?,
    lyrics: List<LyricLine>,
    loading: Boolean,
    playerController: PlayerController,
    onClose: () -> Unit
) {
    val karaoke by playerController.karaoke.collectAsState()
    val positionMs by playerController.positionMs.collectAsState()
    var lineIndex by remember(lyrics) {
        mutableIntStateOf(LrcParser.currentIndex(lyrics, playerController.livePositionMs()))
    }
    LaunchedEffect(lyrics) {
        while (isActive) {
            val idx = LrcParser.currentIndex(lyrics, playerController.livePositionMs())
            if (idx != lineIndex) lineIndex = idx
            delay(120)
        }
    }

    val currentLine = lyrics.getOrNull(lineIndex)
    val nextLine = lyrics.getOrNull(lineIndex + 1)
    val highlighter = MaterialTheme.colorScheme.primary

    // 跟唱打分：进入页面且有权限时开始采集麦克风，离开页面停止
    val context = LocalContext.current
    var micGranted by remember { mutableStateOf(KaraokeScorer.hasPermission(context)) }
    val micLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        micGranted = granted
        if (granted) KaraokeScorer.start(context)
    }
    DisposableEffect(micGranted) {
        if (micGranted) KaraokeScorer.start(context)
        onDispose { KaraokeScorer.stop() }
    }
    val scoreState by KaraokeScorer.state.collectAsState()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF14141A), Color(0xFF0A0A0E))
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(horizontal = 20.dp)
        ) {
            // 顶栏
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "退出 K 歌",
                        tint = Color.White
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title ?: "未在播放",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!artist.isNullOrBlank()) {
                        Text(
                            text = artist,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.6f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                // 跟唱评分
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = scoreState.score.toString(),
                        color = highlighter,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "跟唱评分",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.6f)
                    )
                }
            }

            // KTV 双行歌词
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                when {
                    loading -> Text(
                        text = "歌词加载中…",
                        color = Color.White.copy(alpha = 0.5f),
                        fontSize = 20.sp
                    )
                    currentLine == null && lyrics.isEmpty() -> Text(
                        text = "暂无歌词",
                        color = Color.White.copy(alpha = 0.5f),
                        fontSize = 20.sp
                    )
                    else -> {
                        Text(
                            text = currentLine?.text ?: "",
                            textAlign = TextAlign.Center,
                            color = Color.White,
                            fontSize = 30.sp,
                            lineHeight = 40.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        currentLine?.translation?.let {
                            Text(
                                text = it,
                                textAlign = TextAlign.Center,
                                color = Color.White.copy(alpha = 0.7f),
                                fontSize = 16.sp,
                                modifier = Modifier.padding(top = 6.dp)
                            )
                        }
                        Spacer(Modifier.height(28.dp))
                        Text(
                            text = nextLine?.text ?: "",
                            textAlign = TextAlign.Center,
                            color = Color.White.copy(alpha = 0.45f),
                            fontSize = 22.sp,
                            lineHeight = 30.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // 播放进度时间
            val duration = playerController.ui.collectAsState().value.durationMs
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = formatStageTime(positionMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.6f)
                )
                Text(
                    text = formatStageTime(duration),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.6f)
                )
            }

            Spacer(Modifier.height(8.dp))

            // 打分状态：有权限时显示音量条与音高；没权限时提供开启按钮
            if (micGranted) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LinearProgressIndicator(
                        progress = { scoreState.level },
                        modifier = Modifier
                            .width(96.dp)
                            .height(6.dp),
                        color = highlighter,
                        trackColor = Color.White.copy(alpha = 0.15f)
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = "音高 ${scoreState.note ?: "--"} · 跟唱 ${scoreState.coverage}% · 稳定 ${scoreState.stablePercent}%",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.7f)
                    )
                }
            } else {
                TextButton(onClick = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) }) {
                    Text("开启跟唱打分（需麦克风权限）", color = highlighter)
                }
            }

            Spacer(Modifier.height(12.dp))

            // 伴唱：人声比例
            Text(
                text = "伴唱（人声）",
                style = MaterialTheme.typography.labelLarge,
                color = highlighter
            )
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VOCAL_OPTIONS.forEach { (percent, label) ->
                    FilterChip(
                        selected = karaoke.vocalPercent == percent,
                        onClick = { playerController.setKaraokeVocalPercent(percent) },
                        label = { Text(label) },
                        colors = FilterChipDefaults.filterChipColors(
                            labelColor = Color.White.copy(alpha = 0.8f),
                            selectedContainerColor = highlighter,
                            selectedLabelColor = Color.Black
                        )
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            // 升降调
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "升降调",
                        style = MaterialTheme.typography.labelLarge,
                        color = highlighter
                    )
                    Text(
                        text = if (karaoke.keyShift == 0) "原调" else {
                            val n = karaoke.keyShift
                            val text = if (n > 0) "+$n" else "$n"
                            "$text 半音"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.75f)
                    )
                }
                IconButton(
                    onClick = { playerController.setKaraokeKey(karaoke.keyShift - 1) },
                    enabled = karaoke.keyShift > -KaraokeRuntime.KEY_RANGE
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "降调",
                        tint = Color.White,
                        modifier = Modifier.size(32.dp)
                    )
                }
                IconButton(
                    onClick = { playerController.setKaraokeKey(karaoke.keyShift + 1) },
                    enabled = karaoke.keyShift < KaraokeRuntime.KEY_RANGE
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowUp,
                        contentDescription = "升调",
                        tint = Color.White,
                        modifier = Modifier.size(32.dp)
                    )
                }
            }

            Text(
                text = "伴奏来自实时消人声（立体声歌曲有效），换歌后升降调会回到原调。评分依据跟唱时长与音高稳定度，不是逐音比对。",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.45f),
                modifier = Modifier.padding(top = 8.dp, bottom = 16.dp)
            )
        }
    }
}

private fun formatStageTime(ms: Long): String {
    if (ms <= 0) return "0:00"
    val total = ms / 1000
    val m = total / 60
    val s = total % 60
    return "%d:%02d".format(m, s)
}
