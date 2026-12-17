# World 功能代码审查记录

审查基线是 Android `dev` 分支当前工作树和 `D:/program/servers/oc-service` 的 `main` 工作树。审查覆盖 World 页面、Room 记录、时间轴投影、角色扮演取材、AI 资料审核、WebDAV、OCService 同步和回收站。

## 本轮已处理

| 严重性 | 问题 | 处理 |
| --- | --- | --- |
| 高 | 世界只有正文，设定难以按主题组织 | `WorldSection`、稳定分区 ID、政治/经济等国家模板、删除保护、时间覆盖和版本恢复 |
| 高 | 时间点编辑可能复用同刻的其他事件 | 世界首次覆盖使用独立事件，后续只更新本条覆盖 |
| 高 | AI 资料在发送前可能已过期 | `WorldPacket.matches` 和事务内 `worldSourcesCurrent` 双重重建与复查 |
| 高 | 共享 OC 或邻世界资料可能泄漏 | 根世界过滤、跨根事件过滤、共享 OC 的身份和状态隔离、确认身份冲突时禁止扮演 |
| 高 | 大附件一次载入和不完整下载风险 | `worldFile` 清单、`worldPart` 分块、逐块摘要和全文件摘要、分页同步、不完整提示 |
| 高 | 删除或移动后资料变成不可见孤儿 | 根链校验、跨根移动拦截、删除保留独立资料、待恢复资料入口 |
| 中 | 关系只能列表查看 | 两层 BFS 关系图，40 节点和 100 边上限，关系类型过滤、缩放、拖动和点选 |
| 中 | 世界资料缺少统一搜索 | 本地快照索引，条目、别名、角色、事件、文章和资料检索，支持确认关联扩展 |
| 中 | AI 只能生成建议，无法安全落库 | 逐条审核和最多六条批量审核，新建条目、角色、事件、事实和关系，来源与日期由作者确认 |
| 中 | AI 输入预算不可见且 Token 不准确 | UTF-8 输入上限、预览裁剪、服务商 usage 读取。没有虚构本地 tokenizer |
| 中 | WebDAV 分页或空目录状态可能漏记录 | 目录快照、确认后推进 ETag、空扫描复位、路径与记录归属检查 |
| 低 | 空间分区的时间引用容易失效 | 分区稳定 ID，删除被 Timeline 引用的分区会被拒绝，诊断页报告缺失分区 |
| 低 | 事件因果和时间冲突不明显 | 诊断页增加因果倒置、同刻覆盖冲突、跨根事件和区间重叠检查 |

## 关键代码入口

- 数据模型与校验在 `app/src/main/java/com/whitemoon319/ocvault/data/model/WorldSection.kt`、`WorldNote.kt`、`WorldFile.kt`、`WorldTree.kt`。
- 工作台和编辑器在 `ui/world/WorldHub.kt`、`WorldEditScreen.kt`、`WorldSections.kt`、`WorldGraphView.kt`、`WorldAttachments.kt`。
- 时间投影在 `data/roleplay/WorldProjection.kt`、`WorldSnapshot.kt`、`TimelineStateResolver.kt`。
- AI 构建和审核在 `data/roleplay/WorldContextBuilder.kt`、`WorldApproval.kt`、`ui/world/WorldAssistant.kt`、`WorldBatch.kt`。
- 持久化和事务校验在 `data/repo/VaultRepo.kt`、`WorldFiles.kt`、`TimelineEditor.kt`。
- 同步在 `data/sync/SyncProtocol.kt`、`SyncEngine.kt`、`data/webdav/WebDavTransport.kt`，服务端在 `oc-service/src/sync.mjs`、`src/util.mjs`。

## 仍然存在的限制

1. 当前搜索是本地词法和别名扩展，没有持久化倒排表、向量数据库或模型重排。这样可以避免把未审核档案上传到外部服务，数据量达到数万实体后需要重新测量性能。
2. 附件支持本地 Room、OCService 和 WebDAV 的记录同步。没有在线对象存储、配额、断点续传或服务端二进制清理 API。
3. `worldFile` 和 `worldPart` 必须同时被服务端声明。旧服务会把它们留在本地待同步。WebDAV 的真实服务器兼容性仍需在用户自己的服务器上验证。
4. Android 设备列表为空，本轮没有真机帧率、内存峰值、SAF 权限持久化和 PDF 大文件体验数据。
5. AI 没有发起真实付费请求。本轮只验证请求构造、SSE usage 解析、过期快照拒绝和 JSON 审核。模型输出质量、费用和上下文窗口仍需人工验收。
6. 角色的基础 OC 记录仍是企划共享记录。世界身份可以覆盖姓名和身份，其他共享档案会被隔离或裁剪。更复杂的平行世界独立角色档案仍需要独立数据层。
7. 旧客户端写入缺少 `sections` 的世界记录会被新 OCService 判为冲突。多端使用前应升级写入端。

## 验证结果

- Android `testDebugUnitTest` 通过 284 项，无失败、错误或跳过。
- Android Debug APK 构建成功，产物为 `app/build/outputs/apk/debug/app-debug.apk`。
- Android Lint 通过，0 errors，3 warnings。现有警告涉及目标 SDK 和两项 AndroidX Lifecycle 依赖版本。
- XML、双语资源、文学映射和 `git diff --check` 通过。
- OCService `node --test` 通过 36 项，包含 WorldNote、Identity、模板、分块附件、16 MiB 分页、篡改、删除恢复和协议 1/2。
- Android 本地回环测试验证了 WebDAV PUT、ETag、MKCOL、分页和分块恢复。真实设备、真实 WebDAV 服务、在线模型未验证。

## 后续建议

优先收集实际世界数据规模和真实附件同步失败样本，再决定是否做持久化全文索引、向量检索和对象存储。平行世界独立角色状态应在有明确用户场景后设计迁移方案，当前的世界身份覆盖已能满足单角色多世界的主要需求。
