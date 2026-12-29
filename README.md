# XMusic

> **免责声明**
>
> 本项目仅用于个人学习与练习，由一个播放器外壳和一套插件系统组成，不提供音乐内容或云存储。你需要使用自己的文件、第三方账号；各服务的可用性取决于提供商、地区、账号权限和 API 状态。请遵守内容来源的服务条款和适用法律。

Android 音乐播放器，插件化架构：应用本体只是一个插件运行框架，搜索、播放、歌词、登录等能力全部由第三方 `.qplug` 插件（Rhino JS）提供。

| 歌单 | 播放页 | 悬浮歌词 |
|:---:|:---:|:---:|
| ![歌单列表](docs/screenshots/list.png) | ![播放页](docs/screenshots/player.png) | ![悬浮歌词](docs/screenshots/overlay.png) |

## 功能

- **插件系统**：`.qplug` 在线安装与热更新；内置插件目录——`netease`、`qq`、`kuwo`、`migu`、`kugou`、`soda`
- **浏览**：搜索、歌单 / 专辑 / 歌手详情、扫码与 Cookie 登录
- **播放**：Media3 队列、进度持久化重启恢复、逐字歌词、悬浮歌词（覆盖其它应用上方）
- **本地**：收藏、最近播放、歌单批量缓存下载（进度 / 取消 / 分组），离线播放
- **界面**：Material 3 动态取色、默认深色模式

## 参考项目与致谢

本项目的**界面设计、交互思路与部分实现方案**参考了下列开源项目。实现方式均为「阅读上游的设计与思路，自行用 Kotlin / Jetpack Compose 编写实现」，**未复制上游 AGPL-3.0 源码**，也未打包上游的源码、图片、字体或音频资源。上游的许可证与版权说明按原文复刻于下方，用于致谢与合规说明。

### [myMusic](https://github.com/mytv-android/myMusic)（AGPL-3.0）

- 项目主页：<https://github.com/mytv-android/myMusic>
- 界面与设计稿汇总：<https://mytv-android.github.io/myMusic/>
- 第三方声明：<https://github.com/mytv-android/myMusic/blob/main/THIRD_PARTY_NOTICES.md>
- 许可证：<https://github.com/mytv-android/myMusic/blob/main/LICENSE>（GNU Affero General Public License v3.0）
- 参考版本：myMusic 1.2.195

主要参考内容与本项目对应落点：

| 参考内容 | 参考了什么 | 本项目落点 |
| --- | --- | --- |
| 音源目录与首启引导 | 内置音源清单、首次启动时自动准备可用音源的思路 | `PluginCatalog.SOURCES`、`SourceSetupScreen.kt`、`PluginsScreen.kt` |
| 首页结构 | 榜单轮播 banner、每日推荐、更多榜单、推荐歌单的分区与顺序；点击封面进入次级列表页 | `HomeScreen.kt`、`Screen.OnlineDetail`、`OnlineDetailScreen.kt` |
| 榜单数据与轮播 | 多平台榜单聚合、榜单详情作为独立集合页展示 | `ChartRepository.kt`、`Screen.OnlineDetail(kind = "chart")` |
| 封面取色 | 从封面提取 seed 色生成 `primaryContainer` 作为卡片背景（`CoverSeedRepository` + `rememberCoverTint` 思路） | `ChartAccent.kt`（`rememberChartCoverTint`，MaterialKolor + Coil 128px 位图 + LRU 缓存） |
| 下拉刷新 / 加载动画 | Material 3 Expressive 的 `LoadingIndicator`、`ContainedLoadingIndicator`、`PullToRefreshDefaults.LoadingIndicator` 与流光骨架 | `AppLoading.kt`、`Skeleton.kt`、`ResolvingIndicator.kt` |
| 底部导航与 MiniPlayer 背景 | `BlurPolicy` 降级判定与 `HazeMaterials.regular` 磨砂配方（blurRadius 24dp、noiseFactor 0、tint alpha 0.73/0.8） | `FrostedBackground.kt`、`BottomTabBar.kt`、`MiniPlayer.kt` |
| 主题与配色 | 默认深色、封面动态取色、`TonalSpot` 调色板 | `DataStore.kt`、`rememberDynamicColorScheme` |
| 列表行与菜单 | 歌名粗体 / 歌手细体、右侧三点菜单、菜单项与弹出位置 | `SongRow.kt`、`SongActionsMenu.kt` |
| 均衡器 / 悬浮歌词 | 均衡器与悬浮歌词的功能组织方式 | `EqualizerController.kt`、`EqualizerScreen.kt`、`OverlayLyricManager.kt` |
| 组件化组织 | 复用共享组件而非在各页面重复实现 | `presentation/shared_components/` |

