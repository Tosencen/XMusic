package com.xmgo.music.presentation.screens.search

import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.xmgo.music.data.datastore.SearchHistoryStore
import com.xmgo.music.data.datastore.rememberPrimarySource
import com.xmgo.music.data.cache.CachedMusicStore
import com.xmgo.music.playback.AggregatedTrack
import com.xmgo.music.playback.PlayerController
import com.xmgo.music.playback.SourceResolver
import com.xmgo.music.playback.aggregateSongs
import com.xmgo.music.plugin.PluginManager
import com.xmgo.music.plugin.model.OnlineAlbum
import com.xmgo.music.plugin.model.OnlineArtist
import com.xmgo.music.plugin.model.Song
import com.xmgo.music.presentation.shared_components.ResolvingIndicator
import com.xmgo.music.presentation.shared_components.SongActionsMenu
import com.xmgo.music.presentation.shared_components.MiniPlayerBottomReserve
import com.xmgo.music.presentation.shared_components.ScrollToTopBottomOffset
import com.xmgo.music.presentation.shared_components.SongRow
import com.xmgo.music.presentation.shared_components.SongRowSegmentGap
import com.xmgo.music.presentation.shared_components.SourcePickerSheet
import com.xmgo.music.presentation.shared_components.ToggleChipRow
import com.xmgo.music.presentation.shared_components.rememberStagedPlayer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koin.compose.getKoin
import androidx.compose.foundation.border
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material.icons.rounded.History
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn

/** 歌曲质量分：字段越全、标题匹配越准、主音源越靠前 = 越优。 */
private fun Song.rankScore(query: String, primary: String): Int {
    var score = 0
    if (!artworkUrl.isNullOrBlank()) score += 3
    if (artists.isNotEmpty()) score += 2
    if (!album.isNullOrBlank()) score += 1
    if (durationMs > 0) score += 2
    val q = query.trim().lowercase()
    if (q.isNotEmpty()) {
        val n = name.trim().lowercase()
        score += when {
            n == q -> 12
            n.startsWith(q) -> 7
            n.contains(q) -> 4
            artists.any { it.lowercase().contains(q) } -> 3
            else -> 0
        }
    }
    if (sourceId == primary) score += 1
    return score
}

private fun ArtistHit.rankScore(query: String, primary: String): Int {
    var score = 0
    if (!artist.artworkUrl.isNullOrBlank()) score += 3
    if (artist.songCount > 0) score += 2
    if (artist.albumCount > 0) score += 1
    val q = query.trim().lowercase()
    if (q.isNotEmpty()) {
        val n = artist.name.trim().lowercase()
        score += when {
            n == q -> 12
            n.startsWith(q) -> 7
            n.contains(q) -> 4
            else -> 0
        }
    }
    if (sourceId == primary) score += 1
    return score
}

/**
 * 歌手名与查询词的匹配档位（越小越靠前）。**只降权，不丢弃。**
 *
 * 0 = 强匹配：相等 / 前缀 / 包含。搜「abba」出「ABBA」「Abbas」。
 * 1 = 弱匹配：名字带数字而查询词没有（"aaaabbbb3399"），
 *     或双方纯 ASCII 且名字长度 >= 查询词 2 倍（"aaaabbbbccccdddd"）。
 * 2 = 无关：名字根本不含查询词。实测搜「abba」网易会推「周杰伦」——
 *     源那边多半是靠别名/相关性推的，不该由我们判断真假，
 *     但**必须沉底**，否则就是「不管输什么都出内容」。
 *
 * 刻意**不**用 CJK 长度比判定弱匹配：中文艺名常常比查询词长得多
 * （搜「五月天」出「五月天 Mayday」），误伤代价比留噪声高。
 */
private fun artistNameMatchTier(query: String, name: String): Int {
    if (query.isEmpty()) return 0
    if (name == query || name.startsWith(query) || name.contains(query)) {
        if (name == query) return 0
        if (name.any { it.isDigit() } && query.none { it.isDigit() }) return 1
        fun asciiOnly(x: String) = x.all { it.code < 128 }
        return if (asciiOnly(query) && asciiOnly(name) && name.length >= query.length * 2.0) 1 else 0
    }
    return 2
}

