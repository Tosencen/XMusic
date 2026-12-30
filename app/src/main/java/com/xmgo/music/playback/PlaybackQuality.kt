package com.xmgo.music.playback

/**
 * 播放音质：对应网易云 / QQ 等插件 `resolveStream(args.quality)` 的取值。
 * 插件默认 exhigh（高品质 320k）；这里记住用户选择，懒解析取流时统一透传。
 */
object PlaybackQuality {
    data class Option(val value: String, val label: String, val hint: String)

    val options = listOf(
        Option("standard", "标准", "128kbps MP3，省流量"),
        Option("exhigh", "高品质", "320kbps MP3，默认"),
        Option("lossless", "无损", "FLAC 无损，需平台支持"),
        Option("hires", "Hi-Res", "高解析度，需平台支持")
    )

    @Volatile
    var current: String = "exhigh"

    fun labelOf(value: String = current): String =
        options.firstOrNull { it.value == value }?.label ?: value
}
