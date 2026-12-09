# 尺素寸心 · Android 客户端

> 函绵邈于尺素，吐滂沛乎寸心。
> —— 陆机《文赋》

给原创角色（OC）作者用的档案库。把一个人的外貌、口癖、弱点、在乎谁、跟谁有过什么，
收进一台手机的数据库；登录之后多端同步，AI 会照着你的档案出题、拆字段、挑刺。

**53 个 Kotlin 文件 / 17,874 行 · 6 个 Tab · 4 张 Room 表 · 17 条后端接口 · 772 条文案 × 2 种语言（其中 384 条另有雅言版）**

状态：`0.5.0`（versionCode = git 提交数）。M1 本地 → M2 云端 → M3 同步，都已落地。
**从 `v1.0.0` 起走严格 SemVer**：只修 bug 发 `1.0.n`，加功能进新的 minor —— 详见
下面的「版本号是算出来的」。
**不登录也能当纯本地笔记本用** —— 飞行模式下写一整天是底线，不是加分项。

---

## 快速开始

```bash
git clone https://github.com/WhiteMoon319/ocvault.git
cd ocvault
./gradlew :app:assembleDebug      # 本地调试
./gradlew :app:assembleRelease    # 要装到手机上看真实性能
```

- JDK 17+，Gradle 由 wrapper 提供（9.3.1 已入库，不需要另装）
- AGP 9.1.1 / Kotlin 2.4.21（AGP 9 起内置 Kotlin）/ compileSdk 34 / minSdk 26 / build-tools 36.0.0
- 用 Android Studio 直接 `Open` 也行，等 Gradle 同步完按运行

不登录就是本地模式：所有数据在 `ocvault.db`，不联网、不需要账号。

---

## 它做什么

| 模块 | 能力 |
|---|---|
| 企划（Projects） | 最上层容器。一个企划下放角色、世界条目、关系；统计一眼能看到「几个角色、几条设定」 |
| 档案（Characters） | 18 个预设字段 + 任意自定义字段；字段长按可拖动排序、可删（二次确认）、可撤销；生日（时间轴据此算年龄）；头像存沙箱，图集（立绘 / 参考图）随记录同步；标签；每次保存留一版历史，可 diff、可回滚 |
| 世界（World） | 树形条目：地区 / 组织 / 事件 / 物品 / 规则，类型自己写，19 个建议词；条目可随时改归属，改完立刻生效、内容不动；建立 / 灭亡时间 → 自动算国祚；历史版本可回滚 |
| 关系（Relations） | 双向看法（他怎么看对方 / 对方怎么看他）+ 强度 + 类型可多选（内置 12 种，也能自己起）；手写力导向图：节点可拖动且**松手记住构图**、按类型筛选、导出 PNG；历史版本可回滚 |
| 每日一问（Daily） | 内置 46 题 + 自建题库；同一天多次打开是同一道；回看按日期铺开；连续天数断签就归 1，不做补签 |
| 账号 | ds-account 登录，token 存 `EncryptedSharedPreferences`（Tink + Keystore），401 回登录页 |
| 同步 | `serverSeq` 游标拉、`dirty` 扫推；冲突不静默覆盖，开副本让人自己选 |
| AI 三件套 | 出题 / 拆字段（贴一段小传 → 带置信度的字段建议）/ 挑刺。全部后台跑，出结果再提示 |
| **时间轴**（Timeline） | 企划级坐标系：自定义纪元 → 在时间点写「这一刻谁变成了什么」。存**覆盖**不是快照，改名不断线；年龄与国祚都是算出来的 |
| 检索与整理 | 跨企划全局搜索、按定位筛选、三种排序、批量移动 / 删除、回收站（可恢复）、标签筛选 |
| 崩溃上报 | 崩溃堆栈本地落盘，下次启动补交后端；不引第三方 SDK |
| 外观 | 自定义背景图（裁剪、旋转、EXIF 摆正）、模糊与压暗、随图取色（Material Color Utilities）、雅言/白话文风、跟随系统深浅色 |

**时间轴的三层**：纪元（公元 / 开元 / 第三纪元，各自声明「第 1 年 = 绝对第几年」）→
时间点（纪元 + 年 + 月? + 日?）→ 覆盖（`谁 → 哪个字段 → 那一刻的值`）。年龄和国祚不是
字段，是拿生日 / 建立时间跟时间点做减法算出来的。细节见下面「时间轴：覆盖，不是快照」。

**刻意没做**：账号体系里的社交功能、云端分享、模板市场；导入导出（见「已知限制」）。
这是个私人档案工具，不是社区。

---

## 为什么长这样

### 一张宽表，而不是一张表一个实体