/** 歌手结果排序：按匹配档位分层（强 → 弱 → 无关），层内按 rankScore。 */
private fun List<ArtistHit>.sortedForDisplay(query: String, primary: String): List<ArtistHit> {
    val q = query.trim().lowercase()
    return sortedWith(
        compareBy<ArtistHit> { artistNameMatchTier(q, it.artist.name.trim().lowercase()) }
            .thenByDescending { it.rankScore(q, primary) }
    )
}

private fun AlbumHit.rankScore(query: String, primary: String): Int {
    var score = 0
    if (!album.artworkUrl.isNullOrBlank()) score += 3
    if (album.trackCount > 0) score += 2
    if (album.artists.isNotEmpty()) score += 1
    val q = query.trim().lowercase()
    if (q.isNotEmpty()) {
        val n = album.name.trim().lowercase()
        score += when {
            n == q -> 12
            n.startsWith(q) -> 7
            n.contains(q) -> 4
            else -> 0
        }
    }
    if (sourceId == primary) score += 1
    return score
}

/**
 * 搜索页：输入即搜（防抖 400ms）、全音源并行搜索、按质量混排；
 * 歌曲/歌手/专辑为按钮式类目，切换即重搜，无需再点搜索按钮。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    onNavigateUp: () -> Unit,
    onNavigateToDetail: (kind: String, sourceId: String, id: String, title: String) -> Unit,
    showBackButton: Boolean = true,
    onOpenSettings: () -> Unit = {}
) {
    val pluginManager: PluginManager = getKoin().get()
    val playerController: PlayerController = getKoin().get()
    val searchHistoryStore: SearchHistoryStore = getKoin().get()
    val cachedMusicStore: CachedMusicStore = getKoin().get()
    val pageCache: SearchPageCache = getKoin().get()
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    var actionsSong by remember { mutableStateOf<Song?>(null) }

    var tab by rememberSaveable { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    // 语音搜索：调系统识别器（RecognizerIntent），返回文本填入搜索框——
    // query 变化由 LaunchedEffect(query, tab) 自动触发搜索（含防抖/缓存）
    val context = androidx.compose.ui.platform.LocalContext.current
    val speechLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val heard = result.data
            ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull()
        if (!heard.isNullOrBlank()) {
            query = heard
        }
    }
    var inputFocused by remember { mutableStateOf(false) }

    val plugins by pluginManager.pluginsFlow.collectAsState()
    // 音源小尾巴标签：插件名取两字（网易/酷狗/QQ/哔哩），与 CloudTrackRow 的来源 chip 同形态。
    // 搜索是全音源并行混排，跨源不去重（distinctBy sourceId:rawId），
    // 不标来源的话同一首歌的多源结果看着像重复 bug。
    val sourceLabels = remember(plugins) { plugins.associate { it.id to it.name.take(2) } }
    val primarySource by rememberPrimarySource()

    var hotWords by remember { mutableStateOf(pageCache.hotWords) }
    LaunchedEffect(plugins) {
        if (pageCache.hotWordsLoaded) {
            hotWords = pageCache.hotWords
            return@LaunchedEffect
        }
        // 热搜词：全音源并行取，去重合并（进程内只拉一次）
        val words = coroutineScope {
            plugins.map { p ->
                async {
                    runCatching { pluginManager.providerFor(p.id).hotSearch() }
                        .getOrDefault(emptyList())
                }
            }.awaitAll().flatten().distinct().take(20)
        }
        pageCache.hotWords = words
        pageCache.hotWordsLoaded = true
        hotWords = words
    }

    val history by searchHistoryStore.history.collectAsState(initial = emptyList())

    fun recordHistory() {
        scope.launch { searchHistoryStore.record(query) }
    }

    var songs by remember { mutableStateOf<List<Song>>(emptyList()) }
    var artists by remember { mutableStateOf<List<ArtistHit>>(emptyList()) }
    var albums by remember { mutableStateOf<List<AlbumHit>>(emptyList()) }
    // 每个音源当前类目的下一页游标（null = 无更多）
    var songCursors by remember { mutableStateOf<Map<String, String?>>(emptyMap()) }
    var artistCursors by remember { mutableStateOf<Map<String, String?>>(emptyMap()) }
    var albumCursors by remember { mutableStateOf<Map<String, String?>>(emptyMap()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val playerState by playerController.ui.collectAsState()
    val staged = rememberStagedPlayer(pluginManager, playerController, cachedMusicStore)

    // 聚合同曲：主音源优先，其余按插件顺序；结果变化即登记候选供播放失败自动换源
    var aggregate by rememberSaveable { mutableStateOf(true) }
    var pickerTrack by remember { mutableStateOf<AggregatedTrack?>(null) }
    val priority = remember(primarySource, plugins) {
        listOfNotNull(primarySource.takeIf { it.isNotBlank() }) + plugins.map { it.id }
    }
    val aggregated = remember(songs, priority) { aggregateSongs(songs, priority) }
    LaunchedEffect(aggregated) { SourceResolver.register(aggregated) }

    // 必须 remember 持有：普通局部变量每次重组重置为 null，旧搜索协程无法取消，
    // 多个搜索并发写结果产生竞态（结果互相覆盖 / loading 提前置 false）
    var searchJob by remember { mutableStateOf<Job?>(null) }

    fun clearResults() {
        songs = emptyList()
        artists = emptyList()
        albums = emptyList()
        songCursors = emptyMap()
        artistCursors = emptyMap()
        albumCursors = emptyMap()
        error = null
    }

    /** 全音源并行搜索当前 query + tab，质量混排。 */
    fun searchAll() {
        val q = query.trim()
        if (q.isEmpty()) {
            clearResults()
            return
        }
        searchJob?.cancel()
        searchJob = scope.launch {
            loading = true
            error = null
            try {
                when (tab) {
                    1 -> {
                        val sources = plugins.filter {
                            pluginManager.hasCapability(it.id, "searchArtists") &&
                                it.id !in com.xmgo.music.plugin.ArtistSearchExcludedSources
                        }
                        if (sources.isEmpty()) error = "未安装可用插件"
                        val pages = coroutineScope {
                            sources.map { p ->
                                async {
                                    runCatching {
                                        p.id to pluginManager.providerFor(p.id)
                                            .searchArtists(q, null)
                                    }.getOrNull()
                                }
                            }.awaitAll().filterNotNull()
                        }
                        artists = pages
                            .flatMap { (id, page) -> page.items.map { ArtistHit(id, it) } }
                            .distinctBy { "${it.sourceId}:${it.artist.id}" }
                            .sortedForDisplay(q, primarySource)
                        artistCursors = sources.associate { p ->
                            p.id to pages.firstOrNull { it.first == p.id }?.second?.nextCursor
                        }
                    }
                    2 -> {
                        val sources = plugins.filter {
                            pluginManager.hasCapability(it.id, "searchAlbums")
                        }
                        if (sources.isEmpty()) error = "未安装可用插件"
                        val pages = coroutineScope {
                            sources.map { p ->
                                async {
                                    runCatching {
                                        p.id to pluginManager.providerFor(p.id)
                                            .searchAlbums(q, null)
                                    }.getOrNull()
                                }
                            }.awaitAll().filterNotNull()
                        }
                        albums = pages
                            .flatMap { (id, page) -> page.items.map { AlbumHit(id, it) } }
                            .distinctBy { "${it.sourceId}:${it.album.id}" }
                            .sortedByDescending { it.rankScore(q, primarySource) }
                        albumCursors = sources.associate { p ->
                            p.id to pages.firstOrNull { it.first == p.id }?.second?.nextCursor
                        }
                    }
                    else -> {
                        val sources = plugins.filter {
                            pluginManager.hasCapability(it.id, "searchSongs")
                        }
                        if (sources.isEmpty()) error = "未安装可用插件"
                        val pages = coroutineScope {
                            sources.map { p ->
                                async {
                                    runCatching {
                                        p.id to pluginManager.providerFor(p.id)
                                            .searchSongs(q, null)
                                    }.getOrNull()
                                }
                            }.awaitAll().filterNotNull()
                        }
                        songs = pages
                            .flatMap { (_, page) -> page.items }
                            .distinctBy { "${it.sourceId}:${it.rawId}" }
                            .sortedByDescending { it.rankScore(q, primarySource) }
                        songCursors = sources.associate { p ->
                            p.id to pages.firstOrNull { it.first == p.id }?.second?.let {
                                if (it.hasMore) it.nextCursor else null
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: e.toString()
            }
            loading = false
            // 写入页面缓存：返回搜索页时命中即恢复，不再重搜。
            // 注意 searchAll/loadMore 都要写：loadMore 的 cursor 更新也得进缓存
            pageCache.put(
                query.trim(), tab,
                SearchSnapshot(
                    songs = songs,
                    artists = artists,
                    albums = albums,
                    songCursors = songCursors,
                    artistCursors = artistCursors,
                    albumCursors = albumCursors,
                    error = error
                )
            )
        }
    }

    /** 加载更多：各音源并行取下一页，合并重排。 */
    fun loadMore() {
        val q = query.trim()
        if (q.isEmpty()) return
        searchJob?.cancel()
        searchJob = scope.launch {
            loading = true
            try {
                when (tab) {
                    1 -> {
                        val pending = artistCursors.filterValues { !it.isNullOrBlank() }.keys
                        val pages = coroutineScope {
                            pending.map { id ->
                                async {
                                    runCatching {
                                        id to pluginManager.providerFor(id)
                                            .searchArtists(q, artistCursors[id])
                                    }.getOrNull()
                                }
                            }.awaitAll().filterNotNull()
                        }
                        artists = (artists + pages.flatMap { (id, page) ->
                            page.items.map { ArtistHit(id, it) }
                        }).distinctBy { "${it.sourceId}:${it.artist.id}" }
                            .sortedForDisplay(q, primarySource)
                        artistCursors = artistCursors + pages.associate { (id, page) ->
                            id to page.nextCursor
                        }
                    }
                    2 -> {
                        val pending = albumCursors.filterValues { !it.isNullOrBlank() }.keys
                        val pages = coroutineScope {
                            pending.map { id ->
                                async {
                                    runCatching {
                                        id to pluginManager.providerFor(id)
                                            .searchAlbums(q, albumCursors[id])
                                    }.getOrNull()
                                }
                            }.awaitAll().filterNotNull()
                        }
                        albums = (albums + pages.flatMap { (id, page) ->
                            page.items.map { AlbumHit(id, it) }
                        }).distinctBy { "${it.sourceId}:${it.album.id}" }
                            .sortedByDescending { it.rankScore(q, primarySource) }
                        albumCursors = albumCursors + pages.associate { (id, page) ->
                            id to page.nextCursor
                        }
                    }
                    else -> {
                        val pending = songCursors.filterValues { !it.isNullOrBlank() }.keys
                        val pages = coroutineScope {
                            pending.map { id ->
                                async {
                                    runCatching {
                                        id to pluginManager.providerFor(id)
                                            .searchSongs(q, songCursors[id])
                                    }.getOrNull()
                                }
                            }.awaitAll().filterNotNull()
                        }
                        songs = (songs + pages.flatMap { (_, page) -> page.items })
                            .distinctBy { "${it.sourceId}:${it.rawId}" }
                            .sortedByDescending { it.rankScore(q, primarySource) }
                        songCursors = songCursors + pages.associate { (id, page) ->
                            id to if (page.hasMore) page.nextCursor else null
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: e.toString()
            }
            loading = false
            // 写入页面缓存：返回搜索页时命中即恢复，不再重搜
            pageCache.put(
                query.trim(), tab,
                SearchSnapshot(
                    songs = songs,
                    artists = artists,
                    albums = albums,
                    songCursors = songCursors,
                    artistCursors = artistCursors,
                    albumCursors = albumCursors,
                    error = error
                )
            )
        }
    }

    // 搜索触发（query/tab 任一变化）：命中缓存直接恢复不重搜——
    // 原先 query/tab 两个 LaunchedEffect 并发，返回页面时 tab 的无条件 searchAll
    // 会把缓存恢复的结果又覆盖成重搜，合并为单入口统一走缓存判定
    var lastSearchedQuery by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(query, tab) {
        if (query.isBlank()) {
            searchJob?.cancel()
            clearResults()
            lastSearchedQuery = null
            return@LaunchedEffect
        }
        // 返回本页 / 切换类目回来：命中缓存直接恢复上次结果，免防抖 + 全音源重搜
        pageCache.snapshot(query, tab)?.let { cached ->
            songs = cached.songs
            artists = cached.artists
            albums = cached.albums
            songCursors = cached.songCursors
            artistCursors = cached.artistCursors
            albumCursors = cached.albumCursors
            error = cached.error
            loading = false
            return@LaunchedEffect
        }
        // 输入防抖只作用于 query 变化；tab 切换立即搜（不等防抖）
        val queryChanged = query != lastSearchedQuery
        lastSearchedQuery = query
        if (queryChanged) delay(400)
        searchAll()
    }

    fun playOnline(index: Int) {
        if (songs.isEmpty()) return
        // 起播前收起键盘 + 记录搜索历史（StagedPlayer.onStart 回调）
        staged.onStart = {
            focusManager.clearFocus()
            recordHistory()
        }
        staged.playAt(songs, index)
    }

    Scaffold { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 4.dp, end = 16.dp, top = 8.dp, bottom = 4.dp)
                ) {
                    AnimatedBackIcon(
                        visible = showBackButton && !inputFocused,
                        onNavigateUp = onNavigateUp
                    )
                    // 自绘搜索框：28dp 圆角 + surfaceContainerHigh 底 + 聚焦时 primary 描边。
                    // 用 BasicTextField 而非 OutlinedTextField，才能把「图标在框内」做成参考项目的形态。
                    SearchField(
                        value = query,
                        onValueChange = { query = it },
                        onSubmit = {
                            if (query.isNotBlank()) {
                                focusManager.clearFocus()
                                searchAll()
                            }
                        },
                        onClear = { query = "" },
                        onRecognize = {
                            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                putExtra(
                                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                                )
                                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-CN")
                                putExtra(RecognizerIntent.EXTRA_PROMPT, "说出歌名或歌手")
                            }
                            runCatching { speechLauncher.launch(intent) }.onFailure {
                                Toast.makeText(context, "当前设备不支持语音输入", Toast.LENGTH_SHORT).show()
                            }
                        },
                        loading = loading,
                        focused = inputFocused,
                        onFocusedChange = { inputFocused = it },
                        modifier = Modifier.weight(1f)
                    )
                }

                // 类目：分段 chip 组（切换即重搜），选中为实心主色，对齐 myMusic 的 KindToggle
                ToggleChipRow(
                    options = SearchKinds.map { it.label },
                    selectedIndex = tab,
                    onSelect = { tab = it },
                    modifier = Modifier.padding(vertical = 6.dp)
                )

                if (tab == 0 && songs.isNotEmpty()) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                    ) {
                        FilterChip(
                            selected = aggregate,
                            onClick = { aggregate = !aggregate },
                            label = { Text("聚合同曲") }
                        )
                    }
                }

                // 搜索错误 + staged 播放失败合并展示
                (error ?: staged.error)?.let {
                    Text(
                        text = it,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }

                when {
                    query.isBlank() -> HistoryAndHotSearch(
                        history = history,
                        words = hotWords,
                        platformNames = plugins.map { it.name },
                        onPick = { word -> query = word },
                        onClearHistory = {
                            scope.launch { searchHistoryStore.clear() }
                        },
                        onRemoveHistory = { word ->
                            scope.launch { searchHistoryStore.remove(word) }
                        },
                        onAdjustPlatforms = onOpenSettings
                    )

                    else -> {
                        when (tab) {
                            1 -> ArtistResults(
                                results = artists,
                                sourceLabels = sourceLabels,
                                hasMore = artistCursors.values.any { !it.isNullOrBlank() },
                                onLoadMore = ::loadMore,
                                onOpen = { hit ->
                                    recordHistory()
                                    onNavigateToDetail(
                                        "artist", hit.sourceId, hit.artist.id, hit.artist.name
                                    )
                                }
                            )
                            2 -> AlbumResults(
                                results = albums,
                                sourceLabels = sourceLabels,
                                hasMore = albumCursors.values.any { !it.isNullOrBlank() },
                                onLoadMore = ::loadMore,
                                onOpen = { hit ->
                                    recordHistory()
                                    onNavigateToDetail(
                                        "album", hit.sourceId, hit.album.id, hit.album.name
                                    )
                                }
                            )
                            0 -> if (aggregate) AggregatedSongResults(
                                tracks = aggregated,
                                sourceLabels = sourceLabels,
                                hasMore = songCursors.values.any { it.isNullOrBlank().not() },
                                playerState = playerState,
                                onLoadMore = ::loadMore,
                                onPlay = { index ->
                                    val i = songs.indexOf(aggregated.getOrNull(index)?.primary)
                                    if (i >= 0) playOnline(i)
                                },
                                onOpenPicker = { pickerTrack = it },
                                onLongPressSong = { actionsSong = it },
                                loading = loading,
                                actionsSong = actionsSong,
                                onDismissActions = { actionsSong = null }
                            ) else SongResults(
                                results = songs,
                                sourceLabels = sourceLabels,
                                hasMore = songCursors.values.any { it.isNullOrBlank().not() },
                                playerState = playerState,
                                onLoadMore = ::loadMore,
                                onPlay = ::playOnline,
                                onLongPressSong = { actionsSong = it },
                                loading = loading,
                                actionsSong = actionsSong,
                                onDismissActions = { actionsSong = null }
                            )
                        }
                    }
                }
            }

            ResolvingIndicator(staged.resolving)
        }
    }
    pickerTrack?.let { track ->
        SourcePickerSheet(
            track = track,
            sourceLabels = sourceLabels,
            onPick = onPickSource@{
                pickerTrack = null
                staged.onStart = {
                    focusManager.clearFocus()
                    recordHistory()
                }
                staged.playAt(listOf(it), 0)
            },
            onDismiss = { pickerTrack = null }
        )
    }
}

