# 更新日志

OC 档案库 · Android 客户端（`com.whitemoon319.ocvault`）的版本变更记录。

## 怎么读这份日志

- `versionName` 给人看，`versionCode` 给系统判断新旧。这里的 `versionCode` 等于 **git 提交数**
  （`git rev-list --count HEAD`），所以它单调递增、不会撒谎，「第 54 个构建」就是第 54 次提交。
- 仓库没打 tag，版本区间以 `versionName` 被修改的那次提交为界。
- 构建环境：AGP 9.1.1 / Gradle 9.3.1（wrapper 已入库）/ JDK 17+ / build-tools 36.0.0 /
  compileSdk 34 / minSdk 26 / targetSdk 34。

---

## 0.2.0-alpha.1 — 2026-12-07

`versionCode` 55。改动范围：`c7eb077`（0.1.0-alpha.1 发布）之后的全部提交。

### 新增

- **雅言 / 白话双文案** —— 同一句话两种写法，`tr()` 按开关选 key（`X` / `X_lit`）。
  文风属于「同一种语言里的两种语体」，资源目录的 `values-zh-rCN` 表达不了，所以不交给
  Locale，交给一个开关；缺 `_lit` 时自动退回白话，不会白屏。
- **英文语言包** —— `values-en/strings.xml` + `res/xml/locales_config.xml`，系统语言决定中英。
- **世界条目可以改归属** —— 挂在错的世界/企划下，不用删了重建。
- **字段可上下移动**，**删字段有二次确认**。
- **拆字段时同名项可勾选** —— 直接填进已有的那一格，不产生重复字段。
- **关系类型改多选** —— 一段关系可以是「宿敌 + 守护」。
- **AI 调用改后台执行** —— 出结果再提示，不再卡住当前屏幕。
- **自动同步** —— 进入前台 / 回到前台时触发推拉。

### 变更

- 编辑页、每日一问、世界、关系图的文案全部进 `strings.xml`（+495 行），为双语和文风让路。
- 设置页版本号改为构建注入，不再手写。
- README 重写（原文档还停在 M1）。
- `versionName` 0.1.0-alpha.1 → 0.2.0-alpha.1。

### 修复

- **删除又复活** —— 分三层堵死：仓库写入、DAO 查询、UI 过滤各有一处漏网。
- **墓碑不再自增 `rev`** —— 之前每次删除都会把 `rev` 抬一格，另一台设备推上来必判冲突。
- **输入法弹起时盖住输入框**。
- `tr()` 不能写在 `remember` 或 `onClick` 里 —— 它是 `@Composable`，写在非组合上下文会让
  编译直接失败；文案改为组合期取成局部 `val`。
- `VaultRepo` 的 import 两次丢失导致 `UnresolvedReference`（`List<VaultRepo.VersionInfo>`）。

---

## 0.1.0-alpha.1 — 2026-12-06

`versionCode` 36。

### 新增

- **同步引擎** —— 扫 `dirty` 推、按 `serverSeq` 拉，401 回登录页，503 保留 token 稍后重试。
- **冲突处理** —— 冲突屏逐条选「留本地 / 留服务端 / 都留」，diff 用 GitHub unified 视图渲染。
  绝不静默覆盖。
- **版本历史 + 增量存储** —— 每次写入存 patch（`PayloadDelta`），按周期存全量锚点；
  历史面板能看到「这一版动了几处」。DB 到 v2，带 `MIGRATION_1_2`。
- **自动同步**、**App 图标**（自适应前景 + 背景色）。
- **正式签名** —— `keystore.properties` 驱动的 release keystore（RSA 4096 / 10000 天），
  两个文件都在 `.gitignore` 里；缺失时回退 debug 签名，保证 clone 下来也能出包。

---

## 0.1.0 — 2026-12-06

M1～M3 的开发期版本，`versionCode` 1 → 35。

### M1 本地可用版

