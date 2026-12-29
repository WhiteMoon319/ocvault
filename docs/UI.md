# 尺素寸心 · Android 界面规范

**作者在落笔前应能确认写入对象，操作后应能判断结果，离开再回来应能接着写。** 书笺和 MIUI X 都按这三点验收。

本文供产品、设计、Android 开发和测试共同使用。适用范围为 3.0 开发线的 Jetpack Compose 客户端。多线操作仅适用于启用 `BuildConfig.MULTI_TIMELINE` 的构建。入口用中文白话名称定位。文中「应」指验收要求，「当前实现」指代码中的取值或路径，[待核对项](#待核对项)单列尚未满足或尚缺设备证据的场景。

[页面选择](#页面选择) · [导航与留白](#导航与留白) · [颜色与排版](#颜色与排版) · [组件用法](#组件用法) · [时间轴与多线创作](#时间轴与多线创作) · [编辑与反馈](#编辑与反馈) · [同步与恢复](#同步与恢复) · [文案与无障碍](#文案与无障碍) · [验收](#验收)

## 页面选择

先确定作者要完成的动作。查阅当前企划用主页，整理多条记录用管理视图，连续输入用编辑页，需要核对后果的操作单独确认。给已有记录增加动作时，优先把入口放在记录附近。

| 设计时要回答的问题 | 界面应给出的答案 |
| --- | --- |
| 我在看什么 | 企划名、当前记录、必要的线名与轮次。回看历史时补上时间边界 |
| 这次会改哪里 | 在提交按钮附近写明对象和范围。切换写入线、筛选剧情轨、只读对照分别表达 |
| 为什么现在不能操作 | 在受影响区域说明原因和可行的下一步。暂停编辑、缺少资料和同步冲突分别处理 |
| 点完以后发生了什么 | 本机保存、等待上传、远端确认、恢复完成各有独立依据。失败时说明保留了什么 |

### 双主题八屏与操作入口

八屏由书架、六个企划主页和稿纸组成。主导航只含表中编号 1 至 6 的页面，顺序固定。书架负责选企划，稿纸专注当前篇章，两者都隐藏主导航。

| 页面 | 首屏与常用动作 | 更多操作与边界 |
| --- | --- | --- |
| [书架](../app/src/main/java/com/whitemoon319/ocvault/ui/project/Library.kt) | 空书架显示题名、选封面和新建入口。有企划时显示当前企划与「打开企划」或「继续写作」 | 书旁菜单用于换封面、重命名、删除。可从书下直达时间轴，从页尾导入企划副本 |
| 1　[档案](../app/src/main/java/com/whitemoon319/ocvault/ui/folio/Chapters.kt) | 小传与人物录。点小传或人物行打开档案。「添人物」直接新建 | 可收起小传，按定位筛选，按最近更新、名字或充实度排序。「档案管理」提供多选和标签筛选 |
| 2　[世界](../app/src/main/java/com/whitemoon319/ocvault/ui/folio/Chapters.kt) | 当前条目的类别、标题、摘要和条目列表。「添条目」新建根条目 | 「在下面新建」归入当前条目。「层级管理」整理树结构。[世界工作台](WORLD.md)按所选根条目或子条目定位 |
| 3　[关系](../app/src/main/java/com/whitemoon319/ocvault/ui/folio/Connections.kt) | 不足两人时提供「添人物」，有两人后提供「建关系」。可切换简图与列表 | 点图中人物或「聚焦人物」切换查看对象。「完整图与导出」进入画布和导出工具 |
| 4　[时间轴](../app/src/main/java/com/whitemoon319/ocvault/ui/folio/Chronicle.kt) | 当前历史、适用的时间设置和事件列表。可写时提供「记一事」 | 当前线旁写结局、进多线创作。事件旁分叉或打开事件操作。时间轴本身就是操作页 |
| 5　[作品](../app/src/main/java/com/whitemoon319/ocvault/ui/folio/Chapters.kt) | 作品入口、上次打开的篇章、篇目和企划字数。「新建作品」与「写新篇」分开 | 「阅读预览」以只读方式打开同一篇章。「分卷管理」整理卷次。首页与稿纸按同一目录顺序编号 |
| 6　[AI 问答](../app/src/main/java/com/whitemoon319/ocvault/ui/folio/Rehearsal.kt) | 首先标明「本机排演 · 不联网」，提供「作品提问」和「对白排演」 | 角色扮演、群聊扮演、每日一问和创作辅助各有入口。联网行为遵循[调用 AI 前后](#调用-ai-前后) |
| [稿纸](../app/src/main/java/com/whitemoon319/ocvault/ui/article/ArticleEditScreen.kt) | 页眉显示返回、企划名、查资料、预览与编辑切换、写作工具。下方显示篇名与正文 | 阅读预览锁定标题和正文。打开写作工具退出预览，沿用当前草稿。导出、文章信息和删除在工具栏内 |

**书架从空开始。** 首屏展示春山、烟水、花鸟和自选图片，完整封面选择器另有春耕。浏览、换图、取消都不创建企划。只有确认创建才写入一次。副本先试读并显示来源、名称和范围，再由作者确认导入。已有同标识资料时保留原档。

**继续写作定位到篇章。** 书架、作品首页和阅读预览优先取本机在该企划上次打开且仍可访问的篇章。没有有效记录时选择本企划最近修改的一篇。无篇章时，书架显示「打开企划」。打开另一篇但不修改，也应更新下次入口。不能把篇章记录解释为已持久保存的段落或光标位置。参见[阅读记录](../app/src/main/java/com/whitemoon319/ocvault/ui/VaultViewModel.kt)和[书架选择](../app/src/main/java/com/whitemoon319/ocvault/ui/project/ProjectScreen.kt)。

### 动作放在哪里

| 层级 | 放置规则 | 典型动作 |
| --- | --- | --- |
| 整个企划 | 固定页眉 `LeafTop`。长企划名可单行省略，保留查找、设置和返回书架的触点 | 切换企划、查找、设置 |
| 当前页 | 列表首部用大标题和计数。右侧至多一个主新建动作。雅言标题下保留白话页名 | 添人物、记一事、写新篇 |
| 当前记录 | 主动作靠近正文，次要动作收进以对象命名的菜单 | 点事件正文编辑，点「分叉」选边界，进「事件操作」试改日期 |
| 跨记录整理 | 在所属概览保留一个按任务命名的管理入口，使用 `LeafActions.manage` | 档案管理、层级管理、完整图与导出、分卷管理、创作辅助 |
| 需确认后果 | 核对对象、范围、变更和可恢复性。提交与取消在同一操作区 | 删除企划、开启新轮、采用冲突稿、发出模型请求 |

## 导航与留白

### 返回与切换

- 从书架打开企划进入档案概览。档案概览返回书架。管理视图返回所属概览。多选时隐藏主导航，显示已选数量和批量动作，第一次返回仅退出多选。
- 轻点当前主导航项回到该页概览。触摸、键盘激活和读屏点击都只触发一次。拖动取消或拖回原位不应误触返回。切到另一项时清除原页管理状态。
- 从稿纸查资料、从场景看来源、从对照跳事件，返回时保留来源页和有效选择。对象已改动时说明失效，不能按旧下标打开另一条记录。
- 顶部返回、系统返回、预测性返回和点弹窗外部共用退出判断。先关闭最上层选择器，再处理当前页草稿。取消返回手势不提交、不丢稿。新增自行处理返回的页面时核对 [VaultApp](../app/src/main/java/com/whitemoon319/ocvault/ui/VaultApp.kt) 的 `PredictiveBackHandler` 与页面 `BackHandler`。

### 导航占位与输入区

**先量窗口，再量内容。** 主导航读取窗口宽度。右侧索引读取 [Folio](../app/src/main/java/com/whitemoon319/ocvault/ui/folio/Folio.kt) 实际获得的宽度。分屏拖动跨过任一断点时，保留企划、条目、草稿和选择。

| 判断条件 | 导航与占位 | 页面应检查 |
| --- | --- | --- |
| 窗口小于 600 dp，书笺 | [底栏](../app/src/main/java/com/whitemoon319/ocvault/ui/PaperNavigation.kt)参与布局，`NavHost` 已让出底栏高度 | 不追加第二份底栏高度。各标签等高，图标对齐 |
| 窗口小于 600 dp，MIUI X | [悬浮底栏](../app/src/main/java/com/whitemoon319/ocvault/ui/components/FloatingBottomBar.kt)覆盖内容。64 dp 栏高加 `floatingBarGap`，总量通过 [LocalFloatingBarInset](../app/src/main/java/com/whitemoon319/ocvault/ui/components/BarInset.kt) 下发 | 系统底部边距为 0 时，间隙 36 dp，合计 100 dp。其余情况间隙为系统底部边距加 8 dp。末项、抽屉、悬浮按钮和画布控件都能移出遮挡区 |
| 窗口至少 600 dp 且显示主导航 | 两套主题切侧栏，`NavHost` 在起始侧预留 80 dp | 短横屏能滚动到最后一项。侧栏变化不重建业务对象 |
| 内容区至少 820 dp | 六个企划主页右侧增加 255 dp「卷中索引」，整体最大宽度 1180 dp，居中 | 主内容与索引独立滚动。索引复用六个主入口的目标与顺序 |

例如，窗口宽 880 dp、侧栏占 80 dp 时，内容区只有 800 dp，不显示右侧索引。窗口宽 900 dp 且没有其他横向占位时，内容区刚好达到 820 dp。

| 布局 | 边距由谁处理 |
| --- | --- |
| 六个企划主页 | 页眉处理状态栏。列表左右各 20 dp，底部 `42.dp + LocalFloatingBarInset.current`。时间轴在这份列表上接收缩放手势 |
| 管理与详情 | [Scaffold](../app/src/main/java/com/whitemoon319/ocvault/ui/design/DesignScaffold.kt) 默认处理系统栏与屏幕缺口的并集。需要显示全局背景时显式传 `MaterialTheme.colorScheme.background` |
| 带悬浮按钮的列表 | [分卷管理](../app/src/main/java/com/whitemoon319/ocvault/ui/article/WorkShelf.kt)的按钮让出悬浮底栏，列表再加 `Spacing.fabClearance`。[档案管理](../app/src/main/java/com/whitemoon319/ocvault/ui/profile/ProfileScreen.kt)已通过 `contentWindowInsets` 让出底栏，按钮自身不重复加 |
| 普通管理列表 | [创作辅助](../app/src/main/java/com/whitemoon319/ocvault/ui/quiz/AiHub.kt)使用 `Spacing.sectionGap + LocalFloatingBarInset.current`。没有悬浮底栏时该值中的底栏部分为零 |
| 底部输入区 | 页面自行处理边距时将 `contentWindowInsets` 设为零，再按 `.padding(pad).navigationBarsPadding().imePadding()` 排列。[根层](../app/src/main/java/com/whitemoon319/ocvault/MainActivity.kt)已使用 `imePadding()`，让 Compose 消费剩余边距。横屏另查侧边导航栏与缺口 |

### 窄屏与大字号

空间变窄时按以下顺序处理。先让标题和动作分行，再将低频动作收进菜单。互斥选项过多时换成选择器。正文和必要提示随内容增高。不要为维持单行缩小系统字体。

1. **先保留操作对象。** 当前写入线、轮次、要删除的对象、即将发言的人都要能核实。若两个名称只在末尾不同，确认前必须能看到完整名称与来源。`CurrentLineActions` 先放线名，再放可换行的动作。
2. **按实际宽度决定布局。** 用当前字体、语言和容器约束测量。`Section` 右侧的长角色名可以换到下一行，不能把「本场对白」挤成一字一行。可横向滚动的工具栏给文字动作明确宽度上限。`Link` 当前为 48 至 264 dp，最小高度 48 dp。
3. **短名只用于空间受限的入口。** 底栏优先完整名称，放不下再按语言和文风读取短名，如「时间轴」缩为「时轴」。读屏保留全名。用户输入的姓名、作品名和线名不做机械截字。
4. **检查实际触点。** 语义树中存在文字仍可能对应零尺寸。验收时同时检查边界、换行、遮挡和点击后的目标。

## 颜色与排版

### 外观设置和组件分支

两套外观共用数据、页面次序、可用条件、保存逻辑和返回目标。设计评审时，先用相同资料完成同一个动作，再比较画面。可保留的差异如下。

| 位置 | 书笺 | MIUI X |
| --- | --- | --- |
| 书架与画幅 | 题签标书名，印色标重点，纸纹与山水留在阅读背景 | 沿用同一封面和内容顺序，前景与面板随主题取色 |
| 普通主页 | 双线分隔、直角面板、描边新建按钮 | 单线分隔、18 dp 圆角面板、24 dp 圆角实色新建按钮 |
| 互斥视图 | 下划线指示选择 | 分段底色指示选择 |
| 主导航 | 占位底栏或可滚动侧栏 | 悬浮底栏或可滚动侧栏 |
| 长文与确认 | 纸面阅读，确认框用实色底 | 保留主题配色，确认区与正文须能从壁纸中辨认 |

[Design.language](../app/src/main/java/com/whitemoon319/ocvault/ui/theme/design/DesignLanguage.kt) 默认 `Shujian`，旧 `Material3` 偏好迁移到书笺，已有 `Miuix` 偏好保留。[OcTheme](../app/src/main/java/com/whitemoon319/ocvault/ui/theme/MiuixOcTheme.kt) 下发 `LocalMiuixUi`、`LocalPaper` 和 `LocalDarkTheme`。`modern` 控制画法。切换外观时保留企划、选区、输入与可见操作，重启后核对偏好。

### 配色与背景

[书笺色板](../app/src/main/java/com/whitemoon319/ocvault/ui/theme/Paper.kt)以素笺和松烟为两套底色。下表是核对主题实现的参考值。页面通过颜色角色取值，避免在业务组件重复写十六进制颜色。

| 颜色角色 | 素笺 | 松烟 | 使用位置 |
| --- | --- | --- | --- |
| `background` / `onBackground` | `#F7F4E9` / `#242921` | `#19241F` / `#F0E7CF` | 纸面、正文 |
| `surface` / `onSurface` | `#FEFBF1` / `#242921` | `#202E27` / `#F0E7CF` | 表单、分组、实色弹窗 |
| `primary` | `#993D2C` | `#F0AB8E` | 主操作、当前项。实色按钮文字用 `onPrimary` |
| `secondary` | `#365E52` | `#A5CABA` | 辅助标记、次要操作 |
| `error` | `#90272A` | `#FFABA3` | 错误、删除、覆盖。配合明确的动词和后果说明 |

- 说明用 `onSurfaceVariant`，细线用 `outlineVariant`。选中容器用 `primaryContainer` 搭配 `onPrimaryContainer`，错误容器用 `errorContainer` 搭配 `onErrorContainer`。已使用次要色时避免再叠低透明度。
- 书笺的封面取色只用于企划标记与局部强调。开启「素纸」隐藏纸纹、装饰画和稿纸横线，保留封面与人物画像。人物小传优先图集首图，其次头像。无图仍应能靠姓名辨认。使用内置画作和字体前查阅[授权说明](../app/src/main/assets/folio.txt)。
- MIUI X 默认种子色为松烟绿 `#3F6B58`。[外观设置](../app/src/main/java/com/whitemoon319/ocvault/ui/theme/design/Appearance.kt)控制明暗、种子色、调色风格和色彩规范。生成 `ColorScheme` 后由 `toMiuixColors()` 映射给 Miuix。深色、纯黑与强制浅色下分别检查正文、选中、禁用和危险色。
- [背景层](../app/src/main/java/com/whitemoon319/ocvault/ui/theme/AppBackgroundHost.kt)在启用随图取色且提取成功时使用图片色板。`toGlass()` 将页面背景设为透明，表面默认不透明度为 `0.82`。`sheetColors` 优先读 `LocalOpaqueColorScheme`。直接读取 `MiuixTheme` 的控件需在高反差壁纸上单独检查，尤其是弹窗、菜单和底栏。

### 字号和行高

数值为字号 / 行高，单位 sp。布局尺寸用 dp。保留系统字体缩放，中文稀有字、拉丁字母、数字和混排内容都需可读。详细定义见 [PaperType](../app/src/main/java/com/whitemoon319/ocvault/ui/theme/Paper.kt)、[MiuixTypography](../app/src/main/java/com/whitemoon319/ocvault/ui/theme/Theme.kt)。

| 样式 | 书笺 | MIUI X | 主要用途 |
| --- | --- | --- | --- |
| `headlineLarge` | 28/38 | 28/35 | 重点标题 |
| `headlineMedium` | 24/32 | 22/28 | 次级标题 |
| `headlineSmall`、`titleLarge` | 21/28 | 20/25 | 顶栏、内容标题 |
| `titleMedium` | 17/24 | 17/21 | 姓名、线名、组内标题 |
| `titleSmall` | 15/22 | 14/18 | 按钮、短标题 |
| `bodyLarge` | 16/26 | 16/20 | 通用正文、设置行标题 |
| `bodyMedium` | 14/22 | 14/18 | 次要正文、纪年链接 |
| `bodySmall` | 13/20 | 13/16 | 说明、顶栏副标题 |
| `labelLarge` | 14/20 | 13/16 | 短标签 |
| `labelMedium` | 12/18 | 12/15 | 辅助标签 |
| `labelSmall` | 11/16 | 11/14 | 计数、紧凑标记 |

六个普通主页的大标题使用 33/45 sp，稿纸篇名使用 28/42 sp。稿纸正文共用 `BasicTextField`，提供 15、17、20 sp 三档，行高为字号的 **2.2 倍**。横线按实际行高绘制。首行缩进用 `2.em`，开头已有两个全角空格时跳过。缩进只改变排版，搜索、复制和导出使用原文。

`design.Text` 依次读取显式样式、`LocalButtonTextStyle` 和主题默认样式。按钮容器统一提供 `titleSmall`。调整 MIUI X 时同步核对 `AppMiuixTextStyles.main` 与 `button`，避免双主题下同一操作的文本意外变大。

### 间距、形状和不透明度

| 来源 | 当前数值 | 用法 |
| --- | --- | --- |
| `Spacing` | `xs` 4、`tight` 6、`sm` 8、`snug` 10、`md` 12、`lg` 16、`xl` 20、`xxl` 24 dp | 图文紧邻用 `tight`，同组动作间距用 `sm`，普通内边距用 `md` 或 `lg` |
| 列表 | `listHorizontal` 16、`listItemVertical` 10、`sectionGap` 20、`fabClearance` 96 dp | 按页面类型选用。分隔线厚 0.5 dp，默认起点 16 dp，带头像时对齐姓名 |
| `Radius` | `inner` 8、`button` 10、`card` 14、`menu` 16、`pill` 20 dp | 共享组件按用途选值。书笺通用卡片 3 dp、按钮 2 dp。MIUI X 通用卡片 14 dp、`AppCard` 16 dp。主页另按上表取值 |
| `Alphas` | `DISABLED` 0.38、`SECONDARY` 0.60、`MEDIUM` 0.74 | 降低视觉强调时，仍需能辨认禁用原因和当前状态 |

### 动效与打断

动画只表现已确认的业务状态。点书即打开目标，切换线路成功后移动标记，保存完成后更新摘要。快速连点时采用最后一个仍有效的目标。提交和导航不等待装饰动画结束，动画结束回调只清理绘制状态。

「静态背景」关闭画幅展开。系统或应用要求减少动效时遵循 `LocalReduceMotion`，关闭非必要的视差、转场、描线和标记移动，保留静态选中、焦点和进度。切换发言者、收回授权、进入读者预览时，先移除不可见信息，再绘制下一帧，旧内容也应从读屏树中移除。

## 组件用法

### 标题与列表

普通概览使用 `Folio` 与 `LeafTop`。稿纸使用独立编辑页眉。管理和详情页单行标题使用 `TopAppBar`，带统计或企划名使用 `OcTopAppBar`，可点的企划切换器使用 `titleContent` 重载。`OcTopAppBar` 已处理状态栏，上方留 12 dp，行高至少 56 dp，起始边距 26 dp。

连续记录用列表行和分隔线，相关设置用分组卡。只有整张卡片指向同一动作时才让整卡可点。列表用稳定 ID 做 `key`，筛选和重排后，菜单、选中项、草稿与操作回调仍指向原对象。

![档案管理普通行的姓名和分隔线从 72 dp 开始。世界条目的同组按钮横排或换行时，外沿间距均为 8 dp。](ui-layout.svg)

### 选择组件

| 使用场景 | 优先使用 | 交互要求 |
| --- | --- | --- |
| [主页](../app/src/main/java/com/whitemoon319/ocvault/ui/folio/Folio.kt) | `Tool`、`Link`、`Section`、`Tabs`、`Passage`、`EmptyLeaf` | 独立图标有动作名，互斥视图有选中态，空态说明原因和下一步 |
| [正文与输入](../app/src/main/java/com/whitemoon319/ocvault/ui/design/DesignComponents.kt) | `Text`、`Icon`、`Surface`、`TextField`、`Switch`、`Checkbox`、`RadioButton`、`Slider` | 多选用复选框，单选用单选按钮，进度按有无总量选择 |
| [按钮和卡片](../app/src/main/java/com/whitemoon319/ocvault/ui/design/DesignButtons.kt) | `Button`、`OutlinedButton`、`TextButton`、`IconButton`、`Card`、`Actions` | 主提交与次要动作有明确层次，同组动作在窄屏可换行 |
| [浮层和标签](../app/src/main/java/com/whitemoon319/ocvault/ui/design/DesignOverlays.kt) | `OcAssistChip`、`OcFilterChip`、`OcExtendedFab`、`OcTextButtonEx`、`OcDropdownMenu`、`OcDialog` | 动作和筛选可区分。菜单收起后再开下一级。需要危险色时用 `OcTextButtonEx` |
| [设置与列表](../app/src/main/java/com/whitemoon319/ocvault/ui/components/DesignSystem.kt) | `SectionHeader`、`SettingsGroup`、`SettingRow`、`ListItemDivider`、`InfoRow`、`Tag`、`SliderRow` | 行只保留一个切换入口。说明允许换行。滑杆拖动时预览，松手时提交 |

业务页面优先从 `ui.design` 引入视觉组件，布局和手势用 Compose Foundation。`MaterialTheme` 与 `CardDefaults` 可直接使用。底层组件差异集中在适配层。跨页复用的[角色头像](../app/src/main/java/com/whitemoon319/ocvault/ui/components/OcAvatar.kt)放在 `ui.components`。[档案编辑栏](../app/src/main/java/com/whitemoon319/ocvault/ui/profile/OcEditorBar.kt)和[时刻选择器](../app/src/main/java/com/whitemoon319/ocvault/ui/profile/OcMomentSelector.kt)留在档案模块。页面持有草稿和导航，组件接收状态与回调。

### 一组动作怎样排

表单和管理页用 `Actions`。按相邻按钮的**外沿**测量，同行和换行都相隔 8 dp。`LazyColumn` 的项间距只作用于不同 `item`。固定图标可与弹性文本同排。两个可能很长的文本应允许分行，尤其是线名和角色选择器。

```kotlin
Actions {
    TextButton(text = tr(R.string.label_cancel), onClick = onCancel)
    Button(onClick = onSave, enabled = canSave) {
        Text(tr(R.string.action_save))
    }
}
```

### 一组设置怎样排

[SettingsPageScaffold](../app/src/main/java/com/whitemoon319/ocvault/ui/settings/SettingsPageScaffold.kt) 提供返回、标题和滚动列表。分区标题与卡片放在同一 `item`。`SettingsGroup` 上下各留 4 dp，`SettingRow` 左右各留 16 dp，默认上下各留 12 dp，最小高度 56 dp。标题用 `bodyLarge`，说明用 `bodySmall`。开关状态由整行统一处理。

```kotlin
SettingRow(
    title = tr(R.string.set_style),
    description = tr(if (literary) R.string.set_style_on else R.string.set_style_off),
    toggled = literary,
    onClick = { onLiteraryChange(!literary) },
    trailing = { Switch(checked = literary, onCheckedChange = null) },
)
```

### 输入与弹窗

- `label` 说明字段用途，`placeholder` 提供示例。格式限制和错误紧靠字段，开始输入后依然看得见。搜索可使用单行和 `useLabelAsPlaceholder`。
- 短选项使用菜单。有图标与无图标菜单项混排时使用 `reserveIconSpace` 对齐。较长表单放进有高度上限的滚动区，给标题、取消和确认先留空间。键盘弹起后应能滚到最后一个字段。
- 新弹窗使用 `OpaqueTheme { OcDialog(…) }`，颜色在主题作用域内读取。`OcDropdownMenu` 已处理不透明主题。`DialogProperties` 当前只传给书笺，保存保护也要接到 `onDismissRequest`。
- MIUI X 的 `OverlayDialog` 退出时仍可能重组。以[更换封面](../app/src/main/java/com/whitemoon319/ocvault/ui/project/ProjectScreen.kt)为例，打开时固定原企划，标题、预览、保存回调共用同一个对象。列表重排不改变保存目标。提交前核对 ID 和原值，失败保留输入，退出动画期间不再读取已清空的选择。

## 时间轴与多线创作

### 先选历史，再看事件

[TimelineScreen](../app/src/main/java/com/whitemoon319/ocvault/ui/timeline/TimelineScreen.kt)提供当前历史和事件，[Chronicle](../app/src/main/java/com/whitemoon319/ocvault/ui/folio/Chronicle.kt)组织页面。列表按「适用的时间设置 → 线路总览 → 当前线与结局 → 来源和限制提示 → 筛选 → 事件」阅读。单线时省去总览，保留线名和已有结局。当前线区域见 [ProjectLinePanel](../app/src/main/java/com/whitemoon319/ocvault/ui/time/ProjectLinePanel.kt)。

**把来源、可见范围和写入权限分别判断。** 来源决定标签，筛选决定显示哪些记录，权限决定允许执行哪些动作。叠加状态时，保留全部适用限制及各自的解除办法。

| 当前情形 | 作者应看见什么 | 操作边界 |
| --- | --- | --- |
| 完整主线 | 纪元、[纪年显示](../app/src/main/java/com/whitemoon319/ocvault/ui/timeline/ReignDisplay.kt)、待定事件。纪年标出国名，多个可能值用「或」区分，未定时写「待定」 | 点正文修改。「此刻前后」核对顺序。「事件操作」按条件提供从此事写作、试改日期、多线创作、交往纪事和群聊 |
| 分支 | 来源线、分叉事件与前后边界。继承段标「继承只读」，续写段标「分支事件」 | 继承段不直接打开原档编辑器。本线修订从专门入口进入。可编辑的续写事件可点正文修改 |
| 独立线 | 独立来源标记，明确当前事件属于独立线 | 从空事件表起写。保留分叉、结局与对照，隐藏「从主线分叉」快捷入口 |
| 新轮与回看 | 线名、轮次、重置或循环状态。回看旧节点时标明节点编号 | 回看不推进时钟。记录新操作前确认当前节点与主控。归档线默认收起且不推进 |
| 有已剪出片段 | 保留剩余事件原有来源，在线名附近说明暂停增改的原因 | 暂停原线新增和编辑，提供「剪切与片段箱」。恢复或处理片段后重新核对可用动作 |
| 暂停本机多线编辑 | 提示本机已暂停、账号同步仍会运行，并给出恢复编辑入口 | 禁用多线改稿、分叉、写结局和分支事件编辑。允许回看、切线、导出和符合条件的另存修复线。普通主线另按原档权限判断 |
| 冲突或资料未读全 | 标出是哪份资料、能否回看和如何继续核对 | 阻止依赖缺失资料的提交。已核实的本机副本仍可按条件导出。详见[同步与恢复](#同步与恢复) |

**事件操作按实际参与者提供。** 同一企划恰有两位不同的有效参与者时提供「交往纪事」。从事件打开群聊应带入日期和事件，能确定同日先后时还要带入事件位置。

**剧情轨只筛选列表。** [事件卡](../app/src/main/java/com/whitemoon319/ocvault/ui/timeline/EventCard.kt)从当前线、当前轮的有效事件表读取参与者姓名、原值、前因和持续状态，先排除已剪出事件，再按实际时刻回放。切换剧情轨不能改变同一事件的叙述。前一条可见记录与本条之间的时间间隔可以随筛选变化。

例如，第 2 年「改名受命」将陆言改名为沈渡并任为舵手，第 3 年「启航」引用前一事件并改任船长。即使「航海」轨只挂了「启航」，卡上仍应读到「沈渡 · 出海」「因：改名受命」「沈渡的角色定位：舵手 → 船长」。剪出第 5 年另一件事后，「启航」仍是主线事件。

**同一企划的入口使用同一历史。** 进入分支、轮次或剪切中的主线后，档案、世界、关系及搜索先经[此刻档案](../app/src/main/java/com/whitemoon319/ocvault/ui/time/MomentPanel.kt)确定只读范围。加载中保留上下文，不能短暂露出另一条线的可编辑数据。回原档编辑要有明确入口。原稿文章和原档普通会话各保留自己的归属。

### 读懂线路总览

[线路图](../app/src/main/java/com/whitemoon319/ocvault/ui/folio/RouteMap.kt)从左向右读，显示真实继承关系。主线用直线，独立线从空心方块独立起笔，分支由父线的菱形节点弯出，新轮用虚线连接来源。实际日期和数量以文字为准。没有事件的线路不画虚构事件点。当前线有圆环、可读名称和选中语义。

- 当前实现按可见线路数量决定是否显示总览。少于两条时隐藏。预览最多五行，优先保留当前线和祖先。部分展示时给出提示，点标题可看全部可选线路。归档父线可用于解释来源，不提供写入切换。
- 至多三条、预览包含所有可选项且名称能按实测宽度单行放下时，使用页签。其余情况打开线路选择器。可选项超过五条时支持按线名和来源事件名搜索。选择器显示完整名称、来源及数量。
- 点线路或页签切换写入位置。打开「时间轴全貌」只读对照。切换成功后，选中标记、写入线、事件列表、结局和回看资料应一起更新。失败时保留原目标，说明如何重试。

### 分叉与重置

**分叉。** 从事件进入，带入稳定的事件 ID。普通分支上的「从主线分叉」先选择主线事件，切回主线后仍要定位到该事件。确认页显示名称、日期、「事件前／事件后」、继承数和不带入数。「事件后」包含该事件及其同组事件。顺序不明确时引导去「此刻前后」核对。成功后选中新线，原线仍可回看。

**重置。** 从[重置与循环](../app/src/main/java/com/whitemoon319/ocvault/ui/time/ClockPanel.kt)依次选触发事件、返回位置和边界，逐人填写记忆，逐项选择保留的姓名、定位或称号。多位意识共用一具身体时，逐位说明主控、旁观、宿主与去向。循环规则与一次重置分开显示。保存本机草稿不启动新轮。

| 核对新轮时的顺序 | 必须能回答的问题 |
| --- | --- |
| 目标 | 哪条历史，将开启第几轮，哪件事触发 |
| 时间 | 回到哪件事之前或之后，保留多少件事 |
| 人物 | 谁带回何种记忆和身份，谁留下、归还或跟随。无人带回时明确写出 |
| 后果 | 原轮如何回看，其他线路和共享身体受何影响，循环如何退出 |
| 操作 | 「返回修改」保留选择。「开启第 N 轮」中的 N 来自实际数据。确认前重新核对来源 |

选择或来源一旦变化，旧预览失效。保存成功后才进入新轮。此后再分叉时，在重置边界之前显示当时的身份，从生效位置开始显示带回的身份，遇到后续明确改写时使用新值。

### 多线创作

[工作台首页](../app/src/main/java/com/whitemoon319/ocvault/ui/time/StudioLayout.kt)先列出写入线、事件、日期及关联章节。由事件进入时保留该事件，事件失效则明确提示。由当前线进入且未指定事件时，当前实现取本线按时间排序的最后一件有效事件。无事件时给出空态。分组标题仅作说明。当前实现有三组共 14 个入口，子项按下表顺序整行可点，最小行高 56 dp。

| 分组 | 入口 | 首要核对项 |
| --- | --- | --- |
| 安排时间 | 并行时钟 | 区分时停、未对齐和没有标记事件。相同日期不自动对齐 |
| 安排时间 | 重置与循环 | 触发、返回边界、保留项和来客去向 |
| 安排时间 | 此刻档案 | 当前线、轮次、事件前后，以及各项资料的变更来源 |
| 安排时间 | 剧情轨 | 允许同一事件挂多轨，移出剧情轨保留原事件 |
| 安排时间 | 本线修订与归档 | 标清仅作用于本线的改稿，归档前提示引用和时钟影响 |
| 连接不同历史 | 身体与意识 | 同时显示身体、意识、主控、旁观和所在历史，换魂核对双方 |
| 连接不同历史 | 交叉与投影 | 两端时刻分别列出，区分公开叙述、私下笔记、可见者与已获知内容 |
| 连接不同历史 | 剪切与片段箱 | 选中数与受影响引用。恢复原位、移动、复制分开确认 |
| 连接不同历史 | 跨时因果 | 指明起因、受影响事件、方向和原文。失效时保留核对入口 |
| 连接不同历史 | 跨线对照 | 共同节点、各线当地时刻和来源状态。允许回到对应事件 |
| 写作与保存 | 跨线场景 | 从稿纸进入默认当前章节。作者可见与读者已揭晓的内容分别预览 |
| 写作与保存 | 当场群聊 | 当前场次、发言者、听众及本场授权 |
| 写作与保存 | 此刻单聊 | 发言者身份、事件与临时授权。失效对话只供回看 |
| 写作与保存 | 企划副本与交换 | 区分导出、导入、手动交换、接入同步、暂停编辑和本机操作记录 |

[TimeStudio](../app/src/main/java/com/whitemoon319/ocvault/ui/time/TimeStudio.kt)的页眉、正文与底部动作共享同一页状态。首页进入子页后返回原滚动位置。直接进入子页时，关闭返回来源页。正在核对重置时先回到编辑。选择片段后，底部提供取消和带数量的剪出按钮。引用加载中显示进度，失败可原地重试，两者都不允许剪出。

通用 `ChoiceList` 在 12 项以内直接列出选项，超过 12 项时折叠并提供搜索，保留已选数和总数。这个阈值只用于通用选择器，线路图的选择规则见[读懂线路总览](#读懂线路总览)。

### 时间轴手势

[TimelineZoom](../app/src/main/java/com/whitemoon319/ocvault/ui/timeline/TimelineZoom.kt)只缩放事件内容，视口、行宽、页眉、导航、线路选择和事件操作保持原尺寸。保留系统字体倍率，长文重排后更新行高。不要用 `graphicsLayer` 整体缩放列表。

1. 单指滚动或点击。第二根手指按下后接管本轮手势，直到全部抬起。初始间距至少 24 dp，变化达到系统触摸阈值后开始缩放。
2. 起始比例乘以两指间距变化比，范围为 **65% 至 175%**，接近 100% 时吸附。`ScaledEvent` 调整内容密度，`LocalTimelineControls` 恢复控件密度。
3. 记住两指中点下的行键、行内比例和纵坐标，重排后按实际行高校正。到首尾时以可滚动范围为限。先抬一指不应打开事件。
4. 偏离 100% 时页眉显示可点百分比。以可见区中心复位后隐藏，读屏名称为「恢复时间轴至原始大小」。

## 编辑与反馈

### 先确定保存方式

| 场景 | 输入与离开 | 失败与重建 |
| --- | --- | --- |
| 档案、世界、关系、文章 | 按稳定 ID 隔离草稿、撤销与异步结果。停笔后自动保存。[SaveOnExit](../app/src/main/java/com/whitemoon319/ocvault/ui/SaveOnExit.kt) 在暂停和离开组合时补交，按已提交内容去重 | 写入失败保留本机输入。删除后取消延迟写入。进程终止可能跳过离页回调，另测重建 |
| 年号、开场、成员记忆等确认式表单 | 使用 [guardedExit](../app/src/main/java/com/whitemoon319/ocvault/ui/roleplay/DraftGuard.kt) 或等效逻辑。无更改直接关闭，有更改显示「继续编辑／放弃修改」。保存中防止重复提交和误关 | 小型非敏感选择可用 `rememberSaveable`。长文与私密草稿按本机库、企划、线、轮次和对象隔离。凭据与实际请求不放入可恢复的界面状态 |
| 即时偏好 | 开关即时反馈。拖动模糊度只更新预览与数值，松手提交 | 重启核对偏好。保存模板后继续修改，应撤掉过期的「已保存」状态 |

### 不同状态下的反馈

- **加载中**保留页面标题、企划和当前对象。总量已知时显示进度，未知时显示忙碌状态。数据未返回前不展示空企划或空名单。
- **没有内容**给出第一个可行动作，例如「添人物」。**筛选无结果**保留筛选条件并提供清除入口。**全部剪出**指向片段箱。以上状态分别提供新建、清除筛选或恢复片段的入口。
- **不能提交**在相关字段或按钮旁给出原因与处理入口。需要核对的错误持续可见。短暂提示适合补充一次性反馈。
- **保存失败或来源变化**保留输入和当前位置。允许重试、重读或另存时说明各自结果。只有确认写入后才更新摘要、关闭确认页或切换目标。

### 调用 AI 前后

作品提问只在本机预览所选原文前 1,600 个字符与当前问题。对白排演由作者手动选人、录入和记录。两者按企划区分，仅保留本次会话，不调用模型。联网工具按[角色与群聊规则](CHARACTER.md)执行以下检查。

1. **选资料。** 显示企划、时间边界、角色、发言身份和听众。群聊逐人授权，区分作者可见与角色获准使用的内容。切换人物或场次先清除旧预览，事件备注和他人私密记忆不自动带入。
2. **核对并发出。** 提交前显示实际请求范围、服务、请求次数或可能费用。打开工具、选人、创建会话和预览均不触发请求。区分发送本人发言与按顺序点名。资料过长、授权失效和引用不可见时给出具体处理方法。
3. **生成与中断。** 显示正在处理的对象和停止入口，明确停止后仍可能计费。已完成内容保留。恢复本机已收到的内容不联网，补写某人的发言需再次确认请求。断流、返回或重建不自动重发。
4. **核对结果。** 采纳润色前检查原稿，保存对话前检查场次与主控。借用认知的回看内容不自动用于后续请求、检索或摘要。群聊有争议时列出相关发言、听众与在场者，不能被当前筛选隐藏。

## 同步与恢复

### 保存状态与可用动作

界面分别说明**保存在哪里、是否允许编辑、是否已送达目标**。这三个问题可以同时有不同答案。例如，暂停本机多线编辑后，已排队的记录仍可同步。未读全的远端稿不能据此判为没有内容。

| [多线保存状态](../app/src/main/java/com/whitemoon319/ocvault/data/time/ProjectLineStore.kt) | 作者需要知道 | 可提供的下一步 |
| --- | --- | --- |
| `Local` | 多线稿仅在本机，原档可能另有同步状态 | 导出副本，核对目标后主动接入 |
| `Restored` | 从副本恢复，尚未接入同步 | 核对账号、地址与远端版本，确认后接入完整企划 |
| `Separate` | 独立本机稿与同步稿并存 | 先保留两份，再核对能否合并。不能静默选一份覆盖 |
| `Pending` | 改动仍在本机等待发送 | 区分服务缺少分块支持、前置数据未齐和网络失败。可重试时给出入口 |
| `Synced` | 当前多线记录已接入常规同步，查看位置留在本机 | 另看整次同步报告。不可据此宣称另一台设备已读到全部企划 |
| `Conflict` | 存在待核对版本，或当前清单不可正常使用 | 能导出时保留本机稿，到同步设置核对。资料不足时先补齐 |

[多线保存与恢复](../app/src/main/java/com/whitemoon319/ocvault/ui/time/HistoryPanels.kt)读取状态，[工作台](../app/src/main/java/com/whitemoon319/ocvault/ui/time/TimeStudio.kt)与[时间轴操作](../app/src/main/java/com/whitemoon319/ocvault/ui/time/ProjectLinePanel.kt)共用 [`LineState.canWrite`](../app/src/main/java/com/whitemoon319/ocvault/ui/time/ProjectLineController.kt) 判断多线写入。工具本身还需核对来源、引用和有效权限。提交前再次校验当前对象，按钮启用不能替代保存时校验。

### 冲突、删除与回收站

- [冲突窗口](../app/src/main/java/com/whitemoon319/ocvault/ui/settings/ConflictDialog.kt)明确显示「本机」「远端」和删除方向。先展示版本差异，再选择保留本地、采用远端或逐项核对。缺块时保留冲突，说明先完成同步再重试。原稿可读前，禁止提交依赖它的决定。
- [多线冲突](../app/src/main/java/com/whitemoon319/ocvault/ui/time/TrackConflict.kt)按线路、共用时钟、节点区间和关联记录展示选择。两端不一致的投影默认不带入。主动保留时提醒可见者与获知记录也会恢复。组合不能重放时，给出原因并保留原选择。
- 删除确认写出目标名称、已知数量、联动范围、恢复单位和限制。无法取得数量时不得显示为零。删除企划时说明主时间轴、分支、轮次与结局的关系。回收站先恢复企划，多线清单不单独列项。完整资料可用前，不承诺所有内容都能找回。
- 企划和主时间轴的删除记录可能分两页送达。两项都待处理时，应说明从企划作出的决定如何影响时间轴。只收到一项时要保留尚未核实的状态，补齐后重新核对。改换同步目标前说明新目标与待传范围，防止把已删企划的孤立旧稿带到新目标。

### 文件与恢复范围

文件选择页应说明用途、方向、包含项和缺失项。文件名或扩展名相同也要在确认页区分处理方式。[企划副本与交换](../app/src/main/java/com/whitemoon319/ocvault/ui/time/PacketPanel.kt)和[升级恢复](../app/src/main/java/com/whitemoon319/ocvault/ui/settings/UpgradeDialog.kt)的详细范围见[多端与备份](LINES-DEV.md#多端与备份)。

| 操作 | 确认前展示 | 完成条件 |
| --- | --- | --- |
| 导出本线阅读稿、跨线场景大纲 | 当前线与轮次，或作品、场景与揭晓范围。预览可能的剧透 | 生成供阅读的文本。不能作为恢复副本 |
| 另存普通单线企划 | 新企划名、可见事件、作者备注、会省略的线路与资料，以及新企划会参与普通同步 | 新企划可独立打开，原企划不变 |
| 明文企划副本、手动 WebDAV 交换 | 企划名、目标路径、上传或接收方向、哪些原档与多线内容会随行。提醒妥善保管明文 | 预览与提交对象一致。远端已变更或读回不一致时停止并提示重新核对 |
| 普通档案 JSON | 当前有效档案与多线资料的范围，标清本机独立稿 | 导出结果应能读回所列内容。排除已删企划的残留清单和无关分块 |
| 升级 ZIP 试读 | 来源、项目数、人物、冲突和缺项。说明可能包含旧记录和私密资料 | 在隔离库试读，原库不变。试读通过只表示可继续核对 |
| 从 ZIP 添加企划 | 选择企划与预览线路，说明实际恢复范围为该企划的全部线路。附件块、原档会话、正文历史等不随此入口导入 | 二次确认，遇同标识、回收站占用或冲突停止。完成后核对主线及选中线路 |
| 恢复全部企划到空档案 | 空档案条件、影响范围、本机设置的保留方式。明确不导入凭据、旧同步进度和上传队列 | 重新校验文件，事务完成后核对可用性。恢复与接入同步由作者分别确认 |

## 文案与无障碍

### 把后果写进动作

标题说清对象与范围，正文说清后果和保留项，按钮使用明确动词。雅言、白话和英文必须保留相同的数量、否定、事件边界、授权、费用与恢复限制。以下是表达示例，具体用词以资源表为准。

| 场景 | 推荐表达 | 操作 |
| --- | --- | --- |
| 重置预览 | 「海岸支线 · 第 2 轮」「回到『启航』之前」「无人带回记忆」 | 返回修改 / 开启第 2 轮 |
| 暂停编辑 | 「本机多线编辑已暂停。仍可回看和导出，账号同步仍会运行。」 | 企划副本与交换 |
| 冲突缺块 | 「多线原稿尚未读全。请先完成同步，再重试核对。」 | 重新核对 |
| 缺少主线 | 「企划已找回，主时间轴尚未恢复。请核对原设备或升级副本。」 | 查看缺项 / 选择副本 |
| 有未保存修改 | 「放弃对『启航』的修改？」 | 继续编辑 / 放弃修改 |

[中文资源](../app/src/main/res/values/strings.xml)和[英文资源](../app/src/main/res/values-en/strings.xml)使用相同键与带位置的占位符，如 `%1$s`、`%2$d`。新增雅言时两侧补 `_lit` 键，并在 `ui/text` 对应分表和 [LiteraryMap](../app/src/main/java/com/whitemoon319/ocvault/ui/text/LiteraryMap.kt) 登记。回调传资源 ID 与参数，在显示时调用 [tr](../app/src/main/java/com/whitemoon319/ocvault/ui/text/Words.kt) 取词。雅言默认开启，缺少映射回退到基础文案。切换语言或文风不改变作者输入的内容。

### 触摸、键盘与读屏

- 新增独立操作的触摸目标以至少 48 × 48 dp 为准。紧凑标签同时核对实际可点范围、相邻触点和横滚后的可达性。用焦点顺序逐项操作，确认主动作、取消和停止都能到达。
- 独立图标描述动作，例如「收藏发言」与「取消收藏」。已有同义文字的装饰图标使用 `null`。方向性返回图标使用 `Icons.AutoMirrored`。纸纹、印章、装饰线不占读屏焦点。
- 整行授权使用 `toggleable` 与 `Role.Checkbox`。单选组只暴露一个已选项。点击文字、指示点和整行都只改变一次状态。筛选暴露 `selected`，忙碌、失败、禁用原因提供文字或语义提示。
- 关系简图最多显示四人，同一对人物画一条边。先留出头像与姓名空间，再安排边名，优先焦点人物。空间不足时可隐藏重叠边名，完整关系由列表提供。点人后焦点、图示和交往记录一起变化。完整图的 `+N` 只展开当前筛选范围内对应人物间的关系。
- 线路图的选中、来源、分叉前后、归档、事件数均提供文字说明。改为读者视角后，同时核对可见画面、读屏文字与导出文件，三处都不能残留未揭晓身份或未授权内容。

## 验收

### 双主题主流程

用同一套虚构企划走两套主题。准备两个企划、四名人物、六组关系、一个长角色名、两条仅末尾不同的线路名和两卷篇章。时间轴使用上文的「改名受命 → 启航 → 抵港」样例。每行记录操作前状态、实际结果和证据。

| 场景 | 操作 | 通过条件 |
| --- | --- | --- |
| 书架 | 空书架选图后取消，再确认创建。换封面时切换列表顺序 | 取消无新增，确认只建一次，换图只影响原对象。退出动画不闪换对象 |
| 概览与管理 | 逐一进入五个管理视图。档案开启多选后返回，再轻点当前标签 | 第一次返回只退出多选，重按标签回概览，跨项点击只导航一次 |
| 档案、世界、关系、搜索 | 主线补写新资料，再回到早期分支，在四处查同一人物 | 各入口按相同历史显示有效资料。无权编辑时能看出原因和切换方法 |
| 关系图 | 用长姓名和六组关系切换焦点，打开列表、完整图和图例 | 图中文字不相交，边名省略时可查全，筛选与详情对应 |
| 作品与稿纸 | 打开第一卷第二篇但不修改，再回书架。写作时查资料、预览、切字号和首行缩进 | 继续写作打开同一篇，篇序一致。预览只读，原文和选区保留，缩进不写回正文 |
| 本机排演 | 两个企划分别记对白，选超过 1,600 字的原文预览问题 | 记录不串企划，原文预览截到规定范围，模型请求数为零 |
| 联网工具 | 模拟顺序点名三人，在第二人生成时停止，随后恢复已收内容 | 第一人完整回复保留，第三人未发起请求。恢复不增加请求数，再次生成需确认 |

### 时间轴专项

1. **分叉与筛选。** 在事件前和事件后分别分叉。切到只挂「启航」的剧情轨，再切回全部事件。核对姓名、前因和身份变化。剪出「抵港」后检查剩余事件来源、暂停提示与恢复入口。再试空轨和全部剪出。
2. **总览与工作台。** 从主线、分支、独立线和新轮切换。用六条以上可选线搜索末项，核对图中选中标记、当前线、结局和工作台标题。分别从线、事件、章节进入，逐项走完三组 14 个入口，确认返回位置与底部动作。
3. **重置与修订。** 让同一宿主有多位来客，逐位选去向。返回修改后重做预览，再模拟父线已变。过期预览不能提交。成功后在新轮分叉，检查重置前、边界上和续写改名后的身份。暂停编辑后检查禁用项、文件入口与修复线。
4. **手势。** 在长文、分组和关联章节混排的中段，双指从 100% 放到 175%，再缩到 65%。检查焦点、换行、操作区和末行，抬指无误点，点百分比复位。[TimelineZoomTest](../app/src/androidTest/java/com/whitemoon319/ocvault/ui/timeline/TimelineZoomTest.kt) 的固定样例为 300 × 400 dp、80 行、初始行高 50 dp。仅在此样例中，放大后第 4 行下沿偏差不超过 2 px、宽度偏差不超过 1 px，缩小后至少可见 12 行且末行可点。

### 弹窗与放大字号

| 维度 | 取样 | 通过条件 |
| --- | --- | --- |
| 手机与横屏 | 320 × 480 dp、常规 360 dp 宽、660 dp 宽且高 240 / 360 dp | 当前线与按钮可读，侧栏末项能滚到并点击，最后一个输入框不被遮住 |
| 窗口变化 | 窗口宽 599 / 600 dp，内容区宽 819 / 820 dp | 导航和右侧索引分别按自己的断点切换。选中对象、输入与返回目标不变 |
| 文风与字号 | 白话、雅言、英文，1.0、1.3、1.6、2.0 倍，长人名与 `Coastline` | 线名边界非零、标题不逐字竖排、动作外沿不相交。横滚后每项都有可用触点 |
| 背景与动效 | 书笺日夜、素纸、静态背景、封面取色，MIUI X 浅色、深色、纯黑和高反差壁纸 | 正文、禁用状态、菜单、确认弹窗清晰。快速切换和减少动效不改变落点 |
| 输入与无障碍 | 手势导航、三键导航、系统底边距为零、真实键盘、TalkBack、外接键盘 | 焦点、标签与读屏状态一致。底部无重复空白，长弹窗能看全正文并操作确认与取消 |

测量文字时同时检查 `boundsInRoot`、`GetTextLayoutResult` 的实际行尾、行宽、行高和省略位置。对话框可能使用独立窗口，调整宿主组件密度后还需核对弹窗所在窗口的系统字号。截图记录外观，触摸和语义点击记录实际回调，二者分别判定。

### 待核对项

以下场景用于验证删除和恢复的边界。在跨页、跨端结果得到确认前，不应把按钮返回成功或本机列表出现一条记录作为「恢复完成」的证据。

| 操作时点 | 应满足的条件 | 当前需要处理的风险 |
| --- | --- | --- |
| 已收到企划与主时间轴删除，多线删除尚未到达。此时导出并切换同步目标 | 普通导出和新目标上传都不带走已删企划的内容。同时验证内联稿与分块稿 | Alpha.4 已补齐两种格式的本机过滤测试。仍需用实际同步服务在分页中断时复验 |
| 第一页收到企划删除，立即接受，再收第二页的同批时间轴删除，随后从回收站恢复 | 重新打开原事件和分支，生成企划副本，试读升级 ZIP。主线缺失时明确提示和引导处理 | Alpha.4 增加删除时间关联及恢复前校验。跨端复验要覆盖相同批次、不同批次及旧冲突时间未知 |
| 全新设备只有删除记录，未收过完整多线原稿 | 分别说明本机可找回的资料和需从原设备或升级 ZIP 补齐的资料 | 空的多线删除记录无法提供原稿。检查「查看缺项」与恢复禁用状态，核对原设备及升级副本提示 |

**设备复验。** 线路选择器中搜索并切线、登录失败后保留输入、长纪元名下选择日期，均需用真实输入法复查。核对键盘弹起后的滚动、焦点、输入内容和按钮可达性。宿主等待空闲超时只说明该次验证未完成。

### 开发自查

从客户端仓库根目录执行。环境、独立调试包和双模拟器流程见[开发指南](DEVELOPING.md)。多线专项先核对构建的 `MULTI_TIMELINE` 值。设备测试使用已授权的专用测试安装和虚构资料。

```bash
python3 tools/verify.py
python3 tools/check_refs.py
python3 tools/check_xml.py
./gradlew :app:verifyI18n :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
./gradlew :app:compileDebugAndroidTestKotlin
```

设备就绪后运行 `./gradlew :app:connectedDebugAndroidTest`。Windows PowerShell 使用 `.\gradlew.bat`。检查功能页面是否直接依赖底层组件时可运行下列 Bash 命令。逐个判断命中项是否已有共享接口。没有命中时，末条 `rg` 返回 1。

```bash
ui=app/src/main/java/com/whitemoon319/ocvault/ui
rg -n -g '*.kt' '(androidx\.compose\.material3|top\.yukonga\.miuix\.kmp)\.' \
  "$ui"/{appearance,article,folio,profile,project,quiz,relation,roleplay,search,settings,time,timeline,world} \
  | rg -v 'material3\.(MaterialTheme|CardDefaults)\b'
```

| 修改位置 | 对应测试与定位点 |
| --- | --- |
| 书架、主页、底栏和侧栏 | [PaperUiTest](../app/src/androidTest/java/com/whitemoon319/ocvault/ui/PaperUiTest.kt)、[TimelineConsistencyTest](../app/src/androidTest/java/com/whitemoon319/ocvault/ui/TimelineConsistencyTest.kt)。普通主页 `folio-0` 至 `folio-5`，管理入口 `manage-0`、`manage-1`、`manage-2`、`manage-4`、`manage-5` |
| 线路、工作台和重置 | [RouteMapUiTest](../app/src/androidTest/java/com/whitemoon319/ocvault/ui/folio/RouteMapUiTest.kt)、[StudioJourneyTest](../app/src/androidTest/java/com/whitemoon319/ocvault/ui/time/StudioJourneyTest.kt)。`timeline-events`、`branch-map`、`route-picker`、`route-search`、`current-line`、`studio-body`、`review-edit`、`start-round` |
| 弹窗、设置与升级 | [DialogLayoutTest](../app/src/androidTest/java/com/whitemoon319/ocvault/ui/settings/DialogLayoutTest.kt)、[UpgradeUiTest](../app/src/androidTest/java/com/whitemoon319/ocvault/ui/settings/UpgradeUiTest.kt)。复核登录错误、长纪元日期、正文滚动和恢复二次确认 |
| 关系、世界与纪年 | [RelationLegendInteractionTest](../app/src/androidTest/java/com/whitemoon319/ocvault/ui/relation/RelationLegendInteractionTest.kt)、[WorldEntryActionsTest](../app/src/androidTest/java/com/whitemoon319/ocvault/ui/world/WorldEntryActionsTest.kt)、[ReignDisplayTest](../app/src/androidTest/java/com/whitemoon319/ocvault/ui/timeline/ReignDisplayTest.kt)。世界条目操作分别以 328 dp 容器、常规字号和 140 dp 容器、1.3 倍字号检查按钮间距与点击 |
| 冲突、分块、回收站 | [ReviewFixRoomTest](../app/src/androidTest/java/com/whitemoon319/ocvault/data/time/ReviewFixRoomTest.kt)、[TimelineSyncRoomTest](../app/src/androidTest/java/com/whitemoon319/ocvault/data/time/TimelineSyncRoomTest.kt)。除现有用例外，单独执行[待核对项](#待核对项)中的分页中途操作 |

### 验收记录

每次写清测试对象和未验证范围。使用以下表头记录，同一问题在两种主题下结果不同就分两行。以「通过、失败、未测、受阻」区分结果。等待界面空闲超时应记录停在哪一步，保留日志，再用设备核对。

| 构建与环境 | 窗口与内容宽度 | 主题、文风与字号 | 起点与操作 | 预期与实测 | 结论与证据 |
| --- | --- | --- | --- | --- | --- |
| 版本、提交、API、设备或宿主 | 宽高、边距、键盘 | 外观、明暗、语言、倍率 | 企划、线、轮次、前置数据 | 画面、点击结果、重开后数据 | 结论、截图或测试名、待复验项 |

截图使用合成资料，提交前排查状态栏、通知、账号、密钥和私人正文，附上描述内容的替代文本。组件截图、整页导航、实机手势和双端同步分别记录。[历史截图](screenshots/)只供比较旧版布局。更多设计背景见[设计取舍](DESIGN.md)，面向作者的使用步骤见[使用说明](../README.md)。