/** 搜索类目（分段控件）。顺序即 tab 索引：0 歌曲 / 1 歌手 / 2 专辑。 */
private enum class SearchKind(val label: String) {
    Song("歌曲"),
    Artist("歌手"),
    Album("专辑")
}

private val SearchKinds = listOf(SearchKind.Song, SearchKind.Artist, SearchKind.Album)

/**
 * 自绘搜索框：28dp 圆角 + surfaceContainerHigh 底 + 聚焦时 primary 描边。
 *
 * 对齐 myMusic 的 SearchField：搜索图标在框内左侧，语音 / 清除在框内右侧。
 * 用 BasicTextField 而非 OutlinedTextField——OutlinedTextField 的描边与内置图标位
 * 达不到参考项目的「大圆角胶囊」观感。
 */
@Composable
private fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onClear: () -> Unit,
    onRecognize: () -> Unit,
    loading: Boolean,
    focused: Boolean,
    onFocusedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(28.dp)
    Row(
        modifier = modifier
            .heightIn(min = 56.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .then(
                if (focused) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape)
                else Modifier
            )
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.width(12.dp))
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Text,
                imeAction = ImeAction.Search
            ),
            keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 14.dp)
                .onFocusChanged { onFocusedChange(it.isFocused) },
            decorationBox = { inner ->
                Box {
                    if (value.isEmpty()) {
                        Text(
                            text = "搜索歌曲、歌手、专辑",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    inner()
                }
            }
        )
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(22.dp),
                strokeWidth = 2.dp
            )
            Spacer(Modifier.width(8.dp))
        } else {
            IconButton(onClick = onRecognize) {
                Icon(
                    imageVector = Icons.Rounded.Mic,
                    contentDescription = "语音搜索",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (value.isNotEmpty()) {
                IconButton(onClick = onClear) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "清除搜索",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun AnimatedBackIcon(visible: Boolean, onNavigateUp: () -> Unit) {
    androidx.compose.animation.AnimatedVisibility(
        visible = visible,
        enter = androidx.compose.animation.fadeIn(),
        exit = androidx.compose.animation.fadeOut()
    ) {
        IconButton(onClick = onNavigateUp) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "返回"
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HistoryAndHotSearch(
    history: List<String>,
    words: List<String>,
    platformNames: List<String>,
    onPick: (String) -> Unit,
    onClearHistory: () -> Unit,
    onRemoveHistory: (String) -> Unit,
    onAdjustPlatforms: () -> Unit
) {
    if (history.isEmpty() && words.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = Icons.Rounded.SearchOff,
                    contentDescription = null,
                    modifier = Modifier.size(56.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "输入关键词搜索在线曲库\n结果可直接点按播放",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 12.dp, start = 32.dp, end = 32.dp)
                )
            }
        }
    } else {
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = MiniPlayerBottomReserve)
        ) {
            if (history.isNotEmpty()) {
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "最近搜索",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onClearHistory) {
                            Text("清除", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        history.forEach { word ->
                            HistoryChip(
                                text = word,
                                onClick = { onPick(word) },
                                onRemove = { onRemoveHistory(word) }
                            )
                        }
                    }
                }
            } else {
                item {
                    Text(
                        text = "搜索记录只保存在本机，不上传，也不参与歌单同步。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp)
                    )
                }
            }
            if (words.isNotEmpty()) {
                item {
                    Text(
                        text = "热门搜索",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(top = 16.dp)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        words.forEachIndexed { index, word ->
                            HotKeywordChip(rank = index + 1, text = word) { onPick(word) }
                        }
                    }
                }
            }
            // 聚合平台说明块：告诉用户一次搜索会同时打几个源，并给出调整入口
            item {
                PlatformsNote(platformNames = platformNames, onAdjust = onAdjustPlatforms)
            }
        }
    }
}

