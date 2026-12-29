@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class
)

package com.xmgo.music.presentation.shared_components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 统一加载指示器：对齐 myMusic 的 `AppLoading`，使用 Material3 Expressive 的
 * 形变 `LoadingIndicator` / `ContainedLoadingIndicator`（圆 ↔ 方圆之间平滑变形并旋转），
 * 取代旧的圆形波浪 / 裸 CircularProgressIndicator。
 */
@Composable
fun AppLoading(
    modifier: Modifier = Modifier,
    text: String? = null,
    contained: Boolean = false,
    size: Dp? = null
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        val indicatorModifier = if (size != null) Modifier.size(size) else Modifier
        if (contained) {
            ContainedLoadingIndicator(indicatorModifier)
        } else {
            LoadingIndicator(indicatorModifier)
        }
        if (text != null) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** 页面级居中加载（带容器的 Expressive 形变指示器）。 */
@Composable
fun CenterLoadingIndicator(modifier: Modifier = Modifier) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        ContainedLoadingIndicator(Modifier.size(64.dp))
    }
}

/** 行内小加载指示器（按钮/列表项里的转圈）。 */
@Composable
fun InlineLoadingIndicator(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary
) {
    LoadingIndicator(modifier = modifier, color = color)
}

/** 下拉刷新指示器：随下拉进度形变旋转，松手后无缝切换为连续旋转。 */
@Composable
fun androidx.compose.foundation.layout.BoxScope.ExpressivePullRefreshIndicator(
    state: PullToRefreshState,
    isRefreshing: Boolean,
    modifier: Modifier = Modifier
) {
    PullToRefreshDefaults.LoadingIndicator(
        state = state,
        isRefreshing = isRefreshing,
        modifier = modifier.align(Alignment.TopCenter)
    )
}
