package com.xmgo.music.presentation.navigation

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.xmgo.music.playback.PlayerController
import com.xmgo.music.presentation.adaptive.rememberAdaptiveLayout
import com.xmgo.music.presentation.screens.about.AboutScreen
import com.xmgo.music.presentation.screens.home.HomeScreen
import com.xmgo.music.presentation.screens.player.PlayerScreen
import com.xmgo.music.presentation.screens.cloud.CloudMusicScreen
import com.xmgo.music.presentation.screens.search.SearchScreen
import com.xmgo.music.presentation.screens.settings.SettingsLookAndFeel
import com.xmgo.music.presentation.screens.settings.SettingsScreen
import com.xmgo.music.presentation.shared_components.MiniPlayer
import com.xmgo.music.utils.navPopTransform
import com.xmgo.music.utils.navPredictivePopTransform
import com.xmgo.music.utils.navPushTransform
import com.xmgo.music.utils.navigateBack
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.haze
import org.koin.compose.getKoin
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt

private val screenTransitionMetadata =
    NavDisplay.transitionSpec { navPushTransform } +
        NavDisplay.popTransitionSpec { navPopTransform } +
        NavDisplay.predictivePopTransitionSpec { swipeEdge -> navPredictivePopTransform(swipeEdge) }

@Composable
fun Nav() {
    // 不做 savedState 跨进程恢复：进程重建后总是回首页，避免恢复栈缺 Home 导致 back 早退
    val backStack = remember { NavBackStack<NavKey>(Screen.Home) }
    val playerController: PlayerController = getKoin().get()
    val cachedMusicStore: com.xmgo.music.data.cache.CachedMusicStore = getKoin().get()
    val pluginManager: com.xmgo.music.plugin.PluginManager = getKoin().get()
    // 缓存结果全局提示（开始/成功/失败经 CachedMusicStore.events 广播）
    val context = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.runtime.LaunchedEffect(Unit) {
        cachedMusicStore.events.collect { msg ->
            android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    // 首启音源准备：自动下载并安装核心音源，装好直接进应用。
    // 参考项目（myMusic）的音源是内置的，首启即开箱可用；我方走插件制，
    // 等价做法就是首启先把音源装好，用户不用逐个勾选。
    var setupAck by com.xmgo.music.data.datastore.rememberPluginSetupAck()
    var setupHandled by remember { androidx.compose.runtime.mutableStateOf(false) }
    val showSetup = !setupAck && !setupHandled && pluginManager.plugins.isEmpty()
    // 媒体通知权限（播放服务通知栏控制）：等首启音源配置处理完再请求，
    // 避免与配置弹窗同屏叠加（错峰，一次只打扰一件事）
    val notifLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { }
    androidx.compose.runtime.LaunchedEffect(setupAck) {
        if (setupAck &&
            android.os.Build.VERSION.SDK_INT >= 33 &&
            androidx.core.content.ContextCompat.checkSelfPermission(
                context, android.Manifest.permission.POST_NOTIFICATIONS
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            notifLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    // 底部四 tab：仅在根 tab 页面显示，进入二级页自动隐藏
    val showTabs = backStack.lastOrNull() in TabRootScreens
    // 平板宽屏 / 折叠屏书本姿态：设置类页面用双栏（左列表 + 右详情）
    val adaptive = rememberAdaptiveLayout()
    val settingsSubpages = setOf<Screen>(
        Screen.SettingsLookAndFeel,
        Screen.OverlayLyricSettings,
        Screen.Equalizer,
        Screen.SourcePreference,
        Screen.LxSources,
        Screen.Plugins,
        Screen.About
    )
    val twoPane = (adaptive.isWide || adaptive.isBookPosture) &&
        backStack.lastOrNull() in settingsSubpages
    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        // Haze 采样源：包住页面内容层，供底部导航的 hazeChild 采样做毛玻璃。
        // 底栏本身在这个 Box 之外（是兄弟节点），不会形成
        // 「hazeChild 成为自身 haze 源的后代」的 RenderNode 成环。
        val hazeState = remember { HazeState() }
        androidx.compose.runtime.CompositionLocalProvider(
            // 底部悬浮层（tab 栏 / MiniPlayer）合计占用高度 → 各列表的 contentPadding 底部预留
            com.xmgo.music.presentation.shared_components.LocalBottomOverlayReserve provides
                if (showTabs) {
                    com.xmgo.music.presentation.shared_components.BottomOverlayReserve.WithTabs
                } else {
                    com.xmgo.music.presentation.shared_components.BottomOverlayReserve.NoTabs
                }
        ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
                .haze(hazeState)
        ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (twoPane) Modifier.padding(start = 380.dp) else Modifier)
        ) {
        NavDisplay(
            backStack = backStack,
            onBack = { backStack.navigateBack() },
            modifier = Modifier
                .fillMaxSize(),
            entryDecorators = listOf(
                rememberSaveableStateHolderNavEntryDecorator(),
                rememberViewModelStoreNavEntryDecorator()
            ),
            entryProvider = entryProvider {
                entry<Screen.Home>(
                    metadata = screenTransitionMetadata
                ) {
                    HomeScreen(
                        onNavigateToSearch = {
                            backStack.navigate(Screen.Search)
                        },
                        onNavigateToFavorites = {
                            backStack.navigate(Screen.Favorites)
                        },
                        onNavigateToSettings = {
                            backStack.navigate(Screen.Settings)
                        },
                        onNavigateTo = backStack::navigate,
                        onNavigateToDetail = { kind, sourceId, id, title ->
                            backStack.navigate(Screen.OnlineDetail(kind, sourceId, id, title))
                        }
                    )
                }

                entry<Screen.Local>(
                    metadata = screenTransitionMetadata
                ) {
                    com.xmgo.music.presentation.screens.local.LocalScreen(
                        onNavigateUp = backStack::navigateBack
                    )
                }

                entry<Screen.OnlineDetail>(
                    metadata = screenTransitionMetadata
                ) { entry ->
                    com.xmgo.music.presentation.screens.online.OnlineDetailScreen(
                        kind = entry.kind,
                        sourceId = entry.sourceId,
                        id = entry.id,
                        onNavigateUp = backStack::navigateBack,
                        onNavigateToDetail = { kind, sourceId, id, title ->
                            backStack.navigate(Screen.OnlineDetail(kind, sourceId, id, title))
                        }
                    )
                }

                entry<Screen.Recent>(
                    metadata = screenTransitionMetadata
                ) {
                    com.xmgo.music.presentation.screens.recent.RecentScreen(
                        onNavigateUp = backStack::navigateBack
                    )
                }

                entry<Screen.Favorites>(
                    metadata = screenTransitionMetadata
                ) {
                    com.xmgo.music.presentation.screens.favorites.FavoritesScreen(
                        onNavigateUp = backStack::navigateBack
                    )
                }

                entry<Screen.Playlists>(
                    metadata = screenTransitionMetadata
                ) {
                    com.xmgo.music.presentation.screens.playlists.PlaylistsScreen(
                        onNavigateUp = backStack::navigateBack,
                        onOpenPlaylist = { backStack.navigate(Screen.PlaylistDetail(it)) },
                        showBackButton = backStack.size > 1
                    )
                }

                entry<Screen.OnlinePlaylists>(
                    metadata = screenTransitionMetadata
                ) {
                    com.xmgo.music.presentation.screens.online.OnlinePlaylistsScreen(
                        onOpenPlaylist = { sourceId, playlist ->
                            backStack.navigate(
                                Screen.OnlineDetail("playlist", sourceId, playlist.id, playlist.name)
                            )
                        }
                    )
                }

                entry<Screen.PlaylistDetail>(
                    metadata = screenTransitionMetadata
                ) { entry ->
                    com.xmgo.music.presentation.screens.playlists.PlaylistDetailScreen(
                        playlistId = entry.playlistId,
                        onNavigateUp = backStack::navigateBack,
                        onDeleted = { backStack.navigateBack() }
                    )
                }

                entry<Screen.CloudMusic>(
                    metadata = screenTransitionMetadata
                ) {
                    CloudMusicScreen(
                        onNavigateUp = backStack::navigateBack
                    )
                }
                entry<Screen.CachedMusic>(
                    metadata = screenTransitionMetadata
                ) {
                    com.xmgo.music.presentation.screens.cached.CachedMusicScreen(
                        onNavigateUp = backStack::navigateBack
                    )
                }

                entry<Screen.Search>(
                    metadata = screenTransitionMetadata
                ) {
                    SearchScreen(
                        onNavigateUp = backStack::navigateBack,
                        onNavigateToDetail = { kind, sourceId, id, title ->
                            backStack.navigate(Screen.OnlineDetail(kind, sourceId, id, title))
                        },
                        showBackButton = backStack.size > 1,
                        onOpenSettings = { backStack.navigate(Screen.Settings) }
                    )
                }

                entry<Screen.Library>(
                    metadata = screenTransitionMetadata
                ) {
                    com.xmgo.music.presentation.screens.library.LibraryScreen(
                        onNavigate = backStack::navigate
                    )
                }

                entry<Screen.Settings>(
                    metadata = screenTransitionMetadata
                ) {
                    SettingsScreen(
                        onNavigateUp = backStack::navigateBack,
                        onNavigate = backStack::navigate
                    )
                }

                entry<Screen.SettingsLookAndFeel>(
                    metadata = screenTransitionMetadata
                ) {
                    SettingsLookAndFeel(
                        onNavigateUp = backStack::navigateBack
                    )
                }

                entry<Screen.OverlayLyricSettings>(
                    metadata = screenTransitionMetadata
                ) {
                    com.xmgo.music.presentation.screens.settings.OverlayLyricSettingsScreen(
                        onNavigateUp = backStack::navigateBack
                    )
                }

                entry<Screen.Equalizer>(
                    metadata = screenTransitionMetadata
                ) {
                    com.xmgo.music.presentation.screens.settings.EqualizerScreen(
                        onNavigateUp = backStack::navigateBack
                    )
                }

                entry<Screen.SourcePreference>(
                    metadata = screenTransitionMetadata
                ) {
                    com.xmgo.music.presentation.screens.settings.SourcePreferenceScreen(
                        onNavigateUp = backStack::navigateBack
                    )
                }

                entry<Screen.LxSources>(
                    metadata = screenTransitionMetadata
                ) {
                    com.xmgo.music.presentation.screens.settings.LxSourcesScreen(
                        onNavigateUp = backStack::navigateBack
                    )
                }

                entry<Screen.Plugins>(
                    metadata = screenTransitionMetadata
                ) {
                    com.xmgo.music.presentation.screens.plugins.PluginsScreen(
                        onNavigateUp = backStack::navigateBack
                    )
                }

                entry<Screen.About>(
                    metadata = screenTransitionMetadata
                ) {
                    AboutScreen(
                        onNavigateUp = backStack::navigateBack
                    )
                }
            }
        )
        }
        if (twoPane) {
            Row(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .width(380.dp)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.surface)
                ) {
                    SettingsScreen(
                        onNavigateUp = backStack::navigateBack,
                        onNavigate = backStack::navigate
                    )
                }
            }
        }
        } // Haze 采样源 Box 闭合
        } // CompositionLocalProvider 闭合

        // 播放页真底部弹窗：弹层形态（下层真实渲染、缝隙实时透出），
        // 不走 Nav entry——弹窗与页面共存，关闭无重组空档
        var showPlayer by remember { mutableStateOf(false) }

        // 悬浮播放模块：首页与音乐列表页显示；有 tab 栏时抬到其上方
        val showMiniPlayer = when (backStack.lastOrNull()) {
            Screen.Home,
            Screen.Playlists,
            Screen.OnlinePlaylists,
            Screen.PlaylistDetail,
            Screen.Library,
            Screen.Local,
            Screen.Recent,
            Screen.Favorites,
            Screen.CachedMusic,
            Screen.CloudMusic,
            Screen.Search,
            is Screen.OnlineDetail -> true

            else -> false
        }

        if (showTabs) {
            Box(modifier = Modifier.align(Alignment.BottomCenter)) {
                BottomTabBar(
                    current = backStack.lastOrNull() as? Screen,
                    onSelect = { target ->
                        if (backStack.lastOrNull() != target) {
                            backStack.clear()
                            backStack.add(target)
                        }
                    },
                    hazeState = hazeState
                )
            }
        }

        if (showMiniPlayer) {
            // 让开底部导航：有 tab 栏时抬到悬浮胶囊之上（32dp 离底 + 80dp 胶囊 + 4dp 间隙），
            // 无 tab 栏的二级页只抬 80dp（贴底留白）。
            // 这里用 offset 而不是 padding —— padding 在这条链路上不生效（实测内容仍贴在底栏上）。
            val miniPlayerLift = with(LocalDensity.current) {
                (if (showTabs) {
                    com.xmgo.music.presentation.shared_components.BottomOverlayReserve.MiniPlayerLiftWithTabs
                } else {
                    com.xmgo.music.presentation.shared_components.BottomOverlayReserve.MiniPlayerLiftNoTabs
                }).toPx()
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .offset { IntOffset(0, -miniPlayerLift.roundToInt()) }
            ) {
                MiniPlayer(
                    playerController = playerController,
                    onOpenPlayer = { showPlayer = true },
                    hazeState = hazeState
                )
            }
        }
        // 播放页 scrim：独立淡入淡出（不跟弹窗滑动——标准底部弹窗行为），
        // 拖拽时透明度随 PlayerSheetState.dragProgress 衰减到 0
        androidx.compose.animation.AnimatedVisibility(
            visible = showPlayer,
            enter = androidx.compose.animation.fadeIn(
                androidx.compose.animation.core.tween(380)
            ),
            exit = androidx.compose.animation.fadeOut(
                androidx.compose.animation.core.tween(380)
            ),
            modifier = Modifier.fillMaxSize()
        ) {
            val drag by com.xmgo.music.playback.PlayerSheetState.dragProgress
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Color.Black.copy(alpha = 0.5f * (1f - drag.coerceIn(0f, 1f)))
                    )
                    // 点暗部关闭；同时吞掉触摸，不让它穿透到下层页面
                    .clickable { showPlayer = false }
            )
        }
        // 播放页弹层（最上层）：从下滑入/滑出，关闭时下层（首页等）始终真实可见
        val sheetTween = androidx.compose.animation.core.tween<Float>(380)
        val sheetOffsetTween = androidx.compose.animation.core.tween<androidx.compose.ui.unit.IntOffset>(380)
        androidx.compose.animation.AnimatedVisibility(
            visible = showPlayer,
            enter = androidx.compose.animation.slideInVertically(
                animationSpec = sheetOffsetTween
            ) { it } + androidx.compose.animation.fadeIn(sheetTween),
            exit = androidx.compose.animation.slideOutVertically(
                animationSpec = sheetOffsetTween
            ) { it } + androidx.compose.animation.fadeOut(sheetTween)
        ) {
            PlayerScreen(
                onNavigateUp = { showPlayer = false }
            )
        }
        // 首启音源准备页：盖在所有页面之上（准备期间不让用户进首页看到空音源）
        if (showSetup) {
            com.xmgo.music.presentation.screens.setup.SourceSetupScreen(
                coordinator = org.koin.compose.koinInject<com.xmgo.music.plugin.setup.SourceSetupCoordinator>(),
                onFinished = {
                    setupAck = true
                    setupHandled = true
                }
            )
        }
    }
}

fun NavBackStack<NavKey>.navigate(screen: NavKey) {
    remove(screen)
    add(screen)
}
