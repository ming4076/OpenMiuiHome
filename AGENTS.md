# OpenMiuiHome 开发约定

## 第一优先级是原版功能

HyperOS 原版是默认实现，也是更新与回归测试的基准。原版功能、数据完整性和稳定性优先于任何第三方增强或主题。先交付可用的原版路径，再接入可选功能。发生冲突时，修复、降级或停用扩展。原版修复应能单独合并和回移。

- 更新原版前先定位版本、入口、对应方法及状态变化。核对触发条件、阈值、取消、回调顺序和持久化。相同轨迹的逐帧对照用于验证代码判断。
- 默认路径保持 Miuix Glass、Miuix Icons 和 Kyant 连续圆角。依据窗口尺寸、系统 Insets、密度、屏幕圆角和能力选择行为，避免按机型、序列号或数据库行号写特例。
- 未设置主题、读取到旧值、扩展缺失或初始化失败时，直接使用原版。关闭扩展后释放它的监听器、动画、采样层和缓存，默认启动及每帧绘制无需初始化可选库。

## 在现有边界上修改

以下路径相对 `app/src/main/kotlin/com/miui/home/`。仓库目前使用单一 `:app` 模块。

| 领域 | 先读 | 归属 |
| --- | --- | --- |
| 状态与数据 | `HomeApplication.kt`、`model/HomeSettings.kt`、`model/Workspace.kt`、`model/HomeDatabase.kt` | 统一管理偏好、页面、项目身份、约束、事务和备份 |
| 桌面与输入 | `ui/HomeScreen.kt`、`ui/Geometry.kt`、`ui/Interactions.kt` | 同一份几何结果供绘制、命中、拖放和图标归位使用 |
| 设置与材质 | `settings/HomeSettingsActivity.kt`、`settings/SettingsScaffold.kt`、`ui/HomeTheme.kt`、`ui/WorkspaceGlass.kt` | 设置入口、原版组件、壁纸采样和材质生命周期 |
| 小组件 | `widget/WidgetController.kt`、`widget/SystemMaml.kt`、`ui/WidgetStack.kt` | 绑定、配置、可见性、堆叠与资源释放 |
| 窗口与最近任务 | `recents/HomeTransitions.kt`、`recents/SwipeUpTransition.kt`、`recents/HomeMotion.kt`、`recents/TransitionMotion.kt` | 系统回调、手势会话、窗口所有权、打断与最终提交 |

优先复用这些入口。保留 Manifest 组件、Intent、Provider、AIDL、偏好键和备份格式的兼容性。`system` 与 `standalone` 表达安装方式，主题选择独立于这两个变体。

## 扩展的接入方式

1. **先保留默认行为。** 从实际差异提取最小的渲染函数、布局策略或运动参数。提取接入点的提交应能在未引入第三方依赖时通过原版回归。避免为一个主题复制整个 Launcher 或预先搭建通用插件系统。
2. **集中选择实现。** 在应用或场景装配入口解析用户选择，注入本次界面需要的实现。主题专有代码、资源和库调用集中在对应主题包，增强功能按用途独立存放。公共模型、数据库、系统服务及原版组件不依赖具体扩展。避免在各个手势回调、图标和设置行里反复判断主题名。
3. **保留唯一的数据来源。** 布局修改经 `HomeApplication.layout`，状态修改经 `edit` 或 `change`。扩展偏好使用独立命名空间。主题网格从原布局生成可逆投影，独立排列按用户、桌面模式和主题隔离。切换主题本身不得重写原版坐标、重建文件夹、解绑小组件或清空堆叠。无法放置时回退到兼容布局。
4. **保证切换完整。** 先确认新主题的布局和资源可用，再统一切换。拖放、文件夹手势、窗口过渡进行中时，让当前会话沿用原实现到结束或由宿主取消。释放旧资源后重新计算布局与命中区域。进程重启和切回原版都要能恢复。
5. **宿主掌管系统交互。** 输入分发、权限、任务清理、窗口事务、完成回调和震动由宿主管理。动画扩展可计算轨迹、速度、缩放、模糊和圆角。打断时从当前 `WindowSample` 接续，保留每个任务的独立进度，每次系统过渡只完成一次。

