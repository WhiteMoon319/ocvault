# 界面规范

这份文档记的是「写界面时该用哪个值、该 import 哪个包」。为什么这样设计看
[DESIGN.md](DESIGN.md)，构建与发版看 [DEVELOPING.md](DEVELOPING.md)。

---

## 页面如何选择组件

**界面文件只 import `com.whitemoon319.ocvault.ui.design`，不直接 import
`androidx.compose.material3.*` 或 `top.yukonga.miuix.kmp.*` 的视觉组件。**

`design` 包里每个组件都是一层「同名适配层」，内部按当前设计语言分支：

```kotlin
@Composable
fun Button(...) {
    if (LocalMiuixUi.current) MiuixButton(...) else M3Button(...)
}
```

调用点写 `Button(...)` 就够了，不需要知道当前是哪种语言。绕过这一层，就等于把
其中一种语言的样式写死在页面里 —— 切到另一种语言时那一处不会跟着变。

自查命令（只查 import 的视觉组件，不含 `MaterialTheme` 这类令牌读取）：

```bash
cd app/src/main/java/com/whitemoon319/ocvault/ui

grep -rn '^import \(androidx\.compose\.material3\.\|top\.yukonga\.miuix\.kmp\.basic\.\|top\.yukonga\.miuix\.kmp\.extra\.\)' \
  --include=*.kt . \
  | grep -v 'design/' \
  | grep -v 'material3\.\(MaterialTheme\|ColorScheme\|Shapes\|Typography\|CardDefaults\|lightColorScheme\|darkColorScheme\)'
```

逐项确认命中位置。主题令牌、底栏和明确按主题分支的组件可能需要直接引用底层库。下面是常见情况。

| 文件 | 原因 |
| --- | --- |
| `theme/Theme.kt` | `LocalContentColor` 是令牌，不是组件 |
| `VaultApp.kt` | `NavigationBar` 三个只在 M3 分支用，条件写在 `designLanguage != Miuix` 上 |
| `components/DesignSystem.kt` | 自己手写了 `if (LocalMiuixUi.current)` 分支，自给自足 |
| `components/MiuixBottomBar.kt` | miuix 专属底栏，本身就不该分叉 |
| `components/FloatingBottomBar.kt` | 移植文件，逐行照抄上游，改了会变形 |

---

## 设计令牌

### 间距 `Spacing`

| 档 | 值 | 用途 |
|---|---|---|
| `xs` | 4dp | 紧贴（图标与角标） |
| `tight` | 6dp | 图标与文字之间、标签内部 |
| `sm` | 8dp | 元素之间 |
| `snug` | 10dp | 紧凑列表行上下 |
| `md` | 12dp | 常规内边距 |
| `lg` | 16dp | 页面左右留白、区块内边距 |
| `xl` | 20dp | — |
| `xxl` | 24dp | 大区块之间 |

语义别名（值可能和上面的档位重复，但**语义不同，别互相替换**）：

- `listHorizontal` = 16dp：列表左右留白。一个页面里左右必须相等，曾经出现过
  `start=12 / end=16` 的不对称。
- `listItemVertical` = 10dp：列表项之间。
- `sectionGap` = 20dp：分区之间。
- `fabClearance` = 96dp：列表底部给悬浮按钮让出的高度。

### 圆角 `Radius`

与 `MaterialTheme.shapes` 是**同一套**：

| 名称 | 值 | 对应 Shapes | 用途 |
|---|---|---|---|
| `inner` | 8dp | extraSmall | 小标签、色块 |
| `button` | 10dp | small | 输入框、按钮 |
| `card` | 14dp | medium | 卡片 |
| `menu` | 16dp | — | 下拉浮层，比卡片大一圈以拉开层级 |
| `pill` | 20dp | — | 胶囊：chip、标签条 |

`Card` 的默认圆角就是 `Radius.card`（14dp）。曾经默认值写成 12dp，全项目的卡片
都比规范小 2dp。

### 不透明度 `Alphas`

`DISABLED` 0.38 / `SECONDARY` 0.60 / `MEDIUM` 0.74。不要手写 `0.6f`。

### 字号

两套 Typography **逐档同值**，只是行高不同（M3 版按 1.375，miuix 版按 1.25）：

| 档 | 字号 | 用途 |
|---|---|---|
| `headlineLarge` | 28sp | 大标题 |
| `headlineMedium` | 22sp | — |
| `headlineSmall` / `titleLarge` | 20sp | 页面标题 |
| `titleMedium` | 17sp | 次级标题 |
| `titleSmall` | 14sp | **按钮文字**、小标题 |
| `bodyLarge` | 16sp | **正文主档** |
| `bodyMedium` | 14sp | 次要正文 |
| `bodySmall` | 13sp | 说明文字 |
| `labelLarge` / `labelMedium` / `labelSmall` | 13 / 12 / 11sp | 标签 |

**正文 16sp、按钮 14sp 是中文下的取值。** miuix 官方是 17sp 正文档、17sp 按钮档，
那是拉丁字母下的数字 —— 中文方块字的视觉面积约为同字号英文的 1.6~1.8 倍，17sp
的中文正文明显偏大。所以项目在两边都一致地偏离官方值。

---

## 两套主题必须等价

改 Typography / 颜色时，两边要同时改，否则切换设计语言会出现「同一屏不一样」。

