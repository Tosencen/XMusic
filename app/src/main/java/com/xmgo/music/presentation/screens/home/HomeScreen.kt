package com.xmgo.music.presentation.screens.home

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.carousel.HorizontalMultiBrowseCarousel
import androidx.compose.material3.carousel.rememberCarouselState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.xmgo.music.data.datastore.rememberPrimarySource
import com.xmgo.music.data.cache.CachedMusicStore
import com.xmgo.music.playback.PlayerController
import com.xmgo.music.plugin.PluginManager
import com.xmgo.music.plugin.model.AccountInfo
import com.xmgo.music.plugin.model.HomeContent
import com.xmgo.music.plugin.model.OnlinePlaylist
import com.xmgo.music.plugin.model.Song
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import com.xmgo.music.presentation.login.LoginDialog
import com.xmgo.music.presentation.navigation.Screen
import com.xmgo.music.presentation.shared_components.CircleBackdropWavyIndicator
import com.xmgo.music.presentation.shared_components.MiniPlayerBottomReserve
import com.xmgo.music.presentation.shared_components.ResolvingIndicator
import com.xmgo.music.presentation.shared_components.ProviderChipsRow
import com.xmgo.music.presentation.shared_components.SongActionsMenu
import com.xmgo.music.presentation.shared_components.stableKeys
import com.xmgo.music.presentation.shared_components.SongRow
import com.xmgo.music.presentation.shared_components.SongRowSegmentGap
import com.xmgo.music.presentation.shared_components.rememberStagedPlayer
import java.util.Calendar
import org.koin.compose.getKoin
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.toShape
import androidx.compose.material.icons.rounded.Leaderboard

/** 榜单轮播里最多放几张，其余进「更多榜单」网格（对齐 myMusic 的 CAROUSEL_COUNT）。 */
private const val CHART_CAROUSEL_COUNT = 5

/**
 * 榜单区默认展示的条数（NO.1 大卡 + N-1 行）。
 *
 * 榜单动辄几十首，默认全量铺开会把下面的「每日推荐」区挤出屏幕；
 * 只留前 3 条 + 「展开全部」开关，用户想看全榜时自己点开。
 */
private const val CHART_PREVIEW_COUNT = 3

/** 榜单来源显示名（榜单由宿主内置直连各平台，与插件音源无关）。 */
private fun chartSourceName(sourceId: String): String = when (sourceId) {
    "netease" -> "网易云音乐"
    "qq" -> "QQ音乐"
    else -> sourceId
}

/** 首页副标：榜单来源 + 更新时间（对齐 myMusic 的「网易云音乐 · 1 分钟前更新」）。 */
private fun chartSourceLabel(charts: List<com.xmgo.music.data.charts.Chart>): String {
    if (charts.isEmpty()) return "暂无榜单内容"
    val sources = charts.map { it.sourceId }.distinct().map(::chartSourceName)
    return "${sources.joinToString(" + ")} · 刚刚更新"
}