所有业务对象存在一张 `oc_item` 表，`payload` 是领域对象的 JSON。同步的粒度是
「整条记录」，服务端收的也是一个 payload —— 一张宽表让本地写入和远端存储同构，
同步层不用做任何字段翻译。

代价是不能用 SQL 查「年龄大于 20 的角色」；但这是档案应用，全量几百条，内存里过滤
比在 SQL 里拼 JSON 函数便宜。

三个同步字段：

```
rev          服务端版本号，本地新建为 0，推送成功后回填
serverSeq    服务端全局单调序号，pull 的游标
dirty        本地改过还没推上去
```

**删除一律打墓碑**（`deleted=1`），物理删除只留给「清空本地库」。
**没有 `fallbackToDestructiveMigration`** —— 那行的语义是「结构一变就删库重建」，
在这里等于用户的档案随时可能全丢。宁可启动时崩，被迫写 Migration。schema 快照
（`app/schemas/*.json`）因此必须入库，它是写 Migration 的唯一依据。

### 删除复活：四条路径共享同一个形状

问题不在「某个页面漏了」，而在于四条路径都在干同一件事——**读一份状态 → 隔一段
IO → 基于它写回**：

| 层 | 修法 |
|---|---|
| UI / VM | `deletedIds` 登记表 + `saveGuarded(id) { }`，所有 `save*` 过闸；`delete*` 在启动协程**之前**同步登记墓碑 |
| 仓库 | `db.withTransaction { if (get().deleted) false else { upsert(); true } }`，事务内二次检查 |
| 同步 | 本地墓碑优先：服务端回一条活的，只推进 `serverSeq`，不覆盖 |
| 服务端 | 墓碑不再自增 `rev` —— 原先每次删除都必然判冲突，选「留服务端」就等于手动复活 |

缺任何一层都会复现。修法不是再加一个 flag，而是把判断移到真正原子的地方。

### 文案：两种语言 × 两种文风

资源目录能表达「语言 / 地区 / 脚本」，表达不了「同一种语言里的两种文风」。所以文风
和 Locale 正交：

```
系统语言  → 中文 / 英文        （values/ 与 values-en/，530 条 key 一一对应）
文风开关  → 雅言 / 白话        （每个 key 两条：X 与 X_lit，共 263 组）
```

- 界面一律 `tr(R.string.X)`，不直接用 `stringResource` —— 它按 `LocalLiterary` 择一，
  缺 `_lit` 时静默退回白话（宁可某句显得平一点，也不要空白或崩溃）
- `LiteraryMap` 是脚本生成的静态 `Map<Int, Int>`，刻意不用反射：反射漏一个 key
  只会静默退回白话，永远发现不了
- `res/xml/locales_config.xml` 让 Android 13+ 能在系统设置里单独给这个 App 选语言
- **不翻译的数据**：预设字段名、关系类型、内置题库、世界类型建议词。它们是数据，
  会写进 payload 参与跨设备比对，跟着界面语言变会让两台设备的档案结构对不上

`tr()` 是 `@Composable`，**不能**出现在 `remember { }`、`onClick = { }`、
`LaunchedEffect { }` 这类「会被存下来、以后某个时刻再执行」的 lambda 里。文案要在
组合期先取成局部 `val`。

### 时间轴：覆盖，不是快照

一条时间轴记录里装着三样东西：纪元表、事件点、覆盖表。**一条记录**，不是三种 kind ——
删一个纪元要连带处理事件里的引用，拆开就有「只同步成功两条」的窗口。

**为什么存覆盖**：角色有 18 个字段，10 条事件各存一份完整快照就是 10 份，补一个头像要改
10 处。而覆盖的读法正好是「这一刻变了什么」——也正是作者想写的东西。

**为什么覆盖用 `id` 认人**：角色会改名。「618 年他是皇子、630 年是皇帝」这两条之所以还指
向同一个人，是因为键是 `oc.id` 而不是名字。改名本身也是一条覆盖（`name: 李二郎`），显示时
把基线名字放括号里 —— 不然半年后自己都认不出这是谁。

**为什么月日可以为 0**：作者常常只记到年。0 表示「不知道」，不是 1 月 1 日；只有两边都给了
月日才做「生日过了没有」的修正，否则按整年算。宁可差一岁，也不凭一个编出来的日期给出精确
答案。

### 版本号是算出来的

```kotlin
versionCode = gitVersionCode   // git rev-list --count HEAD
versionName = gitVersionName   // git describe --tags --always，再按 tag 形状分类
```

`versionCode` 只认提交数——它是给系统判断「谁更新」的，单调递增、不会撒谎。
`versionName` 从 **tag** 来（照 MAA-Meow 的做法）：

