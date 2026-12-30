package com.xmgo.music.presentation.shared_components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.res.painterResource
import com.xmgo.music.R

/**
 * 列表 / 迷你播放条的默认封面占位：与启动图标同款波浪线 + **主题色底**。
 *
 * 不再直接画 `R.drawable.default_cover`——那张图的底色 `#1C1E24` 是写死的冷灰蓝：
 * 暖色深色主题下是一块块突兀的冷色方格，浅色主题下更是一整块黑。
 * 波浪线抽到 [R.drawable.default_cover_fg]，底色/线条颜色都走 Material 主题。
 *
 * 通知/锁屏封面仍用原图（`FallbackBitmapLoader`，系统位图场景没有主题上下文）。
 */
@Composable
fun DefaultCover(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest)
    ) {
        Image(
            painter = painterResource(R.drawable.default_cover_fg),
            contentDescription = null,
            colorFilter = ColorFilter.tint(
                MaterialTheme.colorScheme.onSurfaceVariant,
                blendMode = BlendMode.SrcIn
            ),
            modifier = Modifier.fillMaxSize()
        )
    }
}
