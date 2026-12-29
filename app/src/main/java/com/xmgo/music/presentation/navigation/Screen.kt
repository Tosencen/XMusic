package com.xmgo.music.presentation.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
sealed class Screen : NavKey {
    @Serializable data object Home : Screen()
    @Serializable data object Search : Screen()
    /** 底部 tab「我的」。 */
    @Serializable data object Library : Screen()
    @Serializable data object Settings : Screen()
    @Serializable data object SettingsLookAndFeel : Screen()

    /** 悬浮歌词设置（设置主页入口）。 */
    @Serializable data object OverlayLyricSettings : Screen()
    /** 均衡器设置。 */
    @Serializable data object Equalizer : Screen()
    /** 首选音源设置。 */
    @Serializable data object SourcePreference : Screen()
    /** 落雪自定义音源管理。 */
    @Serializable data object LxSources : Screen()
    @Serializable data object Plugins : Screen()
    @Serializable data object About : Screen()

    /** 最近播放。 */
    @Serializable data object Recent : Screen()

    /** 本地音乐（MediaStore 媒体库）。 */
    @Serializable data object Local : Screen()

    /** 收藏的歌曲。 */
    @Serializable data object Favorites : Screen()

    /** 自建跨源歌单列表。 */
    @Serializable data object Playlists : Screen()

    /** 在线歌单浏览（底部第二个 tab）。 */
    @Serializable data object OnlinePlaylists : Screen()

    /** 自建歌单详情。 */
    @Serializable data class PlaylistDetail(val playlistId: String) : Screen()

    /** 缓存的音乐（设置 → 音乐库）。 */
    @Serializable data object CachedMusic : Screen()

    /** 网盘音乐（主音源）。 */
    @Serializable data object CloudMusic : Screen()

    /** 在线集合详情（kind = playlist | album | artist | chart）。 */
    @Serializable
    data class OnlineDetail(
        val kind: String,
        val sourceId: String,
        val id: String,
        val title: String
    ) : Screen()

    /** 全屏播放页（竖向滑入）。 */
    @Serializable data object Player : Screen()
}