| HEAD 的位置 | `versionName` |
|---|---|
| 正好在 `v1.0.0` 上 | `1.0.0` |
| `v1.0.0` 之后又提交了 12 次 | `1.0.1-alpha.12` |
| 从没打过 tag（日常开发） | 7 位提交哈希，如 `e266c40` |
| 没有 `.git`（zip 分发） | `0.0.0-dev` |

第三行很重要：dev 上随手编的包，设置页显示的就是当次提交哈希，报 bug 时能对得上号，
不会出现「大家都是 0.4.0」。打包成 zip 分发时用 `-PversionCode=N -PversionName=X` 覆盖。

**版本号约定（从 `v1.0.0` 起）**：严格 SemVer，`1.x` 阶段不再发 `alpha` / `beta`。

| 改了什么 | 发什么 |
|---|---|
| 修 bug、调文案、改样式 | `1.0.n` —— 只动 patch 位 |
| 加功能 | `1.n.0` —— 进新的 minor |
| 数据结构或同步协议不兼容 | `2.0.0` —— 进 major |

`v1.0.0` 是个分界：档案、关系、时间轴、问答、文章五块都到了可用状态，
**数据结构与同步协议从这版起视为稳定**。之后再动，要么是加新字段（向后兼容，
进 minor），要么就是旧包读不了新数据（进 major）。这条线比前面任何一版都明确，
因为它决定的是「一个装着旧版本的设备还能不能和服务器说话」。

`v0.5.0` 到 `v1.0.0` 之间按 SemVer 只发过 `0.5.0` 一版 —— 中间的加功能都留在
dev/main 上没单独打 tag，攒到文章功能落地后一次性发 `1.0.0`。

历史上的 `v0.3.0-alpha.1` / `v0.4.0-beta.1` / `v0.4.0-beta.2` 是**里程碑标签**，不按
SemVer：`0.3.0` 从未发过正式版，`0.4.0-beta.2` 里塞过新功能（按 SemVer 该进新 minor）。
`v0.5.0` 是第一个不标 alpha/beta 的正式发布。

预发布（`-alpha` / `-beta`）只在真的要先把包给某个人试的时候用，
CI 见到这类 tag 会自动标成 prerelease。

设置页显示的版本号走 `BuildConfig`，不写死：凡是和构建参数重复的字面量，早晚会分叉。

---

## 目录

```
app/src/main/java/com/whitemoon319/ocvault/
├─ OcApp.kt                   手写依赖注入（db / repo / auth / api 单例）
├─ MainActivity.kt            背景图层 + imePadding + 文风下发（CompositionLocal）
├─ data/
│  ├─ model/Domain.kt         Oc / OcField / Relation / WorldEntry / Question / AnswerLog / Project
│  ├─ db/Entities.kt          oc_item / oc_conflict / oc_sync_state
│  ├─ db/Daos.kt              DAO 只做查询；墓碑与 rev 的算法不在这里
│  ├─ db/AppDb.kt             version = 2，MIGRATION_1_2
│  ├─ repo/VaultRepo.kt       唯一写入口：所有写标 dirty，所有删打墓碑
│  ├─ sync/SyncEngine.kt      pull / push / 冲突判定
│  ├─ sync/PayloadDelta.kt    增量存储（patch + 锚点）
│  ├─ sync/PayloadDiff.kt     版本历史的字段级 diff
│  ├─ net/OcApi.kt            OkHttp，8 个接口，不引 Retrofit
│  ├─ auth/                   AuthProvider / HttpAuthProvider / TokenStore
│  ├─ AvatarStore.kt          头像存沙箱
│  └─ QuizBank.kt             46 题内置题库 + 抽题
├─ notify/Reminder.kt         提醒通知（AlarmManager.setAndAllowWhileIdle）
└─ ui/
   ├─ VaultApp.kt             底栏 + NavHost + 后台任务提示
   ├─ VaultViewModel.kt       五屏共用一个 VM（含 AI 状态机）
   ├─ text/Words.kt           StylePref / LocalLiterary / tr()
   ├─ text/LiteraryMap.kt     白话 key → 雅言 key（脚本生成，别手改）
   ├─ components/             DesignSystem / OcAvatar / DiffView
   ├─ theme/                  Theme / Monet（随图取色）/ AppBackgroundHost
   ├─ appearance/             背景图裁剪、EXIF、裁剪数学（有单测）
   ├─ project/ profile/ world/ relation/ quiz/ settings/
   └─（11 个 Screen，全部 Composable）
```

---

## 构建与发版

### 证书

`release` 构建读根目录的 `keystore.properties`（`*.jks` / `*.keystore` /
`keystore.properties` 都在 `.gitignore` 里）。文件不存在时退回 debug 证书，方便做性能
对照；文件存在就必须用正式证书。

**换证书等于换 App**：Android 不认签名不同的覆盖安装，已装用户必须卸载重装，
Room 里的数据会跟着没。

### R8