/**
 * 热门搜索词：带序号徽标，前三名用主色强调（对齐 myMusic 的 HotKeywordChip）。
 */
@Composable
private fun HotKeywordChip(rank: Int, text: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .heightIn(min = 40.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = rank.toString(),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 200.dp)
        )
    }
}

/** 历史搜索词：描边胶囊 + 历史图标 + 单条删除（对齐 myMusic 的 HistoryChip）。 */
@Composable
private fun HistoryChip(text: String, onClick: () -> Unit, onRemove: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .heightIn(min = 40.dp)
            .clip(shape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .clickable(onClick = onClick)
            .padding(start = 12.dp, end = 0.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Rounded.History,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 200.dp)
        )
        IconButton(onClick = onRemove, modifier = Modifier.size(36.dp)) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "删除搜索记录“$text”",
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * 聚合平台说明块：告诉用户一次搜索会同时打几个源，并给出调整入口
 * （对齐 myMusic 的 PlatformsNote）。
 */
@Composable
private fun PlatformsNote(platformNames: List<String>, onAdjust: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 4.dp)
        ) {
            Text(
                text = if (platformNames.isEmpty()) "还没有启用参与聚合的平台"
                else "同时搜索 ${platformNames.size} 个平台",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = platformNames.joinToString("、").ifBlank { "到「设置」里打开至少一个平台。" },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        TextButton(onClick = onAdjust) {
            Text("调整", style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun SongResults(
    results: List<Song>,
    sourceLabels: Map<String, String> = emptyMap(),
    hasMore: Boolean,
    playerState: PlayerController.UiState,
    loading: Boolean,
    onLoadMore: () -> Unit,
    onPlay: (Int) -> Unit,
    onLongPressSong: (Song) -> Unit = {},
    actionsSong: Song? = null,
    onDismissActions: () -> Unit = {}
) {
    if (results.isEmpty()) {
        if (loading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            EmptyHint("没有找到相关歌曲")
        }
        return
    }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                bottom = MiniPlayerBottomReserve
            ),
            verticalArrangement = Arrangement.spacedBy(SongRowSegmentGap)
        ) {
        itemsIndexed(results, key = { _, it -> "${it.sourceId}:${it.rawId}" }) { index, song ->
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
                    index = index,
                    count = results.size,
                    onMoreClick = { onLongPressSong(song) },
                    onClick = { onPlay(index) },
                    trailing = {
                        Spacer(modifier = Modifier.width(8.dp))
                        SourceChip(sourceLabels[song.sourceId] ?: song.sourceId)
                    }
                )
            }
        }
        loadMoreItem(hasMore, onLoadMore)
        }
        com.xmgo.music.presentation.shared_components.ScrollToTopButton(
            listState = listState,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 20.dp, bottom = ScrollToTopBottomOffset)
        )
    }
}

