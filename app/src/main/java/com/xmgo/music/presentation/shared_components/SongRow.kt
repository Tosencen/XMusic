package com.xmgo.music.presentation.shared_components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.xmgo.music.R

/** 分段列表行圆角：组外 16dp、组内 4dp，相邻行间隔 2dp。 */
private val SegmentOuter = 16.dp
private val SegmentInner = 4.dp
val SongRowSegmentGap = 2.dp

fun songRowSegmentShape(index: Int, count: Int): Shape = when {
    index < 0 || count <= 1 -> RoundedCornerShape(SegmentOuter)
    index == 0 -> RoundedCornerShape(SegmentOuter, SegmentOuter, SegmentInner, SegmentInner)
    index == count - 1 -> RoundedCornerShape(SegmentInner, SegmentInner, SegmentOuter, SegmentOuter)
    else -> RoundedCornerShape(SegmentInner)
}

/**
 * 通用歌曲行：分段卡片风格（最小高 64dp、封面 48dp/12dp 圆角），
 * 行尾常驻三点菜单按钮 [onMoreClick]，当前播放行用 secondaryContainer 底色。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SongRow(
    title: String,
    subtitle: String,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    artworkUrl: String? = null,
    /**
     * true = 忽略 [artworkUrl]，固定用应用自带默认封面（`R.drawable.default_cover`）。
     * 本地这类源拿不到稳定封面（内嵌专辑图时有时无），统一一张比在图/占位符之间跳变更稳。
     */
    useDefaultCover: Boolean = false,
    /**
     * 正在播放行的背景闪两下。给「定位到正在播放」用（见 [ScrollToCurrentButton]）。
     */
    highlightPulse: Boolean = false,
    /** 分段位置；传 -1（默认）时四角统一 16dp。 */
    index: Int = -1,
    count: Int = 0,
    /** 榜单序号（1 起）；前三名加粗并用主色，对齐 myMusic 的榜单行。 */
    rank: Int? = null,
    /** 行尾常驻三点按钮；同时作为长按菜单的触发回调。 */
    onMoreClick: (() -> Unit)? = null,
    /** 来源不可用（如本地文件已移除）时整行淡一半，仍可点按三点菜单。 */
    dimmed: Boolean = false,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = onMoreClick,
    trailing: @Composable (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val rowModifier = if (onLongClick != null) {
        Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)
    } else {
        Modifier.clickable(onClick = onClick)
    }
    val currentBgAlpha = remember { Animatable(1f) }
    LaunchedEffect(highlightPulse) {
        if (highlightPulse && isCurrent) {
            repeat(2) {
                currentBgAlpha.animateTo(0.45f, tween(170))
                currentBgAlpha.animateTo(1f, tween(170))
            }
        }
    }
    val shape = songRowSegmentShape(index, count)
    val background = if (isCurrent) {
        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = currentBgAlpha.value)
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val content = if (isCurrent) MaterialTheme.colorScheme.onSecondaryContainer
    else MaterialTheme.colorScheme.onSurface
    val fade = if (dimmed) Modifier.alpha(0.5f) else Modifier

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(shape)
            .background(background)
            .then(rowModifier)
            .padding(
                start = 12.dp,
                end = if (onMoreClick != null || trailing != null) 2.dp else 12.dp,
                top = 8.dp,
                bottom = 8.dp
            )
    ) {
        if (rank != null) {
            Text(
                text = rank.toString(),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = if (rank <= 3) FontWeight.Black else FontWeight.Medium,
                color = if (rank <= 3) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(34.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
        }
        Box(
            modifier = fade
                .size(48.dp)
                .clip(RoundedCornerShape(12.dp))
        ) {
            if (useDefaultCover) {
                Image(
                    painter = painterResource(R.drawable.default_cover),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            } else if (artworkUrl != null) {
                val fallback = rememberVectorPainter(Icons.Rounded.MusicNote)
                AsyncImage(
                    model = artworkUrl,
                    contentDescription = null,
                    placeholder = fallback,
                    error = fallback,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            } else {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                        tint = if (isCurrent) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (isCurrent) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.4f))
                )
                PlayingBars(
                    playing = isPlaying,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f).then(fade)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Bold,
                color = content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Light,
                color = if (isCurrent) content.copy(alpha = 0.8f)
                else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        trailing?.invoke()
        if (onMoreClick != null) {
            IconButton(
                onClick = onMoreClick,
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = "更多操作：$title",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** 三条竖杠播放动画（正在播放时高度错峰跳动，暂停时静止）。 */
@Composable
private fun PlayingBars(playing: Boolean, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "playingBars")
    val fractions = List(3) { index ->
        if (playing) {
            transition.animateFloat(
                initialValue = 0.35f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 340 + index * 110, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "bar$index"
            ).value
        } else {
            0.55f
        }
    }
    Row(
        modifier = modifier.height(16.dp),
        horizontalArrangement = Arrangement.spacedBy(2.5.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        fractions.forEach { fraction ->
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .fillMaxHeight(fraction)
                    .background(Color.White, RoundedCornerShape(1.5.dp))
            )
        }
    }
}

fun formatDuration(ms: Long): String {
    val totalSeconds = ms / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return "%d:%02d".format(minutes, seconds)
}
