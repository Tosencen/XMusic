package com.xmgo.music.presentation.screens.about

import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.xmgo.music.R
import com.xmgo.music.presentation.components.DisclaimerDialog
import com.xmgo.music.presentation.shared_components.InlineLoadingIndicator
import com.xmgo.music.update.AppUpdater
import com.xmgo.music.utils.appVersion
import com.xmgo.music.utils.appVersionCode
import kotlinx.coroutines.launch
import org.koin.mp.KoinPlatform

private const val PROJECT_URL = "https://github.com/Tosencen/XMusic"
private const val ISSUES_URL = "https://github.com/Tosencen/XMusic/issues"
private const val LICENSE_URL = "https://github.com/Tosencen/XMusic/blob/main/LICENSE"
private const val MYMUSIC_URL = "https://github.com/mytv-android/myMusic"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(
    onNavigateUp: () -> Unit
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val updater: AppUpdater = remember { KoinPlatform.getKoin().get() }
    var checking by remember { mutableStateOf(false) }
    var showDisclaimer by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun openUrl(url: String) {
        runCatching { uriHandler.openUri(url) }.onFailure {
            Toast.makeText(context, "无法打开链接", Toast.LENGTH_SHORT).show()
        }
    }

    fun checkUpdate() {
        if (checking) return
        checking = true
        scope.launch {
            val result = runCatching { updater.check() }
            checking = false
            result.onSuccess { info ->
                if (info == null) {
                    Toast.makeText(context, "已是最新版本", Toast.LENGTH_SHORT).show()
                } else {
                    updater.consume()
                    updater.offer(info)
                }
            }.onFailure {
                Toast.makeText(context, "检查更新失败", Toast.LENGTH_SHORT).show()
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.about)) },
                navigationIcon = {
                    IconButton(onClick = onNavigateUp) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.back)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(8.dp))
            // 应用图标：与桌面自适应图标同一套资源（渐变背景 + 圆润音符前景）
            Box(
                modifier = Modifier
                    .size(84.dp)
                    .clip(RoundedCornerShape(24.dp))
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_launcher_background),
                    contentDescription = null,
                    modifier = Modifier.matchParentSize()
                )
                Image(
                    painter = painterResource(R.drawable.ic_launcher_foreground),
                    contentDescription = null,
                    modifier = Modifier
                        .matchParentSize()
                        .graphicsLayer {
                            // 自适应图标被蒙版裁到 66/108，此处等比放大贴近桌面观感
                            scaleX = 1.35f
                            scaleY = 1.35f
                        }
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold)
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.app_tagline),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Text(
                    text = "版本 ${context.appVersion}（${context.appVersionCode}） · MIT License",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(Modifier.height(20.dp))
            // 更新与条款
            AboutGroup {
                AboutRow(
                    topDp = 24.dp,
                    bottomDp = 6.dp,
                    icon = Icons.Rounded.Refresh,
                    title = "检查更新",
                    subtitle = "从 GitHub 获取最新版本",
                    trailing = {
                        if (checking) {
                            InlineLoadingIndicator(modifier = Modifier.size(20.dp))
                        } else {
                            Icon(
                                Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    onClick = ::checkUpdate
                )
                AboutRow(
                    topDp = 6.dp,
                    bottomDp = 24.dp,
                    icon = Icons.Rounded.PrivacyTip,
                    title = "免责声明",
                    subtitle = "使用条款、版权与担保说明",
                    trailing = {
                        Icon(
                            Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    onClick = { showDisclaimer = true }
                )
            }

            Spacer(Modifier.height(12.dp))
            // 项目信息
            AboutGroup {
                AboutRow(
                    topDp = 24.dp,
                    bottomDp = 6.dp,
                    icon = Icons.AutoMirrored.Rounded.OpenInNew,
                    title = "项目主页",
                    subtitle = "github.com/Tosencen/XMusic",
                    trailing = externalIcon(),
                    onClick = { openUrl(PROJECT_URL) }
                )
                AboutRow(
                    icon = Icons.Rounded.BugReport,
                    title = "问题反馈",
                    subtitle = "github.com/Tosencen/XMusic/issues",
                    trailing = externalIcon(),
                    onClick = { openUrl(ISSUES_URL) }
                )
                AboutRow(
                    icon = Icons.Rounded.Code,
                    title = "开源许可",
                    subtitle = "MIT License · 第三方依赖声明",
                    trailing = externalIcon(),
                    onClick = { openUrl(LICENSE_URL) }
                )
                AboutRow(
                    topDp = 6.dp,
                    bottomDp = 24.dp,
                    icon = Icons.Rounded.Favorite,
                    title = "参考项目",
                    subtitle = "myMusic（AGPL-3.0）",
                    trailing = externalIcon(),
                    onClick = { openUrl(MYMUSIC_URL) }
                )
            }

            Spacer(Modifier.height(12.dp))
            AboutGroup {
                Card(
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.secondaryContainer)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "声明",
                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "本应用仅用于个人学习与练习，不提供任何音乐内容。插件、账号与播放内容由用户自行配置并承担相应责任，完整条款见上方「免责声明」。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
            Text(
                text = "XMusic ${context.appVersion}（构建 ${context.appVersionCode}）\n" +
                    "Kotlin · Jetpack Compose · Media3\n" +
                    "请遵守当地法律与各平台服务条款。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                lineHeight = MaterialTheme.typography.bodySmall.lineHeight * 1.3f,
                modifier = Modifier.padding(bottom = 24.dp)
            )
        }
    }

    if (showDisclaimer) {
        DisclaimerDialog(onDismiss = { showDisclaimer = false })
    }
}

/**
 * 模块分组：组内每行是独立背景块，块间 4dp 露底切割（与设置页 [com.xmgo.music.presentation.screens.settings.components.XmsSettingsItem]
 * 同一套规范），不用分割线；首/中/末行的拼接圆角由 [AboutRow] 的 [topDp]/[bottomDp] 负责。
 */
@Composable
private fun AboutGroup(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) { content() }
}

@Composable
private fun externalIcon(): @Composable () -> Unit = {
    Icon(
        Icons.AutoMirrored.Rounded.OpenInNew,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(18.dp)
    )
}

@Composable
private fun AboutRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    /** 拼接圆角：首条 24/6、中间 6/6、末条 6/24（见 [AboutGroup]）。 */
    topDp: Dp = 6.dp,
    bottomDp: Dp = 6.dp,
    trailing: @Composable () -> Unit,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(
            topStart = topDp,
            topEnd = topDp,
            bottomStart = bottomDp,
            bottomEnd = bottomDp
        ),
        colors = CardDefaults.cardColors(
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.secondaryContainer)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(12.dp))
            trailing()
        }
    }
}