/** 聚合结果行：同曲多源合并为一行，右上角「N 源」可打开音源选择弹层。 */
@Composable
private fun AggregatedSongResults(
    tracks: List<AggregatedTrack>,
    sourceLabels: Map<String, String>,
    hasMore: Boolean,
    playerState: PlayerController.UiState,
    loading: Boolean,
    onLoadMore: () -> Unit,
    onPlay: (Int) -> Unit,
    onOpenPicker: (AggregatedTrack) -> Unit,
    onLongPressSong: (Song) -> Unit = {},
    actionsSong: Song? = null,
    onDismissActions: () -> Unit = {}
) {
    if (tracks.isEmpty()) {
        if (loading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            EmptyHint("没有找到相关歌曲")
        }
        return
    }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                bottom = MiniPlayerBottomReserve
            ),
            verticalArrangement = Arrangement.spacedBy(SongRowSegmentGap)
        ) {
            itemsIndexed(tracks, key = { _, it -> it.key }) { index, track ->
                val song = track.primary
                val mediaId = "${song.sourceId}:${song.rawId}"
                SongActionsMenu(
                    song = song,
                    expanded = actionsSong == song,
                    onDismiss = onDismissActions
                ) {
                    SongRow(
                        title = track.title,
                        artworkUrl = song.artworkUrl,
                        subtitle = listOfNotNull(
                            track.artist.ifEmpty { null },
                            song.album
                        ).joinToString(" · "),
                        isCurrent = playerState.current?.mediaId == mediaId,
                        isPlaying = playerState.isPlaying && playerState.current?.mediaId == mediaId,
                        index = index,
                        count = tracks.size,
                        onMoreClick = { onLongPressSong(song) },
                        onClick = { onPlay(index) },
                        trailing = {
                            Spacer(modifier = Modifier.width(8.dp))
                            if (track.candidates.size > 1) {
                                FilterChip(
                                    selected = false,
                                    onClick = { onOpenPicker(track) },
                                    label = { Text("${track.candidates.size} 源") }
                                )
                            } else {
                                SourceChip(sourceLabels[song.sourceId] ?: song.sourceId)
                            }
                        }
                    )
                }
            }
            loadMoreItem(hasMore, onLoadMore)
        }
        com.xmgo.music.presentation.shared_components.ScrollToTopButton(
            listState = listState,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 20.dp, bottom = ScrollToTopBottomOffset)
        )
    }
}

