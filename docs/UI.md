# 尺素寸心 · 界面规范

[页面选择](#页面选择) · [时间轴与多线创作](#时间轴与多线创作) · [导航与留白](#导航与留白) · [组件用法](#组件用法) · [颜色与排版](#颜色与排版) · [编辑与反馈](#编辑与反馈) · [文案与无障碍](#文案与无障碍) · [验收](#验收)

**让作者一眼看清正在写哪部作品、处在哪段历史、下一步能做什么。** 例如，作者在稿纸上查人物资料，回来应能接着写。在某条历史上写结局，保存前应能看清这段结局属于哪条线。

本文以 Android Compose **3.0.0-alpha.1 预发布版**为基准。书笺与 MIUI X 共用页面结构、内容顺序、业务数据和操作条件。下文用白话名称定位入口，雅言和英文沿用相同路径。多线功能以启用 `MULTI_TIMELINE` 的构建为准。另见[使用说明](../README.md)与[设计取舍](DESIGN.md)。

## 页面选择

**八屏包括书架、六个企划主页和稿纸。** 启动先到书架，点企划封面进入档案。有最近篇章时，点「继续写作」直达稿纸。主导航依次为档案、世界、关系、时间轴、作品、AI 问答。稿纸由作品或篇章进入，作品提问和对白排演共用 AI 问答页。

### 双主题八屏与操作入口

| 页面 | 首先看见什么 | 在哪里操作 |
| --- | --- | --- |
| [书架](../app/src/main/java/com/whitemoon319/ocvault/ui/project/Library.kt) | 卷首和用户自己创建的企划。空书架展示「春山」「烟水」「花鸟」和相册入口 | 点「新建企划」选画或相册图片，画作还可选「春耕」。书旁菜单可更换封面、重命名或删除。启用多线时可从书下直达时间轴 |
| [档案](../app/src/main/java/com/whitemoon319/ocvault/ui/folio/Chapters.kt) | 可收起的小传和人物录。小传右侧优先用图集首图，其次用头像 | 「添人物」直接新建。有定位时可按定位筛选，可按最近更新、名字、充实度排序。点小传或人物行进入档案，多选和标签筛选进「档案管理」 |
| [世界](../app/src/main/java/com/whitemoon319/ocvault/ui/folio/Chapters.kt) | 画幅下半部叠放类别、标题、摘要，下方列出条目 | 「添条目」建根条目。「在下面新建」为当前条目添加子条目。[工作台](WORLD.md)从根条目打开概览，从子条目直达该条目的关系。点条目编辑，整理树结构进「层级管理」 |
| [关系](../app/src/main/java/com/whitemoon319/ocvault/ui/folio/Connections.kt) | 简图、焦点人物与交往记录。简图最多四人，每对人物只画一条边 | 不足两人时先「添人物」，够两人后「建关系」。用「聚焦人物」或点图中人物切换焦点。关系列表保留全部记录，编辑画布和导出进「完整图与导出」 |
| [时间轴](../app/src/main/java/com/whitemoon319/ocvault/ui/folio/Chronicle.kt) | 适用的时间设置、历史切换与当前线、事件列表 | 「记一事」新增事件。当前线旁写结局、进多线创作。点可编辑事件正文修改，分叉与其他动作见[时间轴与多线创作](#时间轴与多线创作) |
| [作品](../app/src/main/java/com/whitemoon319/ocvault/ui/folio/Chapters.kt) | 已有作品入口、最近修改的篇章、篇目和按企划汇总的字数 | 「新建作品」建作品，「写新篇」建篇章。点作品名进入该作，点篇目进稿纸。有篇章时「阅读预览」打开最近修改的一篇，整理卷次进「分卷管理」 |
| [稿纸](../app/src/main/java/com/whitemoon319/ocvault/ui/article/ArticleEditScreen.kt) | 顶部返回与企划名，其下为篇章信息、标题和正文 | 右上依次为「查资料」、预览与编辑切换、「写作工具」。预览时标题和正文只读。打开写作工具会退出预览，沿用同一份草稿 |
| [AI 问答](../app/src/main/java/com/whitemoon319/ocvault/ui/folio/Rehearsal.kt) | 本机提示和「作品提问」「对白排演」两个选项 | 选原文核对问题，或选人物记下对白。页内另列「角色扮演」「群聊扮演」「每日一问」与「创作辅助」 |

**书架从空开始。** 应用不预置示例企划。选封面和点「新建企划」只在确认名称后才写入一条用户自己的企划；取消或仅浏览不会建档。书架底部保留[多线副本导入](../app/src/main/java/com/whitemoon319/ocvault/ui/time/PacketPanel.kt)入口，只有选择文件并确认预览后才会新增记录，已有同标识企划会被拦截。

**本地预览与模型请求分开。** 作品提问只预览所选原文的前 1600 个字符和当前问题。对白由作者选人后自行录入。问题和对白只在本次会话中保留，按企划分开存放在内存里，不联网、不调用模型。进入可调用模型的独立工具后，遵循[调用 AI 前后](#调用-ai-前后)的授权和发送规则。

### 动作放在哪里

[共用页眉与列表](../app/src/main/java/com/whitemoon319/ocvault/ui/folio/Folio.kt)适用于六个企划主页。新增功能时先确定作用对象，再确定位置。

1. **整个企划**用固定页眉。点企划名回书架，右侧放查找和设置。长企划名单行省略，给右侧操作留出空间。
2. **当前页面**用列表首部。大标题只展示名称，下面显示数量或状态，右侧按条件放一个新建动作。雅言标题下保留白话页名。常用操作紧跟标题区，窄屏可换行。时间轴的时间设置单独横向滚动。
3. **一条记录**的动作靠近记录。点正文进入编辑，次要动作放进以对象命名的菜单。例子是主线事件旁直接放「分叉」，「试改日期」放进该行「事件操作」。
4. **管理视图**按任务命名并从所属页进入。`LeafActions.manage` 打开对应视图，返回先退出多选，再回该页概览。时间轴直接呈现业务内容。标题和页尾都不设「全部工具」入口。

## 时间轴与多线创作

两个主题都由 [TimelineScreen](../app/src/main/java/com/whitemoon319/ocvault/ui/timeline/TimelineScreen.kt) 提供当前历史与事件，[Chronicle](../app/src/main/java/com/whitemoon319/ocvault/ui/folio/Chronicle.kt) 排列页面。**先确认是哪条历史，再对这条线或其中一件事操作。**

### 先选历史，再看事件

- 可编辑主线的标题区下方放「纪元」「纪年显示」「待定事件」。分支在这里提供「跨线场景」。只有一条历史时省去线路总览、切换栏和全轴对照。两条及以上时显示线路图、历史选项与「时间轴全貌」。
- [当前线区域](../app/src/main/java/com/whitemoon319/ocvault/ui/time/ProjectLinePanel.kt)紧靠事件列表上方。同一行放线名、「写结局」或「修改结局」和「多线创作」。有结局时给出摘要，按数据提供历史版本和分叉时的人物资料。
- [事件行](../app/src/main/java/com/whitemoon319/ocvault/ui/timeline/EventCard.kt)先显示日期，主线补充纪年，分支标明「继承只读」或「分支事件」，独立线标明「独立线事件」。标题下呈现参与者、人物变化、后果、因果及关联章节。[纪年](../app/src/main/java/com/whitemoon319/ocvault/ui/timeline/ReignDisplay.kt)带国名，多个可能值用「或」「待定」区分。轴线按事件实际高度绘制，只读事件用带内圈的圆点和文字标识。

| 当前状态 | 允许的操作与反馈 |
| --- | --- |
| 可编辑主线 | 点正文编辑。「此刻前后」核对同日先后，多线可用时直接显示「分叉」。「事件操作」提供「从这件事写起」「试改日期」，按条件加入「多线创作」「交往纪事」「新建群聊」。交往纪事要求该事件在当前企划内恰有两位不同的有效参与者，群聊带入当前事件和日期 |
| 分支 | 继承事件标明「继承只读」，点正文不进入编辑。分支新增事件可编辑。行内提供当前事件的「多线创作」。主线有事件、无待恢复片段且操作空闲时，在线区域下方提供「从主线分叉」 |
| 独立线 | 事件标明「独立线事件」并可编辑，不继承主线事件，也不显示「从主线分叉」。仍可使用多线创作、结局和全轴对照 |
| 当前线有已剪出的片段 | 暂停原线的新增和事件编辑，保留原稿与引用。通过「剪切与片段箱」恢复后再编辑 |

### 读懂线路总览

[线路图](../app/src/main/java/com/whitemoon319/ocvault/ui/folio/RouteMap.kt)按父线归组，由左向右阅读。主线是直线，独立线从空心方块起笔。分支从父线的菱形节点弯出，标注事件前或后。新轮从来源历史以虚线引出，区分重置和循环。当前线路末端有圆环。图中的点为示意，横向间距不代表绝对时间，事件数以文字为准。空白线路不生成事件点。

点线路切换写入位置。少量短名称使用页签，更多线路或长名称使用选择器。默认展示当前历史及邻近的最多五行，点总览标题可从完整的可选列表切换。归档的父线可作为来源显示，不能点它切换写入。显示空间不足时，线路图与文字左右并列。完整事件和结局仍可从「时间轴全貌」查阅。

**分叉要保留所选事件。** 从主线事件点「分叉」，或在分支点「从主线分叉」选主线事件。后一条路径切回主线时，按企划保留所选事件 ID。确认框显示事件名与日期，默认选「事件前」。作者可改选「事件后」，核对带入和不带入的事件数，再给新线命名。先后未定时指引补全日期或到「此刻前后」确认顺序。创建成功后自动选中新线，便于核对继承范围。

### 多线创作

[多线创作面板](../app/src/main/java/com/whitemoon319/ocvault/ui/time/TimeStudio.kt)在打开时保留当前线，从事件进入时同时带入事件。分组标题仅作说明。每个入口独占一行，依次放图标、名称和前进箭头，整行可点，高度至少 48 dp。进入子页后保留回到「多线创作」的入口。

| 分组 | 入口顺序 |
| --- | --- |
| 安排时间 | 并行时钟、重置与循环、此刻档案、剧情轨、本线修订与归档 |
| 连接不同历史 | 身体与意识、交叉与投影、剪切与片段箱、跨时因果、跨线对照 |
| 写作与保存 | 跨线场景、当场群聊、此刻单聊、企划副本与交换 |

[工作台](../app/src/main/java/com/whitemoon319/ocvault/ui/time/StudioLayout.kt)首屏标出写入线、事件、日期和关联章节。子页标题区保留返回入口、线名及回看状态。节点按水平方向浏览。标题区、滚动内容与底部动作必须使用同一页的状态，MIUI X 浮层单独重组时也不能读取另一页的选择。点击返回保留工作台原有滚动位置。

- 共享身体按宿主分组，标明每位来客的主控或旁观身份，去向独立选择。确认页集中展示返回位置、去向和保留项。底部可以返回修改或开启新轮。
- 片段选择后，底部提供取消和带数量的确认按钮。正在读取引用时显示进度，读取失败可原地重试，两种情况均不能剪出。
- 解决同步冲突时，先比较两份稿，再选逐项合并或整份采用。逐项合并中，两端不一致的投影默认不带入。主动带入时要提示可见名单和获知内容也会随之恢复。

### 时间轴手势

[TimelineZoom](../app/src/main/java/com/whitemoon319/ocvault/ui/timeline/TimelineZoom.kt)只缩放事件内容。**列表视口和行宽保持不变，长文重新换行，滚动范围按实测高度更新。** 禁止用 `graphicsLayer` 整体缩放 `LazyColumn`。标题、历史切换、导航、事件操作区及菜单维持系统尺寸。

1. 单指照常滚动或点击。出现第二根手指后占用本轮手势，直到所有手指抬起，避免松手时误开事件。两指初始间距至少 24 dp，间距变化达到系统触摸阈值后开始缩放。
2. 按起始比例乘以当前间距与初始间距之比计算，限制在 **65% 至 175%**，接近 100% 时吸附。`ScaledEvent` 调整内容密度，保留系统字体倍率。操作区通过 `LocalTimelineControls` 恢复原密度。
3. 记录初始两指中点下的行键、行内相对位置和纵坐标。先请求列表定位，新布局完成后按实测行高修正偏差。到首尾时以可滚动范围为限。
4. 比例偏离 100% 时在页眉显示百分比。点百分比以列表可见区中心为基准恢复 100%，随后隐藏复位入口。读屏名称为「恢复时间轴至原始大小」。

## 导航与留白

[VaultApp](../app/src/main/java/com/whitemoon319/ocvault/ui/VaultApp.kt) 在已打开企划的六个一级入口显示主导航。书架、稿纸和其他详情页隐藏主导航。档案多选时隐藏主导航，用已选数量和批量操作条替换普通顶栏与新建按钮。从档案概览按返回键回书架。

### 导航占位与输入区

| 窗口与导航 | 外层已处理 | 页面负责 |
| --- | --- | --- |
| 宽度小于 600 dp，书笺 | `PaperNavigation` 占位，`NavHost` 已扣除底栏高度 | 保留页面自身的内容间距和悬浮按钮空间 |
| 宽度小于 600 dp，MIUI X | 悬浮底栏覆盖内容。[LocalFloatingBarInset.current](../app/src/main/java/com/whitemoon319/ocvault/ui/components/BarInset.kt) 给出底栏、间隙与系统导航栏合计高度 | 让背景延伸到底。末项能滚出遮挡区，悬浮按钮、抽屉和画布控件也要让开底栏 |
| 宽度至少 600 dp，显示主导航 | 两种外观各有侧栏，`NavHost` 起始侧已留 80 dp | 以剩余宽度布局。分屏跨过断点时保持当前条目和输入 |

**两个宽度分别测量。** 600 dp 看窗口宽度。820 dp 看 `Folio` 扣除侧栏后的可用宽度。两种主题的可用宽度达到 820 dp 时，右侧增加 255 dp 的「卷中索引」，列出六个主页。主内容与索引合计最大宽度 1180 dp，整体居中。索引和主内容各自滚动。

- **六个企划主页**使用 `Folio`。页眉自行处理状态栏，列表左右各 20 dp，底部留 `42.dp + LocalFloatingBarInset.current`。主动作放标题旁。时间轴的缩放手势绑定这份列表。
- **管理与详情页**按需使用 [ui.design.Scaffold](../app/src/main/java/com/whitemoon319/ocvault/ui/design/DesignScaffold.kt)。默认安全区为系统栏与屏幕缺口的并集。显示全局背景时显式传 `containerColor = MaterialTheme.colorScheme.background`。默认容器色在 MIUI X 下为 `surface`，书笺下为 `background`。
- **带悬浮按钮的管理列表**参考[分卷管理](../app/src/main/java/com/whitemoon319/ocvault/ui/article/WorkShelf.kt)。取 `bar = LocalFloatingBarInset.current`，按钮底部让出 `bar`，列表底部用 `bar + Spacing.fabClearance`。[档案管理](../app/src/main/java/com/whitemoon319/ocvault/ui/profile/ProfileScreen.kt)已通过 `contentWindowInsets` 避让，按钮自身无需再加一次。
- **无悬浮按钮的管理列表**参考[创作辅助](../app/src/main/java/com/whitemoon319/ocvault/ui/quiz/AiHub.kt)，列表底部用 `Spacing.sectionGap + bar`。没有悬浮底栏时 `bar` 为零。系统栏留白由当前页面和父容器共同处理。
- **底部输入区**沿用单聊与群聊的做法。页面用 `contentWindowInsets = WindowInsets(0, 0, 0, 0)`，内容按 `.padding(pad).navigationBarsPadding().imePadding()` 排列，`pad` 来自 `Scaffold`。根层 [MainActivity](../app/src/main/java/com/whitemoon319/ocvault/MainActivity.kt) 已用 `imePadding()`，让 Compose 处理已消费的部分，勿再手算键盘高度。横屏另查缺口与侧边系统栏。

### 标题与列表

企划主页用 `LeafTop` 和列表首部的大标题。稿纸用专属编辑页眉。管理与详情页需要单行标题时用 `TopAppBar(title = …)`。有统计、企划名时用 `OcTopAppBar(title = …, subtitle = …)`，需要可点的企划切换器时用 `titleContent` 重载。`OcTopAppBar` 自带状态栏留白、顶部 12 dp、最小行高 56 dp 和起始留白 26 dp。标题和副标题各一行，长标题省略后，在详情里保留完整名称。

列表用稳定 ID 作 `key`。**连续档案用行和缩进线，相关设置用分组卡，独立内容与操作可合在一张卡里。** 下图适用于档案管理和世界条目编辑。档案管理普通行的 `ListItemDivider(startInset = 72.dp)` 从姓名开始，末行省略分隔线。带前导控件的其他列表按实际文字起点对齐。

![普通档案行的文字起点为 16 加 44 加 12 共 72 dp。国家纪年和工作台按钮的外沿横向或换行后纵向均相隔 8 dp。](ui-layout.svg)

## 组件用法

主页优先复用 [Folio](../app/src/main/java/com/whitemoon319/ocvault/ui/folio/Folio.kt) 的布局。`shortcuts` 放页内常用操作，`Link` 显示文字动作，`Tool` 用于带读屏名称的图标按钮。`Tabs` 切换同一页的互斥视图，`Passage` 打开一条记录，`EmptyLeaf` 解释空态。管理入口由 `Folio` 统一添加，保持页面内只有一处同名入口。

业务页面从 `com.whitemoon319.ocvault.ui.design` 引入视觉组件，列表行与[角色头像](../app/src/main/java/com/whitemoon319/ocvault/ui/components/OcAvatar.kt)等组合组件从 `ui.components` 引入。布局和手势用 Compose Foundation，读取 `MaterialTheme` 或构造 `CardDefaults` 颜色参数可以直接用 Material 3。新增底层库调用集中在适配层处理。

| 需要什么 | 选择与用法 |
| --- | --- |
| [基础组件](../app/src/main/java/com/whitemoon319/ocvault/ui/design/DesignComponents.kt) | `Text`、`Icon`、`Surface`、`HorizontalDivider`、`TextField`、`Switch`、`Checkbox`、`TriStateCheckbox`、`RadioButton`、`Slider` 和进度指示器。多选用复选框，互斥选项用单选按钮 |
| [卡片与按钮](../app/src/main/java/com/whitemoon319/ocvault/ui/design/DesignButtons.kt) | `Card` 仅在整卡指向同一动作时传 `onClick`。主提交用 `Button`，次要动作用 `OutlinedButton`，并列短动作用 `TextButton(text, onClick)`。独立图标用 `IconButton` |
| [标签与浮层](../app/src/main/java/com/whitemoon319/ocvault/ui/design/DesignOverlays.kt) | 动作用 `OcAssistChip`，有选中态的筛选用 `OcFilterChip`，常驻新建用 `OcExtendedFab`。更多操作用 `OcDropdownMenu` 和 `OcDropdownMenuItem`，确认或短表单用 `OcDialog`。需指定危险色或尾图标时用 `OcTextButtonEx` |
| [列表与设置](../app/src/main/java/com/whitemoon319/ocvault/ui/components/DesignSystem.kt) | `SectionHeader` 标出分区，`SettingsGroup` 容纳多行 `SettingRow`，行间用 `ListItemDivider`。只读键值用 `InfoRow`，短标记用 `Tag`，百分比调节用松手提交的 `SliderRow` |

### 一组动作怎样排

表单与管理页的同组按钮优先用 `ui.design.Actions`。例如世界条目编辑页的 `WorldEntryActions` 把「国家纪年」和「工作台」放在同一个 `Actions` 里。它用 `FlowRow` 撑满可用宽度，横向和换行后的间距均为 `Spacing.sm`（8 dp）。`LazyColumn` 的 `verticalArrangement` 只控制不同 `item` 之间的留白。

下例放在 `@Composable` 表单中，`onCancel`、`onSave` 和 `canSave` 由页面传入。

```kotlin
Actions {
    TextButton(text = tr(R.string.label_cancel), onClick = onCancel)
    Button(onClick = onSave, enabled = canSave) {
        Text(tr(R.string.action_save))
    }
}
```

- 自定义对齐或排列筛选标签时用 `FlowRow`，横纵都设 `Arrangement.spacedBy(Spacing.sm)`。固定图标与可伸缩文本可用 `Row`，给文本列 `weight(1f)`。窄屏优先折行，低频动作可放进对应对象的菜单。发送、点名、停止应在对应状态下直接可见。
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

- `TextField` 的 `label` 标识字段，`placeholder` 提供输入提示。搜索可用 `singleLine = true` 和 `useLabelAsPlaceholder = true`。MIUI X 分支优先使用非空 `label`，格式要求和错误原因放在字段附近，让输入后仍能看见。
- 长弹窗把正文放进有高度上限的滚动区，标题、取消和确认保持可达。参考 `ReignDialog`。点菜单项后先收起菜单，再打开下一级。部分菜单项有图标时，给同组无图标项传 `reserveIconSpace = true`。
- 新弹窗用 `OpaqueTheme { OcDialog(…) }`，在主题作用域内读取颜色。`OcDialog` 本身没有统一包裹 `OpaqueTheme`，`OcDropdownMenu` 已包裹。`DialogProperties` 目前只传给书笺分支，退出保护还要接入 `onDismissRequest`。

### 弹窗关闭期间保留内容

MIUI X 的 `OverlayDialog` 在退出动画期间仍可能重组。**让弹窗正文和提交回调使用打开时核对过的同一份选择。** 在组合弹窗前取出选中值，检查索引范围或按稳定 ID 找到对象，再把有效值传给内容和回调。关闭时即使外部选择已清空，动画中的内容也须能安全绘制。

以[书架更换封面](../app/src/main/java/com/whitemoon319/ocvault/ui/project/ProjectScreen.kt)为例，`editingCover?.let { original -> … }` 在打开时固定目标；保存回调关闭的是同一个弹窗，保存中禁用取消和关闭，失败保留弹窗并提示。退出动画即使继续重组，也只读取这份稳定的 `original`，不会因为外部列表重排而把内容写到另一部作品。对内容可能重新排序的列表，提交前还要按 ID 核对目标。

页面持有草稿、保存状态和导航动作。功能专用组件留在功能目录，例如 [OcEditorBar](../app/src/main/java/com/whitemoon319/ocvault/ui/profile/OcEditorBar.kt) 接收回调，[OcMomentSelector](../app/src/main/java/com/whitemoon319/ocvault/ui/profile/OcMomentSelector.kt) 接收时刻选项。多个页面共用同一种视觉行为时，再提取到 `ui.design` 或 `ui.components`。

## 颜色与排版

### 外观设置和组件分支

**两种外观应提供相同的操作、内容顺序和可读性。** 主题差异集中在 `ui.design`、主题层和 `Folio` 共享组件。`modern` 读取 `LocalMiuixUi`，只决定画法。新增入口、数据过滤、导航和保存逻辑由两种外观共用。

| 八屏中的位置 | 书笺 | MIUI X |
| --- | --- | --- |
| 书架与内容 | 纸纹、题签、印章色，画幅可展开 | 保留封面、画幅和内容顺序，前景与面板跟随主题取色 |
| 主页标题与面板 | 双线分隔，直角面板和描边新建按钮 | 单线分隔，面板圆角 18 dp，新建按钮实色填充，圆角 24 dp |
| 视图切换与导航 | 选项下划线，窄屏底栏占位 | 分段选项，窄屏使用悬浮底栏 |

`sheetColors` 优先读 `LocalOpaqueColorScheme`，缺省时读 `MaterialTheme.colorScheme`。启用壁纸或玻璃效果时，检查文字、画幅和操作区的对比度。

| 位置 | 当前实现 | 调整时检查 |
| --- | --- | --- |
| [Design.language](../app/src/main/java/com/whitemoon319/ocvault/ui/theme/design/DesignLanguage.kt) | 默认 `Shujian`。原 `Material3` 偏好迁移到书笺，原 `Miuix` 偏好保留 | 切换外观后核对底栏、行高、文字换行和输入是否保留 |
| [OcTheme](../app/src/main/java/com/whitemoon319/ocvault/ui/theme/MiuixOcTheme.kt) | 仅 MIUI X 启用 `LocalMiuixUi`。书笺通过 `LocalPaper` 下发纸张和封面选项 | 从设置来回切换，确认壁纸与纸纹互不影响，重启仍保留选择 |
| [DesignOverlays](../app/src/main/java/com/whitemoon319/ocvault/ui/design/DesignOverlays.kt) | `ChipSurface` 共用自绘布局，`OcExtendedFab` 和 `OcDropdownMenu` 分别适配两种主题 | 即使切换分支，也要单独核对选中色、文字和图标对比度、菜单定位及关闭 |

### 配色与背景

[书笺色板](../app/src/main/java/com/whitemoon319/ocvault/ui/theme/Paper.kt)使用素笺 `#F7F4E9` 和松烟 `#19241F`。封面取色（`useCoverColor`）用于当前企划的标记。素纸（`plain`）隐藏纸纹、装饰画和稿纸横线，保留作者图片。静态背景（`stationary`）关闭山水展开，减少动效（`reducedMotion`）还关闭页面过渡和导航标记滑动。画作和字体来源见[授权说明](../app/src/main/assets/folio.txt)。

MIUI X 默认种子是松烟绿 `#3F6B58`。[外观设置](../app/src/main/java/com/whitemoon319/ocvault/ui/theme/design/Appearance.kt) 决定深浅、种子色、调色风格和色彩规范。`OcTheme` 用 `rememberDynamicColorScheme` 生成色板，纯黑深色下再调整表面明度。**组件按用途读 `MaterialTheme.colorScheme`，种子色不直接用作页面按钮色。**

| 用途 | 颜色配对 |
| --- | --- |
| 页面、分组卡、菜单 | `background` 与 `onBackground`，`surface` 或 `surfaceContainerHigh` 与 `onSurface` |
| 说明、日期补充、分隔线 | `onSurfaceVariant`，细线用 `outlineVariant` |
| 主要动作、已选筛选项 | `primary` 与 `onPrimary`，`primaryContainer` 与 `onPrimaryContainer` |
| 错误、删除、覆盖 | `error` 强调动作或原因，大块提示用 `errorContainer` 与 `onErrorContainer`。始终写明后果 |

`toMiuixColors()` 把同一套基础色映射给 Miuix，普通按钮的 `secondaryVariant` 来自 `secondaryContainer`。改色后连同禁用态一起检查。判断当前深浅用 `LocalDarkTheme`，尊重应用内强制浅色或深色的选择。

[AppBackgroundHost](../app/src/main/java/com/whitemoon319/ocvault/ui/theme/AppBackgroundHost.kt) 在启用随图取色且提取成功时使用图片色板，其他情况沿用基础色板。`toGlass()` 让页面背景透明，表面默认不透明度为 `0.82`，保留文字前景色。卡片无需再次降低透明度。随图取色和 `OpaqueTheme` 通过 `ProvideColorScheme` 更新 Material 色板，直接读取 `MiuixTheme` 的控件还需独立核对。减少动效时遵循 `LocalReduceMotion`，关闭背景视差，保留静态选中与进度提示。

### 字号和行高

下表列出通用样式的字号 / 行高，单位均为 sp。优先按文字用途选样式，保留系统字体缩放。

| 样式 | 书笺 | MIUI X | 用途 |
| --- | --- | --- | --- |
| `headlineLarge` | 28/38 | 28/35 | 大标题 |
| `headlineMedium` | 24/32 | 22/28 | 重点标题 |
| `headlineSmall` / `titleLarge` | 21/28 | 20/25 | 双行顶栏主标题 / 内容标题 |
| `titleMedium` | 17/24 | 17/21 | 姓名、分组内标题 |
| `titleSmall` | 15/22 | 14/18 | 按钮、短标题 |
| `bodyLarge` | 16/26 | 16/20 | 通用正文、设置行标题 |
| `bodyMedium` | 14/22 | 14/18 | 次要正文、纪年链接 |
| `bodySmall` | 13/20 | 13/16 | 说明、顶栏副标题 |
| `labelLarge` | 14/20 | 13/16 | 短标签 |
| `labelMedium` | 12/18 | 12/15 | 辅助标签 |
| `labelSmall` | 11/16 | 11/14 | 紧凑标记、计数 |

- `design.Text` 依次取显式 `style`、`LocalButtonTextStyle`、分支默认样式。Miuix 的默认正文用 `AppMiuixTextStyles.main`（16/20），书笺用 `LocalTextStyle.current`。改排版时同步核对 `AppMiuixTextStyles.button`（14/18）。
- `Button`、`OutlinedButton`、`ChipSurface`、`OcExtendedFab` 和 `OcDropdownMenuItem` 为内容提供 `titleSmall`，内部直接写 `Text(…)`。`TextButton` 和 `OcTextButtonEx` 直接设置文字样式。新增按钮容器也应在容器内定义文字样式。
- 六个主页的大标题在 `headlineLarge` 基础上使用 33/45 sp。稿纸篇名使用 28/42 sp。
- 两种主题的稿纸正文共用 `BasicTextField`，字号为 15、17、20 sp 三档，**行高为字号的 2.2 倍**。横线间距跟随实际行高。启用首行缩进时使用 `2.em`，正文开头已有两个全角空格则跳过。显示缩进不写入原文，搜索、复制和导出沿用原文。

### 间距、形状和不透明度

| 令牌 | 数值与使用位置 |
| --- | --- |
| `Spacing` 通用档 | `xs` 4、`tight` 6、`sm` 8、`snug` 10、`md` 12、`lg` 16、`xl` 20、`xxl` 24 dp。图文紧邻用 `tight`，一组控件之间用 `sm`，常规内边距用 `md` 或 `lg` |
| `Spacing` 列表档 | `listHorizontal` 左右各 16、`listItemVertical` 项间 10、`sectionGap` 分区间 20、`fabClearance` 悬浮按钮避让 96 dp。优先使用对应名称 |
| `Separator` | `thickness` 0.5 dp，`inset` 默认 16 dp。组内细线用 `ListItemDivider`，随文字调整起点 |
| `Radius` | `inner` 8、`button` 10、`card` 14、`menu` 16、`pill` 20 dp。`AppShapes` 的 `medium` 和 `large` 都是 14 dp，`extraLarge` 是 22 dp |
| `Alphas` | 禁用 `DISABLED` 0.38、次要 `SECONDARY` 0.60、中等 `MEDIUM` 0.74。已有次要色时避免重复降低可读性 |

**通用组件的圆角与主页面板分开取值。** 书笺的普通卡片为 3 dp 圆角，按钮和筛选标签为 2 dp。MIUI X 的 `design.Card` 默认 14 dp，`AppCard` 为 16 dp，按钮回退值为 24 dp。头像直径、画布几何和[移植底栏](../app/src/main/java/com/whitemoon319/ocvault/ui/components/FloatingBottomBar.kt)的内部尺寸保留在组件内，避免批量替换。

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
| 还没有内容或筛选无结果 | 没有角色时指向「添人物」。已有角色但无匹配时保留条件，提供清除筛选或修改关键词的入口 |
| 无法提交或保存失败 | 在相关字段或操作旁写明原因、保留的内容和修复方式。保留输入，条件满足后才启用提交。需要处理的错误保持可见，短暂提示只作补充 |
| 已保存、待同步、冲突 | 本机写入与远端确认分开显示。冲突时让作者比较双方内容，明确选择影响哪一份。参考[冲突处理](../app/src/main/java/com/whitemoon319/ocvault/ui/settings/ConflictDialog.kt) |
| 删除、恢复、替换 | 确认框写出对象、数量、关联影响和能否恢复。按钮用「删除」「替换」等具体动词。例如删除纪元前列出受影响的国家、年号或任期与日期，说明暂停换算后如何重新选择 |

### 调用 AI 前后

下面的流程适用于会发出模型请求的工具。角色扮演与群聊先呈现时刻、身份和听众，再展示可滚动的对白。输入、发送、点名和停止按状态保持可达。详见[角色与群聊规则](CHARACTER.md)。本机作品提问和对白排演只显示资料范围与本次保留提示。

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

以下是复查步骤。每次记录实际执行的项目和环境，分开标注自动化测试、仿真截图、真机操作及未测项。截图可核对布局和文字，双指跟手感、输入法遮挡、玻璃效果和帧率需在真机上检查。

### 双主题主流程

用同一组虚构资料，分别在书笺和 MIUI X 下走完下表。先用空企划核对创建流程，再用已有内容核对条件入口。切换文风时按操作含义定位。

| 操作 | 通过条件 |
| --- | --- |
| 空书架选封面建企划，添两人、建世界条目和关系，再写一篇 | 六个主页顺序相同，页内可直接找到常用动作。书架和稿纸不显示主导航。详情返回后仍在本企划，重新打开能看到刚写的内容 |
| 展开示例，取消一次，再换一册确认创建，等到弹窗动画结束后切回个人企划 | 取消不新增企划。确认只创建一份，书名与所选一致。退出动画中无越界、闪换标题或重复提交。示例和个人稿件互不覆盖 |
| 逐页进入五个管理视图，再返回。另在档案管理中开启多选 | 每次返回对应概览。多选时第一次返回只退出多选。完整图和列表可查到简图省略的关系 |
| 在稿纸上输入，查资料、切预览再回到写作，切换三档字号与首行缩进 | 预览时无法改标题和正文，原稿保留。横线随行高变化，开头已有两个全角空格时不重复缩进 |
| 在两个企划分别记对白，用超过 1600 字的篇章预览问题 | 切回时只见本企划的本次记录。预览限所选原文前 1600 个字符和当前问题。两项操作的模型请求数均为零 |

[PaperUiTest](../app/src/androidTest/java/com/whitemoon319/ocvault/ui/PaperUiTest.kt) 覆盖书架选封面、打开企划和稿件、六个导航项及短横屏侧栏。整页检查可用 `folio-0` 至 `folio-5` 定位六个主页，管理入口对应 `manage-0`、`manage-1`、`manage-2`、`manage-4`、`manage-5`。时间轴直接检查 `timeline-events` 和 `lines-panel`。

### 时间轴专项

1. **分叉与对照。** 在只有主线的企划添加两件顺序明确的事件。从第二件事分别尝试「事件前」「事件后」，核对继承数量。建立分支后，从该分支再用「从主线分叉」选择事件，确认切回主线时仍显示选中的事件名。建成后新线被选中，继承事件只读，新事件可编辑。给主线、分支、独立线和轮次写不同结局，打开「时间轴全貌」确认所有线路及其完整事件、结局都出现，且独立线标为独立线而非分支。
2. **多线创作。** 分别从当前线和某件事打开面板，核对线名和事件。逐一进入三组共八个功能，回到分组后再关闭。分组标题与可点行应容易区分，末行可滚到并点击。
3. **实际事件。** 在列表中段选一条长标题、多行正文且有关联章节的主线事件。保持双指中点不动，从 100% 放大到 175%，再缩到 65%。核对行宽、换行、焦点所在行和行尾「事件操作」。先抬一指再抬另一指，不能触发点击。单指能滚至末条并打开菜单。点页眉百分比复位后入口消失。
4. **固定行高对照。** [TimelineZoomTest](../app/src/androidTest/java/com/whitemoon319/ocvault/ui/timeline/TimelineZoomTest.kt) 使用 300 × 400 dp 容器、80 行、初始行高 50 dp。放大至 175% 时第 4 行下沿偏差不超过 2 px，宽度偏差不超过 1 px，误点数为零。缩到 65% 后至少可见 12 行，末行可点。另测单指滚动与从 150% 复位。像素阈值仅用于这组固定布局。

### 弹窗与放大字号

[DialogLayoutTest](../app/src/androidTest/java/com/whitemoon319/ocvault/ui/settings/DialogLayoutTest.kt) 覆盖长纪元名和事件名、登录失败、重建凭据、升级报告、更新说明、外部链接失败、引用点击区与设计选择。长名称放在可滚动正文中，保留完整名称和固定操作。验证文字是否显示完整时，检查实际行尾、行宽和高度，再滚到表单末项操作。语义树仍能找到被裁切的文本。

同时复核 320 × 480 dp、1.6 倍字号和常规窗口。Material 弹窗使用独立窗口，仿真时需同步设置系统字体倍率。设计选择每行只提供一个可选节点，点圆点与点文字的效果相同。

### 开发自查

在客户端仓库根目录用 Bash 和 ripgrep 检查功能目录中的底层组件引用，包括全限定调用。没有命中时不输出内容，末条 `rg` 返回 1。命中时先确认是否已有 `ui.design` 接口。主题、`VaultApp` 导航、`DesignSystem` 和移植底栏在各自的实现文件中单独审查。

```bash
ui=app/src/main/java/com/whitemoon319/ocvault/ui
rg -n -g '*.kt' '(androidx\.compose\.material3|top\.yukonga\.miuix\.kmp)\.' \
  "$ui"/{appearance,article,folio,profile,project,quiz,relation,roleplay,search,settings,time,timeline,world} \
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
| 在 360 dp 窗口切换白话、雅言、英文，字体调到 1.3 倍和 2 倍，再分别跨过窗口 600 dp 与内容区 820 dp 两个断点 | 长国名、同名角色与多行按钮可辨认。按钮能换行，无逐字竖排。主导航在底栏与侧栏间切换，卷中索引随内容宽度出现或收起，末项可见可点 |
| 书笺切日夜、素纸、静态背景与封面取色。MIUI X 切浅色、深色和纯黑，换高反差壁纸并检查随图取色和玻璃效果 | 正文、图标、禁用态、菜单和弹窗可读。选中有明确反馈，弹窗背景不透底。关闭动画后仍看得出状态变化 |
| 手势和三键导航下收放键盘，用 TalkBack 操作设置和会话 | 最后一条对白与输入区可达，底部没有重复空白。开关、授权和收藏读出动作与状态，每次点击只生效一次 |
| 快速输入后返回、切后台、旋转和重建，再打开另一条记录 | 核对末尾输入、草稿恢复和退出确认。撤销、历史与 AI 结果各归原条目，删除后不会被自动保存重新创建 |
| 从「完整图与导出」进画布，缩放后点 `+N`，或从开场点年号、进入大事记再返回 | 只展开筛选范围内该对人物的关系，事件详情可达，返回保留阵容与有效授权 |
| 用模拟服务依次点名三人，第二人生成时停止，再恢复本机回复 | 第一人的完整回复仍可见，第三人未发起请求。恢复不增加请求数，再次生成前需明确确认 |

验收记录写明构建、窗口宽度、字体倍率、文风、外观和实际检查结果。现有[历史截图](screenshots)仅供查阅旧版布局。更新截图时用独立调试包及虚构企划，排查状态栏、通知、账号、密钥与私人正文，附上描述画面内容的替代文本。