/**
 * 首页：右上角问候大标题 + 在线推荐内容（home handler：分组货架 / 推荐歌单 / 每日歌曲）。
 * 顶栏：左搜索、右收藏/设置；本地音乐等入口在 设置 → 音乐库。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onNavigateToSearch: () -> Unit,
    onNavigateToFavorites: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateTo: (Screen) -> Unit = {},
    onNavigateToDetail: (kind: String, sourceId: String, id: String, title: String) -> Unit,
    playerController: PlayerController = getKoin().get(),
    pluginManager: PluginManager = getKoin().get()
) {
    val context = LocalContext.current

    // 响应式监听已装插件：首启后台下载完成后自动出现，无需重启
    val plugins by pluginManager.pluginsFlow.collectAsState()
    // 主音源优先（优先识别并展示该音源），其次首个声明 home 能力的插件
    var primarySource by rememberPrimarySource()
    val primary = remember(plugins, primarySource) {
        plugins.find { it.id == primarySource && pluginManager.hasCapability(it.id, "home") }
            ?: plugins.firstOrNull { pluginManager.hasCapability(it.id, "home") }
            ?: plugins.firstOrNull()
    }

    // 跨页面返回命中缓存则直接展示，避免每次都重新 home()
    val homeStore: HomeContentStore = getKoin().get()
    val cached = homeStore.cache.value

    var homeContent by remember { mutableStateOf<HomeContent?>(cached.content) }
    var loading by remember { mutableStateOf(cached.content == null) }
    var error by remember { mutableStateOf<String?>(null) }
    // rememberSaveable：返回本页时恢复 tick 值，缓存判定（refreshTick == snapshot.tick）
    // 才能命中——plain remember 返回重建后归 0，会被误判为需要重新拉取
    var refreshTick by rememberSaveable { mutableIntStateOf(0) }
    var showLogin by remember { mutableStateOf(false) }
    var account by remember { mutableStateOf<AccountInfo?>(cached.account) }
    // 当前展示内容所属音源：切主音源才清空旧内容，同音源下拉刷新保留旧内容原地换新
    var loadedSourceId by remember {
        mutableStateOf<String?>(if (cached.content != null) cached.primaryId else null)
    }
    val cachedMusicStore: CachedMusicStore = getKoin().get()
    val staged = rememberStagedPlayer(pluginManager, playerController, cachedMusicStore)
    var actionsSong by remember { mutableStateOf<Song?>(null) }

    // 榜单（宿主直连公开榜单接口，歌曲仍走插件解析）
    val chartRepository: com.xmgo.music.data.charts.ChartRepository = getKoin().get()
    var charts by remember { mutableStateOf<List<com.xmgo.music.data.charts.Chart>>(emptyList()) }
    var selectedChartId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        charts = runCatching { chartRepository.charts() }.getOrDefault(emptyList())
    }

    val playerState by playerController.ui.collectAsState()

    LaunchedEffect(primary?.id, refreshTick) {
        val snapshot = homeStore.cache.value
        if (refreshTick == snapshot.tick &&
            primary?.id == snapshot.primaryId &&
            snapshot.content != null
        ) {
            homeContent = snapshot.content
            account = snapshot.account
            loadedSourceId = snapshot.primaryId
            loading = false
            error = null
            return@LaunchedEffect
        }
        if (primary == null) {
            loading = false
            homeContent = null
            return@LaunchedEffect
        }
        val sourceChanged = loadedSourceId != primary.id
        // 仅切主音源时清空旧音源内容（失败时展示错误而非残留旧内容）；
        // 同音源下拉刷新保留旧内容，加载完成原地替换
        if (sourceChanged) {
            homeContent = null
            account = null
        }
        loading = true
        error = null
        runCatching { pluginManager.providerFor(primary.id).home(limit = 12) }
            .onSuccess {
                homeContent = it
                loadedSourceId = primary.id
            }
            .onFailure {
                // 取消（页面离开/主音源切换重启）不当作加载失败展示
                if (it is kotlinx.coroutines.CancellationException) throw it
                if (sourceChanged || homeContent == null) {
                    error = it.message ?: it.toString()
                } else {
                    // 刷新失败：保留旧内容，顶部 Toast 提示
                    Toast
                        .makeText(context, "刷新失败：${it.message ?: it.toString()}", Toast.LENGTH_SHORT)
                        .show()
                }
            }
        loading = false
        account = runCatching { pluginManager.accountInfo(primary.id) }.getOrNull()
        // 仅在内容确实属于当前音源时写缓存，避免把加载失败的空/旧内容标记为该音源的新鲜缓存
        if (loadedSourceId == primary.id) {
            homeStore.cache.value = HomeCache(
                primaryId = primary.id,
                content = homeContent,
                account = account,
                tick = refreshTick
            )
        }
    }

    Scaffold(
        topBar = {
            // 参考项目的 PageScaffold：图标行在上、大标题 + 副标在下（手机版大标题布局）
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(top = 4.dp, bottom = 4.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.End,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 4.dp)
                ) {
                    IconButton(onClick = { refreshTick++ }) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "刷新榜单"
                        )
                    }
                    IconButton(onClick = onNavigateToSettings) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "设置"
                        )
                    }
                }
                Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                    Text(
                        text = "榜单",
                        style = MaterialTheme.typography.displaySmall
                            .copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        // 副标写**榜单来源**（榜单是宿主内置直连网易云/QQ 的），
                        // 不是上面那排音源 chips 选中的推荐源 —— 写错会让人以为榜单来自那个源
                        text = chartSourceLabel(charts),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    ) { padding ->
        val refreshState = rememberPullToRefreshState()
        var refreshing by remember { mutableStateOf(false) }
        LaunchedEffect(loading) {
            if (!loading) refreshing = false
        }
        // 跟手位移：PullToRefreshBox 默认 indicator 是浮层、不推内容（社区大量抱怨的非 iOS 行为），
        // 这里用 distanceFraction 驱动内容整体下移，与官方 indicator 的位移阈值保持一致，
        // 松手回弹；indicator 本身用官方默认实现（自带 translationY + 旋转 + 缩放动画）。
        val thresholdPx = with(LocalDensity.current) { PullToRefreshDefaults.PositionalThreshold.toPx() }
        val contentOffsetPx = refreshState.distanceFraction * thresholdPx
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            val content = homeContent
            PullToRefreshBox(
                isRefreshing = refreshing,
                state = refreshState,
                onRefresh = {
                    // 保留旧内容原地刷新，不走全屏 loading（内容跟手弹回后静默换新）
                    refreshing = true
                    loading = true
                    error = null
                    refreshTick++
                },
                modifier = Modifier.fillMaxSize(),
                indicator = {
                    PullToRefreshDefaults.Indicator(
                        state = refreshState,
                        isRefreshing = refreshing,
                        modifier = Modifier.align(Alignment.TopCenter)
                    )
                }
            ) {
                // 下拉时背景层渐显（Expressive 的 pull-to-refresh 容器色变化）。
                // 背景层与内容层分开：alpha 只作用在背景上，内容保持完全不透明。
                Box(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                alpha = (refreshState.distanceFraction * 0.7f).coerceIn(0f, 1f)
                            }
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    )
                Box(modifier = Modifier.offset { IntOffset(0, contentOffsetPx.toInt()) }) {
                when {
                    loading && content == null -> Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircleBackdropWavyIndicator(
                            modifier = Modifier.offset(y = (-96).dp)
                        )
                    }

                primary == null -> EmptyState(
                    title = "未安装音源插件",
                    hint = "在 设置 → 插件管理 安装 .qplug 音源后，这里会显示在线推荐内容"
                )

                error != null && content == null -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = error ?: "加载失败",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        TextButton(onClick = { refreshTick++ }) { Text("重试") }
                    }
                }

                content != null -> HomeContentList(
                    content = content,
                    sourceId = primary.id,
                    plugins = plugins,
                    selectedSourceId = primary.id,
                    charts = charts,
                    selectedChartId = selectedChartId,
                    playerState = playerState,
                    canLogin = pluginManager.hasCapability(primary.id, "login"),
                    onLogin = { showLogin = true },
                    onOpenPlaylist = { pl ->
                        onNavigateToDetail("playlist", primary.id, pl.id, pl.name)
                    },
                    onPlaySong = { index -> staged.playAt(content.songs, index) },
                    onSelectSource = { id -> primarySource = id },
                    onOpenOnlinePlaylists = { onNavigateTo(Screen.OnlinePlaylists) },
                    onSelectChart = { id -> selectedChartId = id },
                    onPlayChart = { chart, index ->
                        if (index in chart.songs.indices) staged.playAt(chart.songs, index)
                    },
                    onLongPressSong = { actionsSong = it },
                    actionsSong = actionsSong,
                    onDismissActions = { actionsSong = null },
                    onNavigateTo = onNavigateTo
                )

                else -> Box(
                    // 底部预留 MiniPlayer 悬浮区（与列表 contentPadding 一致），
                    // 空状态块在可见区域（MiniPlayer 上方）上下居中，而非全屏几何居中
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = MiniPlayerBottomReserve),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "暂无推荐内容",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "登录音源账号后可查看每日推荐与个性化歌单",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                        if (primary != null && pluginManager.hasCapability(primary.id, "login")) {
                            FilledTonalButton(
                                onClick = { showLogin = true },
                                modifier = Modifier.padding(top = 16.dp)
                            ) { Text("登录音源账号") }
                        }
                        TextButton(
                            onClick = { refreshTick++ },
                            modifier = Modifier.padding(top = 4.dp)
                        ) { Text("刷新") }
                    }
                }
                }
                }
                }
            }
        }
    }

    ResolvingIndicator(staged.resolving)

    if (showLogin && primary != null && pluginManager.hasCapability(primary.id, "login")) {
        LoginDialog(
            pluginId = primary.id,
            pluginName = primary.name,
            onDismiss = { showLogin = false },
            onSessionChanged = { refreshTick++ },
            pluginManager = pluginManager
        )
    }
}

@Composable
private fun HomeContentList(
    content: HomeContent,
    sourceId: String,
    plugins: List<com.xmgo.music.plugin.model.InstalledPlugin>,
    selectedSourceId: String?,
    charts: List<com.xmgo.music.data.charts.Chart> = emptyList(),
    selectedChartId: String? = null,
    playerState: PlayerController.UiState,
    canLogin: Boolean = false,
    onLogin: () -> Unit = {},
    onOpenPlaylist: (OnlinePlaylist) -> Unit,
    onPlaySong: (Int) -> Unit,
    onSelectSource: (String) -> Unit = {},
    onOpenOnlinePlaylists: () -> Unit = {},
    onSelectChart: (String) -> Unit = {},
    onPlayChart: (com.xmgo.music.data.charts.Chart, Int) -> Unit = { _, _ -> },
    onLongPressSong: (Song) -> Unit = {},
    actionsSong: Song? = null,
    onDismissActions: () -> Unit = {},
    onNavigateTo: (Screen) -> Unit = {}
) {
    // 每日推荐 key 预计算：不混入 index，列表头部增删时后续项 key 不变（组合状态可复用）
    val songKeys = remember(content.songs) { stableKeys(content.songs) { it.id } }
    // 榜单区的展开态（默认折叠，只露前 3 首）。换榜时自动回到折叠态。
    var chartExpanded by remember(selectedChartId) { mutableStateOf(false) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 12.dp,
            end = 12.dp,
            bottom = MiniPlayerBottomReserve
        ),
        verticalArrangement = Arrangement.spacedBy(SongRowSegmentGap)
    ) {
        // 1) 音源切换 chips（对齐 myMusic 的 ProviderChips 行）
        item(key = "chips") {
            ProviderChipsRow(
                plugins = plugins,
                selectedId = selectedSourceId,
                onSelect = onSelectSource
            )
        }

        // 2) 榜单大卡轮播：飙升榜 / 新歌榜 / 原创榜
        // 用 Material3 Expressive 的 HorizontalMultiBrowseCarousel —— 与 myMusic 一致的多宽度轮播：
        // 卡片随滑动改变宽度，文字按可见宽度淡出，窄条上不显示播放键。
        val activeChart = charts.firstOrNull { it.id == selectedChartId } ?: charts.firstOrNull()
        // 轮播只放网易云官方榜：它们的封面是紫/粉/绿等彩色系；
        // QQ 巅峰榜封面官方就是黑底白字（艺术字封面），放进轮播会看着"没有颜色"，
        // 全部下沉到「更多榜单」网格里展示。
        val carouselCharts = charts.filter { it.sourceId == "netease" }.take(CHART_CAROUSEL_COUNT)
        val moreCharts = charts.filterNot { chart -> carouselCharts.any { it.id == chart.id } }
        if (carouselCharts.isNotEmpty()) {
            item(key = "chartcards") {
                ChartCarousel(
                    charts = carouselCharts,
                    onSelectChart = onSelectChart,
                    onPlayChart = { chart -> onPlayChart(chart, 0) }
                )
            }
        }

        // 2.4) 更多榜单：Arch 形状封面的小卡网格
        if (moreCharts.isNotEmpty()) {
            item(key = "hdr_more_charts") {
                SectionHeader(title = "更多榜单")
            }
            items(
                moreCharts.chunked(2),
                key = { chunk -> chunk.first().id }
            ) { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { chart ->
                        Box(modifier = Modifier.weight(1f)) {
                            MoreChartCard(chart = chart, onClick = { onSelectChart(chart.id) })
                        }
                    }
                    if (row.size == 1) Spacer(modifier = Modifier.weight(1f))
                }
            }
        }

        // 2.5) 榜单列表：NO.1 大卡 + 带序号的榜单行（对齐 myMusic 的飙升榜区）
        // 默认只展示前 3 首（NO.1 大卡 + 2 行），其余折叠，点「展开全部」才铺开 ——
        // 榜单动辄几十首，全量铺开会把下面的「每日推荐」区挤到屏幕外。
        if (activeChart != null && activeChart.songs.isNotEmpty()) {
            val visibleSongs = if (chartExpanded) {
                activeChart.songs
            } else {
                activeChart.songs.take(CHART_PREVIEW_COUNT)
            }
            item(key = "hdr_chart") {
                SectionHeader(
                    title = activeChart.name,
                    trailing = {
                        FilledTonalButton(
                            onClick = { onPlayChart(activeChart, 0) },
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Text("播放全部", modifier = Modifier.padding(start = 4.dp))
                        }
                    }
                )
            }
            item(key = "chart_no1") {
                FeaturedRankCard(song = visibleSongs.first()) {
                    onPlayChart(activeChart, 0)
                }
            }
            itemsIndexed(
                visibleSongs.drop(1),
                key = { _, song -> "chart_${song.id}" }
            ) { index, song ->
                val mediaId = "${song.sourceId}:${song.rawId}"
                SongActionsMenu(
                    song = song,
                    expanded = actionsSong == song,
                    onDismiss = onDismissActions
                ) {
                    SongRow(
                        title = song.name,
                        artworkUrl = song.artworkUrl,
                        subtitle = listOfNotNull(
                            song.artists.joinToString(" / ").ifEmpty { null },
                            song.album
                        ).joinToString(" · "),
                        isCurrent = playerState.current?.mediaId == mediaId,
                        isPlaying = playerState.isPlaying && playerState.current?.mediaId == mediaId,
                        index = index + 1,
                        count = activeChart.songs.size,
                        rank = index + 2,
                        onMoreClick = { onLongPressSong(song) },
                        onClick = { onPlayChart(activeChart, index + 1) }
                    )
                }
            }
            // 折叠/展开开关：只在榜单超过预览条数时出现
            if (activeChart.songs.size > CHART_PREVIEW_COUNT) {
                item(key = "chart_expand") {
                    ChartExpandRow(
                        expanded = chartExpanded,
                        total = activeChart.songs.size,
                        onToggle = { chartExpanded = !chartExpanded }
                    )
                }
            }
        }

        // 3) 每日推荐：分组标题 + 播放全部 + NO.1 大卡 + 榜单行
        if (content.songs.isNotEmpty()) {
            item(key = "hdr_每日推荐") {
                SectionHeader(
                    title = "每日推荐",
                    trailing = {
                        FilledTonalButton(
                            onClick = { onPlaySong(0) },
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Text("播放全部", modifier = Modifier.padding(start = 4.dp))
                        }
                    }
                )
            }
            item(key = "no1") {
                FeaturedRankCard(song = content.songs.first(), onPlay = { onPlaySong(0) })
            }
            val rest = content.songs.drop(1)
            itemsIndexed(
                rest,
                key = { index, _ -> songKeys[index + 1] }
            ) { index, song ->
                val mediaId = "${song.sourceId}:${song.rawId}"
                SongActionsMenu(
                    song = song,
                    expanded = actionsSong == song,
                    onDismiss = onDismissActions
                ) {
                    SongRow(
                        title = song.name,
                        artworkUrl = song.artworkUrl,
                        subtitle = listOfNotNull(
                            song.artists.joinToString(" / ").ifEmpty { null },
                            song.album
                        ).joinToString(" · "),
                        isCurrent = playerState.current?.mediaId == mediaId,
                        isPlaying = playerState.isPlaying && playerState.current?.mediaId == mediaId,
                        index = index + 1,
                        count = content.songs.size,
                        rank = index + 2,
                        onMoreClick = { onLongPressSong(song) },
                        onClick = { onPlaySong(index + 1) }
                    )
                }
            }
        }

        // 4) 推荐歌单（两列网格，页面更饱满）
        if (content.playlists.isNotEmpty()) {
            item(key = "hdr_推荐歌单") { SectionHeader("推荐歌单") }
            items(
                content.playlists.chunked(2),
                key = { chunk -> chunk.first().id }
            ) { chunk ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    chunk.forEach { playlist ->
                        Box(modifier = Modifier.weight(1f)) {
                            PlaylistCard(playlist) { onOpenPlaylist(playlist) }
                        }
                    }
                    if (chunk.size == 1) Spacer(modifier = Modifier.weight(1f))
                }
            }
        }

        if (content.sections.isEmpty() && content.playlists.isEmpty() && content.songs.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Rounded.LibraryMusic,
                            contentDescription = null,
                            modifier = Modifier.size(56.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "暂无推荐内容",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(top = 12.dp)
                        )
                        Text(
                            text = "登录音源账号后可查看每日推荐与个性化歌单",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                        if (canLogin) {
                            FilledTonalButton(
                                onClick = onLogin,
                                modifier = Modifier.padding(top = 16.dp)
                            ) { Text("登录音源账号") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    trailing: @Composable (RowScope.() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, top = 20.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        trailing?.invoke(this)
    }
}

@Composable
private fun PlaylistCard(playlist: OnlinePlaylist, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            if (playlist.artworkUrl != null) {
                AsyncImage(
                    model = playlist.artworkUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.QueueMusic,
                    contentDescription = null,
                    modifier = Modifier
                        .size(44.dp)
                        .align(Alignment.Center),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = playlist.name,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = playlist.description.ifBlank {
                playlist.ownerName ?: listOfNotNull(
                    playlist.trackCount.takeIf { it > 0 }?.let { "$it 首" },
                    playlist.playCount.takeIf { it > 0 }?.let { formatPlayCount(it) }
                ).joinToString(" · ").ifBlank { "歌单" }
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * 榜单多宽度轮播（Material3 Expressive 的 HorizontalMultiBrowseCarousel）。
 *
 * 复刻 myMusic 的 ChartCarousel：
 * - itemSpacing 8dp、内容区留页面 gutter、圆角 28dp、轮播高 212dp；
 * - multi-browse 策略让卡片宽度随滑动位置插值（近处大、远处窄条）；
 * - 文字按卡片可见宽度淡出（[captionAlpha]），窄条上文字收起避免挤成一团；
 * - 播放键仅在卡片够宽（size > maxSize * 0.7）时出现 —— 窄条上点到的都是「打开榜单」。
 */
