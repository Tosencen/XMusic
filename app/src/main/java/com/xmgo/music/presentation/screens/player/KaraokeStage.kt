package com.xmgo.music.presentation.screens.player

import android.Manifest
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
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
import com.xmgo.music.playback.KaraokeScoreState
import com.xmgo.music.playback.KaraokeScorer
import com.xmgo.music.playback.PlayerController
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

private val VOCAL_OPTIONS = listOf(100 to "原唱", 30 to "导唱", 0 to "伴奏")

/**
 * K 歌演唱页（对齐参考项目的核心玩法）：
 * - 整段 KTV 滚动歌词：当前句放大高亮，已唱句淡出，下一句稍亮提示；
 * - 音源与原唱 / 导唱 / 伴奏、升降调、重唱 / 暂停 / 下一首；
 * - 跟唱评分：分数环 + 跟唱占比 / 音高稳定度 + 实时音量与音名；
 * - 「结束演唱」结算弹窗（分数、评级、最佳表现）。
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
    val ui by playerController.ui.collectAsState()
    val positionMs by playerController.positionMs.collectAsState()
    val duration = ui.durationMs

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
    // K 歌演唱期间临时隐藏悬浮歌词，避免悬浮窗挡住歌词与底部按钮
    DisposableEffect(Unit) {
        com.xmgo.music.overlay.OverlayLyricWindow.setSuppressed(context, true)
        onDispose { com.xmgo.music.overlay.OverlayLyricWindow.setSuppressed(context, false) }
    }
    val scoreState by KaraokeScorer.state.collectAsState()
    var showResult by remember { mutableStateOf(false) }

    val highlighter = MaterialTheme.colorScheme.primary

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF191A24), Color(0xFF0A0A0E))
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // 顶栏：关闭、歌名歌手、分数环
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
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
                ScoreRing(score = scoreState.score, running = scoreState.running)
            }

            // 音准线：参考项目同款时间轴横滚（播放头在左侧 30%）、八度折叠、唱准染主色
            PitchLane(
                state = scoreState,
                positionMs = positionMs,
                keyShift = karaoke.keyShift,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(132.dp)
                    .padding(horizontal = 20.dp, vertical = 4.dp)
            )

            // KTV 双行歌词：只显示当前句和下一句
            val curIdx = if (lyrics.isEmpty()) -1 else lineIndex.coerceIn(0, lyrics.lastIndex)
            val currentLine = lyrics.getOrNull(curIdx)
            val nextLine = lyrics.getOrNull(curIdx + 1)
            val curStart = currentLine?.timeMs ?: 0L
            val nextStart = nextLine?.timeMs ?: (duration.takeIf { it > curStart + 800 } ?: (curStart + 5000))
            val lineProgress = if (currentLine == null) 0f
                else ((positionMs - curStart).toFloat() / (nextStart - curStart).coerceAtLeast(800)).coerceIn(0f, 1f)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                when {
                    loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = "歌词加载中…",
                            color = Color.White.copy(alpha = 0.5f),
                            fontSize = 20.sp
                        )
                    }
                    lyrics.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "暂无歌词",
                                color = Color.White.copy(alpha = 0.6f),
                                fontSize = 20.sp
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "没有时间轴歌词时仍可使用伴唱、升降调与跟唱评分",
                                color = Color.White.copy(alpha = 0.4f),
                                fontSize = 13.sp
                            )
                        }
                    }
                    else -> Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 24.dp),
                        verticalArrangement = Arrangement.Center
                    ) {
                        currentLine?.let { line ->
                            KtvLine(
                                text = line.text.ifBlank { "♪" },
                                progress = lineProgress,
                                active = true,
                                alignEnd = curIdx % 2 == 1
                            )
                        }
                        if (nextLine != null) {
                            Spacer(Modifier.height(18.dp))
                            KtvLine(
                                text = nextLine.text.ifBlank { "♪" },
                                progress = 0f,
                                active = false,
                                alignEnd = (curIdx + 1) % 2 == 1
                            )
                        }
                    }
                }
            }

            // 进度条 + 时间
            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                LinearProgressIndicator(
                    progress = {
                        if (duration > 0) (positionMs.toFloat() / duration).coerceIn(0f, 1f) else 0f
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = highlighter,
                    trackColor = Color.White.copy(alpha = 0.15f)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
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
            }

            Spacer(Modifier.height(8.dp))

            // 跟唱评分卡：有权限显示电平 + 音名 + 指标；没权限提供开启按钮
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.White.copy(alpha = 0.06f))
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                if (micGranted) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Mic,
                            contentDescription = null,
                            tint = highlighter,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        LinearProgressIndicator(
                            progress = { scoreState.level },
                            modifier = Modifier
                                .weight(1f)
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = highlighter,
                            trackColor = Color.White.copy(alpha = 0.15f)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = scoreState.note ?: "--",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        ScoreMetric("跟唱占比", "${scoreState.coverage}%")
                        ScoreMetric("音高稳定", "${scoreState.stablePercent}%")
                        ScoreMetric("当前得分", scoreState.score.toString())
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.MicOff,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.6f),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "开启麦克风即可跟唱打分",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.7f),
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) }) {
                            Text("开启打分", color = highlighter)
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // 主工具栏：重唱 / 播放暂停 / 下一首 / 结束演唱
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                ToolButton(
                    icon = Icons.Rounded.Replay,
                    label = "重唱",
                    onClick = {
                        playerController.seekTo(0)
                    }
                )
                FilledIconButton(
                    onClick = { playerController.togglePlayPause() },
                    modifier = Modifier.size(64.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = highlighter,
                        contentColor = Color.Black
                    )
                ) {
                    Icon(
                        imageVector = if (ui.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (ui.isPlaying) "暂停" else "播放",
                        modifier = Modifier.size(34.dp)
                    )
                }
                ToolButton(
                    icon = Icons.Rounded.SkipNext,
                    label = "下一首",
                    onClick = { playerController.next() }
                )
                ToolButton(
                    icon = Icons.Rounded.Mic,
                    label = "结束",
                    onClick = { showResult = true }
                )
            }

            Spacer(Modifier.height(10.dp))

            // 伴唱（人声比例）：原唱 / 导唱 / 伴奏
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "伴唱",
                    style = MaterialTheme.typography.labelLarge,
                    color = highlighter
                )
                Spacer(Modifier.width(10.dp))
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
            }

            // 升降调
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "升降调",
                    style = MaterialTheme.typography.labelLarge,
                    color = highlighter
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = if (karaoke.keyShift == 0) "原调" else {
                        val n = karaoke.keyShift
                        "${if (n > 0) "+$n" else "$n"} 半音"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = { playerController.setKaraokeKey(karaoke.keyShift - 1) },
                    enabled = karaoke.keyShift > -KaraokeRuntime.KEY_RANGE
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "降调",
                        tint = if (karaoke.keyShift > -KaraokeRuntime.KEY_RANGE) Color.White
                        else Color.White.copy(alpha = 0.3f),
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
                        tint = if (karaoke.keyShift < KaraokeRuntime.KEY_RANGE) Color.White
                        else Color.White.copy(alpha = 0.3f),
                        modifier = Modifier.size(32.dp)
                    )
                }
            }

            Text(
                text = "伴奏来自实时消人声（立体声歌曲有效），换歌后升降调回到原调。评分依据跟唱时长与音高稳定度，不是逐音比对。",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.4f),
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
            )
        }
    }

    if (showResult) {
        val score = scoreState.score
        val grade = when {
            !micGranted -> "未开启打分"
            score >= 90 -> "歌神"
            score >= 75 -> "实力唱将"
            score >= 60 -> "KTV 常客"
            score > 0 -> "再来一遍会更好"
            else -> "还没开唱"
        }
        AlertDialog(
            onDismissRequest = { showResult = false },
            title = { Text("演唱结算", fontWeight = FontWeight.Bold) },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = score.toString(),
                        color = highlighter,
                        fontSize = 56.sp,
                        fontWeight = FontWeight.Black
                    )
                    Text(
                        text = grade,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        ScoreMetric("跟唱占比", "${scoreState.coverage}%")
                        ScoreMetric("音高稳定", "${scoreState.stablePercent}%")
                        ScoreMetric("演唱曲目", title?.take(8) ?: "--")
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "评分基于跟唱时长与音高稳定度，不是逐音比对。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showResult = false
                    showResult = false
                    onClose()
                }) { Text("完成") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showResult = false
                    playerController.seekTo(0)
                }) { Text("再唱一遍") }
            }
        )
    }
}

/** KTV 单行歌词：底色暗，唱过的部分按进度填主色。奇数句靠右，偶数句靠左。 */
@Composable
private fun KtvLine(
    text: String,
    progress: Float,
    active: Boolean,
    alignEnd: Boolean
) {
    val baseColor = if (active) Color.White.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.40f)
    val fillColor = if (active) MaterialTheme.colorScheme.primary else Color.White
    val fontSize = if (active) 30.sp else 22.sp
    val lineHeight = if (active) 39.sp else 29.sp
    val weight = if (active) FontWeight.Black else FontWeight.SemiBold
    val align = if (alignEnd) TextAlign.End else TextAlign.Start
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = if (alignEnd) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Text(
            text = text,
            color = baseColor,
            fontSize = fontSize,
            lineHeight = lineHeight,
            fontWeight = weight,
            textAlign = align,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = text,
            color = fillColor,
            fontSize = fontSize,
            lineHeight = lineHeight,
            fontWeight = weight,
            textAlign = align,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.drawWithContent {
                clipRect(right = size.width * progress.coerceIn(0f, 1f)) {
                    this@drawWithContent.drawContent()
                }
            }
        )
    }
}