`release` 默认开 R8 + 资源裁剪，APK 从 20.8 MB 压到 2.4 MB。这不是「发布前才做的事」：
debug 下 Compose 无内联、无裁剪、每个 Composable 都是独立对象，同一份代码的滚动性能
能差两三倍。不装 release 就永远分不清「卡」是代码问题还是构建类型问题。


### 分支与发版

```
dev  ────●────●────●────●─┐        push 即构建（build-dev.yml）
                           │
main ──────────────────────●───●   合并后才动；打 tag 即发版（build-release.yml）
                           v0.2.0
```

- **默认分支是 `main`，日常开发在 `dev`**。开始干活先 `git checkout dev`；push 一次就触发
  `.github/workflows/build-dev.yml`：
  i18n 校验 → 单元测试 → `assembleRelease` → 上传 APK 与 build 报告。dev 包的
  `versionName` 是**当次提交的短哈希**（或上一个 tag 之后又提交 N 次时的
  `0.5.1-alpha.N`），不会和 tag 出来的包混淆。
- **`main` 只收合并**。dev 验证通过后合并进来，打 `v1.0.0` 这样的 tag，
  `.github/workflows/build-release.yml` 会用正式证书签名、校验签名与 versionCode、
  按 `cliff.toml` 用 **git-cliff** 生成更新说明（只逐条列 `feat` / `fix` / `perf`，
  CI / 文档 / 构建类折叠成一行计数）、创建 GitHub Release，并附上 APK 与 R8 的 `mapping.txt`。
  注意调用方式是 `git-cliff --current`，不是位置参数 `HEAD` —— 后者会被当作 range 解析而失败，
  而失败时脚本会静默退回 `git log`，页面上就变成「全部提交逐条列出」。
- tag 里带 `alpha` / `beta` / `rc` 的自动标为 prerelease。

证书通过仓库 secrets 注入（`KEYSTORE_BASE64` / `KEYSTORE_PASSWORD` / `KEY_ALIAS` /
`KEY_PASSWORD`）。secrets 缺失时 **dev 构建回退 debug 证书，release 构建直接失败** ——
宁可不出包，也不用错证书发一个未来装不上的版本。

版本号不用手改，构建时从 git 读；CI 只在需要时用 `-P` 覆盖（tag 包就是用 tag 名出包的）：

```bash
./gradlew :app:assembleRelease -PversionName=0.3.0-alpha.1
```

---

## 已知限制

- **没有导出 / 导入**。卸载即丢库；换签名必须卸载重装，数据一并清空。这是最该补的一块
- `allowBackup="true"`，而 token 在 `EncryptedSharedPreferences`：备份恢复到新设备后
  Keystore 主密钥对不上，登录态会失效
- `androidx.security:security-crypto` 仍是 `1.1.0-alpha06`（1.1.0 稳定版一直没发）
- 时间轴还没有「跳到任意年份、看全员状态」的浏览页（`TimelineMath.overridesAt()` 已支持，缺界面）
- 一天多次提醒、久未更新提醒未做；两栏布局（列表 + 详情）未做
- Android 10 以下导出关系图 PNG 会失败：走 MediaStore 的 `RELATIVE_PATH` 不需要权限，
  但 10 以下要 `WRITE_EXTERNAL_STORAGE`，有意不为两代老系统多要一个权限
- 每日提醒用非精确闹钟（`setAndAllowWhileIdle`），Doze 下最多每 9 分钟放行一次，
  提醒时间会漂移几分钟到十几分钟
- `VaultViewModel` 的提示已经改成「发 `@StringRes` + 实参的事件、UI 层解析」，但还有几处
  `buildString` 拼出来的文案走 `emitHint(String)` 的 raw 通道；`_authError` / `_aiNote`
  两条 String 流也还没事件化
- 本地模式与云端的边界还在收：目前登录只影响同步与 AI，不影响本地读写

---

## 致谢

- **[MAA-Meow](https://github.com/aliothmoon/MAA-Meow)** —— 界面的排版骨架（分区标题 /
  分组卡片 / 缩进分隔线）、暖纸配色方向、背景图层与玻璃卡片的实现思路，以及「AI 调用
  后台化」的交互范式，都参考了它。这个项目的视觉与手感有相当一部分是从那里学来的。
- **[Material Color Utilities](https://github.com/material-foundation/material-color-utilities)**
  —— `ui/theme/Monet.kt` 的随图取色直接用的这套算法（`SchemeTonalSpot` +
  `MaterialDynamicColors`）。
- Compose / Room / OkHttp / kotlinx.serialization —— 各自解决了一块基础问题。

---

## 许可

[MIT](LICENSE) © 2026 WhiteMoon319

用、改、商用都行，保留版权声明即可。如果这东西帮你写完了某个角色，回来说一声。
