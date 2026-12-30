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
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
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
import androidx.compose.material3.LargeFlexibleTopAppBar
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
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
import com.xmgo.music.presentation.shared_components.AppLoading
import com.xmgo.music.presentation.shared_components.ExpressivePullRefreshIndicator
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

/** 首页「每日推荐」只展示前 3 首（NO.1 大卡 + 2 行），完整榜单进次级列表页。 */
private const val DAILY_RECOMMEND_COUNT = 3

/** 榜单来源显示名（榜单由宿主内置直连各平台，与插件音源无关）。 */
private fun chartSourceName(sourceId: String): String = when (sourceId) {
    "netease" -> "网易云音乐"
    "qq" -> "QQ音乐"
    "soda" -> "汽水音乐"
    "kugou" -> "酷狗音乐"
    "kuwo" -> "酷我音乐"
    "migu" -> "咪咕音乐"
    "apple" -> "Apple Music"
    else -> sourceId
}

/** 首页副标：当前选中的榜单来源 + 更新时间（对齐 myMusic 的「网易云音乐 · 刚刚更新」）。 */
private fun chartUpdatedLabel(updatedAt: Long): String {
    if (updatedAt <= 0L) return "正在更新…"
    val delta = System.currentTimeMillis() - updatedAt
    return when {
        delta < 60_000 -> "刚刚更新"
        delta < 3_600_000 -> "${delta / 60_000} 分钟前更新"
        delta < 86_400_000 -> "${delta / 3_600_000} 小时前更新"
        else -> "已更新"
    }
}