## 国际化（i18n）

**禁止硬编码用户可见字符串。** 桌面、设置、小组件、可选主题和扩展统一使用 Android 资源系统。标题、按钮、对话框、Toast、通知、错误提示、预览文案和无障碍描述都适用。

- 文案放入所属源集的 `res/values/strings.xml` 和对应语言目录。Compose 用 `stringResource`、`pluralStringResource`，其他代码用 `getString`、`getQuantityString`，XML 用 `@string/…`。
- 句子使用带位置编号的格式参数，复数用 `plurals`。禁止拼接译文或在代码中按语言分支写文案。日期、时间、数字和单位采用当前语言环境的格式化 API。
- 持久化稳定标识，显示时解析资源。保留用户输入的名称。协议字段、包名、日志和调试标签与界面文案分开处理。具体翻译和评审要求见 [CONTRIBUTING.md](CONTRIBUTING.md#国际化i18n)。

## 接入范例：iOS 外观（Glasmio）

`theme/ios/` 下已落地的 iOS 外观（基于 Glasmio）是第三方主题和功能在不影响 HyperOS 主架构的前提下接入的标准范例。新增其他主题或扩展时，应参照同一边界拆分职责（完整实现说明见 [docs/ios-theme.md](docs/ios-theme.md)）：

| 领域 | 主题包负责（`theme/ios/`） | 宿主继续负责 |
| --- | --- | --- |
| 外观与布局隔离 | 提供 `IosGeometry`、`IosPadGeometry` 网格、Dock 与图标尺寸；通过独立的 `ios:*` 布局投影适配手机及平板横竖屏 | `HomeApplication.layout` 统一执行放置约束、项目 ID、文件夹成员、小组件绑定与持久化；`primaryLayout` 继续服务 Provider、系统偏好与备份，切换外观不破坏原版布局 |
| 设置页与控件 | `IosSettings` 在主题包内使用 `GlasmioTheme`、`GlasmioScaffold` 和偏好组件独立呈现 | `HomeSettingsActivity` 与 `SystemPreferences` 掌管设置项可见性、当前值、校验、写入与跳转动作 |
| 桌面、资源库与材质 | `IosBackdrop`、`IosFolder`、`IosAppLibrary`、`IosSpotlight` 与 `IosWidgetStack` 负责背景采样、液态玻璃折射、连续圆角与独有交互 | 提供壁纸与场景来源、应用目录、拖放编排，管理窗口和前后台生命周期 |
| 窗口与最近任务动画 | `IosUnlockProjection`、`IosGenieModel` / `IosGenieTransition`、`IosDeckScroll` 与 `IosLibraryMotion` 计算连续的逐帧运动参数 | 接管系统手势与权限，协调并行动画、打断、取消、任务切换和真实窗口提交 |

评审时先运行原版，再启用扩展，切回并冷启动。重点检查原版设置读写、跨页拖放、文件夹归位、小组件内容、快速开关应用与最近任务。对高频改动比较同一真机、同一轨迹的帧时间和资源占用。发现原版回归时先处理回归。

## 提交与验证

- 代码、注释和提交信息使用英文，提交标题采用 `type(scope): summary`。原版修复、公共接入点和主题实现分开提交。
- 将回归测试归入现有功能域，优先直接测试核心逻辑。构建命令、PR 要求见 [CONTRIBUTING.md](CONTRIBUTING.md)。
- 代拟、创建或更新 PR 时，保留[模板](.github/pull_request_template.md)中的原版回归结果及必填 AI 使用声明。代理参与的 PR 填「是」，按组合列出 AI 工具、Harness、Model、可见版本和参与范围，包含子代理。未知信息填「未披露」。区分代理验证与人工复核，人工复核状态以提交者实际确认为准。
- 仓库中只保留可公开的实现、资源与文档。使用外部签名配置，提交前检查暂存区，排除设备数据、反编译文件、令牌和私钥。