@Composable
private fun ArtistResults(
    results: List<ArtistHit>,
    sourceLabels: Map<String, String> = emptyMap(),
    hasMore: Boolean,
    onLoadMore: () -> Unit,
    onOpen: (ArtistHit) -> Unit
) {
    if (results.isEmpty()) {
        EmptyHint("没有找到相关歌手")
        return
    }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = MiniPlayerBottomReserve)
        ) {
        itemsIndexed(results, key = { _, it -> "${it.sourceId}:${it.artist.id}" }) { _, hit ->
            ResultRow(
                artwork = hit.artist.artworkUrl,
                title = hit.artist.name,
                subtitle = listOfNotNull(
                    "歌手",
                    hit.artist.songCount.takeIf { it > 0 }?.let { "$it 首" }
                ).joinToString(" · "),
                round = true,
                sourceLabel = sourceLabels[hit.sourceId],
                onClick = { onOpen(hit) }
            )
        }
        loadMoreItem(hasMore, onLoadMore)
        }
        com.xmgo.music.presentation.shared_components.ScrollToTopButton(
            listState = listState,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 20.dp, bottom = ScrollToTopBottomOffset)
        )
    }
}

@Composable
private fun AlbumResults(
    results: List<AlbumHit>,
    sourceLabels: Map<String, String> = emptyMap(),
    hasMore: Boolean,
    onLoadMore: () -> Unit,
    onOpen: (AlbumHit) -> Unit
) {
    if (results.isEmpty()) {
        EmptyHint("没有找到相关专辑")
        return
    }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = MiniPlayerBottomReserve)
        ) {
        itemsIndexed(results, key = { _, it -> "${it.sourceId}:${it.album.id}" }) { _, hit ->
            ResultRow(
                artwork = hit.album.artworkUrl,
                title = hit.album.name,
                subtitle = listOfNotNull(
                    "专辑",
                    hit.album.artists.joinToString(" / ") { it.name }.ifEmpty { null }
                ).joinToString(" · "),
                round = false,
                sourceLabel = sourceLabels[hit.sourceId],
                onClick = { onOpen(hit) }
            )
        }
        loadMoreItem(hasMore, onLoadMore)
        }
        com.xmgo.music.presentation.shared_components.ScrollToTopButton(
            listState = listState,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 20.dp, bottom = ScrollToTopBottomOffset)
        )
    }
}