/**
 * 首页：右上角问候大标题 + 在线推荐内容（home handler：分组货架 / 推荐歌单 / 每日歌曲）。
 * 顶栏：左搜索、右收藏/设置；本地音乐等入口在 设置 → 音乐库。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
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
    var chartsUpdatedAt by remember { mutableStateOf(0L) }
    LaunchedEffect(Unit) {
        charts = runCatching { chartRepository.charts() }.getOrDefault(emptyList())
        chartsUpdatedAt = System.currentTimeMillis()
    }
    // 榜单来源 chip：与参考项目一致，默认展示网易云榜单（飙升榜封面更鲜明），
    // 用户手动点 chip 后按保存值生效；该来源无榜单时回退到第一个可用平台。
    var chartSourceId by rememberSaveable { mutableStateOf<String?>(null) }
    val effectiveChartSource = remember(chartSourceId, charts) {
        val wanted = chartSourceId ?: "netease"
        when {
            charts.any { it.sourceId == wanted } -> wanted
            charts.any { it.sourceId == "netease" } -> "netease"
            else -> charts.firstOrNull()?.sourceId ?: "netease"
        }
    }
    val visibleCharts = remember(charts, effectiveChartSource) {
        charts.filter { it.sourceId == effectiveChartSource }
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

    // 参考项目 PageScaffold：LargeFlexibleTopAppBar，大标题随列表上滑收起，
    // 收起后显示在左上角顶栏
    val topBarScrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            LargeFlexibleTopAppBar(
                title = {
                    Text(
                        text = "榜单",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                subtitle = {
                    Text(
                        // 副标写**榜单来源**（榜单是宿主内置直连网易云/QQ 的），
                        // 不是上面那排音源 chips 选中的推荐源 —— 写错会让人以为榜单来自那个源
                        text = "${chartSourceName(effectiveChartSource)} · ${chartUpdatedLabel(chartsUpdatedAt)}",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer
                ),
                scrollBehavior = topBarScrollBehavior
            )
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
                    ExpressivePullRefreshIndicator(
                        state = refreshState,
                        isRefreshing = refreshing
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
                        AppLoading(
                            contained = true,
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
                    selectedSourceId = effectiveChartSource,
                    charts = visibleCharts,
                    chartSourceId = effectiveChartSource,
                    chartSourceName = chartSourceName(effectiveChartSource),
                    chartsUpdatedAt = chartsUpdatedAt,
                    playerState = playerState,
                    canLogin = pluginManager.hasCapability(primary.id, "login"),
                    onLogin = { showLogin = true },
                    onOpenPlaylist = { pl ->
                        onNavigateToDetail("playlist", primary.id, pl.id, pl.name)
                    },
                    onPlaySong = { index ->
                        staged.playAt(content.songs.take(DAILY_RECOMMEND_COUNT), index)
                    },
                    onSelectSource = { id ->
                        primarySource = id
                        chartSourceId = id
                    },
                    onOpenOnlinePlaylists = { onNavigateTo(Screen.OnlinePlaylists) },
                    onOpenChart = { chart ->
                        onNavigateToDetail("chart", chart.sourceId, chart.id, chart.name)
                    },
                    onPlayChart = { chart, index ->
                        if (index in chart.songs.indices) staged.playAt(chart.songs, index)
                    },
                    onLongPressSong = { actionsSong = it },
                    actionsSong = actionsSong,
                    onDismissActions = { actionsSong = null },
                    onNavigateTo = onNavigateTo,
                    nestedScrollConnection = topBarScrollBehavior.nestedScrollConnection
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
    chartSourceId: String = "netease",
    chartSourceName: String = "网易云音乐",
    chartsUpdatedAt: Long = 0L,
    playerState: PlayerController.UiState,
    canLogin: Boolean = false,
    onLogin: () -> Unit = {},
    onOpenPlaylist: (OnlinePlaylist) -> Unit,
    onPlaySong: (Int) -> Unit,
    onSelectSource: (String) -> Unit = {},
    onOpenOnlinePlaylists: () -> Unit = {},
    onOpenChart: (com.xmgo.music.data.charts.Chart) -> Unit = {},
    onPlayChart: (com.xmgo.music.data.charts.Chart, Int) -> Unit = { _, _ -> },
    onLongPressSong: (Song) -> Unit = {},
    actionsSong: Song? = null,
    onDismissActions: () -> Unit = {},
    onNavigateTo: (Screen) -> Unit = {},
    nestedScrollConnection: androidx.compose.ui.input.nestedscroll.NestedScrollConnection? = null
) {
    // 每日推荐只展示前 3 首；key 不混入 index，列表头部增删时后续项 key 不变（组合状态可复用）
    val dailySongs = remember(content.songs) { content.songs.take(DAILY_RECOMMEND_COUNT) }
    val songKeys = remember(dailySongs) { stableKeys(dailySongs) { it.id } }
    LazyColumn(
        // 顶栏滚动连接挂在列表自己身上（PullToRefreshBox 里面），
        // 下滑时先让大标题展开，展开完后才把手势交给下拉刷新；
        // 挂在 Scaffold 外层会被下拉刷新先吃掉，大标题收上去就下不来
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (nestedScrollConnection != null) Modifier.nestedScroll(nestedScrollConnection)
                else Modifier
            ),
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

        // 2) 榜单大卡轮播（banner）：飙升榜 / 热歌榜 / 新歌榜 / 原创榜
        // 用 Material3 Expressive 的 HorizontalMultiBrowseCarousel —— 与 myMusic 一致的多宽度轮播：
        // 卡片随滑动改变宽度，文字按可见宽度淡出，窄条上不显示播放键。
        // 点封面直接进榜单次级列表页，不在首页铺榜单歌曲。
        val carouselCharts = charts.take(CHART_CAROUSEL_COUNT)
        val moreCharts = charts.drop(CHART_CAROUSEL_COUNT)
        val featuredChart = charts.firstOrNull()
        if (carouselCharts.isNotEmpty()) {
            item(key = "chartcards") {
                ChartCarousel(
                    charts = carouselCharts,
                    providerName = chartSourceName,
                    onOpenChart = onOpenChart,
                    onPlayChart = { chart -> onPlayChart(chart, 0) }
                )
            }
        }

        // 3) 主推榜单（第二模块 banner）：榜首大卡 + 后续 2 首 +「查看完整榜单」
        if (featuredChart != null && featuredChart.songs.isNotEmpty()) {
            item(key = "hdr_featured_chart") {
                SectionHeader(
                    title = featuredChart.name,
                    trailing = {
                        FilledTonalButton(
                            onClick = { onPlayChart(featuredChart, 0) },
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
                FeaturedRankCard(song = featuredChart.songs.first(), onPlay = { onPlayChart(featuredChart, 0) })
            }
            val chartRest = featuredChart.songs.drop(1).take(2)
            itemsIndexed(
                chartRest,
                key = { index, song -> "chartrow:${featuredChart.id}:${index}:${song.rawId}" }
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
                        count = featuredChart.songs.size,
                        rank = index + 2,
                        onMoreClick = { onLongPressSong(song) },
                        onClick = { onPlayChart(featuredChart, index + 1) }
                    )
                }
            }
            item(key = "chart_view_all") {
                TextButton(
                    onClick = { onOpenChart(featuredChart) },
                    modifier = Modifier
                        .padding(start = 4.dp)
                        .heightIn(min = 44.dp)
                ) {
                    Text("查看完整榜单")
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        } else if (charts.isEmpty()) {
            item(key = "charts_empty") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (chartsUpdatedAt > 0L) "$chartSourceName 暂时没有榜单内容" else "榜单加载中…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // 4) 更多榜单：Arch 形状封面的小卡网格，点卡片进对应榜单次级列表页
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
                            MoreChartCard(chart = chart, onClick = { onOpenChart(chart) })
                        }
                    }
                    if (row.size == 1) Spacer(modifier = Modifier.weight(1f))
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

        // 5) 每日推荐：只显示前 3 首（NO.1 大卡 + 2 行）
        if (dailySongs.isNotEmpty()) {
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
                FeaturedRankCard(song = dailySongs.first(), onPlay = { onPlaySong(0) })
            }
            val rest = dailySongs.drop(1)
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
                        count = dailySongs.size,
                        rank = index + 2,
                        onMoreClick = { onLongPressSong(song) },
                        onClick = { onPlaySong(index + 1) }
                    )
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
    providerName: String = "",
    onOpenChart: (com.xmgo.music.data.charts.Chart) -> Unit,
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
        var coverFailed by remember(chart.coverUrl) { mutableStateOf(false) }
        // 只在布尔值翻转时失效组合；直接读 info.size 会让轮播滚动时每帧重组
        val showPlay by remember(info) { derivedStateOf { info.size > info.maxSize * 0.7f } }
        Box(
            modifier = Modifier
                .fillMaxHeight()
                // 官方 maskClip：圆角随 item 的可见矩形(maskRect)插值，窄条时不会塌成方块，
                // 滑动时边缘还有视差遮罩。普通 clip(固定圆角)在窄条上会丢圆角。
                .maskClip(RoundedCornerShape(28.dp))
                .clickable { onOpenChart(chart) }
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
                if (chart.coverUrl != null && !coverFailed) {
                    AsyncImage(
                        model = chart.coverUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        onError = { coverFailed = true },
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
                    val detail = when {
                        chart.sourceId == "soda" -> "每周四更新"
                        chart.sourceId == "netease" -> "每天更新"
                        chart.hotCount > 0 -> "${chart.hotCount / 10000} 万热度"
                        providerName.isNotBlank() -> providerName
                        else -> "刚刚更新"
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
 * 「更多榜单」网格里的小卡：Arch 形封面 + 榜单名 + 副标（对齐 myMusic 的 ChartCardRow / DiscoverCard）。
 *
 * 封面底色按 myMusic 的 `CoverSeedRepository` + `rememberCoverTint`：从封面取种子色，
 * 经 MaterialKolor TonalSpot 生成 `primaryContainer`；QQ 巅峰榜那类黑底白字艺术字封面
 * 取不到有效色时回退主题 `primaryContainer`，不会出现一大片深灰。
 * 封面用 Screen 混合叠在底色上：黑底透出容器色、白色艺术字保留，彩色封面保持本色。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MoreChartCard(
    chart: com.xmgo.music.data.charts.Chart,
    onClick: () -> Unit
) {
    // 每个榜单按自己的封面/榜单 key 生成同色系渐变，不同榜单颜色互不相同
    val gradientColors = rememberChartGradient(
        url = chart.coverUrl,
        key = chartAccentKey("chart", chart.id, chart.name)
    )
    val gradient = Brush.linearGradient(gradientColors)
    var coverFailed by remember(chart.coverUrl) { mutableStateOf(false) }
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
                .background(gradient)
        ) {
            // 封面图直接显示（和参考项目的 CoverBox 一样）；只有取不到图时才退回渐变 + 首字
            if (chart.coverUrl != null && !coverFailed) {
                AsyncImage(
                    model = chart.coverUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    onError = { coverFailed = true },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text(
                    text = chart.name.trim().firstOrNull()?.toString() ?: "榜",
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f),
                    fontSize = 56.sp,
                    lineHeight = 56.sp,
                    fontWeight = FontWeight.Black,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = chart.name,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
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
                fontWeight = FontWeight.Light,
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
