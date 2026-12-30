# 开发与构建

面向改代码的人。只想用这个 App 的话看 [README](../README.md)；
想理解数据模型和设计取舍看 [DESIGN.md](DESIGN.md)。

---

## 快速开始

使用 JDK 21（与 CI 一致），安装 Android SDK Platform 37 和 Build Tools 36.0.0。在 Android Studio 中打开仓库，或配置本机 SDK 路径后从仓库根目录运行以下命令。Windows PowerShell 请把 `./gradlew` 换成 `.\gradlew.bat`。

```bash
git clone -b dev https://github.com/WhiteMoon319/ocvault.git
cd ocvault
./gradlew :app:assembleDebug
./gradlew :app:installDebug
```

安装任务需要已授权的设备或模拟器。Debug 的应用 ID 为 `com.whitemoon319.ocvault.dbg`，独立于正式包 `com.whitemoon319.ocvault`。首次打开可直接离线建档。

| 任务 | 用途 |
| --- | --- |
| `:app:verifyI18n` | 校验文案，已接入 `preBuild` |
| `:app:testDebugUnitTest` | 运行本地单元测试，报告在 `app/build/reports/tests/testDebugUnitTest/index.html` |
| `:app:lintDebug` | 检查 Android 静态问题，报告在 `app/build/reports/lint-results-debug.html` |
| `:app:assembleDebug` | 生成 `app/build/outputs/apk/debug/app-debug.apk` |
| `:app:assembleRelease` | 生成 `app/build/outputs/apk/release/app-release.apk`，签名规则见下文 |

项目使用仓库内的 Gradle Wrapper。编译目标为 SDK 37，运行行为目标为 SDK 36，最低支持 SDK 26。版本和依赖约束见[应用构建脚本](../app/build.gradle.kts)与[根构建脚本](../build.gradle.kts)。

## 目录导航

下表路径相对于 [Kotlin 源码目录](../app/src/main/java/com/whitemoon319/ocvault)。测试在 [app/src/test](../app/src/test)，数据库结构快照在 [app/schemas](../app/schemas)。

| 修改目标 | 从这里开始 |
| --- | --- |
| 应用启动、导航、企划切换 | `OcApp.kt`、`MainActivity.kt`、`ui/VaultApp.kt`、`ui/VaultViewModel.kt` |
| 角色、世界、关系 | `ui/profile/`、`ui/world/`、`ui/relation/`。角色编辑的顶栏与时刻选择分别在 `OcEditorBar.kt` 和 `OcMomentSelector.kt` |
| 文章与离页保存 | `ui/article/ArticleEditScreen.kt`、`BodyHistory.kt`、`ArticleAiDialog.kt`、`ArticleInfoDialog.kt`、`ArticleCharacterDialogs.kt`，共用保存逻辑见 `ui/SaveOnExit.kt` |
| 时间轴 | `data/model/Timeline.kt` 保存事件和纪元定义，`TimelineMath.kt` 计算时刻与覆盖。页面在 `ui/timeline/TimelineScreen.kt`，事件卡、纪元编辑和日期显示分见 `EventCard.kt`、`EraDialog.kt`、`StampText.kt`。`ui/TimelineEditor.kt` 串行读写 |
| 设置 | `ui/settings/SettingsScreen.kt` 持有弹窗和文件选择器状态。账号与登录见 `AccountSettings.kt`，配色入口与设计选择见 `AppearanceSettings.kt` |
| 关系图与写作模型 | `data/model/RelationGraphViews.kt` 定义关系图视图，`ui/RelationGraphEditor.kt` 处理布局、选择与旧视图迁移。文章和日字数见 `data/model/WritingModels.kt` |
| AI 与题库 | `ui/AiController.kt` 管理任务，`data/ai/` 处理模型配置、提示词和调用，`data/QuizBank.kt` 提供本地题目 |
| 角色切片与全资料检查 | `data/roleplay/` 负责只读聚合、时刻解析、认知和挑刺分批，`ui/roleplay/` 负责页面和检查任务。详见[维护说明](CHARACTER.md) |
| 持久化 | `data/repo/VaultRepo.kt` 保留读写入口。`VaultReader.kt` 统一解码和报告坏行，`VaultSearch.kt` 负责搜索，`TrashListing.kt` 组装回收站列表。另见 `data/db/`、`VersionHistory.kt`、`ArticleOrder.kt` |
| 同步与冲突 | `ui/SyncController.kt` → `data/sync/SyncEngine.kt` → `data/repo/SyncStore.kt`。冲突双方复核、合并与保留两份见 `data/repo/ConflictStore.kt`。传输实现见 `data/sync/SyncBackend.kt` 和 `data/webdav/` |
| 图片、崩溃记录、提醒 | `data/PhotoDecoder.kt`、`AvatarStore.kt`、`GalleryStore.kt`、`CrashReporter.kt`、`notify/Reminder.kt` |
| 双主题与文案 | `ui/design/`、`ui/theme/`、`ui/text/LiteraryMap.kt`，详见[界面规范](UI.md) |

