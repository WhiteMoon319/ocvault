<div align="center">

<img src="docs/icon.svg" width="104" height="104" alt="尺素寸心图标">

<h1>尺素寸心</h1>

<p><strong>为你笔下的人物，留一方安身之处。</strong></p>
<p>给原创角色（OC）作者的 Android 创作工具<br>离线写作 · 角色档案 · 世界设定 · 可选同步与 AI 辅助</p>

<p>
<a href="https://github.com/WhiteMoon319/ocvault/releases/latest"><img src="https://img.shields.io/github/v/release/WhiteMoon319/ocvault?label=Release&amp;color=3F6B58&amp;style=flat-square" alt="最新正式版"></a>
<img src="https://img.shields.io/badge/Android-8.0%2B-3F6B58?style=flat-square" alt="Android 8.0 及以上">
<a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-3F6B58?style=flat-square" alt="MIT 许可证"></a>
</p>

<p><a href="https://github.com/WhiteMoon319/ocvault/releases/latest"><strong>下载正式版</strong></a> · <a href="#安装与升级">安装与升级</a> · <a href="#数据与备份">数据与备份</a> · <a href="docs/DEVELOPING.md">参与开发</a></p>

<p><sub>函绵邈于尺素，吐滂沛乎寸心。—— 陆机《文赋》</sub></p>

</div>

## 从一封信开始

潮历十八年，林照夜收到了一封海上来信。寄信人三年前就离开了雾港。那年谁送他上船？他走的时候，灯塔的钟还在响吗？

在尺素寸心里，你可以从文章回到人物档案，沿着关系图找到旧友，再翻到那一年的时间轴。人物会改名，城镇会消失，你只需要在故事发生转折的地方记下变化。

## 界面预览

| 角色档案 | 关系图 | 时间轴 | 文章编辑 |
| :---: | :---: | :---: | :---: |
| [![雾港的四位角色及标签](docs/screenshots/cast.png)](docs/screenshots/cast.png) | [![角色之间的五条关系](docs/screenshots/relations.png)](docs/screenshots/relations.png) | [![从点灯到收到回信的四个时刻](docs/screenshots/timeline.png)](docs/screenshots/timeline.png) | [![正在编辑第一章海上来信](docs/screenshots/editor.png)](docs/screenshots/editor.png) |