上游所用组件与许可（摘自其 `THIRD_PARTY_NOTICES.md`，本项目未打包这些资源，仅按依赖引入同名开源库）：[MaterialKolor](https://github.com/jordond/MaterialKolor)（MIT，封面动态取色）、[Haze](https://github.com/chrisbanes/haze)（Apache-2.0，MiniPlayer / 导航栏 / 底部播放条毛玻璃）、[Media3 FFmpeg audio extension](https://github.com/androidx/media/tree/1.11.1/libraries/decoder_ffmpeg)（Apache-2.0 / LGPL-2.1-or-later）。

### [XMSLEEP](https://github.com/Tosencen/XMSLEEP)（MIT）

- 项目主页：<https://github.com/Tosencen/XMSLEEP>
- 许可证：MIT License

参考内容与本项目对应落点：

| 参考内容 | 参考了什么 | 本项目落点 |
| --- | --- | --- |
| 底部导航「滑入式胶囊」 | 选中项展开为「图标 + 文字」、胶囊底跟随滑动、容器悬浮毛玻璃；用 `TextMeasurer` 预测量标题宽度、单一 `updateTransition` 统管胶囊宽度/位置/项宽/透明度 | `BottomTabBar.kt` |
| 页面切换转场 | 从小到大出现的缩放转场（`scaleIn(0.94f)` + `fadeIn` / `scaleOut(0.94f)` + `fadeOut`，220ms `FastOutSlowInEasing`），主页与次级页共用一套配方 | `utils/Extensions.kt`（`navPushTransform` / `navPopTransform` / `navPredictivePopTransform`） |

## 许可证与版权说明

### 本项目

XMusic 使用 **MIT License**，完整文本见 [LICENSE](LICENSE)。

```text
MIT License
Copyright (c) 2026 Tochen
```

本项目与 myMusic 无代码或组织上的关联；其 AGPL-3.0 许可不适用于本项目代码。下方复刻上游版权说明仅为致谢与来源标注。

### 参考项目 myMusic 的「许可证」章节（原文复刻）

> 应用代码与纳入的 music-lib 均使用 GNU Affero General Public License v3.0。完整文本见 [LICENSE](https://github.com/mytv-android/myMusic/blob/main/LICENSE)。
>
> 这是一个学习项目。请遵守所在地法律和各音乐平台的服务条款，不要将程序或下载内容用于商业用途。

来源：<https://github.com/mytv-android/myMusic#许可证>（上段为原文复刻，仅把 `LICENSE` 相对链接改为上游绝对地址以免指向本项目）。

### AGPL-3.0 许可文档版权（原文复刻）

```text
GNU AFFERO GENERAL PUBLIC LICENSE
Version 3, 19 November 2007

Copyright (C) 2007 Free Software Foundation, Inc. <https://fsf.org/>
Everyone is permitted to copy and distribute verbatim copies
of this license document, but changing it is not allowed.
```

来源：<https://github.com/mytv-android/myMusic/blob/main/LICENSE>

### 上游第三方声明中的版权行（节选复刻）

myMusic 的 [THIRD_PARTY_NOTICES.md](https://github.com/mytv-android/myMusic/blob/main/THIRD_PARTY_NOTICES.md) 逐项列明了其纳入组件的许可与版权归属。以下为其中带明确版权行的条目节选，**这些组件均未被本项目打包或复制**，仅用于说明上游的版权归属与许可要求：

| 组件 | 上游地址 | 许可 | 版权行 |
| --- | --- | --- | --- |
| AGPL-3.0 许可文档 | <https://www.gnu.org/licenses/agpl-3.0.txt> | 许可文档本身可逐字复制、不得修改 | `Copyright (C) 2007 Free Software Foundation, Inc.` |
| Rush | <https://github.com/shub39/Rush> | GPL-3.0-or-later | `Copyright (C) 2026 Shubham Gorai` |
| AMLL | <https://github.com/amll-dev/applemusic-like-lyrics> | AGPL-3.0 | `Copyright (C) the AMLL contributors (amll-dev)` |
| YesPlayMusic | <https://github.com/ijoji42/YesPlayMusic> | MIT | `Copyright (c) 2020-2023 qier222` |
| Roboto Flex | <https://github.com/googlefonts/roboto-flex> | SIL OFL 1.1 | `Copyright 2017 The Roboto Flex Project Authors (https://github.com/TypeNetwork/Roboto-Flex)` |
| NanoHTTPD | <https://github.com/NanoHttpd/nanohttpd> | BSD 3-Clause | `Copyright (c) 2012 - 2016, nanohttpd` |
| music-lib | <https://github.com/guohuiyuan/music-lib> | AGPL-3.0 | 见上游 `THIRD_PARTY_NOTICES.md` 中 `## music-lib` 章节 |
| SodaM / libresoda | <https://github.com/sodahub-org/sodam> | AGPL-3.0 | 见上游 `THIRD_PARTY_NOTICES.md` 中 `## SodaM / libresoda` 章节 |
| MySpotify | <https://github.com/margbug01/MySpotify> | AGPL-3.0 | 见上游 `THIRD_PARTY_NOTICES.md` 中 `## MySpotify` 章节 |

另需注意上游声明中的一条通用要求（原文大意）：AGPL-3.0 衍生实现须保留该声明与 AGPL-3.0 条款；本项目不含此类衍生实现。

## 构建

```bash
./gradlew assembleDebug      # 调试包
./gradlew assembleRelease    # 正式包
```

- minSdk 26 · Kotlin + Jetpack Compose + Media3
- 各插件仓库见 `PluginCatalog.SOURCES`（GitHub Releases 分发）