| 项 | M3 侧 | miuix 侧 |
|---|---|---|
| 字号 | `AppTypography`（`Typography.kt`） | `AppMiuixTextStyles`（`MiuixOcTheme.kt`） |
| 颜色 | `rememberDynamicColorScheme()` 产出的 `ColorScheme` | `ColorScheme.toMiuixColors()` |

`AppMiuixTextStyles` 的 `main` 必须等于 `AppTypography.bodyLarge`，`button` 必须等于
`titleSmall`。曾因为 `MiuixTheme(colors = ...)` 没传 `textStyles`，miuix 侧一直吃官方
17sp，而 M3 侧已经改成 16sp —— 同一个 App 两种语言下正文字号不同。

`toMiuixColors` 要覆盖 miuix `Colors` 的绝大部分字段，不能只映射 20 个。特别注意
**`secondaryVariant`** —— miuix 的 `buttonColors` / `textButtonColors` 默认背景就是它：

```kotlin
fun buttonColors(color: Color = MiuixTheme.colorScheme.secondaryVariant, ...)
```

它没被映射，按钮底色就不跟主题走。

---

## 按钮文字约定

按钮里的 `Text` 不要自己写 `style = titleSmall`。容器已经声明了：

```kotlin
val LocalButtonTextStyle = staticCompositionLocalOf<TextStyle?> { null }
```

`design.Text` 按三级回退取样式：

```
显式传入的 style  →  LocalButtonTextStyle  →  各自语言的默认档
```

已声明该档的容器（7 个）：`ChipSurface`（`OcAssistChip` / `OcFilterChip` 共用）、
`Button`、`OutlinedButton`、`TextButton`、`OcTextButtonEx`、`OcExtendedFab`、
`OcDropdownMenuItem`。

新加按钮类容器时**在这里面 `CompositionLocalProvider` 一下**，否则里面忘传 style 的
`Text` 会掉回 17sp 正文档。

---

## 组件放在哪里

在 [ui/design](../app/src/main/java/com/whitemoon319/ocvault/ui/design) 下按用途选择文件。

| 文件 | 组件 |
| --- | --- |
| `DesignComponents.kt` | `Text`、`Icon`、`HorizontalDivider`、`Surface`、`TextField`、开关、勾选框、单选、滑块、进度指示器 |
| `DesignButtons.kt` | `Card`、`Button`、`TextButton`、`OutlinedButton`、`IconButton` |
| `DesignOverlays.kt` | `OcDialog`、`OcAssistChip`、`OcFilterChip`、`OcExtendedFab`、`OcDropdownMenu`、`OcDropdownMenuItem`、`OcTextButtonEx` |
| `DesignScaffold.kt` | `Scaffold`、`TopAppBar`、`OcTopAppBar` |

`LocalMiuixUi` 表示当前是否启用 MIUI X，`LocalButtonTextStyle` 传递按钮文字样式。

**业务组件留在功能目录。** 例如 `OcEditorBar` 通过回调发起撤销、查看版本和删除，`OcMomentSelector` 从页面接收已计算的时刻列表。文章编辑器把 AI、作品信息和人物选择弹窗分别放在独立文件中。拆分时让页面持有草稿与提交逻辑，子组件接收当前值和回调。

## 编码时容易踩的坑

**`Row` 不换行。** 一排 chip / 按钮里只要有一个中文标签长一点，最后一个会被压到
只剩图标宽度，label 逐字折行成竖排并溢出被裁。用 `FlowRow`。

**不要给 chip 的 `leadingIcon` 补左内边距。** `ChipSurface` 自己已有
`padding(horizontal = 12dp)`，再叠 16dp 就变成左 28 / 右 12，图标明显左偏。真正需要
补的只有 miuix 的 `TextField`（有 leadingIcon 时它 start 恒为 0）。

**`RoundedCornerShape.topStart` 是 `CornerSize`，取不回 `Dp`。** 想把 `Shape` 转成
miuix 的 `cornerRadius` 是拿不到的，直接给固定档位。

**文件头写着「移植自 / 逐行照抄 / 不改数值」的文件不要批量替换。** 那类文件（如
`FloatingBottomBar`）的 `11.sp`、`612 行` 都是从上游原样抄的，改成设计令牌会改变
行高、撑变形胶囊。

---

## 改完怎么验证

从仓库根目录运行以下命令。Windows PowerShell 使用 `.\gradlew.bat`。

```bash
./gradlew :app:verifyI18n :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

静态检查之外，按改动范围完成实机检查。

| 场景 | 关注点 |
| --- | --- |
| Material 3 与 MIUI X，浅色与深色 | 主次按钮、禁用态、弹窗背景、文字对比度和系统栏 |
| 简体中文白话、雅言、英文 | 长标签换行、格式化参数、图标说明、切换后文案刷新 |
| 小屏、大字号、软键盘弹出 | 操作按钮是否可达，长段落和底部输入框是否被遮挡 |
| 连续打开两个不同条目 | 草稿、撤销栈、AI 结果、版本列表是否串到另一条目 |
| 快速输入后返回或切到后台 | 重新打开后核对末尾文字，删除后核对条目没有因自动保存重新出现 |

更新 README 截图时，使用独立的调试包和虚构档案，检查系统栏、通知、账号与输入框中是否有私人信息。图片放在 [docs/screenshots](screenshots)，提供描述画面内容的替代文本。