截图来自 Android 真机上的 `dev` 构建，使用虚构企划《潮汐来信》和中文雅言文风。点击可查看原图。正式版功能以[发布说明](https://github.com/WhiteMoon319/ocvault/releases)为准。

## 开始创作

首次打开会自动创建「我的企划」。不用注册，给第一个角色取个名字就可以开始写。

| 想做的事 | 可以怎样写 |
| --- | --- |
| 分开管理几部作品 | 为不同故事建立企划，用全局搜索找回人物、设定和文章。 |
| 让人物有自己的细节 | 添加头像、图集、标签和自定义字段，拖动字段调整顺序。写下生日，在时间轴上查看年龄。 |
| 理清人物之间的牵绊 | 分别写下两人对彼此的看法，标注关系类型与强度。拖动节点排好关系图，导出 PNG。 |
| 搭建世界和年代 | 用树形条目整理地点、组织和规则。自定义纪元，在事件里记下角色和世界的变化。 |
| 把设定写进正文 | 用 `@角色` 关联人物，从角色页找回相关文章。按作品整理篇章，导出 Markdown、TXT 或 DOCX。 |
| 找一点新灵感 | 从每日一问或自建题库选题，替角色回答。跳过的问题当天让位，写过的回答可以回看和修改。 |

界面可选 Material 3 或 MIUI X，支持深浅色、背景图和随图取色。中文提供白话与雅言两种文风。

## 角色切片

在档案列表点角色进度条旁的「切片」（雅言为「小照」）。如果列表已选时刻，切片会沿用这个时刻。也可以从时间轴选择已有时刻或手填日期，切换「此刻之前」与「含此刻」，比较同一时刻整组事件前后的角色档案、人物关系、关联世界与经历。选日期不会新建事件。

切片供作者核对设定。未被时间轴覆盖的字段沿用基线，可能包含后续剧情。关联资料不代表角色本人已经知情。

## AI 创作辅助

本地建档、写作和内置题库都可以离线使用。需要 AI 时，可以登录云端账号，也可以在设置中填写兼容 OpenAI 的接口地址、模型名和 API Key。

| 手动触发的功能 | 可能发送到所选服务的内容 |
| --- | --- |
| 根据档案出题 | 当前企划中多个角色的字段、关系和近期题目 |
| 从小传提取字段 | 提交的原文 |
| 检查设定矛盾 | 当前角色、其他角色摘要，以及相关世界设定或时间轴 |
| 校对与润色 | 提交的文章正文和处理方式 |

使用前请确认愿意把这些内容交给所选服务。模型可能误读伏笔或人物变化，采用建议前请对照原稿。

## 安装与升级

- **正式版**适用于 Android 8.0（API 26）及以上。在 [最新发布页](https://github.com/WhiteMoon319/ocvault/releases/latest) 的 Assets 中选择 `chisu-版本号.apk`，按系统提示安装。
- **开发版**供尝鲜与测试。在 [dev 构建记录](https://github.com/WhiteMoon319/ocvault/actions/workflows/build-dev.yml) 中选择成功的构建，下载 `dev-apk-构建号` 并解压。它与正式版使用相同包名，可能覆盖现有安装或因签名不同无法安装。
- **本地调试版**使用独立的 `.dbg` 包名和数据目录，适合与正式版并存。构建步骤见[开发指南](docs/DEVELOPING.md)。

**升级前先备份，再覆盖安装。** 如果系统提示签名冲突或版本过低，请保留原应用，核对安装包来源和版本。卸载会删除本机数据。

## 数据与备份

档案默认保存在手机上。需要跨设备使用时，可以登录 OCService 同步，或在设置中配置 WebDAV。支持新版协议的 OCService 可以自动合并独立改动，例如一端改名、另一端修改简介。两端都修改同一字段或同一组自定义字段时，可能仍需手动比较和选择。WebDAV 按整条记录处理冲突。登录后，应用启动时还会尝试向账号服务补交本机留存的崩溃报告。

| 需要保护什么 | 建议做法 |
| --- | --- |
| 误改的角色、世界或关系 | 在编辑页查看本地版本历史，对比后恢复。每条记录最多保留 30 版。 |
| 误删的条目 | 尽快到回收站查看。旧删除记录可能被清理。 |
| 长篇文章 | 大改前复制一篇，定期把正文导出到应用之外。文章自动保存，独立于档案版本历史。 |
| 换机前的档案 | 确认同步完成并在另一台设备核对内容。也可从设置导出 JSON 快照，另存到安全位置。 |

**JSON 快照目前无法在应用内一键导入。** 它包含未删除条目的内容，未包含本地版本链和回收站。应用关闭了 Android 系统备份。清除数据或卸载前，请先确认有可用副本。

## 常见问题

**同一个角色在不同年份身份不同，得建两份档案吗？**

建一份就够了。先写基础档案，到变化发生的时刻只改身份。后续时刻沿用已有变化，直到你再改一次。

**文章里提到了某人，怎么让角色页也能找到它？**

在正文输入 `@` 并选择角色，保存后即可从角色页查看关联文章。遇到同名角色，请从列表中选定具体人物。手写的同名引用不会自动关联。

**如何反馈问题？**

请在 [Issues](https://github.com/WhiteMoon319/ocvault/issues) 附上应用版本、Android 版本、操作步骤和预期结果。截图请遮住私人设定、账号和接口密钥。

## 参与开发

应用使用 Kotlin、Jetpack Compose、Room、OkHttp 和 kotlinx.serialization。日常开发在 `dev` 分支进行。

- [开发与构建](docs/DEVELOPING.md) · 环境、调试、测试、签名和发版
- [设计取舍](docs/DESIGN.md) · 数据模型、时间轴、版本回放与同步
- [界面规范](docs/UI.md) · 双主题组件、排版和验证

## 致谢

- **[MAA-Meow](https://github.com/aliothmoon/MAA-Meow)** —— 界面的排版骨架（分区标题 /
  分组卡片 / 缩进分隔线）、暖纸配色方向、背景图层与玻璃卡片，以及「AI 调用后台化」的
  交互范式，都参考了它。这个项目的视觉与手感有相当一部分是从那里学来的。
- **[Material Color Utilities](https://github.com/material-foundation/material-color-utilities)**
  —— 随图取色直接用的这套算法。
- Compose / Room / OkHttp / kotlinx.serialization —— 各自解决了一块基础问题。

## 许可

[MIT](LICENSE) © 2026 WhiteMoon319