- 档案（OC）增删改查、17 个预设字段 + 自定义字段、标签、主题色。
- 世界条目 6 类（世界 / 地区 / 组织 / 事件 / 物品 / 规则），可关联角色。
- 关系：双向看法（他怎么看对方 / 对方怎么看他）+ 强度 + 力导向图。
- 每日一问：内置题库 + 自定义题库；回看按日期分组；连续天数。
- 自动保存（500ms 防抖 + 离开时兜底）、深色模式。
- 数据层：所有业务对象存一张 `oc_item` 宽表，`payload` 是领域对象 JSON ——
  同步粒度和远端存储同构，同步层不用做字段翻译。
- 删除一律打墓碑（`deleted=1`），物理删除只给「清空本地库」。
- **不写 `fallbackToDestructiveMigration`** —— 那行代码的语义是「结构一变就删库」，
  在这里等于用户的档案随时可能全丢。宁可启动崩、被迫写 Migration。

### M2 云端与 AI

- **登录**：`POST /oc/auth/login`，token 存 `EncryptedSharedPreferences`（底层 Tink + Keystore），
  401 拦截回登录页。`user.id` 是数字不是字符串，用自定义 `FlexibleString` 序列化器兼容。
- **AI 出题**：`/oc/ai/quiz`，把档案压成 `字段名 → 值` 的 digest 送上去；空档案直接拦掉不发请求
  （服务端对 `{}` 只会回 `questions: []` 并照样计 token）；重名角色自动加序号，避免 digest key 撞车。
- **AI 结构化回填**：贴一段小传，拆成带 `confidence` 的字段建议 —— 只给建议，勾选后才写进档案。
- **AI 挑刺**：`/oc/ai/lint`。
- **每日提醒**：接 `AlarmManager.setAndAllowWhileIdle`（不是 `setExact*`，所以不需要
  `SCHEDULE_EXACT_ALARM` 权限）；`BOOT_COMPLETED` / `MY_PACKAGE_REPLACED` 补排闹钟。

### UI 改版

- 主题重做：暖纸配色、主色换松烟绿（去掉四类默认紫）、关水波纹（自己实现
  `IndicationNodeFactory`）、`surfaceTint` 归自身、统一圆角与字号梯度。
- 列表去卡片化：分区标题 + 缩进分隔线 + 行式排列。
- 加入**企划层级**，世界观改树形；设置页从企划页拆出。
- 关系图重做：双指缩放、方向箭头、关系类型标签、角色头像（有图显示图，没图退回首字 + 主题色）。
- 关系图绘制与列表测量的一轮性能打磨（float 坐标、复用箭头 `Path`、去掉多余 `weight`）。

### 构建与工具链

- AGP 8.5.2 → **9.1.1**，Gradle **9.3.1**（wrapper 补齐），Kotlin 2.4.21（AGP 9 起内置 Kotlin，
  不再需要 `kotlin-android` 插件），KSP 2.3.15，Room 2.6.1 → 2.8.5（2.6 的 processor 在 KSP2 下跑不了）。
- 开启 **R8 + 资源裁剪**：release APK 从 20.8 MB 降到 1.98 MB。
- Compose BOM 2024.06.00 → **2024.09.00**（foundation 1.7 才有 `IndicationNodeFactory`）。
- Room 导出的 `app/schemas/*.json` 入库 —— 写 Migration 的唯一依据。

---

## 已知限制

- **没有导出 / 导入**。卸载即丢库，换签名必须卸载重装，数据一并清空。
- `allowBackup="true"`，而 token 存在 `EncryptedSharedPreferences`：备份恢复到新设备后
  Keystore 里的主密钥对不上，登录态会失效。
- `androidx.security:security-crypto` 仍是 `1.1.0-alpha06`（1.1.0 稳定版一直没发）。
- 关系图的缩放没有边界限制，节点极多时布局是固定的 240 次迭代。
- 每日提醒用非精确闹钟，Doze 下最多每 9 分钟才放行一次，提醒时间会漂移几分钟到十几分钟。
