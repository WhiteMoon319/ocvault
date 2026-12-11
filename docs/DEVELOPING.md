# 开发与构建

面向改代码的人。只想用这个 App 的话看 [README](../README.md)；
想理解数据模型和设计取舍看 [DESIGN.md](DESIGN.md)。

---

## 快速开始

```bash
git clone https://github.com/WhiteMoon319/ocvault.git
cd ocvault
./gradlew :app:assembleDebug        # 本地调试
./gradlew :app:assembleRelease      # 要装到手机上看真实性能
```

- JDK 17+，Gradle 由 wrapper 提供（9.3.1 已入库，不需要另装）
- AGP 9.1.1 / Kotlin 2.4.21（AGP 9 起内置 Kotlin）/ compileSdk 37 / minSdk 26 /
  targetSdk 36 / build-tools 36.0.0
- **`compileSdk` 与 `targetSdk` 故意不相等，别顺手把它们改成一样：**
  `compileSdk 37` 是 miuix-blur 的 AAR 元数据顶上去的（AGP 拒绝更低值），不代表
  已经适配 Android 17；`targetSdk 36` 才是主动选的运行时行为目标。改之前先读
  `app/build.gradle.kts` 里那段注释。
- 用 Android Studio 直接 `Open` 也行，等 Gradle 同步完按运行

不登录就是本地模式：所有数据在 `ocvault.db`，不联网、不需要账号。

**装 release 再谈性能**。debug 下 Compose 无内联、无裁剪、每个 Composable 都是独立对象，
同一份代码的滚动性能能差两三倍。不装 release 就永远分不清「卡」是代码问题还是构建类型问题。

---

## 目录

```
app/src/main/java/com/whitemoon319/ocvault/
├─ OcApp.kt                   手写依赖注入（db / repo / auth / api 单例）
├─ MainActivity.kt            背景图层 + imePadding + 文风下发（CompositionLocal）
├─ data/
│  ├─ model/Domain.kt         Oc / OcField / Relation / WorldEntry / Article / Question / AnswerLog / Project
│  ├─ db/Entities.kt          oc_item / oc_conflict / oc_sync_state
│  ├─ db/Daos.kt              DAO 只做查询；墓碑与 rev 的算法不在这里
│  ├─ db/AppDb.kt             version = 2，MIGRATION_1_2
│  ├─ repo/VaultRepo.kt       唯一写入口：所有写标 dirty，所有删打墓碑
│  ├─ sync/SyncEngine.kt      pull / push / 冲突判定
│  ├─ sync/PayloadDelta.kt    增量存储（patch + 锚点）
│  ├─ sync/PayloadDiff.kt     版本历史的字段级 diff
│  ├─ net/OcApi.kt            OkHttp，不引 Retrofit
│  ├─ auth/                   AuthProvider / HttpAuthProvider / TokenStore
│  ├─ AvatarStore.kt          头像存沙箱
│  └─ QuizBank.kt             46 题内置题库 + 抽题
├─ notify/Reminder.kt         提醒通知（AlarmManager.setAndAllowWhileIdle）
└─ ui/
   ├─ VaultApp.kt             底栏 + NavHost + 后台任务提示
   ├─ VaultViewModel.kt       六屏共用一个 VM（含 AI 状态机）
   ├─ text/Words.kt           StylePref / LocalLiterary / tr()
   ├─ text/LiteraryMap.kt     白话 key → 雅言 key（脚本生成，别手改）
   ├─ design/                 设计语言分叉层：27 个同名适配组件（见 UI.md）
   ├─ components/             DesignSystem / OcAvatar / DiffView
   ├─ theme/                  Theme / Monet（随图取色）/ AppBackgroundHost
   ├─ appearance/             背景图裁剪、EXIF、裁剪数学（有单测）
   ├─ project/ profile/ world/ relation/ timeline/ articles/ quiz/ settings/
   └─（14 个包，Screen 全是 Composable）
```

---