/** 音准线时间窗（对齐参考项目）：播放头在左侧 30%，左侧 1.5s 已唱、右侧 3.5s 待唱。 */
private const val LANE_PAST_MS = 1_500L
private const val LANE_FUTURE_MS = 3_500L

/** 把唱的音高挪到离 [target] 最近的那个八度：男声唱女声歌低八度也画在音域内。 */
private fun foldOctave(midi: Float, target: Float): Float =
    midi + 12f * ((target - midi) / 12f).roundToInt()

/**
 * 音准线：参考项目同款时间轴横滚布局。
 *
 * 横轴是歌曲时间，播放头固定在左侧 30%；纵轴是半音格线（只画八度的 C），
 * 音高范围取已唱音高的 5%–95% 分位外扩 2 个半音、至少一个八度且只扩不缩（不抖动）。
 * 话筒轨迹按采样时刻落在歌曲时间轴上，唱准（±35 音分）的片段染主色，
 * 并做八度折叠与升降调平移，避免倍频跳变画成锯齿。
 */
@Composable
private fun PitchLane(
    state: KaraokeScoreState,
    positionMs: Long,
    keyShift: Int,
    modifier: Modifier = Modifier
) {
    val trail = state.trail
    val times = state.trailTimes
    val cur = state.midi
    val cents = state.cents
    val inTune = cents != null && abs(cents) <= 35
    val primary = MaterialTheme.colorScheme.primary
    val trailColor = MaterialTheme.colorScheme.tertiary
    val okColor = Color(0xFF7CE0A3)

    // 音高范围随已唱音高单调扩展：首帧给默认 52..76，之后只在超出时外扩，避免每帧抖动
    var range by remember { mutableStateOf(52..76) }
    LaunchedEffect(trail) {
        val sorted = trail.filter { !it.isNaN() }.sorted()
        if (sorted.size < 8) return@LaunchedEffect
        val p5 = sorted[(sorted.size * 0.05).toInt().coerceIn(0, sorted.lastIndex)]
        val p95 = sorted[(sorted.size * 0.95).toInt().coerceIn(0, sorted.lastIndex)]
        var lo = minOf(range.first, floor(p5 - 2f).toInt())
        var hi = maxOf(range.last, ceil(p95 + 2f).toInt())
        if (hi - lo < 12) {
            val grow = 12 - (hi - lo)
            lo -= grow / 2
            hi += grow - grow / 2
        }
        if (lo != range.first || hi != range.last) range = lo..hi
    }

    Column(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "音准线",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White.copy(alpha = 0.6f)
            )
            val status = when {
                cur == null -> "等待人声…"
                inTune -> "${state.note ?: ""}  音准很稳"
                cents!! > 0 -> "${state.note ?: ""}  偏高 +${cents}¢"
                else -> "${state.note ?: ""}  偏低 ${cents}¢"
            }
            Text(
                text = status,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = when {
                    cur == null -> Color.White.copy(alpha = 0.55f)
                    inTune -> okColor
                    else -> Color.White.copy(alpha = 0.8f)
                }
            )
        }
        Spacer(Modifier.height(6.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(18.dp))
                .background(Color.White.copy(alpha = 0.06f))
        ) {
            val w = size.width
            val h = size.height
            val start = positionMs - LANE_PAST_MS
            val end = positionMs + LANE_FUTURE_MS
            val xOf = { ms: Long -> (ms - start).toFloat() / (end - start) * w }
            val lo = range.first + keyShift
            val span = (range.last - range.first).toFloat()
            val pad = 10.dp.toPx()
            val yOf = { midi: Float ->
                (pad + (1f - (midi - lo) / span) * (h - pad * 2)).coerceIn(pad, h - pad)
            }
            val playhead = xOf(positionMs)
            val centerMidi = lo + span / 2f

            // 半音格线：每个八度的 C 一道（对齐参考项目）
            var c = ((lo + 11) / 12) * 12
            while (c <= lo + span) {
                val y = yOf(c.toFloat())
                drawLine(
                    color = Color.White.copy(alpha = 0.08f),
                    start = Offset(0f, y),
                    end = Offset(w, y),
                    strokeWidth = 1.dp.toPx()
                )
                c += 12
            }

            // 话筒轨迹按时间落到横轴上；唱准段染主色，其余画 tertiary 轨迹
            val now = SystemClock.elapsedRealtime()
            val path = Path()
            var pen = false
            var lastTime = Long.MIN_VALUE
            var currentY: Float? = null
            val bar = 6.dp.toPx()
            for (i in trail.indices) {
                val m = trail[i]
                if (m.isNaN()) {
                    pen = false
                    continue
                }
                // 采样时刻 → 歌曲时间；无时间戳时按 64ms 帧距回退
                val ts = if (i < times.size) {
                    positionMs - (now - times[i])
                } else {
                    positionMs - (trail.size - 1 - i) * 64L
                }
                if (ts < start || ts > positionMs) {
                    pen = false
                    continue
                }
                val folded = foldOctave(m, centerMidi)
                val x = xOf(ts)
                val y = yOf(folded)
                val nearest = folded.roundToInt()
                if (abs(folded - nearest) * 100f <= 35f) {
                    drawRect(
                        color = primary,
                        topLeft = Offset(x, y - bar / 2),
                        size = Size((xOf(ts + 64) - x).coerceAtLeast(2.dp.toPx()), bar)
                    )
                }
                if (pen && ts - lastTime <= 120) path.lineTo(x, y) else path.moveTo(x, y)
                pen = true
                lastTime = ts
                if (positionMs - ts < 180) currentY = y
            }
            drawPath(
                path = path,
                color = trailColor,
                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            // 播放头与当前音高圆点
            drawLine(
                color = Color.White.copy(alpha = 0.5f),
                start = Offset(playhead, 0f),
                end = Offset(playhead, h),
                strokeWidth = 1.dp.toPx()
            )
            currentY?.let {
                drawCircle(color = trailColor, radius = 5.dp.toPx(), center = Offset(playhead, it))
            }
        }
    }
}

@Composable
private fun ScoreRing(score: Int, running: Boolean) {
    val highlighter = MaterialTheme.colorScheme.primary
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(52.dp)) {
        androidx.compose.material3.CircularProgressIndicator(
            progress = { (score / 100f).coerceIn(0f, 1f) },
            modifier = Modifier.size(52.dp),
            color = highlighter,
            trackColor = Color.White.copy(alpha = 0.15f),
            strokeWidth = 5.dp
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = score.toString(),
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun ScoreMetric(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            color = Color.White,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = label,
            color = Color.White.copy(alpha = 0.55f),
            style = MaterialTheme.typography.labelSmall
        )
    }
}

@Composable
private fun ToolButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        IconButton(
            onClick = onClick,
            modifier = Modifier
                .size(46.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.1f))
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = Color.White,
                modifier = Modifier.size(24.dp)
            )
        }
        Text(
            text = label,
            color = Color.White.copy(alpha = 0.65f),
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(top = 2.dp)
        )
    }
}

private fun formatStageTime(ms: Long): String {
    if (ms <= 0) return "0:00"
    val total = ms / 1000
    val m = total / 60
    val s = total % 60
    return "%d:%02d".format(m, s)
}