@Composable
private fun ResultRow(
    artwork: String?,
    title: String,
    subtitle: String,
    round: Boolean,
    sourceLabel: String? = null,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(if (round) CircleShape else RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            if (artwork != null) {
                AsyncImage(
                    model = artwork,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    modifier = Modifier
                        .size(24.dp)
                        .align(Alignment.Center),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (sourceLabel != null) {
            Spacer(modifier = Modifier.width(8.dp))
            SourceChip(sourceLabel)
        }
    }
}

/**
 * 音源小尾巴：插件名两字缩写，形态与 [com.xmgo.music.presentation.screens.cloud] 的来源 chip 一致。
 * 只是标签不是筛选——用户点标签不跳转，避免误触。
 */
@Composable
private fun SourceChip(label: String) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
    ) {
        Text(
            text = label,
            fontSize = 10.sp,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

private fun LazyListScope.loadMoreItem(visible: Boolean, onLoadMore: () -> Unit) {
    if (!visible) return
    item {
        TextButton(
            onClick = onLoadMore,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp)
        ) { Text("加载更多") }
    }
}

@Composable
private fun EmptyHint(text: String) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = Icons.Rounded.SearchOff,
                contentDescription = null,
                modifier = Modifier.size(56.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 12.dp, start = 32.dp, end = 32.dp)
            )
        }
    }
}