## 文案：两种语言 × 两种文风

资源目录能表达「语言 / 地区 / 脚本」，表达不了「同一种语言里的两种文风」。所以文风和
Locale 正交：

```
系统语言  → 中文 / 英文     （values/ 与 values-en/，864 条 key 一一对应）
文风开关  → 雅言 / 白话     （每个 key 两条：X 与 X_lit，共 430 组）
```

- 界面一律 `tr(R.string.X)`，不直接用 `stringResource` —— 它按 `LocalLiterary` 择一，
  缺 `_lit` 时静默退回白话（宁可某句显得平一点，也不要空白或崩溃）
- `LiteraryMap` 是脚本生成的静态 `Map<Int, Int>`，刻意不用反射：反射漏一个 key
  只会静默退回白话，永远发现不了
- `res/xml/locales_config.xml` 让 Android 13+ 能在系统设置里单独给这个 App 选语言
- **不翻译的数据**：预设字段名、关系类型、内置题库、世界类型建议词。它们是数据，
  会写进 payload 参与跨设备比对，跟着界面语言变会让两台设备的档案结构对不上

**`tr()` 是 `@Composable`，不能出现在 `remember { }`、`onClick = { }`、`LaunchedEffect { }`
这类「会被存下来、以后某个时刻再执行」的 lambda 里。** 文案要在组合期先取成局部 `val`。

---

## 提交前的校验

`tools/` 下是一套**只读**校验脚本。改完随手跑一遍，比等 CI 快得多。
它们自己 `chdir` 到仓库根，所以从哪个目录调用都行：

```bash
python3 tools/verify.py
```

| 脚本 | 查什么 |
|---|---|
| `tools/verify.py` | 括号平衡、`tr()` 是否出现在非组合上下文、XML 转义、中英 key 是否一一对应、实参个数 |
| `tools/check_refs.py` | 调用了首字母大写 + UI 后缀的名字（`*Section` / `*Dialog` / `*Screen`…），但定义和 import 都没有 —— 即「符号是否存在」。文本层面的检查抓不到这个 |
| `tools/check_i18n.py` | 两套 strings 的 key 差集、重复 key、占位符一致性、未被引用的 key |
| `tools/check_xml.py` | res 下 XML 语法、非法资源名、`&` `<` 等转义 —— 这几样 aapt 会直接报错 |
| `tools/check_style_dup.py` | `X` 与 `X_lit` 是否写成了同一串字 |

### `check_style_dup.py` 为什么要单独存在

文风开关（雅言 / 白话）是**两张 key 表**，`tr()` 按 `LocalLiterary` 选一张。
如果某个词的白话位和雅言位填了同一串中文，切到白话什么都不会变 ——
**不报错、不缺翻译、lint 查不出来**，界面上看着完全正常，只是开关空转。

`v1.1.1` 之前的五个底栏 Tab 就是这样：白话位写的也是「翰墨寄身 / 心游万仞 /
藻思绮和 / 叩寂求音 / 瞻物思纷」，只有「时间轴」和「文章」做了区分。

脚本会输出二十来条「相同」，**绝大多数是应该相同的**：`tl_year` 就是「年」、
`art_font_small` 就是「小」、`about_quote` 是陆机原文。单位、格式串、题记没有
文风可言。要看的是那种一眼读过去就是雅言的词。

CI 里只跑 Gradle 那套（编译 + 单测 + i18n 检查），这些脚本是本地快速反馈用的。
`tools/` 里只放只读脚本；一次性的 `patch_*` / `split_*` / `add_keys*` 改造脚本
不进仓库 —— 它们绑的是当时的文件与行号，留着只会误导后来的人。

---

## 证书

`release` 构建读根目录的 `keystore.properties`（`*.jks` / `*.keystore` /
`keystore.properties` 都在 `.gitignore` 里）。文件不存在时退回 debug 证书，方便做性能
对照；文件存在就必须用正式证书。

