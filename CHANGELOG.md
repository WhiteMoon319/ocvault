# 更新日志

尺素寸心（原 OC 档案库）· Android 客户端（`com.whitemoon319.ocvault`）。

## 怎么读这份日志

- `versionName` 给人看，`versionCode` 给系统判断新旧。这里的 `versionCode` **等于 git 提交数**
  （`git rev-list --count HEAD`），单调递增、不会撒谎：「第 53 个构建」就是第 53 次提交。
- 仓库没打 tag，版本区间以 `versionName` 被修改的那次提交为界。
- **本文所有 `versionCode` 都是用 `git rev-list --count <sha>` 实测的**，不是估的。
- 构建环境：AGP 9.1.1 / Gradle 9.3.1（wrapper 已入库）/ Kotlin 2.4.21 / JDK 17+ /
  build-tools 36.0.0 / compileSdk 34 / minSdk 26 / targetSdk 34。

---

## 0.2.0-alpha.1 — 2026-12-07

`versionCode` **53**（`f0d646e` 改 versionName 时的提交数），当前 HEAD 为 **56**。

区间：`c7eb077..HEAD`，**20 次提交**。这里把范围从「上一次真正发出的包」（第 36 个构建）
算起 —— 因为 `0.1.0-alpha.1` 这个标签一直沿用到第 52 个构建才改，
中间那些包虽然对外都叫 0.1.0-alpha.1，内容已经差很多。**报 bug 请以 `versionCode` 为准。**

### 新增

- **雅言 / 白话双文案** —— 同一句话两种写法，`tr()` 按开关选 key（`X` / `X_lit`）。
  文风属于「同一种语言里的两种语体」，资源目录的 `values-zh-rCN` 表达不了（中文设备会
  永远命中它，另一种文风就再也切不回来），所以不交给 Locale，交给一个开关。
  缺 `_lit` 时自动退回白话，不会白屏。
- **英文语言包** —— `values-en/strings.xml`（与中文 key 集完全相等）+ `res/xml/locales_config.xml`，
  Android 13+ 可以在系统设置里单独给这个 App 选语言。
- **改名** —— 应用名 `尺素寸心`，五个 Tab 改为 瞻物思纷 / 翰墨寄身 / 心游万仞 / 藻思绮和 / 叩寂求音；
  设置「关于」页加落款「函绵邈于尺素，吐滂沛乎寸心 —— 陆机《文赋》」。
- **世界条目可以改归属** —— 建完才发现挂错了上级，不用删了重建。候选项里剔掉自己与
  自己的所有后代，否则一次误选就能把整棵子树从根上摘掉（列表里消失、数据还在库里）。
- **字段可上下移动**（「⋮」菜单，不做拖拽：宽度算过，放两个箭头会让值栏只剩不到 190dp）。
- **删字段要二次确认**（确认框用 `remember(field.id)`，否则 LazyColumn 复用槽会挂错行）。
- **拆字段时同名项可勾选** —— 直接填进已有的那一格，不产生重复字段。
- **关系类型改多选** —— 一段关系可以是「宿敌 + 守护」，只留一个词会丢掉另外两个维度。
- **AI 调用改后台执行** —— 出结果再提示，不再卡住当前屏幕。

### 变更

- 编辑页 / 每日一问 / 世界 / 关系图共 **133 条文案**全部迁进 `strings.xml`
  （两个资源文件各 +266 行，合计 **+828 / −151**），为双语和文风让路。
- 设置页版本号改为**构建注入**（`BuildConfig`），不再手写。
  上一版这里写死「0.3.0（M2 · 账号）」，而 `build.gradle.kts` 里早已是 0.1.0-alpha.1 —— 界面骗人。
- `release` 改用**正式 keystore**（`keystore.properties` 驱动；文件缺失时回退 debug 签名）。
  换证书等于换 App，已装用户必须卸载重装，Room 里的数据会跟着没。
- README 重写（原文还停在「M1：本地可用版 · 不联网」），并新增本 CHANGELOG。
- `versionName` 0.1.0-alpha.1 → **0.2.0-alpha.1**。

### 修复

