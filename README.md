# 尺素寸心 · Android 客户端

> 函绵邈于尺素，吐滂沛乎寸心。
> —— 陆机《文赋》

给原创角色（OC）作者用的档案库。包名 `com.whitemoon319.ocvault`。

**当前状态：M3 已完成，进入发版打磨。** 不登录也能当本地笔记本用（本地模式），
登录后开启多端同步与 AI 三件套。

## 怎么跑

用 Android Studio 直接 `Open` 这个目录（`OCVault/`），等 Gradle 同步完按运行。

```bash
# 命令行（JDK 17+，Gradle 由 wrapper 提供）
./gradlew :app:assembleDebug          # 本地调试
./gradlew :app:assembleRelease        # 要装到手机上看真实性能
```

- AGP 9.1.1 / Gradle 9.3.1 / Kotlin 2.4.21 / compileSdk 34 / minSdk 26 / build-tools 36.0.0
- AGP 9 起 Kotlin 编译内置（built-in Kotlin），不再需要 `org.jetbrains.kotlin.android`
- Room 2.8.5 走 KSP；导出的 schema 在 `app/schemas/`，**必须入版本库**
- `gradle-wrapper.jar` 已入库，clone 下来直接 `./gradlew` 就能跑

### 版本号是算出来的，不是手写的

```kotlin
versionCode = gitCommitCount(rootDir)   // git rev-list --count HEAD
versionName = "0.1.0-alpha.1"
```

`versionCode` 只认提交数——它是给系统判断「谁更新」的；`versionName` 是给人看的。
两者不必有关系。打包成 zip 分发（没有 `.git`）时用 `-PversionCode=N` 手工覆盖。

**凡是和构建参数重复的字面量，早晚会分叉。** 设置页的版本号因此走 `BuildConfig`，
不写死。

### 证书

`release` 构建读根目录的 `keystore.properties`（`*.jks` / `*.keystore` /
`keystore.properties` 都在 `.gitignore` 里）。文件不存在时退回 debug 证书，
方便做性能对照；文件存在就必须用正式证书——**换证书等于换 App**，已装用户
必须卸载重装，Room 里的数据会跟着没。

`release` 默认开 R8。这不是「发布前才做的事」：debug 下 Compose 无内联、无裁剪、
每个 Composable 都是独立对象，同一份代码的滚动性能能差两三倍。不装 release
就永远分不清「卡」是代码问题还是构建类型问题。

## 做了什么

| 能力 | 里程碑 |
|---|---|
| 18 个预设字段 + 任意自定义字段、字段排序 | M1 |
| 世界条目（树形，类型自己写，19 个建议词，**条目可随时改归属**） | M1 |
| 关系（双向看法 + 强度 + 12 种类型可多选 + 力导向图） | M1 |
| 每日一问（内置 46 题 + 自建题库 + 回看 + 连续天数） | M1 |
| 自动保存（500ms 防抖 + 离开兜底） | M1 |
| 深色模式、Edge-to-Edge、键盘避让 | M1 |
| 账号登录（ds-account）、Token 存 EncryptedSharedPreferences | M2 |
| AI 三件套：出题 / 拆字段 / 挑刺，**全部后台跑，出结果再提示** | M2 |
| 多端同步（`serverSeq` 游标 + `rev` 判冲突）、冲突屏、版本历史 | M3 |
| 墓碑删除与「删了又复活」的四层防线 | M3 |
| 中文雅言 / 白话双文风 + 英文语言包 + Android 13 按应用选语言 | 发版打磨 |
| 应用名与五个 Tab 改名（瞻物思纷 / 翰墨寄身 / 心游万仞 / 藻思绮和 / 叩寂求音） | 发版打磨 |

## 数据层为什么长这样

**所有业务对象存在一张 `oc_item` 表**，`payload` 是领域对象的 JSON。同步的粒度是
「整条记录」，服务端收的也是一个 payload；一张宽表让本地写入和远端存储同构，
同步层不用做任何字段翻译。

三个同步字段：

```
rev          服务端版本号，本地新建为 0，推送成功后回填
serverSeq    服务端全局单调序号，pull 的游标
dirty        本地改过还没推上去
```

**删除一律打墓碑**（`deleted=1`），物理删除只留给「清空本地库」。

**没有 `fallbackToDestructiveMigration`。** 那行代码的语义是「结构一变就删库重建」，
在这里等于用户的档案随时可能全丢。宁可启动时崩，被迫写 Migration。

### 删除复活：四处会同时改写同一条记录

问题不在「某个页面漏了」，而在于四条路径共享同一个形状——**读一份状态 → 隔一段
IO → 基于它写回**：

| 层 | 修法 |
|---|---|
| UI/VM | `deletedIds` 登记表 + `saveGuarded(id) { }`，所有 `save*` 过闸；`delete*` 在启动协程**之前**同步登记墓碑 |
| 仓库 | `db.withTransaction { if (get().deleted) false else { upsert(); true } }`，事务内二次检查 |
| 同步 | 「本地墓碑优先」：服务端回一条活的，只推进 `serverSeq`，不覆盖 |
| 服务端 | 墓碑不再自增 `rev` —— 原先每次删除都必然判冲突，选「留服务端」就等于手动复活 |

