package com.xmgo.music.presentation.screens.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.RadioButton
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import com.xmgo.music.data.cache.CachedMusicStore
import com.xmgo.music.data.datastore.FavoritesStore
import com.xmgo.music.data.datastore.rememberAppTheme
import com.xmgo.music.data.datastore.toSongOrNull
import com.xmgo.music.lyrics.LrcParser
import com.xmgo.music.lyrics.LyricLine
import com.xmgo.music.lyrics.LyricsRepository
import com.xmgo.music.playback.PlayerController
import com.xmgo.music.playback.PlaybackQuality
import kotlin.math.roundToInt
import com.xmgo.music.presentation.shared_components.FluidBackground
import com.xmgo.music.presentation.theme.PlayerTheme
import com.xmgo.music.presentation.shared_components.stableKeys
import com.xmgo.music.utils.XmgoTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.koin.compose.getKoin

/**
 * 全屏播放页：流体取色背景 + 封面/歌词视图 + 进度与播控 + 队列面板。
 */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PlayerScreen(onNavigateUp: () -> Unit) {
    // 播放页用独立配色：固定深色 + 更鲜明的彩度（对齐 myMusic 的 PlayerTheme）
    PlayerTheme {
        PlayerScreenContent(onNavigateUp)
    }
}

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PlayerScreenContent(onNavigateUp: () -> Unit) {
    val playerController: PlayerController = getKoin().get()
    val lyricsRepository: LyricsRepository = getKoin().get()
    val state by playerController.ui.collectAsState()
    val adaptive = com.xmgo.music.presentation.adaptive.rememberAdaptiveLayout()

    // 电视环境模式：播放中 30 秒无操作进入（只显示封面、歌名、时钟）
    var ambient by remember { mutableStateOf(false) }
    var wakeTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(adaptive.isTv, state.isPlaying, wakeTick) {
        ambient = false
        if (adaptive.isTv && state.isPlaying) {
            delay(30_000)
            ambient = true
        }
    }
    // 电视首焦点落到播放/暂停按钮，遥控器方向键可移动焦点
    val playFocus = remember { FocusRequester() }
    LaunchedEffect(adaptive.isTv) {
        if (adaptive.isTv) {
            delay(500)
            runCatching { playFocus.requestFocus() }
        }
    }

    val favoritesStore: FavoritesStore = getKoin().get()
    val cachedMusicStore: CachedMusicStore = getKoin().get()
    val scope = rememberCoroutineScope()
    val favorites by favoritesStore.favorites.collectAsState(initial = emptyList())
    val cacheProgress by cachedMusicStore.progress.collectAsState()
    val cachedList by cachedMusicStore.cached.collectAsState()
    val currentSong = remember(state.current) { state.current?.toSongOrNull() }
    val isFavorite = currentSong != null && favorites.any {
        it.sourceId == currentSong.sourceId && it.rawId == currentSong.rawId
    }
    val currentMediaId = state.current?.mediaId
    val isCached = currentMediaId != null && cachedList.any {
        FavoritesStore.mediaIdOf(it.song) == currentMediaId
    }
    val isCaching = currentMediaId != null && cacheProgress.containsKey(currentMediaId)

    val context = LocalContext.current
    val view = LocalView.current
    val systemDark = isSystemInDarkTheme()
    val theme by rememberAppTheme()
    val appDark = remember(theme, systemDark) { XmgoTheme.isDark(theme, systemDark) }

    // 本页始终是深色画面：强制浅色状态栏/导航栏图标，退出时恢复主题设置。
    // key 用 appDark：主题在本页停留期间变化时 effect 重启，onDispose 读到的是最新值
    DisposableEffect(appDark) {
        val controller = context.findActivity()?.window?.let { WindowInsetsControllerCompat(it, view) }
        controller?.isAppearanceLightStatusBars = false
        controller?.isAppearanceLightNavigationBars = false
        onDispose {
            controller?.isAppearanceLightStatusBars = !appDark
            controller?.isAppearanceLightNavigationBars = !appDark
        }
    }

    val mediaId = state.current?.mediaId
    val mediaTitle = state.current?.mediaMetadata?.title?.toString()
    val mediaArtist = state.current?.mediaMetadata?.artist?.toString()
    var lyrics by remember(mediaId) { mutableStateOf(emptyList<LyricLine>()) }
    var lyricsLoading by remember(mediaId) { mutableStateOf(mediaId != null) }

    LaunchedEffect(mediaId) {
        if (mediaId == null) {
            lyrics = emptyList()
            lyricsLoading = false
            return@LaunchedEffect
        }
        lyricsLoading = true
        lyrics = lyricsRepository.load(mediaId, title = mediaTitle, artist = mediaArtist)
        lyricsLoading = false
    }

    // 歌词索引在 LyricsPane 内部收集 positionMs 计算（见下方子组合），
    // 进度条同理抽为 PlayerProgressBar——两者各自收集高频进度流，
    // 播放页主体（封面/歌名/菜单/播控）不再随 500ms 进度重组

    var showLyrics by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    var showKaraoke by remember { mutableStateOf(false) }
    var showPlaybackSettings by remember { mutableStateOf(false) }
    var showQuality by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    val quality by playerController.quality.collectAsState()
    val providerName = remember(mediaId) {
        when (mediaId?.substringBefore(':')) {
            "netease" -> "网易云音乐"
            "qq" -> "QQ音乐"
            "soda" -> "汽水音乐"
            "kugou" -> "酷狗音乐"
            "kuwo" -> "酷我音乐"
            "migu" -> "咪咕音乐"
            "apple" -> "Apple Music"
            "bilibili" -> "哔哩哔哩"
            "lx" -> "落雪音源"
            null -> ""
            else -> mediaId.substringBefore(':')
        }
    }

    BackHandler(onBack = {
        when {
            showKaraoke -> showKaraoke = false
            showQueue -> showQueue = false
            showQuality -> showQuality = false
            showPlaybackSettings -> showPlaybackSettings = false
            showLyrics -> showLyrics = false
            else -> onNavigateUp()
        }
    })

    val fallbackColors = listOf(
        MaterialTheme.colorScheme.primary,
        MaterialTheme.colorScheme.tertiary
    )
    // 视觉底部弹窗：顶部让出竖向 10%（弹窗 = 竖向 90%，间距含状态栏余量），
    // 内容区圆角上浮，画布只画内容区 → 圆角边缘即弹窗分界
    val topGap = androidx.compose.ui.platform.LocalConfiguration.current.let {
        androidx.compose.ui.unit.Dp(it.screenHeightDp * 0.10f)
    }
    // 把手拖拽跟手位移（下滑关闭：过阈值退出，否则弹簧回位）
    val sheetDrag = remember { androidx.compose.animation.core.Animatable(0f) }
    // scrim 在 Nav 层独立淡入淡出（不跟弹窗滑动）——拖拽进度写共享状态供其衰减透明度
    androidx.compose.runtime.LaunchedEffect(sheetDrag.value) {
        com.xmgo.music.playback.PlayerSheetState.dragProgress.floatValue =
            (sheetDrag.value / 330f).coerceIn(0f, 1f)
    }
    FluidBackground(
        artworkUri = state.current?.mediaMetadata?.artworkUri,
        fallbackColors = fallbackColors,
        modifier = Modifier
            .fillMaxSize()
            .offset { androidx.compose.ui.unit.IntOffset(0, sheetDrag.value.roundToInt()) }
            .padding(top = topGap)
            .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
    )

    // 触摸拦截层：本页是浮在首页/列表之上的弹层，非按钮区域（空白、封面外的背景）
    // 如果没有 handler，触摸会**穿透到下层页面**，表现为"点了播放页却把下面的歌单点开了"。
    //
    // 关键：拦截层要作为**内容的兄弟、放在内容之下**，不能挂在内容根上——
    // 挂根上会连内层按钮的事件一起吃掉（实测播放/暂停、顶部关闭区全失效）。
    // 兄弟层的命中测试是确定的：内层按钮有 handler 会被先命中，没人要的事件才落到这层。
    Box(
        modifier = Modifier
            .fillMaxSize()
            .offset { androidx.compose.ui.unit.IntOffset(0, sheetDrag.value.roundToInt()) }
            .padding(top = topGap)
            .pointerInput(Unit) {
                detectTapGestures { /* 吞掉点击，不做任何事 */ }
            }
    )

    // 封面从屏幕顶端铺起；返回按钮悬浮于封面左上
    Column(
        modifier = Modifier
            .fillMaxSize()
            .offset { androidx.compose.ui.unit.IntOffset(0, sheetDrag.value.roundToInt()) }
            .padding(top = topGap)
            .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
    ) {

        // 中部：封面（铺满置顶）或 歌词
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            val boxMaxHeight = maxHeight
            if (adaptive.isBookPosture) {
                // 折叠屏书本姿态：左页封面与控制，右页整页歌词
                Row(modifier = Modifier.fillMaxSize()) {
                    PlayerCoverPane(
                        artwork = state.current?.mediaMetadata?.artworkUri,
                        title = state.current?.mediaMetadata?.title?.toString() ?: "未在播放",
                        artist = state.current?.mediaMetadata?.artist?.toString() ?: "",
                        songKey = state.current?.mediaId.orEmpty(),
                        playing = state.isPlaying,
                        onOpenLyrics = {},
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        LyricsPane(
                            lyrics = lyrics,
                            loading = lyricsLoading,
                            halfViewport = boxMaxHeight / 2,
                            onSeek = { position -> playerController.seekTo(position) },
                            playerController = playerController,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            } else
            AnimatedContent(
                targetState = showLyrics,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "playerCenter"
            ) { asLyrics ->
                if (!asLyrics) {
                    PlayerCoverPane(
                        artwork = state.current?.mediaMetadata?.artworkUri,
                        title = state.current?.mediaMetadata?.title?.toString() ?: "未在播放",
                        artist = state.current?.mediaMetadata?.artist?.toString() ?: "",
                        songKey = state.current?.mediaId.orEmpty(),
                        playing = state.isPlaying,
                        onOpenLyrics = { showLyrics = true }
                    )
                } else {
                    Box(modifier = Modifier.fillMaxSize()) {
                        // 歌词模式：整屏歌词（顶部不显示歌名）。
                        // 左下角封面切换/右下角收起按钮在 AnimatedContent 外常驻，见下方
                        LyricsPane(
                            lyrics = lyrics,
                            loading = lyricsLoading,
                            halfViewport = boxMaxHeight / 2,
                            onSeek = { position -> playerController.seekTo(position) },
                            playerController = playerController,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
            // 顶部栏（对齐参考项目）：音源 + 当前音质 pill，右侧「更多」菜单
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color.Black.copy(alpha = 0.35f))
                        .clickable { showQuality = true }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.HighQuality,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = listOf(providerName, PlaybackQuality.labelOf(quality))
                            .filter { it.isNotBlank() }.joinToString(" · "),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.weight(1f))
                Box {
                    IconButton(
                        onClick = { showMoreMenu = true },
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.35f))
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "更多操作",
                            tint = Color.White
                        )
                    }
                    DropdownMenu(
                        expanded = showMoreMenu,
                        onDismissRequest = { showMoreMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("播放音质（${PlaybackQuality.labelOf(quality)}）") },
                            leadingIcon = { Icon(Icons.Rounded.HighQuality, null) },
                            onClick = {
                                showMoreMenu = false
                                showQuality = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("播放设置（倍速 / 睡眠定时）") },
                            leadingIcon = { Icon(Icons.Rounded.Speed, null) },
                            onClick = {
                                showMoreMenu = false
                                showPlaybackSettings = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(if (showLyrics) "显示封面" else "全屏歌词") },
                            leadingIcon = { Icon(Icons.Rounded.Lyrics, null) },
                            onClick = {
                                showMoreMenu = false
                                showLyrics = !showLyrics
                            }
                        )
                        if (currentSong != null) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        when {
                                            isCached -> "已缓存到本机"
                                            isCaching -> "正在缓存…"
                                            else -> "缓存到本机"
                                        }
                                    )
                                },
                                leadingIcon = { Icon(Icons.Rounded.Download, null) },
                                onClick = {
                                    showMoreMenu = false
                                    if (!isCached && !isCaching) {
                                        cachedMusicStore.cacheAsync(currentSong)
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(if (isFavorite) "取消收藏" else "收藏") },
                                leadingIcon = {
                                    Icon(
                                        if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                        null
                                    )
                                },
                                onClick = {
                                    showMoreMenu = false
                                    scope.launch { favoritesStore.setFavorite(currentSong, !isFavorite) }
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("K 歌伴唱") },
                            leadingIcon = { Icon(Icons.Rounded.Mic, null) },
                            onClick = {
                                showMoreMenu = false
                                showKaraoke = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("播放队列（${state.queue.size} 首）") },
                            leadingIcon = { Icon(Icons.Rounded.QueueMusic, null) },
                            onClick = {
                                showMoreMenu = false
                                showQueue = true
                            }
                        )
                    }
                }
            }
            // 「词/图」切换：与右下角收起按钮同一水平线、位于封面/歌词下方左侧（一左一右）。
            // 封面态显示歌词图标进歌词（点封面也可进）；歌词态显示封面图标切回
            IconButton(
                onClick = { showLyrics = !showLyrics },
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(12.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.35f))
            ) {
                Icon(
                    imageVector = if (showLyrics) Icons.Rounded.Album else Icons.Rounded.Lyrics,
                    contentDescription = if (showLyrics) "显示封面" else "显示歌词",
                    tint = Color.White,
                    modifier = Modifier.size(26.dp)
                )
            }
            // 收起按钮：中心区右下角（与左下歌词/封面切换同一水平线），向下箭头收起整个播放页
            IconButton(
                onClick = onNavigateUp,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(12.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.35f))
            ) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = "收起播放页",
                    tint = Color.White,
                    modifier = Modifier.size(28.dp)
                )
            }
            // 顶部 scrim 区点击关闭：负偏移盖住弹窗上方的 scrim 带
            // （本 Box 的父顶=弹窗顶，不能正向 padding topGap——会双重偏移）
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .offset(y = -topGap)
                    .height(topGap)
                    .clickable(onClick = onNavigateUp)
            )
            // 下滑把手：命中区大于横条（好按），拖动整个弹窗跟手下移，
            // 过阈值关闭、不足弹簧回位（与下滑关闭手势同语义）
            Box(
                contentAlignment = Alignment.TopCenter,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .width(64.dp)
                    .height(32.dp)
                    .pointerInput(Unit) {
                        var totalDrag = 0f
                        val threshold = 120.dp.toPx()
                        detectVerticalDragGestures(
                            onDragStart = { totalDrag = 0f },
                            onDragEnd = {
                                if (totalDrag > threshold) {
                                    // 弹层 exit（slideOut+fadeOut）接管滑出观感
                                    onNavigateUp()
                                } else {
                                    scope.launch {
                                        sheetDrag.animateTo(
                                            0f,
                                            androidx.compose.animation.core.spring()
                                        )
                                    }
                                }
                            },
                            onVerticalDrag = { _, dragAmount ->
                                totalDrag += dragAmount
                                if (dragAmount > 0f) {
                                    scope.launch {
                                        sheetDrag.snapTo(
                                            (sheetDrag.value + dragAmount).coerceAtLeast(0f)
                                        )
                                    }
                                }
                            }
                        )
                    }
            ) {
                Box(
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .width(36.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color.White.copy(alpha = 0.8f))
                )
            }
        }

        // 进度条：波浪样式 + 透明 Slider 保留拖动（子组合内收集高频进度流）
        PlayerProgressBar(
            durationMs = state.durationMs,
            playerController = playerController
        )

        // 播控
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 28.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = playerController::toggleShuffle) {
                Icon(
                    imageVector = Icons.Rounded.Shuffle,
                    contentDescription = "随机播放",
                    tint = if (state.shuffleEnabled) Color.White else Color.White.copy(alpha = 0.5f)
                )
            }
            IconButton(onClick = playerController::previous) {
                Icon(
                    imageVector = Icons.Rounded.SkipPrevious,
                    contentDescription = "上一首",
                    tint = Color.White,
                    modifier = Modifier.size(36.dp)
                )
            }
            val showLoading = com.xmgo.music.presentation.shared_components.rememberDelayedLoading(state.buffering)
            FilledIconButton(
                onClick = playerController::togglePlayPause,
                modifier = Modifier
                    .size(72.dp)
                    .focusRequester(playFocus),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = Color.White,
                    contentColor = Color.Black
                )
            ) {
                // 加载态同样走 [rememberDelayedLoading]，跟 MiniPlayer 一致：
                // 预缓冲的短抖动不闪转圈
                if (showLoading) {
                    com.xmgo.music.presentation.shared_components.InlineLoadingIndicator(
                        modifier = Modifier.size(30.dp),
                        color = Color.Black
                    )
                } else {
                    Icon(
                        imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (state.isPlaying) "暂停" else "播放",
                        modifier = Modifier.size(40.dp)
                    )
                }
            }
            IconButton(onClick = playerController::next) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = "下一首",
                    tint = Color.White,
                    modifier = Modifier.size(36.dp)
                )
            }
            IconButton(onClick = {
                // 列表/随机已在左侧切换；此处仅在 顺序 与 单曲循环 间切换
                val next = when (state.repeatMode) {
                    androidx.media3.common.Player.REPEAT_MODE_ONE ->
                        androidx.media3.common.Player.REPEAT_MODE_OFF
                    else -> androidx.media3.common.Player.REPEAT_MODE_ONE
                }
                playerController.setRepeatMode(next)
            }) {
                val repeatOn = state.repeatMode == androidx.media3.common.Player.REPEAT_MODE_ONE
                Icon(
                    imageVector = if (repeatOn) {
                        Icons.Rounded.RepeatOne
                    } else {
                        Icons.Rounded.Repeat
                    },
                    contentDescription = if (repeatOn) "单曲循环，点击切回顺序播放" else "顺序播放，点击切换单曲循环",
                    tint = if (repeatOn) Color.White else Color.White.copy(alpha = 0.5f)
                )
            }
        }

        // 下载 + 收藏 + 队列：播控行下方（居中）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(top = 2.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(32.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (currentSong != null) {
                IconButton(onClick = {
                    val mediaId = currentMediaId ?: return@IconButton
                    if (!isCached && !isCaching) {
                        cachedMusicStore.cacheAsync(currentSong)
                    }
                }) {
                    when {
                        isCaching -> {
                            val pct = cacheProgress[currentMediaId]?.fraction ?: -1f
                            if (pct >= 0f) {
                                CircularProgressIndicator(
                                    progress = { pct },
                                    modifier = Modifier.size(24.dp),
                                    color = Color.White,
                                    trackColor = Color.White.copy(alpha = 0.3f),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                com.xmgo.music.presentation.shared_components.InlineLoadingIndicator(
                                    modifier = Modifier.size(24.dp),
                                    color = Color.White
                                )
                            }
                        }
                        isCached -> Icon(
                            imageVector = Icons.Rounded.DownloadDone,
                            contentDescription = "已缓存",
                            tint = Color.White
                        )
                        else -> Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = "缓存该音乐",
                            tint = Color.White.copy(alpha = 0.75f)
                        )
                    }
                }
                IconButton(onClick = {
                    val song = currentSong
                    scope.launch { favoritesStore.setFavorite(song, !isFavorite) }
                }) {
                    Icon(
                        imageVector = if (isFavorite) {
                            Icons.Rounded.Favorite
                        } else {
                            Icons.Rounded.FavoriteBorder
                        },
                        contentDescription = "收藏",
                        tint = if (isFavorite) Color.White else Color.White.copy(alpha = 0.75f)
                    )
                }
            }
            // 倍速/睡眠定时功能暂时注释（2026-10-16，按需求下线，代码保留可恢复）
            // IconButton(onClick = { showPlaybackSettings = true }) {
            //     Icon(
            //         imageVector = Icons.Rounded.Speed,
            //         contentDescription = "播放设置",
            //         tint = if (playerController.sleepRemainingMs.value > 0) {
            //             MaterialTheme.colorScheme.primary
            //         } else {
            //             Color.White.copy(alpha = 0.75f)
            //         }
            //     )
            // }
            IconButton(onClick = { showKaraoke = true }) {
                Icon(
                    imageVector = Icons.Rounded.Mic,
                    contentDescription = "K 歌伴唱",
                    tint = Color.White.copy(alpha = 0.75f)
                )
            }
            IconButton(onClick = { showQueue = true }) {
                Icon(
                    imageVector = Icons.Rounded.QueueMusic,
                    contentDescription = "播放队列",
                    tint = Color.White
                )
            }
        }
    }

    if (showKaraoke) {
        KaraokeStage(
            title = mediaTitle,
            artist = mediaArtist,
            lyrics = lyrics,
            loading = lyricsLoading,
            playerController = playerController,
            onClose = { showKaraoke = false }
        )
    }

    if (ambient) {
        AmbientOverlay(
            artwork = state.current?.mediaMetadata?.artworkUri,
            title = state.current?.mediaMetadata?.title?.toString() ?: "正在播放",
            artist = state.current?.mediaMetadata?.artist?.toString() ?: "",
            onWake = {
                ambient = false
                wakeTick++
            }
        )
    }

    if (showQueue) {
        QueueSheet(
            queue = state.queue,
            currentMediaId = state.current?.mediaId,
            isPlaying = state.isPlaying,
            shuffleEnabled = state.shuffleEnabled,
            onToggleShuffle = { playerController.toggleShuffle() },
            onSelect = { index ->
                playerController.seekToIndex(index)
                showQueue = false
            },
            onDismiss = { showQueue = false }
        )
    }

    if (showPlaybackSettings) {
        PlaybackSettingsSheet(
            playerController = playerController,
            onDismiss = { showPlaybackSettings = false }
        )
    }

    if (showQuality) {
        QualitySheet(
            title = mediaTitle,
            artist = mediaArtist,
            providerName = providerName,
            current = quality,
            onSelect = { value ->
                playerController.setQuality(value)
                showQuality = false
            },
            onDismiss = { showQuality = false }
        )
    }
}

