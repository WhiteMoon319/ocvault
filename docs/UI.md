# 尺素寸心 · 界面规范

[页面选择](#页面选择) · [导航与留白](#导航与留白) · [组件用法](#组件用法) · [颜色与排版](#颜色与排版) · [编辑与反馈](#编辑与反馈) · [文案与无障碍](#文案与无障碍) · [验收](#验收)

**让作者一眼看清当前对象、故事时刻和下一步操作。** 写《海上来信》时，作者可能要翻查林照夜的档案，核对沈渡离港的那一天。查完回到正文，应该能接着写。

本规范适用于 Android Compose 客户端的新页面和改动。入口名称采用白话文案。群聊示例来自 2.5 版。使用流程见 [README](../README.md)，存储、版本与同步规则见[设计取舍](DESIGN.md)。

## 页面选择

| 作者的任务 | 页面怎么排 | 参照 |
| --- | --- | --- |
| 在一批角色中找人 | 顶栏显示企划，搜索和筛选在列表前。行内依次放头像、姓名、身份和摘要。点整行打开档案，切片另设入口 | [档案截图](screenshots/cast.png) · [ProfileScreen](../app/src/main/java/com/whitemoon319/ocvault/ui/profile/ProfileScreen.kt) |
| 查两人的关系 | 顶栏显示当前人物或统计，筛选放在画布上方。提供列表入口。点重叠标签 `+N` 时，只展开当前范围内这两人的关系 | [关系图截图](screenshots/relations.png) · [RelationScreen](../app/src/main/java/com/whitemoon319/ocvault/ui/relation/RelationScreen.kt) |
| 核对同日事件 | 先显示日期和纪年，再读事件标题、参与者和变化。年号带国名，多种可能用「或」「待定」，超过两国给展开入口 | [时间轴截图](screenshots/timeline.png) · [EventReigns](../app/src/main/java/com/whitemoon319/ocvault/ui/timeline/ReignDisplay.kt) |
| 管理世界条目 | 点名称进入编辑。根条目的工作台打开概览，子条目的工作台直达本条目的关系。移动期间暂时禁用工作台 | [世界条目编辑页](../app/src/main/java/com/whitemoon319/ocvault/ui/world/WorldEditScreen.kt) · [世界工作台](WORLD.md) |
| 连续写作 | 标题、章节关联与正文分层，正文占剩余高度。撤销、重做和写作工具靠近输入区。查资料或预览修改后保留原稿 | [编辑器截图](screenshots/editor.png) · [ArticleEditScreen](../app/src/main/java/com/whitemoon319/ocvault/ui/article/ArticleEditScreen.kt) |
| 与角色对话 | 时刻、身份与听众先于对白。对白区可滚动，输入、发送和停止在可见区。把低频管理动作收进菜单 | [单聊](../app/src/main/java/com/whitemoon319/ocvault/ui/roleplay/DialogueScreen.kt) · [角色与群聊规则](CHARACTER.md) |
| 修改偏好 | 一项偏好一行，相关行合为一组。标题说明改什么，描述解释影响，行尾显示当前值或开关 | [设置页](../app/src/main/java/com/whitemoon319/ocvault/ui/settings/SettingsScreen.kt) |

截图用于核对信息顺序和层级。字体、主题色及可用操作以当前构建和用户设置为准。

## 导航与留白

[VaultApp](../app/src/main/java/com/whitemoon319/ocvault/ui/VaultApp.kt) 管理「档案、世界、关系、时间轴、作品、AI 问答」六个一级入口。加载完成且没有企划时，档案入口显示企划页。只有已选企划、位于一级入口且未进入档案多选时才显示主导航。多选时用已选数量和批量操作条替换普通顶栏与新建按钮，返回先退出多选。

### 导航占位与输入区

| 窗口与导航 | 外层已处理 | 页面负责 |
| --- | --- | --- |
| 宽度小于 600 dp，Material 3 | `NavigationBar` 占位，`NavHost` 已扣除底栏高度 | 保留页面自身的内容间距和悬浮按钮空间 |
| 宽度小于 600 dp，MIUI X | 悬浮底栏覆盖内容。[LocalFloatingBarInset.current](../app/src/main/java/com/whitemoon319/ocvault/ui/components/BarInset.kt) 给出底栏、间隙与系统导航栏合计高度 | 让背景延伸到底。末项能滚出遮挡区，悬浮按钮、抽屉和画布控件也要让开底栏 |
| 宽度至少 600 dp，显示主导航 | 两种外观共用侧栏，`NavHost` 起始侧已留 80 dp | 以剩余宽度布局。分屏跨过断点时保持当前条目和输入 |

页面用 [ui.design.Scaffold](../app/src/main/java/com/whitemoon319/ocvault/ui/design/DesignScaffold.kt)。默认安全区是系统栏与屏幕缺口的并集。需要展示全局背景时显式传 `containerColor = MaterialTheme.colorScheme.background`，默认容器色在 Miuix 分支为 `surface`，在 M3 分支为 `background`。

- **有悬浮新建按钮的列表**参考[书架](../app/src/main/java/com/whitemoon319/ocvault/ui/article/WorkShelf.kt)。取 `bar = LocalFloatingBarInset.current`，按钮底部让出 `bar`，列表 `contentPadding` 底部用 `bar + Spacing.fabClearance`。档案页已把 `bar` 转成像素交给 `contentWindowInsets` 定位按钮，按钮自身不用再加一次。两种写法都要让最后一行能滚到按钮上方。
- **没有悬浮按钮的列表**参考 [AI 问答](../app/src/main/java/com/whitemoon319/ocvault/ui/quiz/AiHub.kt)，底部用 `Spacing.sectionGap + bar`。`bar` 在没有悬浮底栏时为零。系统栏的避让仍取决于当前页面的 `Scaffold` 和父容器。
- **底部输入区**沿用单聊与群聊的做法。页面用 `contentWindowInsets = WindowInsets(0, 0, 0, 0)`，内容按 `.padding(pad).navigationBarsPadding().imePadding()` 排列，`pad` 来自 `Scaffold`。根层 [MainActivity](../app/src/main/java/com/whitemoon319/ocvault/MainActivity.kt) 已用 `imePadding()`，让 Compose 处理已消费的部分，勿再手算键盘高度。横屏另查缺口与侧边系统栏。

### 标题与列表

单行标题用 `TopAppBar(title = …)`。有统计、企划名时用 `OcTopAppBar(title = …, subtitle = …)`，需要可点的企划切换器时用 `titleContent` 重载。`OcTopAppBar` 自带状态栏留白、顶部 12 dp、最小行高 56 dp 和起始留白 26 dp。标题和副标题各一行，长标题省略后，在详情里保留完整名称。

列表用稳定 ID 作 `key`。**连续档案用行和缩进线，相关设置用分组卡，独立内容与操作可合在一张卡里。** 普通档案行的 `ListItemDivider(startInset = 72.dp)` 从姓名开始，末行省略分隔线。带前导控件的其他列表按实际文字起点对齐。

![普通档案行的文字起点为 16 加 44 加 12 共 72 dp。国家纪年和工作台按钮的外沿横向或换行后纵向均相隔 8 dp。](ui-layout.svg)

## 组件用法

业务页面从 `com.whitemoon319.ocvault.ui.design` 引入视觉组件，列表行与[角色头像](../app/src/main/java/com/whitemoon319/ocvault/ui/components/OcAvatar.kt)等组合组件从 `ui.components` 引入。布局和手势用 Compose Foundation，读取 `MaterialTheme` 或构造 `CardDefaults` 颜色参数可以直接用 Material 3。新增底层库调用集中在适配层处理。

| 需要什么 | 选择与用法 |
| --- | --- |
| [基础组件](../app/src/main/java/com/whitemoon319/ocvault/ui/design/DesignComponents.kt) | `Text`、`Icon`、`Surface`、`HorizontalDivider`、`TextField`、`Switch`、`Checkbox`、`TriStateCheckbox`、`RadioButton`、`Slider` 和进度指示器。多选用复选框，互斥选项用单选按钮 |
| [卡片与按钮](../app/src/main/java/com/whitemoon319/ocvault/ui/design/DesignButtons.kt) | `Card` 仅在整卡指向同一动作时传 `onClick`。主提交用 `Button`，次要动作用 `OutlinedButton`，并列短动作用 `TextButton(text, onClick)`。独立图标用 `IconButton` |
| [标签与浮层](../app/src/main/java/com/whitemoon319/ocvault/ui/design/DesignOverlays.kt) | 动作用 `OcAssistChip`，有选中态的筛选用 `OcFilterChip`，常驻新建用 `OcExtendedFab`。更多操作用 `OcDropdownMenu` 和 `OcDropdownMenuItem`，确认或短表单用 `OcDialog`。需指定危险色或尾图标时用 `OcTextButtonEx` |
| [列表与设置](../app/src/main/java/com/whitemoon319/ocvault/ui/components/DesignSystem.kt) | `SectionHeader` 标出分区，`SettingsGroup` 容纳多行 `SettingRow`，行间用 `ListItemDivider`。只读键值用 `InfoRow`，短标记用 `Tag`，百分比调节用松手提交的 `SliderRow` |

### 一组动作怎样排

同组按钮优先用 `ui.design.Actions`。例如世界条目编辑页的 `WorldEntryActions` 把「国家纪年」和「工作台」放在同一个 `Actions` 里。它用 `FlowRow` 撑满可用宽度，横向和换行后的间距均为 `Spacing.sm`（8 dp）。`LazyColumn` 的 `verticalArrangement` 只控制不同 `item` 之间的留白。

下例放在 `@Composable` 表单中，`onCancel`、`onSave` 和 `canSave` 由页面传入。

```kotlin
Actions {
    TextButton(text = tr(R.string.label_cancel), onClick = onCancel)
    Button(onClick = onSave, enabled = canSave) {
        Text(tr(R.string.action_save))
    }
}
```

- 自定义对齐或排列筛选标签时用 `FlowRow`，横纵都设 `Arrangement.spacedBy(Spacing.sm)`。固定图标与可伸缩文本可用 `Row`，给文本列 `weight(1f)`。窄屏先折行，再把低频动作收进菜单。发送、点名、停止应在对应状态下直接可见。
- `ChipSurface` 已留左右各 12 dp，图标与文字相隔 6 dp。前导图标沿用这份留白。搜索框的 `leadingIcon` 单独看 [ProfileScreen](../app/src/main/java/com/whitemoon319/ocvault/ui/profile/ProfileScreen.kt)，那里给图标留了起始 16 dp、末端 8 dp。
- 量按钮间距时看**相邻按钮的外沿**。文字左右的内边距、圆角两端的空白和列表项间距都不能代替按钮间距。

### 一组设置怎样排

[SettingsPageScaffold](../app/src/main/java/com/whitemoon319/ocvault/ui/settings/SettingsPageScaffold.kt) 已提供返回、标题和 `LazyColumn`。一个 `item` 放一个分区，把标题和卡片放在同一 `Column` 内。下例放在 `SettingsPageScaffold` 的内容块中。`literary` 是当前开关值，`onLiteraryChange` 接收新值。

```kotlin
item {
    Column {
        SectionHeader(tr(R.string.set_features))
        SettingsGroup {
            SettingRow(
                title = tr(R.string.set_style),
                description = tr(if (literary) R.string.set_style_on else R.string.set_style_off),
                toggled = literary,
                onClick = { onLiteraryChange(!literary) },
                trailing = { Switch(checked = literary, onCheckedChange = null) },
            )
        }
    }
}
```

`SettingsGroup` 上下各留 4 dp，行自己提供左右各 16 dp。`SettingRow` 最小高度 56 dp，默认上下各 12 dp，标题 `bodyLarge`，说明 `bodySmall`。说明过长时让行增高。不要给卡片和行重复加水平内边距。

### 输入与弹窗

- `TextField` 的 `label` 标识字段，`placeholder` 提供输入提示。搜索可用 `singleLine = true` 和 `useLabelAsPlaceholder = true`。Miuix 分支优先使用非空 `label`，格式要求和错误原因放在字段附近，让输入后仍能看见。
- 长弹窗把正文放进有高度上限的滚动区，标题、取消和确认保持可达。参考 `ReignDialog`。点菜单项后先收起菜单，再打开下一级。部分菜单项有图标时，给同组无图标项传 `reserveIconSpace = true`。
- 新弹窗用 `OpaqueTheme { OcDialog(…) }`，在主题作用域内读取颜色。`OcDialog` 本身没有统一包裹 `OpaqueTheme`，`OcDropdownMenu` 已包裹。`DialogProperties` 目前只传给 M3 分支，退出保护还要接入 `onDismissRequest`。

页面持有草稿、保存状态和导航动作。功能专用组件留在功能目录，例如 [OcEditorBar](../app/src/main/java/com/whitemoon319/ocvault/ui/profile/OcEditorBar.kt) 接收回调，[OcMomentSelector](../app/src/main/java/com/whitemoon319/ocvault/ui/profile/OcMomentSelector.kt) 接收时刻选项。多个页面共用同一种视觉行为时，再提取到 `ui.design` 或 `ui.components`。

## 颜色与排版

### 外观设置和组件分支

**两种外观应提供相同的操作、内容顺序和可读性。** 控件形状、行高和导航样式可以不同。页面只传值、状态和回调，避免自行判断当前设计语言。

| 位置 | 当前实现 | 调整时检查 |
| --- | --- | --- |
| [Design.language](../app/src/main/java/com/whitemoon319/ocvault/ui/theme/design/DesignLanguage.kt) | 默认 `Material3`。影响窄屏导航和 `MaterialTheme.typography` | 切换外观后核对底栏、行高、文字换行和输入是否保留 |
| [OcTheme](../app/src/main/java/com/whitemoon319/ocvault/ui/theme/MiuixOcTheme.kt) | 两种外观都设 `LocalMiuixUi provides true`。常规按钮、输入框等走 Miuix 分支 | 在设置里切换外观只能覆盖实际运行路径。验证适配层两个分支时，在组件测试内分别提供 `true` 和 `false` |
| [DesignOverlays](../app/src/main/java/com/whitemoon319/ocvault/ui/design/DesignOverlays.kt) | `ChipSurface` 共用自绘布局，`OcExtendedFab` 和 `OcDropdownMenu` 均使用 Miuix 基础实现 | 即使切换分支，也要单独核对选中色、文字和图标对比度、菜单定位及关闭 |

### 配色与背景

默认种子是松烟绿 `#3F6B58`。[外观设置](../app/src/main/java/com/whitemoon319/ocvault/ui/theme/design/Appearance.kt) 决定深浅、种子色、调色风格和色彩规范。`OcTheme` 用 `rememberDynamicColorScheme` 生成色板，纯黑深色下再调整表面明度。**组件按用途读 `MaterialTheme.colorScheme`，种子色不直接用作页面按钮色。**

| 用途 | 颜色配对 |
| --- | --- |
| 页面、分组卡、菜单 | `background` 与 `onBackground`，`surface` 或 `surfaceContainerHigh` 与 `onSurface` |
| 说明、日期补充、分隔线 | `onSurfaceVariant`，细线用 `outlineVariant` |
| 主要动作、已选筛选项 | `primary` 与 `onPrimary`，`primaryContainer` 与 `onPrimaryContainer` |
| 错误、删除、覆盖 | `error` 强调动作或原因，大块提示用 `errorContainer` 与 `onErrorContainer`。始终写明后果 |

`toMiuixColors()` 把同一套基础色映射给 Miuix，普通按钮的 `secondaryVariant` 来自 `secondaryContainer`。改色后连同禁用态一起检查。判断当前深浅用 `LocalDarkTheme`，尊重应用内强制浅色或深色的选择。

[AppBackgroundHost](../app/src/main/java/com/whitemoon319/ocvault/ui/theme/AppBackgroundHost.kt) 在启用随图取色且提取成功时使用图片色板，其他情况沿用基础色板。`toGlass()` 让页面背景透明，表面默认不透明度为 `0.82`，保留文字前景色。卡片无需再次降低透明度。随图取色和 `OpaqueTheme` 通过 `ProvideColorScheme` 更新 Material 色板，直接读取 `MiuixTheme` 的控件还需独立核对。减少动效时遵循 `LocalReduceMotion`，关闭背景视差，保留静态选中与进度提示。

### 字号和行高

下表对应 [Theme.kt](../app/src/main/java/com/whitemoon319/ocvault/ui/theme/Theme.kt) 中两套 `MaterialTheme.typography`，单位均为 sp。优先按文字用途选样式，保留系统字体缩放。

| 样式 | 字号 | `AppTypography` 行高 | `MiuixTypography` 行高 | 用途 |
| --- | --- | --- | --- | --- |
| `headlineLarge` | 28 | 34 | 35 | 大标题 |
| `headlineMedium` | 22 | 28 | 28 | 重点标题 |
| `headlineSmall` / `titleLarge` | 20 | 26 | 25 | 双行顶栏主标题 / 内容标题 |
| `titleMedium` | 17 | 24 | 21 | 姓名、分组内标题 |
| `titleSmall` | 14 | 19 | 18 | 按钮、短标题 |
| `bodyLarge` | 16 | 22 | 20 | 通用正文、设置行标题 |
| `bodyMedium` | 14 | 20 | 18 | 次要正文、纪年链接 |
| `bodySmall` | 13 | 19 | 16 | 说明、顶栏副标题 |
| `labelLarge` | 13 | 18 | 16 | 短标签 |
| `labelMedium` | 12 | 16 | 15 | 辅助标签 |
| `labelSmall` | 11 | 15 | 14 | 紧凑标记、计数 |

- `design.Text` 依次取显式 `style`、`LocalButtonTextStyle`、分支默认样式。Miuix 的默认正文用 `AppMiuixTextStyles.main`（16/20），M3 用 `LocalTextStyle.current`。改排版时同步核对 `AppMiuixTextStyles.button`（14/18）。
- `Button`、`OutlinedButton`、`ChipSurface`、`OcExtendedFab` 和 `OcDropdownMenuItem` 为内容提供 `titleSmall`，内部直接写 `Text(…)`。`TextButton` 和 `OcTextButtonEx` 直接设置文字样式。新增按钮容器也应在容器内定义文字样式。
- 文章正文保留独立阅读设置。`BasicTextField` 使用 15、17、20 sp 三档，行高为字号的 1.8 倍，可选首行缩进 `2.em`。缩进只影响显示，搜索、复制与导出沿用原文。

### 间距、形状和不透明度

| 令牌 | 数值与使用位置 |
| --- | --- |
| `Spacing` 通用档 | `xs` 4、`tight` 6、`sm` 8、`snug` 10、`md` 12、`lg` 16、`xl` 20、`xxl` 24 dp。图文紧邻用 `tight`，一组控件之间用 `sm`，常规内边距用 `md` 或 `lg` |
| `Spacing` 列表档 | `listHorizontal` 左右各 16、`listItemVertical` 项间 10、`sectionGap` 分区间 20、`fabClearance` 悬浮按钮避让 96 dp。优先使用对应名称 |
| `Separator` | `thickness` 0.5 dp，`inset` 默认 16 dp。组内细线用 `ListItemDivider`，随文字调整起点 |
| `Radius` | `inner` 8、`button` 10、`card` 14、`menu` 16、`pill` 20 dp。`AppShapes` 的 `medium` 和 `large` 都是 14 dp，`extraLarge` 是 22 dp |
| `Alphas` | 禁用 `DISABLED` 0.38、次要 `SECONDARY` 0.60、中等 `MEDIUM` 0.74。已有次要色时避免重复降低可读性 |

**先看组件默认值。** `design.Card` 默认 14 dp，`AppCard` 的 Miuix 分支用 16 dp。`ChipSurface` 用 `Radius.inner`，输入框用 `Radius.button`。`Button` 和 `OutlinedButton` 在 M3 下默认用 50% 圆角，Miuix 侧的 `cornerRadiusDp` 返回固定回退值 24 dp，自定义 `Shape` 不会自动换算。头像直径、画布几何和[移植底栏](../app/src/main/java/com/whitemoon319/ocvault/ui/components/FloatingBottomBar.kt)的内部尺寸保留在组件内，避免批量替换。

## 编辑与反馈

### 先确定保存方式

| 场景 | 进入、修改和离开时的约定 |
| --- | --- |
| 档案、关系、世界、文章的连续编辑 | 按条目 ID 隔离草稿、撤销记录和异步结果。输入停顿后自动保存。用 [SaveOnExit](../app/src/main/java/com/whitemoon319/ocvault/ui/SaveOnExit.kt) 在 `ON_PAUSE` 和离开组合时补交最新修改。两个回调可能连续触发，应比较已提交内容并去重。删除后阻止延迟写入 |
| 年号、开场、成员记忆等确认式表单 | 所有关闭入口共用 [guardedExit](../app/src/main/java/com/whitemoon319/ocvault/ui/roleplay/DraftGuard.kt)。未改直接离开，改过给出「继续编辑／放弃修改」，保存中防止重复提交和误关。用 `rememberSaveable` 恢复小型表单字段。大段正文与私密草稿按本地库和条目隔离保存 |
| 主题预览与即时偏好 | 开关即时反馈。拖动背景模糊滑杆时只更新滑杆与百分比，松手后再提交。保存模板后继续修改，要按当前值与已保存内容重新判断「已保存」 |

新增独占返回手势的页面时，同时核对 `VaultApp` 的 `PredictiveBackHandler`。当前选角、重选和群聊路由把返回交给页面。顶部返回、系统返回、手势和点弹窗外部都要走相同的修改检查。进程被终止时无法保证离页回调执行，应另外检查重建后的草稿。

### 不同状态下的反馈

| 情况 | 界面应给出的信息和动作 |
| --- | --- |
| 尚在加载 | 保留页面上下文，数据返回后再判断空态。未知进度用旋转指示器，已知总数显示当前项与总数 |
| 还没有内容或筛选无结果 | 没有角色时指向「新角色」。已有角色但无匹配时保留条件，提供清除筛选或修改关键词的入口 |
| 无法提交或保存失败 | 在相关字段或操作旁写明原因、保留的内容和修复方式。保留输入，条件满足后才启用提交。需要处理的错误保持可见，短暂提示只作补充 |
| 已保存、待同步、冲突 | 本机写入与远端确认分开显示。冲突时让作者比较双方内容，明确选择影响哪一份。参考[冲突处理](../app/src/main/java/com/whitemoon319/ocvault/ui/settings/ConflictDialog.kt) |
| 删除、恢复、替换 | 确认框写出对象、数量、关联影响和能否恢复。按钮用「删除」「替换」等具体动词。例如删除纪元前列出受影响的国家、年号或任期与日期，说明暂停换算后如何重新选择 |

### 调用 AI 前后

1. **选资料。** 标明企划、角色、身份和时刻边界。同一天发生两件事时，群聊开场应区分「当天这组事件之前」和「含当天这组事件」。分别标明作者可查阅的全资料与扮演角色获准使用的内容。群聊按成员分别授权，恢复勾选时核对人物、日期、候选内容、顺序和权限。事件备注与其他成员的私密记忆不能随开场自动带入。
2. **核对并发出。** 显示服务、资料范围、请求次数或可能的费用。打开工具、选人、创建会话都不触发模型请求。群聊区分「发送我的发言」和「按顺序点名」，按点名顺序逐人预览。资料超限时指出要精简的角色，引用不可见时提示取消引用，授权失效时引导重选。
3. **生成与中断。** 标明正在处理的对象，提供停止入口。停止可能仍产生费用。保留已完成内容。「恢复本机已收到的内容」不调用模型，「只补林照夜的发言」会发起新请求。断流、返回和重建都不自动重发。
4. **核对结果。** 采用润色前检查原稿是否已变化。群聊出现同序记录时，核对窗口列出全部争议发言、听众及最终在场者，独立于当前筛选。异常内容仅供回看，无人在场时提示去「成员与记忆」安排入场。

## 文案与无障碍

- **写清动作。** 标题指明对象，按钮说明将发生什么。问「放弃未保存的修改？」时，配「继续编辑」与「放弃修改」。雅言可调整措辞，数量、否定、时间边界、授权与费用必须同样明确。切换文风时保留角色名、正文和作者输入。
- **按显示时的偏好取词。** 在[中文资源](../app/src/main/res/values/strings.xml)和[英文资源](../app/src/main/res/values-en/strings.xml)添加同名键，保持 `%1$s`、`%2$d` 等参数的位置编号与类型。需要雅言时两侧补 `X_lit`，在 [文风分表](../app/src/main/java/com/whitemoon319/ocvault/ui/text/)中按功能登记。新增分表时同步更新 [LiteraryMap](../app/src/main/java/com/whitemoon319/ocvault/ui/text/LiteraryMap.kt)。`tr(R.string.X, …)` 接收基础键，缺少映射时回退到基础文案。回调和协程可传资源 ID 与参数，在组合阶段调用 `tr()`。默认开启雅言，详见 [Words.kt](../app/src/main/java/com/whitemoon319/ocvault/ui/text/Words.kt)。
- **为图标描述动作。** 独立图标的 `contentDescription` 说明点击效果。例如随状态切换为「收藏发言」或「取消收藏」。已有同义文字的装饰图标传 `null`。返回箭头用 `Icons.AutoMirrored`。
- **让动作可点。** 新增独立控件建议预留至少 48 × 48 dp 的点击区域，紧凑标签要查实际命中范围和相邻控件是否重叠。整行授权用 `toggleable` 和 `Role.Checkbox`，保留一个读屏焦点。点文字与点复选框都只切换一次。筛选需暴露 `selected`，错误、选中、方向和进度都应有文字或语义提示。

## 验收

### 弹窗与放大字号

[DialogLayoutTest](../app/src/androidTest/java/com/whitemoon319/ocvault/ui/settings/DialogLayoutTest.kt) 覆盖长纪元名和事件名、登录失败、重建凭据、升级报告、更新说明、外部链接失败、引用点击区与设计选择。长名称放在可滚动正文中，保留完整名称和固定操作。验证文字是否显示完整时，检查实际行尾、行宽和高度，再滚到表单末项操作。语义树仍能找到被裁切的文本。

同时复核 320 × 480 dp、1.6 倍字号和常规窗口。Material 弹窗使用独立窗口，仿真时需同步设置系统字体倍率。设计选择每行只提供一个可选节点，点圆点与点文字的效果相同。

### 开发自查

在客户端仓库根目录用 Bash 和 ripgrep 检查功能目录中的底层组件引用，包括全限定调用。没有命中时不输出内容，末条 `rg` 返回 1。命中时先确认是否已有 `ui.design` 接口。主题、`VaultApp` 导航、`DesignSystem` 和移植底栏在各自的实现文件中单独审查。

```bash
ui=app/src/main/java/com/whitemoon319/ocvault/ui
rg -n -g '*.kt' '(androidx\.compose\.material3|top\.yukonga\.miuix\.kmp)\.' \
  "$ui"/{appearance,article,profile,project,quiz,relation,roleplay,search,settings,timeline,world} \
  | rg -v 'material3\.(MaterialTheme|CardDefaults)\b'
```

改动界面代码时按[开发指南](DEVELOPING.md)配置环境。Windows 用 `.\gradlew.bat`。最后一项需要已授权的测试设备或模拟器。

```bash
python3 tools/verify.py
./gradlew :app:verifyI18n :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
./gradlew :app:connectedDebugAndroidTest
```

[WorldEntryActionsTest](../app/src/androidTest/java/com/whitemoon319/ocvault/ui/world/WorldEntryActionsTest.kt) 分别设置两个组件分支，检查 328 dp 常规字号与 140 dp、1.3 倍字号下的排列、间距和点击。这里的宽度是**容器宽度**。纪年跳转见 [ReignDisplayTest](../app/src/androidTest/java/com/whitemoon319/ocvault/ui/timeline/ReignDisplayTest.kt)，图例筛选见 [RelationLegendInteractionTest](../app/src/androidTest/java/com/whitemoon319/ocvault/ui/relation/RelationLegendInteractionTest.kt)。

### 按改动范围做设备回归

| 操作 | 通过条件 |
| --- | --- |
| 在 360 dp 窗口切换白话、雅言、英文，字体调到 1.3 倍和 2 倍，再跨过 600 dp 断点 | 长国名、同名角色与多行按钮可辨认。按钮能换行，无逐字竖排。主导航只有一份，最后一项可见可点 |
| 两种外观分别切浅色、深色、纯黑，再换高反差背景图和随图取色 | 正文、图标、禁用态、菜单和弹窗可读。选中有明确反馈，弹窗背景不透底。关闭动画后仍看得出状态变化 |
| 手势和三键导航下收放键盘，用 TalkBack 操作设置和会话 | 最后一条对白与输入区可达，底部没有重复空白。开关、授权和收藏读出动作与状态，每次点击只生效一次 |
| 快速输入后返回、切后台、旋转和重建，再打开另一条记录 | 核对末尾输入、草稿恢复和退出确认。撤销、历史与 AI 结果各归原条目，删除后不会被自动保存重新创建 |
| 缩放关系图后点 `+N`，或从开场点年号、进入大事记再返回 | 对象和筛选一致，事件有可达的详情，返回保留阵容与有效授权 |
| 用模拟服务依次点名三人，第二人生成时停止，再恢复本机回复 | 第一人的完整回复仍可见，第三人未发起请求。恢复不增加请求数，再次生成前需明确确认 |

验收记录写明构建、窗口宽度、字体倍率、文风、外观和实际检查结果。更新[截图](screenshots)时用独立调试包及虚构企划，排查状态栏、通知、账号、密钥与私人正文，附上描述画面内容的替代文本。