缺任何一层都会复现。修法不是再加一个 flag，而是把判断移到真正原子的地方。

## 文案：三种语言、两种文风

资源目录能表达「语言 / 地区 / 脚本」，表达不了「同一种语言里的两种文风」。
所以文风和 Locale 正交：

```
系统语言  → 中文 / 英文        （values/ 与 values-en/）
文风开关  → 雅言 / 白话        （每个 key 两条：X 与 X_lit）
```

- 每条文案在 `strings.xml` 里成对出现：`X`（白话）+ `X_lit`（雅言）
- 界面里一律用 `tr(R.string.X)`，不直接用 `stringResource` —— 它按 `LocalLiterary`
  择一，缺 `_lit` 时静默退回白话（**宁可某句显得平一点，也不要空白或崩溃**）
- `LiteraryMap` 是脚本生成的静态 `Map<Int, Int>`，刻意不用反射：反射漏一个 key
  只会静默退回白话，永远发现不了
- `res/xml/locales_config.xml` + `Manifest android:localeConfig` 让 Android 13+
  能按应用选语言
- 英文包里 `_lit` 与正文同值

**刻意不翻译的**：预设字段名、关系类型、内置题库、世界类型建议词——它们是**数据**，
会写进 payload 参与跨设备比对，跟着界面语言变会让两台设备的档案结构对不上。

### 加一条文案的规矩

1. 先加 `X`（白话）与 `X_lit`（雅言）到 `values/strings.xml`，同样两条进 `values-en/`
2. `LiteraryMap.kt` 补一行 `R.string.X to R.string.X_lit`
3. 界面里写 `tr(R.string.X)`；带参数写 `tr(R.string.X, a, b)`，资源里用 `%1$s`、`%2$s`

`tr()` 是 `@Composable`，**不能**出现在 `remember { }`、`onClick = { }`、
`LaunchedEffect { }` 这类「会被存下来、以后某个时刻再执行」的 lambda 里
（`remember` 的 calculation 标了 `@DisallowComposableCalls`）。
`let / run / map / forEach` 这些 inline lambda 可以，它们会被内联进外层。

## 目录

```
app/src/main/java/com/whitemoon319/ocvault/
├─ OcApp.kt                  手写依赖注入（db / repo / auth / api 单例）
├─ MainActivity.kt           imePadding + 文风下发（CompositionLocal）
├─ data/
│  ├─ model/Domain.kt        Oc / OcField / Relation / WorldEntry / Question / AnswerLog
│  ├─ db/Entities.kt         oc_item / oc_conflict / oc_sync_state
│  ├─ db/Daos.kt, AppDb.kt
│  ├─ repo/VaultRepo.kt      唯一写入口：所有写标 dirty，所有删打墓碑
│  ├─ sync/SyncEngine.kt     pull / push / 冲突判定
│  ├─ sync/PayloadDiff.kt    版本历史的字段级 diff
│  ├─ net/OcApi.kt           OkHttp（不引 Retrofit，一共几个接口）
│  ├─ net/SyncDtos.kt
│  ├─ auth/                  AuthProvider / HttpAuthProvider / TokenStore
│  ├─ AvatarStore.kt         头像存沙箱，库里只存路径
│  └─ QuizBank.kt            46 题内置题库 + 抽题（同题 7 天内不重复）
├─ notify/Reminder.kt        通知渠道（提醒 / 后台任务）
└─ ui/
   ├─ VaultApp.kt            底栏 + NavHost + 后台任务提示转 Toast
   ├─ VaultViewModel.kt      五屏共用一个 VM（含 AI 状态机）
   ├─ text/Words.kt          StylePref / LocalLiterary / tr()
   ├─ text/LiteraryMap.kt    白话 key → 雅言 key（脚本生成，别手改）
   ├─ components/            DesignSystem / OcAvatar / DiffView
   ├─ theme/Theme.kt
   ├─ project/               企划（最上层容器）
   ├─ profile/               档案列表 / 编辑 / 版本历史
   ├─ world/                 世界条目（树形）
   ├─ relation/              关系图（手写力导向）+ 编辑
   ├─ quiz/                  每日一问 + 回看
   └─ settings/              设置 / 关于 / 冲突屏
```

## 已知未做 / 待验证

- **`VaultViewModel` 里还有 34 条中文**（Toast 与错误提示）。它们该走「VM 发
  `@StringRes` + 实参的事件、UI 层解析」的路子，而不是照搬 `tr()`——VM 里没有
  Composition。其中 `"名字"` / `"定位"` 两条**不能翻**，它们参与拆字段时的同名比对
- **从未在本仓库的 CI 或任何自动化环境编译过**，编译错误全靠人工构建暴露
- `M3` 三项验收还差真机：两台设备真实冲突、digest 无上限、Room v2 migration 首启
- 关系图只能缩放平移，节点不可拖拽
- 后台任务完成提示走 Toast，退到桌面时部分 ROM 会压掉；要可靠得改发通知

## 下一步

1. 文案收尾（VM 层事件化）
2. M3 真机验收
3. 首个对外 alpha 包
