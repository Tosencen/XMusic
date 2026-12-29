package com.xmgo.music.playback

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.xmgo.music.R
import com.xmgo.music.presentation.MainActivity

/**
 * 后台播放服务：MediaSessionService 自动接管通知栏、锁屏、蓝牙控制。
 * 音频焦点、拔耳机暂停、播放中断均由 ExoPlayer 配置处理。
 */
@UnstableApi
class PlayerService : MediaSessionService() {

    companion object {
        private const val CACHE_MAX_BYTES = 300L * 1024 * 1024

        // 进程内单例：SimpleCache 同一目录只能有一个实例
        @Volatile private var cache: SimpleCache? = null

        private fun cacheOf(service: PlayerService): SimpleCache =
            cache ?: synchronized(this) {
                cache ?: SimpleCache(
                    File(service.cacheDir, "exo_audio"),
                    LeastRecentlyUsedCacheEvictor(CACHE_MAX_BYTES),
                    StandaloneDatabaseProvider(service)
                ).also { cache = it }
            }
    }

    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        // 边播边存：OkHttp 上游（HTTP/2 + 连接复用）+ 磁盘 LRU 缓存，重复播放/拖动进度不再重下
        val okHttp = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
        val upstream = DefaultDataSource.Factory(this, OkHttpDataSource.Factory(okHttp))
        // 插件占位 URI（plugin://…）→ 播到哪首才换真流地址（resolveStream 是 JS+HTTP，
        // 预解析会让队列"慢慢长"；见 PluginStreamSource 的说明）
        val pluginManager: com.xmgo.music.plugin.PluginManager =
            org.koin.core.context.GlobalContext.get().get()
        val pluginResolving = PluginResolvingDataSourceFactory(upstream, pluginManager)
        // 网盘占位 URI（cloud://…）→ 播到哪首才换真直链（阿里直链 15 分钟过期，不能预解析）
        val cloudResolving = CloudResolvingDataSourceFactory(pluginResolving)
        // 按 mediaId 注入插件登记的防盗链请求头（Referer/UA 等），B 站等源必需
        val headerInjecting = HeaderInjectingDataSourceFactory(cloudResolving)
        val cacheFactory = CacheDataSource.Factory()
            .setCache(cacheOf(this))
            .setUpstreamDataSourceFactory(headerInjecting)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

        // 音乐场景：更快起播，更远缓冲，弱网少卡顿
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(20_000, 60_000, 1_500, 3_000)
            .build()

        // 网盘/本地里的 WMA·APE·AIFF 等容器 media3 原生解不了（28 个 Extractor 无 ASF），
        // 先走 FFmpeg 解封装；mp3/flac/m4a 等仍由 media3 原生路径处理
        val extractorsFactory = object : androidx.media3.extractor.ExtractorsFactory {
            override fun createExtractors(): Array<androidx.media3.extractor.Extractor> =
                arrayOf<androidx.media3.extractor.Extractor>(com.xmgo.music.ffmpeg.FfmpegExtractor()) +
                    androidx.media3.extractor.DefaultExtractorsFactory().createExtractors()
        }

        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(cacheFactory, extractorsFactory))
            // 解码扩展只作兜底（MODE_ON）：已支持的格式继续走 MediaCodec，行为不变。
            // 自定义 AudioSink 挂上伴唱处理器（实时消人声），并开启 AudioTrack 播放参数支持升降调。
            .setRenderersFactory(
                object : androidx.media3.exoplayer.DefaultRenderersFactory(this) {
                    init {
                        setExtensionRendererMode(EXTENSION_RENDERER_MODE_ON)
                        setEnableAudioTrackPlaybackParams(true)
                    }

                    override fun buildAudioSink(
                        context: android.content.Context,
                        enableFloatOutput: Boolean,
                        enableAudioTrackPlaybackParams: Boolean
                    ): androidx.media3.exoplayer.audio.AudioSink =
                        androidx.media3.exoplayer.audio.DefaultAudioSink.Builder(context)
                            .setAudioProcessors(arrayOf(KaraokeRuntime.processor))
                            .setEnableFloatOutput(false)
                            .setEnableAudioTrackPlaybackParams(true)
                            .build()
                }
            )
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()

        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(sessionActivity)
            // 封面缺失/加载失败 → 默认封面（通知永不空窗，避免 ROM 系统占位图顶上）
            .setBitmapLoader(FallbackBitmapLoader(this))
            .build()

        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this).build().apply {
                setSmallIcon(R.drawable.ic_notification)
            }
        )
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }
}