## 文案与语言

1. 在 `app/src/main/res/values/strings.xml` 与 `values-en/strings.xml` 添加同名资源，保持格式化参数一致。
2. 需要区分文风时补上 `X_lit`，在 `ui/text/Literary*Terms.kt` 的对应功能表内添加 `put(R.string.X, R.string.X_lit)`。新增分表时，在 `LiteraryMap.kt` 调用一次对应的 `register…Terms()`。没有独立雅言文案时，`tr()` 回退到基础文案。
3. 在组合阶段使用 `tr(R.string.X)`。点击回调或协程需要文字时，先在组合阶段取值，或传递资源 ID 给界面解析。
4. 预设字段名、内置题目、关系类型等会写入档案。改动前检查已有数据的匹配与同步逻辑。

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

### 检查文风切换

`check_style_dup.py` 列出白话和雅言内容相同的资源。单位、格式串和题记可以相同；重点检查导航、页面标题和操作标签是否误用了同一组措辞。脚本只做静态检查，提交前还应运行 Gradle 校验和对应模块的测试。

## 证书

`release` 构建读根目录的 `keystore.properties`（`*.jks` / `*.keystore` /
`keystore.properties` 都在 `.gitignore` 里）。文件不存在时退回 debug 证书，方便做性能
对照；文件存在就必须用正式证书。

**签名不一致时请保留旧安装**。先检查签名和安装包来源。卸载会清空本地数据库，调试时优先用独立的 Debug 包。

证书通过仓库 secrets 注入（`KEYSTORE_BASE64` / `KEYSTORE_PASSWORD` / `KEY_ALIAS` /
`KEY_PASSWORD`）。secrets 缺失时 **dev 构建回退 debug 证书，release 构建直接失败** ——
宁可不出包，也不用错证书发一个未来装不上的版本。

---

## R8

`release` 默认开 R8 + 资源裁剪。测试滚动性能和混淆相关问题时使用 Release 包，并保留对应的 mapping 文件。

---

## 分支与发版

| 来源 | 版本与产物 |
| --- | --- |
| [dev 工作流](../.github/workflows/build-dev.yml) | 推送到 `dev` 后执行资源校验、单测和 Release 构建。通常传入 `3.0.0-dev.<run_number>`，下载产物名为 `dev-apk-<run_number>`。若 `dev` 推送的最后一条提交信息含 `[beta.1]`，则要求签名证书并生成 `3.0.0-beta.1` 候选包，再在一次性模拟器检查签名、跨版和逐版安装启动。不会创建公开标签。 |
| [发布工作流](../.github/workflows/build-release.yml) | 准备发布时合并到 `main` 并打 `v*` 标签。工作流也支持手动指定标签。正式 APK 命名为 `chisu-<版本>.apk`，发布说明优先采用该标签下的手写稿。 |
| 本地 Gradle | 默认从 Git 历史推导版本。可用 `-PversionCode=N -PversionName=X` 覆盖，适合无 Git 历史的构建环境。 |

开发版 CI 和本地 `assembleRelease` 使用正式应用 ID。安装到已有正式版的设备前核对签名、版本和数据备份。不要用开发版的显示版本号推断它基于哪个正式版，排查时请记录提交号与工作流运行号。

### 多线验收

`dev` 推送的最后一条提交信息含 `[device-check]` 时运行[双模拟器检查](../.github/workflows/device-check.yml)。使用两个独立 API 35 实例和合成企划，分别离线编辑同一主控。脚本只中转测试包生成的文件，核对字节后，双方重新打开 Room、拒绝损坏记录、试读 ZIP、比较冲突与最终主控。它不访问正式账号。随后按 `data` 和 `ui` 两个包运行 Android 仪器套件。手机上复验请使用专用测试安装，避免覆盖已有调试资料。