@Composable
private fun ChartCarousel(
    charts: List<com.xmgo.music.data.charts.Chart>,
    onSelectChart: (String) -> Unit,
    onPlayChart: (com.xmgo.music.data.charts.Chart) -> Unit
) {
    val caption = MaterialTheme.colorScheme.surfaceContainer
    HorizontalMultiBrowseCarousel(
        state = rememberCarouselState { charts.size },
        preferredItemWidth = 200.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 8.dp)
            .height(212.dp),
        itemSpacing = 8.dp,
        contentPadding = PaddingValues(horizontal = 12.dp)
    ) { index ->
        val chart = charts[index]
        val info = carouselItemDrawInfo
        // 只在布尔值翻转时失效组合；直接读 info.size 会让轮播滚动时每帧重组
        val showPlay by remember(info) { derivedStateOf { info.size > info.maxSize * 0.7f } }
        Box(
            modifier = Modifier
                .fillMaxHeight()
                // 官方 maskClip：圆角随 item 的可见矩形(maskRect)插值，窄条时不会塌成方块，
                // 滑动时边缘还有视差遮罩。普通 clip(固定圆角)在窄条上会丢圆角。
                .maskClip(RoundedCornerShape(28.dp))
                .clickable { onSelectChart(chart.id) }
        ) {
            // 封面：平台官方榜单封面图；没有封面时用容器色 + 榜单首字占位
            //（对齐 myMusic 的 CoverBox —— 它也是 secondaryContainer 底 + 首字）
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = chart.name.trim().firstOrNull()?.toString() ?: "音",
                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f),
                    fontSize = 56.sp,
                    lineHeight = 56.sp,
                    fontWeight = FontWeight.Black
                )
                if (chart.coverUrl != null) {
                    AsyncImage(
                        model = chart.coverUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            // 底部渐变遮罩：透明 → surfaceContainer（对齐 myMusic 的 0.94 收底）
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = captionAlpha(info.size, info.minSize, info.maxSize) }
                    .background(
                        Brush.verticalGradient(
                            0.4f to caption.copy(alpha = 0f),
                            1f to caption.copy(alpha = 0.94f)
                        )
                    )
            )

            // 底部标题行（宽卡片才显示；窄条上完全淡出，与 myMusic 的 carousel 一致）
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .graphicsLayer { alpha = captionAlpha(info.size, info.minSize, info.maxSize) }
                    .padding(start = 14.dp, end = 10.dp, bottom = 12.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = chart.name,
                        // 卡片实际只有 ~130dp 宽，标题用 titleMedium 才不会被播放键挤成「飙升...」
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    // 对齐 myMusic：榜单副标是更新频率，没有热度数据时显示「刚刚更新」
                    val detail = if (chart.hotCount > 0) {
                        "${chart.hotCount / 10000} 万热度"
                    } else {
                        "刚刚更新"
                    }
                    if (detail.isNotBlank()) {
                        Text(
                            text = detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (showPlay && chart.songs.isNotEmpty()) {
                    FilledIconButton(
                        onClick = { onPlayChart(chart) },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "播放${chart.name}",
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * 「更多榜单」网格里的小卡：Arch 形封面 + 榜单名 + 副标。
 *
 * 对齐 myMusic 的 ChartCardRow（DiscoverCard + MaterialShapes.Arch）。
 *
 * 背景用 [chartAccentColors] 生成的**每榜专属渐变**，而不是平台官方榜单封面：
 * QQ 官方封面（pic_h5）本身就是黑底白字艺术字图，一屏十几张卡大半是深灰色，
 * 看着像没背景色。myMusic 那边也是给每个榜单一个自己的颜色。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MoreChartCard(
    chart: com.xmgo.music.data.charts.Chart,
    onClick: () -> Unit
) {
    val (start, end) = chartAccentColors(chart.id)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1.12f)
                .clip(MaterialShapes.Arch.toShape())
                .background(Brush.linearGradient(listOf(start, end)))
        ) {
            // 榜单名压在封面上（白字 + 阴影保证在浅色渐变上也读得清）
            Text(
                text = chart.name,
                color = Color.White,
                fontSize = 17.sp,
                lineHeight = 21.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(
                    shadow = Shadow(
                        color = Color.Black.copy(alpha = 0.45f),
                        offset = Offset(0f, 1f),
                        blurRadius = 6f
                    )
                ),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 12.dp)
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = chart.name,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = if (chart.hotCount > 0) "${chart.hotCount / 10000} 万热度" else "刚刚更新",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * 榜单区底部的展开/收起开关。
 *
 * 折叠态显示「展开全部 N 首」，展开态显示「收起」；
 * 中间用一条渐隐分隔线与榜单行区分开。
 */
@Composable
private fun ChartExpandRow(
    expanded: Boolean,
    total: Int,
    onToggle: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        TextButton(onClick = onToggle) {
            Text(
                text = if (expanded) "收起" else "展开全部 $total 首",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            Icon(
                imageVector = if (expanded) {
                    Icons.Rounded.ExpandLess
                } else {
                    Icons.Rounded.ExpandMore
                },
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .padding(start = 4.dp)
                    .size(18.dp)
            )
        }
    }
}

/**
 * 文字随卡片可见宽度的淡出系数（与 myMusic 的 captionAlpha 一致）。
 *
 * 卡片缩到 55% 以下完全隐藏文字，55%→100% 之间线性淡入。
 */
private fun captionAlpha(size: Float, min: Float, max: Float): Float {
    if (max <= min) return 1f
    return ((size / max - 0.55f) / 0.45f).coerceIn(0f, 1f)
}

/**
 * 榜单第一名的大卡行：左侧 NO.1 序号、中间歌名 + 歌手 + 播放键、右侧圆形封面。
 *
 * 对齐 myMusic 的榜单大卡：圆角 28dp、序号与歌名分列、播放键落在歌名下方、封面是异形花瓣。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FeaturedRankCard(
    song: Song,
    onPlay: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 140.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(
                Brush.horizontalGradient(
                    listOf(
                        MaterialTheme.colorScheme.primaryContainer,
                        MaterialTheme.colorScheme.tertiaryContainer
                    )
                )
            )
            .padding(16.dp)
    ) {
        Column {
            Text(
                text = "NO.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Text(
                text = "1",
                style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Black),
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = song.name,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = song.artists.joinToString(" / ").ifEmpty { song.album.orEmpty() },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(10.dp))
            FilledIconButton(
                onClick = onPlay,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = "播放 ${song.name}",
                    modifier = Modifier.size(26.dp)
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        // 封面用异形花瓣裁剪（Material3 Expressive 的 Cookie9Sided），对齐 myMusic 的榜首大卡
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(MaterialShapes.Cookie9Sided.toShape())
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            song.artworkUrl?.let {
                AsyncImage(
                    model = it,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

@Composable
private fun QuickEntry(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(28.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.secondaryContainer)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
                tint = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp)
        )
    }
}

@Composable
private fun FeaturedCard(song: Song, onPlay: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1.45f)
            .clip(RoundedCornerShape(28.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        AsyncImage(
            model = song.artworkUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        // 底部压暗，保证标题在浅色封面上也读得清
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.Transparent,
                            Color.Black.copy(alpha = 0.55f)
                        )
                    )
                )
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(18.dp)
        ) {
            Text(
                text = song.name,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = song.artists.joinToString(" / ").ifEmpty { song.album.orEmpty() },
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        FilledIconButton(
            onClick = onPlay,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(18.dp)
                .size(52.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = "播放 ${song.name}",
                modifier = Modifier.size(28.dp)
            )
        }
    }
}

@Composable
private fun EmptyState(title: String, hint: String) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = Icons.Rounded.LibraryMusic,
                contentDescription = null,
                modifier = Modifier.size(56.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 12.dp)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = hint,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 32.dp)
            )
        }
    }
}

private fun greeting(): String = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
    in 0..5 -> "夜深了"
    in 6..11 -> "早上好"
    in 12..13 -> "中午好"
    in 14..17 -> "下午好"
    else -> "晚上好"
}

private fun formatPlayCount(count: Int): String = when {
    count >= 100_000_000 -> "%.1f 亿".format(count / 100_000_000.0)
    count >= 10_000 -> "%.1f 万".format(count / 10_000.0)
    else -> count.toString()
}