/** 播放音质选择面板：对齐参考项目的「播放音质」页，列出四个档位并标注当前。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QualitySheet(
    title: String?,
    artist: String?,
    providerName: String,
    current: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp)
        ) {
            Text(
                text = "播放音质",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (!title.isNullOrBlank()) {
                Text(
                    text = listOfNotNull(title, artist).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            Spacer(Modifier.height(16.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PlaybackQuality.options.forEach { option ->
                    val selected = option.value == current
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                if (selected) MaterialTheme.colorScheme.secondaryContainer
                                else MaterialTheme.colorScheme.surfaceContainer
                            )
                            .clickable { onSelect(option.value) }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                            contentDescription = null,
                            tint = if (selected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = option.label,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = option.hint,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (selected) {
                            Text(
                                text = "当前",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = "音质由当前音源（${providerName.ifBlank { "在线音源" }}）提供：无损 / Hi-Res 需要平台账号支持，取不到时会自动回退到可用档位。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QueueSheet(
    queue: List<MediaItem>,
    currentMediaId: String?,
    isPlaying: Boolean,
    shuffleEnabled: Boolean,
    onToggleShuffle: () -> Unit,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val listState = rememberLazyListState()
    val currentIndex = queue.indexOfFirst { it.mediaId == currentMediaId }
    // 打开即定位到正在播放：弹窗是临时上下文，点开队列十有八九是想看
    // 「现在播到哪、接下来是什么」。跟列表页的 ScrollToCurrentButton 不同，
    // 这里该**自动**定位——不该再要用户点一下。
    LaunchedEffect(Unit) {
        if (currentIndex >= 0) listState.scrollToItem(currentIndex)
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        // 高度随队列长度自适应，上限取屏高 72%：小屏不溢出、大屏不浪费。
        // 原来写死 540dp，小屏/横屏下会撑出去裁掉底部。
        val maxH = LocalConfiguration.current.screenHeightDp.dp * 0.72f
        val desiredH = 56.dp * queue.size.coerceIn(1, 9) + 88.dp
        // 定位后给当前行闪两下：滚到位只是"到了"，一闪才知道是哪行
        var locatePulse by remember { mutableStateOf(false) }
        Box(modifier = Modifier.fillMaxWidth().height(desiredH.coerceAtMost(maxH))) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = "播放队列", style = MaterialTheme.typography.titleMedium)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "${queue.size} 首",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    com.xmgo.music.presentation.shared_components.PlayModeToggleIcon(
                        shuffleEnabled = shuffleEnabled,
                        onToggle = onToggleShuffle
                    )
                }
            }
            if (queue.isEmpty()) {
                Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Text(
                        text = "队列为空",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                // 当前行底色：平时 0.45，被「定位」跳转后闪两下提醒
                val rowBgAlpha = remember { androidx.compose.animation.core.Animatable(0.45f) }
                LaunchedEffect(locatePulse) {
                    if (locatePulse) {
                        repeat(2) {
                            rowBgAlpha.animateTo(0.95f, tween(170))
                            rowBgAlpha.animateTo(0.45f, tween(170))
                        }
                    }
                }
                // 队列 key 预计算：混 index 会让随机播放/增删时整列 key 全变（全量重绑）；
                // 去重计数既保证同一首歌重复入队时 key 唯一，又让未变动项保留组合状态
                val queueKeys = remember(queue) { stableKeys(queue) { it.mediaId } }
                LazyColumn(state = listState, modifier = Modifier.weight(1f)) {
                    itemsIndexed(queue, key = { index, _ -> queueKeys[index] }) { index, item ->
                        val isCurrent = item.mediaId == currentMediaId
                        val durationMs = item.mediaMetadata.durationMs ?: 0L
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    // 当前行加圆角底色：原来只染文字，跟 SongRow 的高亮差太远，
                                    // 滚到远处几乎认不出哪首在播
                                    if (isCurrent) {
                                        Modifier
                                            .padding(horizontal = 8.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(
                                                MaterialTheme.colorScheme.secondaryContainer
                                                    .copy(alpha = rowBgAlpha.value)
                                            )
                                    } else {
                                        Modifier
                                    }
                                )
                                .clickable { onSelect(index) }
                                .padding(horizontal = 24.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (isCurrent) {
                                com.xmgo.music.presentation.shared_components.AnimatedEqIcon(
                                    isPlaying = isPlaying,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            } else {
                                Text(
                                    text = "${index + 1}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.width(24.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.mediaMetadata.title?.toString() ?: "未知歌曲",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = if (isCurrent) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = item.mediaMetadata.artist?.toString() ?: "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (durationMs > 0) {
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = formatTime(durationMs),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.navigationBarsPadding())
        }
        // 定位到正在播放：滚远了想回来，跟列表页同一套语义（该行不在视口内才显示）
        com.xmgo.music.presentation.shared_components.ScrollToCurrentButton(
            listState = listState,
            currentIndex = currentIndex,
            onLocated = {
                // 先清一次再置位，保证连续点两次也能重新触发脉冲
                locatePulse = false
                locatePulse = true
            },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = 24.dp)
        )
        }
    }
}

/**
 * 播放页中部封面 + 歌名 + 歌手。
 * 普通模式用于封面/歌词切换的封面态，折叠屏书本姿态用于左页。
 */