[升级检查](../tools/check-upgrades.sh) 仅在 GitHub 托管的临时模拟器运行。校验历史 APK 摘要和证书，检查安装后 UID 与启动状态。安装流程不含用户资料，真实企划的迁移需另行核对。本轮包含从公开 Alpha.4 直接升级到 Beta.1 候选版。候选包与正式版应用 ID 相同，先备份再试装。

Alpha.4 将 Room 结构从 5 升到 6，只给冲突表增加远端删除时间。旧冲突以 0 标记时间未知。升级 ZIP 继续使用原列顺序，未解决的冲突不允许直接导入。主库与会盟试写库都注册这次迁移。

### 正式版发布前

1. 从上一正式版开始核对本轮变化。在 [CHANGELOG.md](../CHANGELOG.md) 保留各预发布版本的记录，单独汇总正式版的升级要点。发布时把「待发布」改为对应标签链接和北京时间日期，同步更新 README 中的当前版本、下载入口和安装包名。
2. 将面向使用者的说明保存为 `docs/releases/<完整标签>.md`，例如 [v2.0.0.md](releases/v2.0.0.md)。在打标签前提交该文件。正文会直接显示在 GitHub Release 页面，链接请用绝对地址。
3. 确认候选版之后的改动、构建结果、签名及版本号。发布后核对正文、预发布标记、APK 和对应的 mapping 压缩包。

工作流只读取当前标签对应的非空稿件。缺少稿件或只有空白时，按 [cliff.toml](../cliff.toml) 自动生成相邻标签间的更新说明，失败再回退到 Git 日志。正式版紧跟 RC 时，这个区间通常只包含最后几处调整，应提前写好整个版本的说明。

### 正式更新清单与镜像

仅完整的 `v主.次.补丁` 标签生成 `update.json`。发布时 [release_manifest.py](../tools/release_manifest.py) 用 SDK 的 `apksigner verify --print-certs` 和 `aapt2 dump badging` 检查包名、唯一正式签名、调试标记、版本名与版本码。正式证书固定为 v2.8.0 成品的 SHA-256。若计划轮换签名，先评估已安装版本的升级路径和 Android 签名谱系，再同步修改客户端、清单工具和镜像。不要临时改用调试证书。

清单随同一个 GitHub Release 公开，包含 `schema=1`、`channel=stable`、`packageName`、`versionName`、`versionCode`、`certificate`、`sha256`、字节数 `size` 和原始说明 `notes`。APK 上限 128 MiB，说明最多 32000 字节，整个清单最多 65536 字节。历史标签缺少生成工具时不进入新分发渠道，预发布和 dev 不生成正式清单。已公开的附件不会自动删除重发。

发布后工作流访问 `GET /oc/updates/latest?published=<版本码>`，镜像从固定仓库取回公开资产。工作流要对照完整清单才能报告镜像成功。如果镜像落后，先核对 GitHub 发布状态、资产摘要、服务端出站网络与缓存目录。修复后可重复访问这个地址并对照 `update.json`，无需重发 APK。客户端在镜像不可用时检查 GitHub Releases，下载备用源固定到原标签与摘要。校验不通过时停止。开发调试包和正式版的包名不同，调试包没有覆盖正式版的入口。

## 版本规则

`versionCode` 默认来自 `git rev-list --count HEAD`。浅克隆、历史改写或不同分支可能改变计数。发布前与上一版成品比较，确保可升级。

本地 `versionName` 由 Git 标签推导。例如 `v1.0.0` 对应 `1.0.0`，之后再提交 12 次对应 `1.0.1-alpha.12`。没有可用标签时使用短提交号，没有 Git 信息时回退到 `0.0.0-dev`。

正式版本按 SemVer 选择。修复和文案调整递增 patch，兼容的新功能递增 minor，不兼容的数据或协议改动递增 major。修改数据库时同时提交 Room 迁移和 schema 快照。

## 服务边界

OCService 的接口定义见 `data/net/OcApi.kt`。新增记录类型时需同步核对服务端允许的 kind、WebDAV 读写、旧客户端兼容性与冲突恢复。自定义模型请求走 `data/ai/`，可以独立于同步服务配置。