**换证书等于换 App**：Android 不认签名不同的覆盖安装，已装用户必须卸载重装，
Room 里的数据会跟着没。

证书通过仓库 secrets 注入（`KEYSTORE_BASE64` / `KEYSTORE_PASSWORD` / `KEY_ALIAS` /
`KEY_PASSWORD`）。secrets 缺失时 **dev 构建回退 debug 证书，release 构建直接失败** ——
宁可不出包，也不用错证书发一个未来装不上的版本。

---

## R8

`release` 默认开 R8 + 资源裁剪，APK 从 20.8 MB 压到 2.4 MB。

---

## 分支与发版

```
dev  ────●────●────●────●─┐        push 即构建（build-dev.yml）
                           │
main ──────────────────────●───●   合并后才动；打 tag 即发版（build-release.yml）
                           v0.2.0
```

- **默认分支是 `main`，日常开发在 `dev`**。开始干活先 `git checkout dev`。
- push `dev` 触发 `.github/workflows/build-dev.yml`：i18n 校验 → 单元测试 →
  `assembleRelease` → 上传 APK 与 build 报告。dev 包的 `versionName` 是**当次提交的短哈希**
  （或上一个 tag 之后又提交 N 次时的 `1.0.1-alpha.N`），不会和 tag 出来的包混淆。
- **`main` 只收合并**。dev 验证通过后合并进来，打 tag，
  `.github/workflows/build-release.yml` 会用正式证书签名、校验签名与 versionCode、
  按 `cliff.toml` 用 **git-cliff** 生成更新说明（只逐条列 `feat` / `fix` / `perf`，
  CI / 文档 / 构建类折叠成一行计数）、创建 GitHub Release，并附上 APK 与 R8 的 `mapping.txt`。

  ⚠️ 用 `git-cliff --current`，不是位置参数 `HEAD` —— 后者会被当作 range 解析而失败，
  而失败时脚本会静默退回 `git log`，页面上就变成「全部提交逐条列出」。

- tag 里带 `alpha` / `beta` / `rc` 的自动标为 prerelease。

**踩过的坑**：打完 tag 后仓库会停在 `main` 上。下一次在 `dev` 上开发前先
`git checkout dev`，否则提交会直接落进 `main`（已发生过两次）。

---

## 版本号是算出来的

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
不会出现「大家都是 1.0.0」。打包成 zip 分发时用 `-PversionCode=N -PversionName=X` 覆盖。

**版本号约定（从 `v1.0.0` 起）**：严格 SemVer，`1.x` 阶段不再发 `alpha` / `beta`。

| 改了什么 | 发什么 |
|---|---|
| 修 bug、调文案、改样式 | `1.0.n` —— 只动 patch 位 |
| 加功能 | `1.n.0` —— 进新的 minor |
| 数据结构或同步协议不兼容 | `2.0.0` —— 进 major |

`v1.0.0` 是个分界：**数据结构与同步协议从这版起视为稳定**。之后再动，要么是加新字段
（向后兼容，进 minor），要么就是旧包读不了新数据（进 major）。这条线决定的是
「一个装着旧版本的设备还能不能和服务器说话」。

历史上的 `v0.3.0-alpha.1` / `v0.4.0-beta.1` / `v0.4.0-beta.2` 是**里程碑标签**，不按
SemVer；`v0.5.0` 是第一个不标 alpha/beta 的正式发布。

CI 只在需要时用 `-P` 覆盖（tag 包就是用 tag 名出包的）：

```bash
./gradlew :app:assembleRelease -PversionName=1.1.0
```

---

## 后端

`OCService` 是独立仓库（`WhiteMoon319/oc-service`），部署在 `creat.whitemoon319.top`。
客户端只通过 `data/net/OcApi.kt` 跟它说话。

改后端时注意一件事：**服务端 `KIND_ALLOWED` 白名单漏一个 kind，就是一整批 push 400**
（服务端一次事务处理整批，一条不合法全批回滚）。加新 kind 必须两边同时改。
