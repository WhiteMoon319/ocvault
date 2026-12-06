# OC 档案库 · Android 客户端

包名 `com.whitemoon319.ocvault`。当前是 **M1：本地可用版**——不联网、不需要账号，
所有数据存在手机本地的 Room 库里。

## 怎么跑

用 Android Studio 直接 `Open` 这个目录（`OCVault/`），等 Gradle 同步完按运行。

```bash
# 命令行（JDK 17+ 即可，Gradle 由 wrapper 提供）
./gradlew :app:assembleDebug
```

- AGP 9.1.1 / Gradle 9.3.1 / Kotlin 2.4.21 / compileSdk 34 / minSdk 26 / build-tools 36.0.0
- AGP 9 起 Kotlin 编译内置（built-in Kotlin），不再需要 `org.jetbrains.kotlin.android` 插件
- Room 2.8.5 走 KSP（`com.google.devtools.ksp` 2.3.15）；导出的 schema 在 `app/schemas/`，必须入版本库
- `gradle-wrapper.jar` 已入库，clone 下来直接 `./gradlew` 就能跑

## M1 做了什么

| 能力 | 状态 |
|---|---|
| 档案（OC）增删改查、17 个预设字段 + 自定义字段 | ✅ |
| 世界条目（6 类）、关联角色 | ✅ |
| 关系（双向看法 + 强度 + 力导向图） | ✅ |
| 每日一问（内置 46 题 + 自定义题库） | ✅ |
| 回看（按日期分组的回答时间线） | ✅ |
| 连续天数 | ✅ |
| 自动保存（500ms 防抖 + 离开时兜底） | ✅ |
| 深色模式 | ✅ |
| 登录 / 同步 / AI | ❌ M2 |

## 数据层为什么长这样

**所有业务对象存在一张 `oc_item` 表**，`payload` 是领域对象的 JSON。
同步的粒度是「整条记录」，服务端收的也是一个 payload 对象；一张宽表让本地写入
和远端存储同构，同步层不用做任何字段翻译。

三个同步字段（M1 期间只是被填上，没有消费者）：

```
rev          服务端版本号，本地新建为 0，推送成功后回填
serverSeq    服务端全局单调序号，pull 的游标
dirty        本地改过还没推上去
```

**删除一律打墓碑**（`deleted=1`），物理删除只留给「清空本地库」。
没有墓碑，另一台设备下次 pull 时会把已删的记录"复活"。

**没有 `fallbackToDestructiveMigration`**。那行代码的语义是"结构一变就删库重建"，
在这里等于用户的档案随时可能全丢。宁可启动时崩，被迫写 Migration。

## 目录

```
app/src/main/java/com/whitemoon319/ocvault/
├─ OcApp.kt                 手写依赖注入（db / repo / auth 三个单例）
├─ MainActivity.kt
├─ data/
│  ├─ model/Domain.kt       Oc / OcField / Relation / WorldEntry / Question / AnswerLog
│  ├─ db/Entities.kt        oc_item / oc_conflict / oc_sync_state
│  ├─ db/Daos.kt
│  ├─ db/AppDb.kt
│  ├─ repo/VaultRepo.kt     唯一写入口，所有写都标 dirty
│  ├─ QuizBank.kt           内置题库 + 每日抽题
│  └─ auth/AuthProvider.kt  Session + MockAuthProvider
└─ ui/
   ├─ VaultApp.kt           底栏 + NavHost
   ├─ VaultViewModel.kt     五屏共用一个 VM
   ├─ theme/Theme.kt
   ├─ profile/              档案列表 + 编辑（自动保存）
   ├─ world/                世界条目
   ├─ relation/             关系图（手写力导向）+ 编辑
   ├─ quiz/                 每日一问 + 回看
   └─ mine/                 统计 / 设置 / 关于
```

## 已知未做

- `Settings.dailyReminder` 只是个开关，还没接 `AlarmManager` / 通知
- 关系图没有缩放和拖拽，节点按固定 240 次迭代布局后静态展示
- 冲突表 `oc_conflict` 建好了但 M1 不会产生数据（没有同步就没有冲突）
- AI 开关在「我」页面是禁用态，M2 接上后端后开放

## 下一步（M2）

1. `AuthProvider` 换成真的：`POST https://creat.whitemoon319.top/oc/auth/login`
2. 同步器：扫 `dirty` 推上去，按 `serverSeq` 拉下来，`conflict` 开副本
3. 401 拦截回登录页、503 保留 token 稍后重试
4. AI 三件套（出题 / 整理 / 挑刺）接 `/oc/ai/*`
