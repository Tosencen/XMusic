package com.xmgo.music.presentation.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** 免责声明正文（与 README 免责声明同源，并补充版权、担保与联系方式说明）。 */
private val disclaimerParagraphs = listOf(
    "本项目仅用于个人学习与练习，不以任何形式提供在线音乐、云存储或受版权保护的媒体内容。",
    "应用本体由播放器外壳和一套插件系统组成。歌曲搜索、播放、歌词、登录等能力来自第三方 .qplug 插件或用户自行配置的音源；插件作者与用户应自行遵守相关服务条款及当地法律法规。",
    "用户通过本应用访问、播放、下载内容所产生的任何版权、使用与法律后果，由用户自行承担，与本应用及开发者无关。",
    "本应用与各音乐平台、网盘服务及参考项目（myMusic、XMSLEEP 等）无任何关联，相关商标、界面与内容归其权利人所有。",
    "本软件按“现状”提供，不附带任何明示或暗示的担保。因使用或无法使用本软件造成的任何直接或间接损失，开发者不承担责任。",
    "如权利人认为相关内容侵犯了您的权益，请通过项目主页（github.com/Tosencen/XMusic）联系，我们会及时处理。"
)

@Composable
private fun DisclaimerBody() {
    Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        disclaimerParagraphs.forEach { paragraph ->
            Text(
                text = paragraph,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** 查看版：关于页 / 插件管理页入口，点「我知道了」或外部关闭。 */
@Composable
fun DisclaimerDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("免责声明") },
        text = { DisclaimerBody() },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("我知道了") }
        }
    )
}

/**
 * 首次安装启动强制版：同意后才进入应用，点「不同意并退出」关闭 App；
 * 不可点外部取消（onDismissRequest 空实现）。
 */
@Composable
fun FirstRunDisclaimerDialog(
    onAgree: () -> Unit,
    onDecline: () -> Unit
) {
    AlertDialog(
        onDismissRequest = {},
        title = { Text("免责声明") },
        text = { DisclaimerBody() },
        confirmButton = {
            TextButton(onClick = onAgree) { Text("同意并进入") }
        },
        dismissButton = {
            TextButton(onClick = onDecline) { Text("不同意并退出") }
        }
    )
}