- **删除又复活** —— 四处会同时改写同一条记录，四层一起堵：
  ① UI/VM 的 `deletedIds` 登记表 + `saveGuarded`；② 仓库在**事务内**二次检查墓碑；
  ③ 同步层「本地墓碑优先」，服务端回一条活的也不覆盖；④ 服务端墓碑不再自增 `rev`。
  缺任何一层都会复现。
- **墓碑不再自增 `rev`** —— 原先写 `rev = rev + 1`，客户端持有的「最后知道的服务端 rev」
  永远对不上，于是**每次删除都必然判冲突**，而冲突里选「留服务端」就等于手动复活。
- **输入法弹起时盖住输入框** —— `enableEdgeToEdge()` 之后窗口不再因键盘缩小，
  在 `MainActivity` 根节点统一 `imePadding()`，三处对话框补 `decorFitsSystemWindows = false`。
- **`tr()` 不能写在 `remember` / `onClick` 里** —— 它是 `@Composable`，写进
  「会被存下来、以后某个时刻再执行」的 lambda 就是硬编译错误。分两批清理：
  `ProfileScreen` 的企划名索引、`OcEditScreen` 的「新字段」、`WorldScreen` 的「新世界」。
- **`VaultRepo` 的 import 两次丢失** —— `List<VaultRepo.VersionInfo>` 连累类型推断失败。

---

## 0.1.0-alpha.1 — 2026-12-06

`versionCode` **36**（`c7eb077`）。区间 `8cf1e94..c7eb077`，**34 次提交**。

M1、M2、M3 三个阶段全部落在这一段里 —— 这个标签一直沿用到第 52 个构建才改。

### M1 · 本地可用版

- 档案（OC）增删改查、**18 个预设字段** + 任意自定义字段、角色定位、主题色、头像。
  （预设字段 M1 时是 17 个，后来补了「禁止 OOC 提醒」。）
- 世界条目：M1 时是固定 6 类（世界 / 地区 / 组织 / 事件 / 物品 / 规则），
  `e071ca2` 之后改成**树形** —— 层级和类型都由用户自己定，19 个常用词只是输入建议。
- 关系：双向看法（他怎么看对方 / 对方怎么看他）+ 强度 + 力导向关系图。
- 每日一问：内置 46 题 + 自建题库；回看按日期分组；连续天数（同题 7 天内不重复）。
- 自动保存（500ms 防抖 + 离开时兜底）、深色模式。
- 数据层：所有业务对象存一张 `oc_item` 宽表，`payload` 是领域对象 JSON ——
  同步粒度和远端存储同构，同步层不用做字段翻译。
- 删除一律打墓碑（`deleted=1`），物理删除只留给「清空本地库」。
- **不写 `fallbackToDestructiveMigration`** —— 那行的语义是「结构一变就删库重建」，
  在这里等于用户的档案随时可能全丢。宁可启动崩，被迫写 Migration。

### M2 · 云端与 AI

- **登录**：`POST /oc/auth/login`，token 存 `EncryptedSharedPreferences`（Tink + Keystore），
  401 拦截回登录页。`user.id` 是数字不是字符串，用自定义 `FlexibleString` 序列化器兼容。
- **AI 出题**：`/oc/ai/quiz`，把档案压成 `字段名 → 值` 的 digest 送上去；
  空档案直接拦掉不发请求（服务端对 `{}` 只会回空数组，照样计 token）；
  重名角色自动加序号，避免 digest key 撞车。`anchor`（档案依据）是服务端的硬卡点，
  编不出依据的题会被丢弃并回传 `dropped`。
- **AI 结构化回填**：贴一段小传，拆成带 `confidence` 的字段建议 —— 只给建议，勾选后才写进档案。
- **AI 挑刺**：`/oc/ai/lint`，指出矛盾并给出依据；无依据的条目标注可信度低。
- **每日提醒**：`AlarmManager.setAndAllowWhileIdle`（不是 `setExact*`，因此不需要
  `SCHEDULE_EXACT_ALARM` 权限）；`BOOT_COMPLETED` / `MY_PACKAGE_REPLACED` 补排闹钟。

### M3 · 同步