@Composable
private fun PlayerCoverPane(
    artwork: Any?,
    title: String,
    artist: String,
    songKey: String,
    playing: Boolean,
    onOpenLyrics: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxSize()) {
        Spacer(modifier = Modifier.weight(1f))
        Box(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .fillMaxWidth(0.78f)
                .aspectRatio(1f)
                .clickable(onClick = onOpenLyrics)
        ) {
            DynamicCoverStage(
                artwork = artwork,
                title = title,
                songKey = songKey.ifBlank { title },
                playing = playing,
                modifier = Modifier.fillMaxSize()
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 32.dp)
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = artist,
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = 0.65f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 32.dp)
        )
        Spacer(modifier = Modifier.weight(1.15f))
    }
}

private fun formatTime(ms: Long): String {
    if (ms <= 0) return "0:00"
    val total = ms / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/**
 * 播放进度条（波浪 + 透明 Slider 拖动）。
 * 独立收集高频 [PlayerController.positionMs] 流：进度每 500ms 变化时
 * 只有本组合重组，播放页主体（封面/歌名/播控）不再整体重组。
 */
@Composable
private fun PlayerProgressBar(
    durationMs: Long,
    playerController: PlayerController
) {
    val positionMs by playerController.positionMs.collectAsState()
    var scrubbing by remember { mutableStateOf(false) }
    var scrubPosition by remember { mutableFloatStateOf(0f) }
    val displayPosition = if (scrubbing) scrubPosition.toLong() else positionMs

    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
        Box(contentAlignment = Alignment.Center) {
            LinearWavyProgressIndicator(
                progress = {
                    if (durationMs > 0) {
                        displayPosition.toFloat() / durationMs.toFloat()
                    } else {
                        0f
                    }
                },
                color = Color.White,
                trackColor = Color.White.copy(alpha = 0.3f),
                amplitude = { 0.22f },
                wavelength = 36.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(28.dp)
            )
            Slider(
                value = displayPosition.toFloat(),
                onValueChange = { value ->
                    scrubbing = true
                    scrubPosition = value
                },
                onValueChangeFinished = {
                    playerController.seekTo(scrubPosition.toLong())
                    scrubbing = false
                },
                valueRange = 0f..(durationMs.coerceAtLeast(1)).toFloat(),
                enabled = durationMs > 0,
                colors = SliderDefaults.colors(
                    activeTrackColor = Color.Transparent,
                    inactiveTrackColor = Color.Transparent
                ),
                thumb = { }
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = formatTime(displayPosition),
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.7f)
            )
            Text(
                text = formatTime(durationMs),
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.7f)
            )
        }
    }
}

/**
 * 歌词面板：独立高频 tick（120ms）读实时进度算当前行索引，
 * 只在切行时重组（positionMs 流 500ms 粒度会慢一句，不能用）。
 */
@Composable
private fun LyricsPane(
    lyrics: List<LyricLine>,
    loading: Boolean,
    halfViewport: androidx.compose.ui.unit.Dp,
    onSeek: (Long) -> Unit,
    playerController: PlayerController,
    modifier: Modifier = Modifier
) {
    var lyricIndex by remember(lyrics) {
        mutableIntStateOf(LrcParser.currentIndex(lyrics, playerController.livePositionMs()))
    }
    LaunchedEffect(lyrics) {
        while (isActive) {
            val idx = LrcParser.currentIndex(lyrics, playerController.livePositionMs())
            if (idx != lyricIndex) lyricIndex = idx
            delay(120)
        }
    }
    LyricsView(
        lines = lyrics,
        currentIndex = if (loading) -2 else lyricIndex,
        halfViewport = halfViewport,
        onSeek = onSeek,
        modifier = modifier
    )
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
