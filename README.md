# OpenMiuiHome

用 Kotlin、Jetpack Compose 和 AGSL 重写的开源 HyperOS 系统桌面。

默认以小米官方原生版（Rust + Flutter）系统桌面为基准，完整复刻日常桌面、小组件、系统手势与最近任务；同时在桌面设置里内置了一套基于 [Glasmio](https://github.com/NEORUAA/Glasmio) 的可选 iOS 外观，手机和平板都做了完整适配。

[下载预发布版](https://github.com/NEORUAA/OpenMiuiHome/releases/tag/prerelease) · [反馈问题](https://github.com/NEORUAA/OpenMiuiHome/issues/new/choose) · [AGPL-3.0 许可证](LICENSE)

---

## Miuix（默认 · HyperOS 原生版复刻）

以官方 Rust + Flutter 原生版系统桌面（当前同步至 `8.01.03.1675`）为对照基准，完整复刻其交互逻辑与视觉细节。UI 沿用 Miuix Glass、Miuix Icons 和 Kyant 连续圆角，窗口过渡直接对接 Android 原生接口与系统手势。

<p align="center">
  <a href="docs/media/showcase.mp4"><img src="docs/media/preview.webp" width="23%" alt="HyperOS 默认外观手机端演示" title="点击查看手机端原始录屏（MP4）"></a>
  <a href="docs/media/pad-home.webp"><img src="docs/media/pad-home.webp" width="34%" alt="HyperOS 默认外观平板桌面" title="点击查看原图"></a>
  <a href="docs/media/pad-settings.webp"><img src="docs/media/pad-settings.webp" width="34%" alt="HyperOS 默认外观平板设置页" title="点击查看原图"></a>
</p>

<sub>预览图均可直接点击查看原始录屏或原图。</sub>

- **桌面与整理**：经典 / 抽屉 / 极简模式、分页管理、双指编辑、全局搜索、负一屏切换、图标尺寸与无字模式，以及大文件夹外露应用直启与独立 / 折叠区角标。
- **小组件**：支持标准 Android AppWidget 与小米 MAML 动态组件，涵盖组件堆叠切换与编辑、相册选图和跨尺寸调整。
- **手势与最近任务**：与系统导航手势联动的应用启停、可打断并行动画、横滑切任务、多样式后台卡片、分屏与小窗。
- **平板与大屏**：横竖屏自适应布局、平板 Dock、工作台模式和多窗口交互。

> 项目仍在持续迭代，部分 MAML 内容、系统导航及多窗口能力依赖对应 HyperOS 版本与系统服务授权。

## iOS 外观（可选 · Glasmio）

在「桌面设置 → 外观风格」中可随时切换到 iOS 外观。界面控件、液态玻璃（Liquid Glass）折射材质与符号图标由 [Glasmio](https://github.com/NEORUAA/Glasmio) 驱动，桌面布局、动效与手势参照 iOS / iPadOS 27 SpringBoard 规格在 Android 端独立重建。

切换主题时，iOS 布局单独存储，切回默认不会破坏原有 HyperOS 桌面的图标位置、文件夹成员或小组件绑定。

<p align="center">
  <a href="docs/media/ios-phone.mp4"><img src="docs/media/ios-phone-preview.webp" width="23%" alt="iOS 外观手机端演示" title="点击查看手机端原始录屏（MP4）"></a>
  <a href="docs/media/ios-pad.mp4"><img src="docs/media/ios-pad-preview.webp" width="69%" alt="iOS 外观平板端演示" title="点击查看平板端原始录屏（MP4）"></a>
</p>

- **手机端**：4×6 网格与贴底 Dock（自动隐藏手势条、保留三键导航）、底部搜索胶囊与可拖动翻页的指示器、下拉 Spotlight、末页 App 资源库（顶栏渐进模糊与分类展开）、玻璃文件夹连续形变以及堆叠组件编辑。
- **平板端**：iPad 风格悬浮 Dock（常驻应用 + 最近应用 + 资源库入口，应用内亦可呼出）、四列 App 资源库波浪展开、居中浮动 Spotlight 与双排最近任务视图。
- **动画与交互**：解锁图标飞入、Genie 网格形变应用启停、跟手可打断的后台切换与手势回弹。更多实现细节见 [iOS 外观说明](docs/ios-theme.md)。

---

## 安装说明

最低要求 **Android 15（API 35）**。项目提供两个构建变体：

| 变体 | 包名 | 说明 |
| --- | --- | --- |
| `system` | `com.miui.home` | 替换系统桌面，完整对接 HyperOS 手势、导航与最近任务；预发布版默认使用此变体 |
| `standalone` | `io.github.neoruaa.openhome` | 独立安装，与系统原桌面共存，适合快速体验界面或调试布局 |

`system` 变体使用项目独立签名，覆盖安装需要系统允许使用该签名更新系统桌面并授予相关权限。替换前请先备份原版 APK 与桌面布局；如果只是想先看看效果，建议自己构建 `standalone` 变体。

## 本地构建

环境依赖与 [CI 工作流](.github/workflows/main.yml) 保持一致：

- **JDK 21**
- **Android SDK**：Platform 37.1、Platform 37.2、Build Tools 37.0.0
- **NDK / CMake**：NDK `27.1.12297006`、CMake `3.22.1`

配置好 `ANDROID_HOME`（或在 `local.properties` 中写明 `sdk.dir`）后，将 [Glasmio](https://github.com/NEORUAA/Glasmio) 的 `main` 分支拉取到本仓库同级的 `Glasmio` 目录（如果放在其他路径，可在 `local.properties` 里通过 `glasmio.sourceDir` 指定）：

```sh
./gradlew :app:assembleStandaloneDebug
./gradlew :app:testSystemDebugUnitTest
./gradlew :app:assembleSystemRelease
```

产物位于 `app/build/outputs/apk/` 下对应的变体目录。

## 参与贡献

改动以保证 HyperOS 默认桌面的完整度和稳定性为前提，第三方增强和可选主题走独立边界接入。提 PR 前请看一眼 [贡献指南](CONTRIBUTING.md) 和 [架构约定](AGENTS.md)，并按模板写明原版回归情况与 AI 工具使用声明。

## 开源致谢

OpenMiuiHome 直接或间接基于以下开源项目，感谢各位作者与社区贡献者：

- [Miuix](https://github.com/compose-miuix-ui/miuix)：提供 HyperOS 风格的界面组件、设置项、玻璃材质和图标。
- [Glasmio](https://github.com/NEORUAA/Glasmio)：提供可选 iOS 外观所需的液态玻璃渲染、控件、导航栏、设置页与 SF Symbols 支持；其底层实现与组件生态也致谢 [AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass)、[SFCompose](https://github.com/Nevodev/SFCompose) 与 [Reorderable](https://github.com/Calvin-LL/Reorderable) 等上游项目（完整声明见 [Glasmio 第三方声明](https://github.com/NEORUAA/Glasmio/blob/main/THIRD_PARTY_NOTICES.md)）。
- [Shapes](https://github.com/Kyant0/Shapes) & [Capsule](https://github.com/Kyant0/Capsule)（[Kyant](https://github.com/Kyant0)）：提供文件夹、卡片和搜索栏的连续圆角几何。
- [Kotlin](https://github.com/JetBrains/kotlin) & [AndroidX](https://github.com/androidx/androidx)：Jetpack Compose UI、手势框架与 Palette 图标取色。
- [Lottie for Android](https://github.com/airbnb/lottie-android) & [AndroidSVG](https://github.com/BigBadaboom/androidsvg)：矢量动效播放与 SVG 插图渲染。
- [gRPC Java](https://github.com/grpc/grpc-java) & [Protocol Buffers](https://github.com/protocolbuffers/protobuf)：Binder 跨进程通信与桌面布局迁移数据读写。
- [JUnit 4](https://github.com/junit-team/junit4)：布局、手势与动画逻辑单元测试。

## 许可证

本项目代码采用 [GNU Affero General Public License v3.0](LICENSE)（`AGPL-3.0-only`），应用内可在「桌面设置 → 关于 → 开源许可证」离线查看全文。

OpenMiuiHome 为独立社区项目，HyperOS、MIUI、iOS 及相关商标与原厂资源均归各自权利人所有；第三方依赖和 Gradle Wrapper 沿用其各自许可证。