- **同步引擎** —— 扫 `dirty` 推、按 `serverSeq` 拉，401 回登录页，503 保留 token 稍后重试。
  `baseRev` 必须恰好等于服务端当前 `rev`，否则返回 `conflict` 并回传服务端版本 ——
  宁可让人多选一次，不覆盖别人的劳动。
- **冲突处理** —— 冲突屏逐条选「留本地 / 留服务端 / 都留」，diff 用 GitHub unified 视图渲染，
  绝不静默覆盖。
- **版本历史 + 增量存储** —— 每次写入存 patch（`PayloadDelta`），按周期存全量锚点；
  历史面板能看到「这一版动了几处」。DB 到 v2，带 `MIGRATION_1_2`。
- **自动同步**（进入 / 回到前台时触发推拉）、**App 图标**（自适应前景 + 背景色）。

### UI 改版

- 主题重做：暖纸配色、主色换松烟绿（去掉四类默认紫）、关水波纹（自己实现
  `IndicationNodeFactory`）、`surfaceTint` 归自身、统一圆角与字号梯度。
- 列表去卡片化：分区标题 + 缩进分隔线 + 行式排列。
- 加入**企划层级**（一个企划下可有多个世界、任意个角色），设置页从企划页拆出。
- 关系图重做：双指缩放、方向箭头、关系类型标签、角色头像（有图显示图，没图退回首字 + 主题色）。
- 关系图绘制与列表测量的一轮性能打磨（float 坐标、复用箭头 `Path`、去掉多余 `weight`）。

### 构建与工具链

- AGP **9.1.1**、Gradle **9.3.1**（wrapper 补齐）、Kotlin 2.4.21（AGP 9 起内置 Kotlin，
  不再需要 `kotlin-android` 插件）、KSP 2.3.15、Room 2.8.5（2.6 的 processor 在 KSP2 下跑不了）。
- 开启 **R8 + 资源裁剪**：debug 下 Compose 没有内联和裁剪，同一份代码在 debug / release
  上的滚动性能能差两三倍，所以 release 构建是日常实验组，不是「发布前才做的事」。
- Compose BOM 抬到 **2024.09.00**（foundation 1.7 才有 `IndicationNodeFactory`）。
- Room 导出的 `app/schemas/*.json` 入库 —— 写 Migration 的唯一依据。

---

## 已知限制

- **没有导出 / 导入**。卸载即丢库；换签名必须卸载重装，数据一并清空。
- `allowBackup="true"`，而 token 存在 `EncryptedSharedPreferences`：备份恢复到新设备后
  Keystore 里的主密钥对不上，登录态会失效。
- `androidx.security:security-crypto` 仍是 `1.1.0-alpha06`（1.1.0 稳定版一直没发）。
- 关系图只能缩放平移，节点不可拖拽；布局是固定 240 次迭代。
- 每日提醒用非精确闹钟，Doze 下最多每 9 分钟才放行一次，提醒时间会漂移几分钟到十几分钟。
- 后台任务完成提示走 Toast，退到桌面时部分 ROM 会压掉；要可靠得改发通知。
- `VaultViewModel` 里还有 34 条中文（Toast 与错误提示）。它们该走「VM 发 `@StringRes` +
  实参的事件、UI 层解析」的路子，而不是照搬 `tr()` —— VM 里没有 Composition。
  其中 `"名字"` / `"定位"` 两条**不能翻**：它们参与拆字段时的同名比对。
- **M3 三项还差真机验收**：两台设备真实冲突、digest 无上限、Room v2 migration 首启。

---

## 这份日志的来源

改动项全部来自 `git log` 的提交标题与 diff，`versionCode` 全部用
`git rev-list --count <sha>` 实测。上一版有两处数字错误，已在此更正：

| 处 | 原值 | 实际 |
|---|---|---|
| 0.2.0 的 `versionCode` | 55 | **53**（`f0d646e`） |
| 「自动同步」列在 0.2.0 | 0.2.0 | **0.1.0**（`c7eb077`） |
| 「删除复活」修法描述 | 「三层：仓库写入、DAO 查询、UI 过滤」 | **四层**，且不存在「DAO 查询」那一层 |
| 「文案进 i18n」的规模 | +495 行 | **+828 / −151** |
