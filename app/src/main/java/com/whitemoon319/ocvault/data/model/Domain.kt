package com.whitemoon319.ocvault.data.model

import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.util.UUID

fun newId(): String = UUID.randomUUID().toString()

fun nowMs(): Long = System.currentTimeMillis()

fun todayKey(): String = LocalDate.now().toString()

/**
 * 同步单元的种类。字符串必须与后端 `KIND_ALLOWED` 完全一致 ——
 * 这里是枚举、那边是白名单，改一边不改另一边，推送会被 400 打回。
 */
enum class Kind(val wire: String) {
    /** 企划：最上层，一个人可以有多个 */
    Project("project"),
    Oc("oc"),
    Relation("relation"),
    /**
     * 关系图视图：一张图一条记录，保存筛选、范围和布局。
     *
     * 关系事实（[Kind.Relation]）不复制。服务端白名单未声明该 kind 时由
     * `SyncProtocol.canPush` 暂缓推送，记录留在本机，不丢也不报错。
     */
    RelationView("relationView"),
    CountryReigns("countryReigns"),
    World("world"),
    Answer("answer"),
    Question("question"),
    QuestionQueue("questionQueue"),
    Setting("setting"),

    /**
     * 时间轴。**一个企划一条**（`projectId` 指向所属企划）。
     *
     * 一条记录里同时装纪元表、事件表和各条目的状态覆盖 —— 而不是拆成
     * 「纪元 / 事件 / 覆盖」三种 kind：
     *
     *   · 时间轴是一个整体，纪元表离开了事件没有意义；
     *   · 每次编辑都要保证三者一致（删纪元得连带处理事件里的引用），
     *     拆成三条记录就有了「只同步成功两条」的窗口；
     *   · 体积可控：几十个事件 + 覆盖文本，远不到 1MB。
     *
     * 后端 `KIND_ALLOWED` 必须同时加 `timeline`，否则整条记录会被 400 打回。
     */
    Timeline("timeline"),
    /**
     * 独立文章和作品章节共享同一种记录，角色与时间始终属于正文。
     */
    Article("article"),

    /**
     * 写作统计。一个企划一天一条，见 [WritingLog]。
     *
     * 服务端的 `KIND_ALLOWED` 必须同步加，否则整批 push 会被 400 打回。
     */
    WritingLog("writingLog"),
    /** 一条角色认知独立同步，旧端编辑角色或事件不会覆盖它。 */
    Knowledge("knowledge"),
    WorldNote("worldNote"),
    WorldPart("worldPart"),
    WorldFile("worldFile"),
    RoleplaySession("roleplaySession"),
    RoleplayTurn("roleplayTurn"),
    GroupRoom("groupRoom"),
    GroupLine("groupLine"),
}

/**
 * 一卷。
 *
 * 顺序由它在 [Project.volumes] 列表里的位置决定，不额外存 order —— 拖动排序
 * 就是重排这个列表，少一个可能和实际顺序不一致的字段。
 */
@Serializable
data class Volume(
    val name: String = "",
    /** 卷简介。短句即可；真要写长，那是另一条记录的事 */
    val summary: String = "",
)

/**
 * 企划 —— 最上层的容器。
 *
 * 一个企划下面可以有好几个世界（现实线、if 线、前世今生），
 * 所有角色、关系都归属某个企划；世界观条目再挂在世界下面。
 */
@Serializable
data class Project(
    val id: String = newId(),
    val name: String = "",
    val summary: String = "",
    val colorArgb: Long = 0xFF3F6B58,
    /**
     * 卷。有序，顺序即目录里的先后。
     *
     * ── 为什么单独立一个实体，而不是继续用文章里的 `book` 字符串 ──
     *
     * 原来只有 `Article.book: String`：分组靠字符串相等，组间顺序靠字母，
     * 改卷名要一篇篇点开信息对话框改 —— 写十篇就得改十次，中间漏一篇
     * 就分出一个只有一条的新卷。
     *
     * 卷既然是作品的结构，就该有自己的身份：能改名（一次改完全部归属）、
     * 能排序、以后还能挂简介。
     *
     * ── 为什么不用 id 引用 ──────────────────────────────────────
     *
     * `Article.book` 里存的**仍然是卷名**，不是 id。改成 id 要动 Article
     * 的序列化格式、以及库里已有的全部历史 payload —— 那是数据迁移，
     * 换来的是一个我们还不需要的能力（卷可以被改名到完全不相关）。
     * 改名时一次性批量更新所有 `book == 旧名` 的文章，一致性由那次操作保证。
     */
    val volumes: List<Volume> = emptyList(),
    /** 旧卷表只管理独立文章。作品内的卷以作品 ID 为边界。 */
    val works: List<StoryWork> = emptyList(),
    val createdAt: Long = nowMs(),
    val updatedAt: Long = nowMs(),
) {
    internal fun renamed(expectedName: String, input: String): Project? {
        val next = input.trim()
        if (name != expectedName || next.isEmpty() || next == name) return null
        return copy(name = next)
    }

    companion object {
        /*
         * 企划识色。
         *
         * 原来第一个是 0xFF6C5CE7（紫），新建企划就自带一个紫点 —— 那正是
         * 「默认是紫色」的来源。现在换成一套压在暖纸底上的低饱和色：松绿、
         * 赭石、靛青、绛、橄榄、烟褐、青碧、石灰。
         *
         * 顺序有意义：COLORS[0] 是新建时的默认值，所以它跟主题主色同一个绿。
         */
        val COLORS = listOf(
            0xFF3F6B58L, 0xFF8A5A3CL, 0xFF4A6C8CL, 0xFF9C5B5BL,
            0xFF6E7A4EL, 0xFF7A6A5AL, 0xFF4E7A78L, 0xFF8A8F98L,
        )
    }
}

/**
 * 把 M1 早期的两个默认紫归一成现在的默认色。
 *
 * 0xFF6C5CE7（企划）和 0xFF7C6FF0（角色）是早期写死的默认值，已经落进
 * 用户数据库了 —— 改 `colorArgb` 的默认值只影响**新建**的记录，旧数据
 * 还是紫的。与其写 Room 迁移去改数据，不如在渲染时做一次映射：
 *
 *   · 不动数据库，用户如果自己选过紫，那是他选的，不会被改
 *   · 只在读到「恰好等于旧默认值」时才换，语义上就是「没选过色的人用新默认」
 *
 * 注意：如果以后又要换主色，这里要一起加。
 */
fun Long.normalizedAccent(): Long = when (this) {
    0xFF6C5CE7L, 0xFF7C6FF0L -> 0xFF3F6B58L
    else -> this
}

/**
 * 档案的一个字段。
 *
 * 保留 id 而不是拿 name 当主键：作者会改字段名（「弱点」→「恐惧与软肋」），
 * 改名字不应该等于「删掉一个字段再建一个」—— 那样同步时另一端会看到
 * 一条墓碑加一条新建，历史上就断了。
 */
@Serializable
data class OcField(
    val id: String = newId(),
    val name: String = "",
    val value: String = "",
)

@Serializable
data class PlayVisibility(
    val hidden: Boolean = false,
    val from: Stamp? = null,
    val until: Stamp? = null,
    val partnerId: String? = null,
)

@Serializable
data class Oc(
    val id: String = newId(),
    /** 归属企划。空字符串 = 还没归类（首次启动的旧数据会被自动挂到默认企划） */
    val projectId: String = "",
    val name: String = "",
    /** 一句话定位，列表里显示在名字下面 */
    val subtitle: String = "",
    val role: String = "主角",
    /**
     * 生日（时间轴坐标）。
     *
     * 有了它，任意时间点上的年龄就是一次减法 —— 不用在每条事件里手填「此时 24 岁」。
     * `null` = 没填，年龄显示成「—」而不是 0：0 岁和不知道是两件事。
     */
    val birth: Stamp? = null,
    /**
     * 卒年。`null` = 还活着，或者作者没打算让他死。
     *
     * 和 [birth] 一样不参与覆盖层 —— 「他何时死」不是「某一刻他长什么样」。
     * 它的用途是给年龄设一个上限：没有它的话，一个去世二十年的人在看
     * 后世的时间点时还会继续变老。
     */
    val death: Stamp? = null,
    /** ARGB，存 Long 是因为 Compose 的 Color 不能直接序列化。默认跟主题主色同一个绿。 */
    val colorArgb: Long = 0xFF3F6B58,
    /**
     * 头像文件名（不是绝对路径）。
     *
     * 只存 "xxx.jpg"，真正的目录由 AvatarStore 拼 —— 存绝对路径的话，
     * 应用数据目录一变（重装、换设备、多用户）整批头像就全失效。
     * 空字符串 = 没有头像，UI 回退到「首字 + 主题色」的圆形。
     */
    val avatar: String = "",
    val fields: List<OcField> = emptyList(),
    val tags: List<String> = emptyList(),
    /**
     * 图集：立绘、参考图、随手存的截图。
     *
     * 每项是 JPEG 的 base64（最长边 720px、单张 ≤120KB、最多 6 张，见
     * [com.whitemoon319.ocvault.data.GalleryStore]）。直接进 payload 而不是另存
     * 文件 —— 头像那种「本地文件 + 只存文件名」的做法换台设备就是一片空白。
     *
     * 空列表 = 没有图，也兼容本条改动之前的所有记录（`emptyList` 是默认值，
     * 老 payload 里没有这个字段，`ignoreUnknownKeys` 让它安全缺省）。
     */
    val gallery: List<String> = emptyList(),
    val createdAt: Long = nowMs(),
    val updatedAt: Long = nowMs(),
    val playVisibility: Map<String, PlayVisibility> = emptyMap(),
) {
    /** 填了几项。列表页用它显示完成度，比单纯的「有 N 个字段」有用 */
    val filledCount: Int get() = fields.count { it.value.isNotBlank() }

    companion object {
        val PRESET_FIELDS = listOf(
            "年龄", "性别", "生日", "身高体重", "种族阵营",
            "外貌", "服装风格", "性格关键词", "口癖语气",
            "背景故事", "能力天赋", "弱点恐惧", "目标执念",
            "喜欢的东西", "讨厌的东西", "隐藏的一面", "代表台词",
            "禁止 OOC 提醒",
        )

        val ROLES = listOf("主角", "配角", "NPC", "反派", "概念体")

        fun blank(projectId: String = ""): Oc = Oc(
            projectId = projectId,
            role = "主角",
            fields = PRESET_FIELDS.map { OcField(name = it) },
        )
    }
}

@Serializable
enum class RelationDirection {
    Directed,
    Mutual,
    Undirected,
}

@Serializable
data class Relation(
    val id: String = newId(),
    /** 关系跟着企划走：不同企划的人不该出现在同一张图里 */
    val projectId: String = "",
    val fromId: String = "",
    val toId: String = "",
    /**
     * 关系类型的**单一字符串**，形如 `"朋友"` 或 `"朋友、利用"`。
     *
     * 它不再是「唯一的那个类型」，而是 [types] 拼出来的显示文本 ——
     * 留着这个字段有两个现实原因：
     *
     * 1. 画关系图要一个短标签，图上没有位置画三个 chip。读 [type] 就够了，
     *    不用每个渲染点都去 join 一次。
     * 2. **老版本客户端的兼容。** 服务端的 payload 是不透明 JSON，但另一端
     *    跑的还是老代码，它只认 `type`。多选写进去以后，老客户端至少还能
     *    显示「朋友、利用」这个串，而不是一片空白。
     *
     * 写入请走 [withTypes]，别直接 copy(type = ...) —— 那样会和 [types]
     * 不一致，下次读出来就翻车。
     */
    val type: String = "朋友",
    /**
     * 关系类型，可多选。
     *
     * ── 为什么是「列表」而不是「一个枚举」 ────────────────────
     *
     * 真实的关系很少只有一个词：师徒兼养父子、宿敌但是同伴、利用里带着守护。
     * 原来单选逼作者挑一个「最主要的」，结果是把另外两个维度丢了 ——
     * 而丢了的东西在 AI 出题和挑刺里等于不存在。
     *
     * 空列表 = 从来没多选过。这时回退读 [type]（见 [typeList]），
     * 保证本轮改动之前存下的记录原样显示。
     */
    val types: List<String> = emptyList(),
    /** 绘图方向。旧记录缺少该字段时按 Directed 解码，保持既有图形。 */
    val direction: RelationDirection = RelationDirection.Directed,
    /** 他怎么看对方 */
    val fromView: String = "",
    /** 对方怎么看他 —— 双向关系常常不对称，这正是好看的地方 */
    val toView: String = "",
    val intensity: Int = 3,
    val note: String = "",
    /**
     * 这段关系从什么时候开始有效。
     *
     * `null` = 一直有效（没填）。用 [Stamp] 而不是「年」这个数字，是因为关系可能
     * 从「公元 618 年 6 月」开始 —— 而纪元是企划自己定的，数字单独拿出来没法排序。
     *
     * 时间轴选到某个时刻时，只有 [since, until) 这个区间里的关系才会被画出来。
     * 这是「朋友会变」的全部实现：不是删了旧关系，是它在那之前还不存在。
     */
    val since: Stamp? = null,
    /** 到什么时候为止。`null` = 还在。**不含**这一刻本身（630 年 6 月结束时，那天起就没了） */
    val until: Stamp? = null,
    /**
     * 起于哪个事件（时间轴事件 id）。与 [since] 二选一 —— 选了事件就不填时刻。
     * 事件改期时关系自动跟着走；事件被删时由 [TimelineMath.relationSpan] 标 stale，
     * 提示作者确认，不静默当成「一直有效」。
     */
    val startEventId: String? = null,
    /** 终于哪个事件（时间轴事件 id）。与 [until] 二选一 */
    val endEventId: String? = null,
    val updatedAt: Long = nowMs(),
    val fromAddress: String = "",
    val toAddress: String = "",
    val phases: List<RelationPhase> = emptyList(),
    val dialogueLinks: List<DialogueLink> = emptyList(),
) {
    /**
     * 当前生效的类型列表。
     *
     * 老数据只有 [type] 没有 [types]，回退成单元素列表 —— 这样编辑页的
     * chip 选中态对旧记录也是对的，不需要写数据库迁移。
     */
    val typeList: List<String>
        get() = types.ifEmpty {
            if (type.isBlank()) emptyList() else listOf(type)
        }

    /**
     * 多选的唯一写入口。
     *
     * 同时维护 [types] 和 [type]：前者是真相，后者是给关系图和老客户端看的
     * 展示串。两处必须一起改 —— 只改一边的后果是「编辑页显示三个 chip，
     * 关系图上只显示第一个」，而且下次读库时 typeList 又会退回单值。
     */
    fun withTypes(picked: List<String>): Relation =
        copy(types = picked, type = picked.joinToString("、"))

    companion object {
        val TYPES = listOf(
            "朋友", "挚友", "同伴", "师徒", "亲属", "恋人",
            "宿敌", "对手", "仇人", "利用", "守护", "未定义",
        )
    }
}

/**
 * 世界观条目。树形，不是固定分类。
 *
 * ── 为什么不再有「地区 / 组织 / 规则」的封闭枚举 ──────────────────
 *
 * 地区和组织和规则本来就不是平级关系：组织是某个世界里的组织，
 * 地区是某个世界里的地区。硬塞进一个 category 字段平级排列，
 * 层次就丢了。现在改成 parentId 组成树：
 *
 *   世界（顶层，parentId = null）
 *    ├─ 地区 → 城市 → 街区
 *    ├─ 组织 → 分会
 *    └─ 规则
 *
 * category 变成用户自己写的类型名，只作显示用。SUGGESTED 是输入时的
 * 候选词，不是白名单 —— 想写「门派」「血统」都行。
 */
@Serializable
data class WorldEntry(
    val id: String = newId(),
    val projectId: String = "",
    /** null = 顶层（这个世界本身）；非空 = 挂在某个条目下面 */
    val parentId: String? = null,
    /** 用户自己写的类型名，仅用于显示和输入建议 */
    val category: String = "世界",
    val title: String = "",
    val content: String = "",
    /**
     * 建立 / 灭亡（时间轴坐标）。
     *
     * 两个都填 → 「国祚」= 两者之差；只填了建立 → 「至今年数」随查看的时间点变。
     * 放在世界条目上而不是时间轴事件里：这是条目的固有属性，不是某一刻的状态。
     */
    val founded: Stamp? = null,
    val ended: Stamp? = null,
    val tags: List<String> = emptyList(),
    val linkedOcIds: List<String> = emptyList(),
    val updatedAt: Long = nowMs(),
    val sections: List<WorldSection> = emptyList(),
) {
    init {
        require(sections.none { it.id.isBlank() || '/' in it.id } && sections.distinctBy { it.id }.size == sections.size)
    }

    companion object {
        /** 输入建议，不是限制 */
        val SUGGESTED = listOf(
            "世界", "国家", "地区", "城市", "地点", "组织", "势力", "门派",
            "规则", "法则", "体系", "物品", "道具", "事件", "历史",
            "种族", "职业", "信仰", "语言", "货币",
        )
    }
}

/** 题库条目。builtin 的只读，自定义的可增删 */
@Serializable
data class Question(
    val id: String = newId(),
    val text: String = "",
    /** 该题适合问谁：ANY 谁都能答，OC 指定某人，RELATION 需要一对关系 */
    val scope: String = "ANY",
    val builtin: Boolean = false,
    val createdAt: Long = nowMs(),
)

/** 回答记录。年轮回看就是把这个按日期铺开 */
@Serializable
data class AnswerLog(
    val id: String = newId(),
    /**
     * 回答时所在的企划。
     *
     * 每日一问本身是全局的（题库不分公司），但每条回答要能追溯回企划 ——
     * 否则「我在 A 企划里答过什么」就查不到了。
     */
    val projectId: String = "",
    val date: String = "",          // yyyy-MM-dd
    val questionText: String = "",
    val answer: String = "",
    val ocId: String = "",
    val ocName: String = "",
    val createdAt: Long = nowMs(),
)

/**
 * 一张关系图视图的轻量配置。
 *
 * 关系事实仍然只存一份，视图只保存展示筛选。当前按企划保留一张默认视图，
 * 字段独立出来后可以继续扩展为多张专题图，而不会把筛选写回 Relation。
 */
@Serializable
data class RelationGraphView(
    val typeFilter: List<String> = emptyList(),
    /** 企划关系图的节点位置，key 为角色 id，value 为归一化 [x, y]。 */
    val graphPos: Map<String, List<Float>> = emptyMap(),
)

const val DEFAULT_RELATION_GRAPH_VIEW_ID = "default"

/**
 * 关系类型的视觉样式（按企划保存的覆盖项，空串 = 用内置默认）。
 *
 * - [colorToken]：主题令牌名（pink / amber / red / violet / teal / blue / gray），
 *   不存 ARGB —— 深色模式与无障碍要跟着主题走；
 * - [lineStyle]：线型（solid / dashed / dotted），与颜色、箭头一起构成
 *   多通道编码，色觉差异下仍能分辨。
 */
@Serializable
data class RelationTypeStyle(
    val colorToken: String = "",
    val lineStyle: String = "",
)

/** 全部可选的类型颜色令牌（与文档 §4.3 的分类表对应）。 */
val RELATION_COLOR_TOKENS = listOf("pink", "amber", "red", "violet", "teal", "blue", "gray")

/** 全部可选的线型。 */
val RELATION_LINE_STYLES = listOf("solid", "dashed", "dotted")

/** 内置分类默认色令牌：按类型名归类，未命中的给 gray。 */
fun defaultRelationColorToken(type: String): String = when {
    type.containsAnyOf("恋人", "暗恋", "挚友") -> "pink"
    type.containsAnyOf("亲属", "师徒") -> "amber"
    type.containsAnyOf("宿敌", "仇人", "对手", "敌对") -> "red"
    type.containsAnyOf("利用", "服从", "统治") -> "violet"
    type.containsAnyOf("守护", "同伴", "朋友") -> "teal"
    type.containsAnyOf("同组织", "同阵营", "阵营") -> "blue"
    else -> "gray"
}

/** 内置分类默认线型：权力与控制用长划线，结构性归属用点线，其余实线。 */
fun defaultRelationLineStyle(type: String): String = when {
    type.containsAnyOf("利用", "服从", "统治") -> "dashed"
    type.containsAnyOf("同组织", "同阵营", "阵营") -> "dotted"
    else -> "solid"
}

private fun String.containsAnyOf(vararg values: String): Boolean = values.any { contains(it) }

/** 取一个类型在当前企划的最终样式：用户覆盖优先，否则内置默认。 */
fun Settings.relationTypeStyle(projectId: String, type: String): RelationTypeStyle {
    val override = relationTypeStyles[projectId]?.get(type)
    return RelationTypeStyle(
        colorToken = override?.colorToken?.takeIf { it in RELATION_COLOR_TOKENS }
            ?: defaultRelationColorToken(type),
        lineStyle = override?.lineStyle?.takeIf { it in RELATION_LINE_STYLES }
            ?: defaultRelationLineStyle(type),
    )
}

/** 为当前企划算一张「类型名 → 样式」的表，绘制层直接用。 */
fun Settings.relationTypeStyleMap(projectId: String, types: Collection<String>): Map<String, RelationTypeStyle> =
    types.filter { it.isNotBlank() }.associateWith { relationTypeStyle(projectId, it) }

/** 可由作者命名的关系图视图。关系事实仍然只存在 Relation。 */
@Serializable
data class RelationGraphNamedView(
    val id: String,
    val name: String = "",
    val typeFilter: List<String> = emptyList(),
    val worldId: String? = null,
    val atStamp: Stamp? = null,
    val graphPos: Map<String, List<Float>> = emptyMap(),
)

fun RelationGraphNamedView.toLegacyView(): RelationGraphView = RelationGraphView(
    typeFilter = typeFilter,
    graphPos = graphPos,
)

/**
 * 独立保存的关系图视图（同步单元，kind = `relationView`）。
 *
 * 一张专题图一条记录；关系事实仍在 [Relation] 里，只保存一份。
 * 默认视图（[DEFAULT_RELATION_GRAPH_VIEW_ID]）不写库，由 Settings 的
 * 旧字段承载 —— 升级时不必为每个企划批量造一条默认记录。
 */
@Serializable
data class RelationView(
    val id: String = newId(),
    val projectId: String = "",
    val name: String = "",
    val typeFilter: List<String> = emptyList(),
    val worldId: String? = null,
    val atStamp: Stamp? = null,
    val graphPos: Map<String, List<Float>> = emptyMap(),
    /** 创建顺序用来稳定列表顺序；updatedAt 会随每次筛选保存变动，不适合排序。 */
    val createdAt: Long = nowMs(),
    val updatedAt: Long = nowMs(),
)

fun RelationGraphNamedView.toRelationView(projectId: String) = RelationView(
    id = id,
    projectId = projectId,
    name = name,
    typeFilter = typeFilter,
    worldId = worldId,
    atStamp = atStamp,
    graphPos = graphPos,
)

fun RelationView.toNamedView() = RelationGraphNamedView(
    id = id,
    name = name,
    typeFilter = typeFilter,
    worldId = worldId,
    atStamp = atStamp,
    graphPos = graphPos,
)

@Serializable
data class RelationGraphViewSet(
    val activeViewId: String = DEFAULT_RELATION_GRAPH_VIEW_ID,
    val views: List<RelationGraphNamedView> = emptyList(),
) {
    fun hasName(name: String, excludingId: String? = null): Boolean {
        val normalized = name.trim()
        return normalized.isNotEmpty() && views.any {
            it.id != excludingId && it.name.trim().equals(normalized, ignoreCase = true)
        }
    }

    /**
     * 复制视图时建议的默认名称：原名 + 后缀；已被占用就依次追加 2、3…
     *
     * 只负责起一个能直接保存的名字，不替代非空/去重校验。
     * 没有这层，用户每复制一次都要自己起名，复制就不算轻量操作。
     */
    fun suggestCopyName(base: String, suffix: String): String {
        val root = base.trim() + suffix
        if (!hasName(root)) return root
        var n = 2
        while (hasName("$root$n")) n++
        return "$root$n"
    }

    fun normalized(): RelationGraphViewSet {
        val unique = LinkedHashMap<String, RelationGraphNamedView>()
        views.forEach { view ->
            if (view.id.isNotBlank()) unique.putIfAbsent(view.id, view)
        }
        if (DEFAULT_RELATION_GRAPH_VIEW_ID !in unique) {
            unique[DEFAULT_RELATION_GRAPH_VIEW_ID] = RelationGraphNamedView(DEFAULT_RELATION_GRAPH_VIEW_ID)
        }
        val active = activeViewId.takeIf { it in unique } ?: DEFAULT_RELATION_GRAPH_VIEW_ID
        return copy(activeViewId = active, views = unique.values.toList())
    }
}

/** 从旧版按企划单视图设置迁移到命名视图时使用。 */
fun Settings.relationGraphViewSet(projectId: String): RelationGraphViewSet {
    val stored = relationGraphViewSets[projectId]
    if (stored != null) return stored.normalized()
    val legacy = relationGraphViews[projectId]
    return RelationGraphViewSet(
        views = listOf(
            RelationGraphNamedView(
                id = DEFAULT_RELATION_GRAPH_VIEW_ID,
                typeFilter = legacy?.typeFilter.orEmpty(),
                graphPos = legacy?.graphPos.orEmpty(),
            ),
        ),
    )
}

/**
 * 默认关系图（id = default）的配置。
 *
 * 迁移后 Settings 只承载默认视图；还没迁移的旧集合里本来就带 default，
 * 所以两种状态读的是同一个入口。
 */
fun Settings.defaultRelationGraphView(projectId: String): RelationGraphNamedView {
    relationGraphViewSets[projectId]?.views
        ?.firstOrNull { it.id == DEFAULT_RELATION_GRAPH_VIEW_ID }
        ?.let { return it }
    val legacy = relationGraphViews[projectId]
    return RelationGraphNamedView(
        id = DEFAULT_RELATION_GRAPH_VIEW_ID,
        typeFilter = legacy?.typeFilter.orEmpty(),
        graphPos = legacy?.graphPos.orEmpty(),
    )
}

/** 上次使用的视图 id；指向已删除或未知的记录时回退默认视图。 */
fun Settings.activeRelationGraphViewId(projectId: String, recordIds: Set<String>): String {
    val stored = relationGraphViewSets[projectId]?.activeViewId ?: return DEFAULT_RELATION_GRAPH_VIEW_ID
    return if (stored == DEFAULT_RELATION_GRAPH_VIEW_ID || stored in recordIds) {
        stored
    } else {
        DEFAULT_RELATION_GRAPH_VIEW_ID
    }
}

/**
 * 把 Settings 里的旧命名视图提取为独立的 [RelationView] 记录。
 *
 * 纯计算：不碰数据库；[existingIds] 是本地已有记录（含墓碑）的 id 集合 ——
 * 已经存在的不再生成，避免「迁移—删除—又迁移回来」。
 *
 * 返回清理后的 Settings 与待保存的记录：
 * - `relationGraphViewSets` 只留下默认视图与 activeViewId（active 可能是记录 id，
 *   旧客户端的 normalized() 会把它当成无效值回退到默认，不会崩）；
 * - 旧 `relationGraphViews` 镜像原样保留。
 */
fun Settings.extractLegacyRelationViews(
    existingIds: Set<String>,
): Pair<Settings, List<RelationView>> {
    if (relationGraphViewSets.isEmpty()) return this to emptyList()
    val records = mutableListOf<RelationView>()
    val keptSets = LinkedHashMap<String, RelationGraphViewSet>()
    var changed = false
    val base = nowMs()
    relationGraphViewSets.forEach { (projectId, raw) ->
        /*
         * 只有默认视图（没有专题图）时不碰 normalized()：
         * activeViewId 可能指向一条独立记录，normalized() 会把它当无效值退回默认，
         * 那样每次重跑迁移都会把上次选的视图悄悄切回默认。
         */
        if (raw.views.none { it.id != DEFAULT_RELATION_GRAPH_VIEW_ID }) {
            keptSets[projectId] = raw
            return@forEach
        }
        val set = raw.normalized()
        val named = set.views.filter { it.id != DEFAULT_RELATION_GRAPH_VIEW_ID }
        named.forEach { view ->
            if (view.id !in existingIds) {
                /* createdAt 依次 +1，保持旧集合里的排列顺序 */
                records += view.toRelationView(projectId).copy(createdAt = base + records.size)
            }
        }
        val defaultView = set.views.first { it.id == DEFAULT_RELATION_GRAPH_VIEW_ID }
        val active = set.activeViewId.takeIf { it == DEFAULT_RELATION_GRAPH_VIEW_ID || named.any { n -> n.id == it } }
            ?: DEFAULT_RELATION_GRAPH_VIEW_ID
        keptSets[projectId] = RelationGraphViewSet(activeViewId = active, views = listOf(defaultView))
        changed = true
    }
    return (if (changed) copy(relationGraphViewSets = keptSets) else this) to records
}

/** 本地设置。走 kind=setting 落库，将来跟云端同步 */
@Serializable
data class Settings(
    val aiEnabled: Boolean = false,
    val dailyReminder: Boolean = true,
    val reminderHour: Int = 21,
    /**
     * 提醒的分钟。
     *
     * 只能选整点是这个功能原本最不合理的部分：21:00 往往还在收拾孩子、
     * 21:30 才是自己的时间。加一个分钟字段就能解决，不需要第二套闹钟。
     */
    val reminderMinute: Int = 0,
    val lastActiveDate: String = "",
    val streak: Int = 0,
    val ownerUid: String = "local",
    /** 上次打开的企划。重启后直接回到这里，不用每次重新点 */
    val currentProjectId: String = "",
    /**
     * 关系图里每个节点被拖动后的位置。
     *
     * key = 角色 id，value = `[rx, ry]`，**归一化到 0..1**（相对画布宽高的比例）。
     *
     * 为什么不存像素：像素同时被屏幕尺寸和 density 影响。手机上调好的图，平板
     * 上打开就全挤在左上角；换台机更是飞舞。存比例则「左上角的那个就在左上角」，
     * 这正是拖动它的人想要的语义 —— 他要的是构图，不是坐标。
     *
     * 为什么放 Settings 而不是单独一张表：它在语义上就是「这个人的界面偏好」，
     * 而且 kind=setting 本来就会同步到云端 —— 换设备后构图还在。
     */
    val graphPos: Map<String, List<Float>> = emptyMap(),
    /** 企划 id → 关系图视图配置。旧设置缺失时使用空视图。 */
    val relationGraphViews: Map<String, RelationGraphView> = emptyMap(),
    /** 企划 id → 命名关系图视图集合。缺失时从 relationGraphViews 兼容迁移。 */
    val relationGraphViewSets: Map<String, RelationGraphViewSet> = emptyMap(),
    /**
     * 企划 id → 关系类型名 → 视觉样式覆盖。
     *
     * 只存用户改过的项；没改的类型由内置分类默认（[defaultRelationColorToken]
     * / [defaultRelationLineStyle]）补齐。存令牌不存 ARGB，主题切换仍然有效。
     */
    val relationTypeStyles: Map<String, Map<String, RelationTypeStyle>> = emptyMap(),
    /**
     * 用户自己起的关系类型（「共生」「契约」「被诅咒者」……）。
     *
     * 内置的 12 个（`Relation.TYPES`）覆盖的是常见关系，而 OC 的关系常常是自造的。
     * 硬编码列表穷举不了，每次都要从别处抄一遍名字也很蠢。
     *
     * 为什么存这里、而不是「从现有关系里把 type 收集起来」：
     * 收集法的问题是——某个类型最后一个使用者被删掉，这个类型就消失了。
     * 用户辛苦起的名字会因为「这次没用上」而丢掉。Settings 里这份是**收藏**，
     * 和「当前有没有人在用」无关。
     */
    val relTypes: List<String> = emptyList(),
    /**
     * 今天被「换一题」排掉的题目文本。
     *
     * 存文本而不是 Question.id：内置题的 id 是 `q(...)` 里生成的，换台设备
     * 同步过来对不上；而题面本身在题库里是唯一的，恰好也可以直接和
     * [AnswerLog.questionText] 对齐。
     *
     * [skippedDate] 配着用：过了那一天，这份列表就自然失效，不需要清理任务。
     */
    val skippedQuestions: List<String> = emptyList(),
    /** 上面那份跳过记录属于哪一天（yyyy-MM-dd） */
    val skippedDate: String = "",
    /**
     * 文章正文段首缩进两字。
     *
     * 这是**显示**属性，一个字都不写进正文 —— 往文本里塞全角空格的话，
     * 搜索、字数、导出的 .md 全都会带上那两格，而且再也清理不干净。
     * 中文正文的首行缩进本来就是排版的事，不是内容的事。
     */
    val articleIndent: Boolean = true,
    /**
     * 文章正文字号档位：0 小 / 1 中 / 2 大。
     *
     * 存档位而不是 17.sp 这样的具体值：以后改设计（比如中档从 17 调到 18）时，
     * 老数据不用迁。
     */
    val articleFontScale: Int = 1,
    /** 企划内的有序类型目录。旧 relTypes 只读回退，不改写别的企划。 */
    val relationTypeBooks: Map<String, List<RelationTypeEntry>> = emptyMap(),
)

/* ═══════════════════════════ 时间轴 ═══════════════════════════ */

/**
 * 纪元。
 *
 * 用户自己定义的计时体系：「公元」「开元」「第三纪元」「魔历」都行。
 *
 * [startAbsolute] 是**本纪元第 1 年**对应的「绝对年」—— 这是整个时间轴唯一的
 * 坐标轴。所有跨纪元比较、年龄差、国祚，都是先换到绝对年再算。
 *
 *   公元   startAbsolute = 1     → 公元 618 年 = 绝对 618
 *   第三纪元 startAbsolute = 3001 → 第三纪元 1 年 = 绝对 3001（接在公元 3000 年后）
 *
 * 为什么不用「绝对年 + 偏移量」两套字段：一个数字能表达的事，两个数字只会出现
 * 「到底是加还是减」的争论。
 */
@Serializable
data class Era(
    val id: String = newId(),
    val name: String = "公元",
    /** 本纪元第 1 年 = 绝对第几年。允许为负（公元前） */
    val startAbsolute: Long = 1,
)

/**
 * 一个时间点。
 *
 * 月和日**可以为 0**，表示「没精确到这一级」。这是必须支持的：
 *
 *   · 用户常常只知道「公元 618 年他当了皇子」，不知道具体月日；
 *   · 强行要求填月日，用户就会瞎填 1 月 1 日，然后所有年龄都算错一天。
 *
 * 0 的语义是「不知道」，不是「1 月 1 日」—— 见 [TimelineMath.ageYears]。
 */
@Serializable
data class Stamp(
    /** 空字符串 = 用第一个纪元（只有一个纪元时用户不必选） */
    val eraId: String = "",
    val year: Long = 0,
    val month: Int = 0,
    val day: Int = 0,
)

/**
 * 时间轴上的一个事件点 —— 也是「这一刻各条目长什么样」的那张快照。
 *
 * [overrides] 是 `目标 id → 字段名 → 那一刻的值`。目标可以是角色也可以是世界条目：
 *
 * ```
 * overrides["oc_li_shimin"] = {"role": "皇子", "subtitle": "秦王"}
 * overrides["oc_li_shimin"] 在 630 年那条里 = {"role": "皇帝"}
 * ```
 *
 * 为什么存「覆盖」而不是「整份拷贝」：
 *
 *   · 角色有 18 个字段，一条事件存一份全量，10 个事件就是 10 份 —— 改一个没被
 *     覆盖的字段（比如补个头像），得改 10 处；
 *   · 覆盖读起来就是「这一刻变了什么」，正好是用户想写的东西；
 *   · 显示时是「基线 + 覆盖」，用户在角色页看到的是默认形态，在时间轴看到的是
 *     那一刻的形态，两者不会互相污染。
 */
@Serializable
data class TimelineEvent(
    val id: String = newId(),
    val stamp: Stamp = Stamp(),
    /** 事件名，如「玄武门之变」。留空就显示时间本身 */
    val title: String = "",
    /**
     * 参与这一事件的人（角色 id）。
     *
     * ── 和 [overrides] 的分工 ──────────────────────────────────
     *
     * overrides 记的是「谁**变成了**什么」—— 状态变化，旧值到新值。
     * 但作者写时间轴时更常见的诉求是「谁**干了**什么」：一件事发生了，
     * 某几个人在场、动了手，而他们的档案字段一个都没改。
     *
     * 这两件事都得能记。只留 overrides 的话，作者要么写不出动作，
     * 要么为了记动作硬造一个假的状态变化 —— 后者会污染「这一刻谁变了」
     * 的摘要，一条真正的变化淹在十几条假变化里。
     */
    val actorIds: List<String> = emptyList(),
    /** 一句话说明他们做了什么，如「伏兵于玄武门」。空 = 只记状态变化 */
    val action: String = "",
    /**
     * 前置原因：这一件事是由哪些事件引起的。
     *
     * 单向就够（原因指向结果），「结果」靠反查 —— 双向存要维护两边一致，
     * 删一条就得去改另一条，那是自找的 bug。
     *
     * 只在事件卡上用一行字显示，**不在图上画箭头**：时间轴上事件本来就是一
     * 条线，再加因果箭头，三五个事件就会织成蜘蛛网。
     */
    val causeIds: List<String> = emptyList(),
    /**
     * 归到哪个「大事件」下。空 = 独立事件。
     *
     * 自由文本（和文章的 book 一样），不是实体：修仙文里「天下大乱」这种
     * 宏大叙事本身就只是个名字，给它建表反而要先解决「大事件之间能不能嵌套」。
     *
     * 连续的同名事件在时间轴上折叠成一块，点开展开 —— 只折叠**相邻**的，
     * 不跨事件重组，否则时间顺序就乱了。
     */
    val group: String = "",
    val note: String = "",
    /** 目标 id（oc / world）→ 字段名 → 值 */
    val overrides: Map<String, Map<String, String>> = emptyMap(),
    val updatedAt: Long = nowMs(),
    /** null = point event. The original event and its stamp remain the only start. */
    val duration: EventDuration? = null,
    val orderBounds: EventOrder? = null,
)

/**
 * 一个企划的时间轴。`projectId` 指向所属企划。
 *
 * [eras] 永远至少有一个元素 —— 空列表会让「年」这个概念失去参照，所有计算都返回
 * null，UI 上一层空白。默认给一个「公元」。
 */
@Serializable
data class Timeline(
    val projectId: String = "",
    val eras: List<Era> = listOf(DEFAULT_ERA),
    val events: List<TimelineEvent> = emptyList(),
    val updatedAt: Long = nowMs(),
    val pendingEvents: List<PendingEvent> = emptyList(),
    val dayOrders: List<DayOrder> = emptyList(),
    val dateRevisions: List<DateRevision> = emptyList(),
) {
    companion object {
        /** 固定 id，不用 newId()：默认纪元的 id 每台设备都该一样，否则同步来同步去对不上 */
        const val DEFAULT_ERA_ID = "era-gongyuan"
        val DEFAULT_ERA = Era(id = DEFAULT_ERA_ID, name = "公元", startAbsolute = 1)
    }
}

/**
 * 一篇文章。
 *
 * ── 为什么正文是一个字段而不是一堆块 ──────────────────────────
 * 块编辑器（Notion 那种）能做得更花，但它把「保存」变成了「同步一堆块的顺序」，
 * 而我们已经有版本、冲突、墓碑这一整套按条目的机制。一条记录一篇正文，
 * 这些现成的东西全都白送。
 *
 * 代价是单篇不能太大：Compose 的 TextField 处理几万字会掉帧，所以界面上
 * 超过 15000 字会提示拆章（只提示，不硬截 —— 那是用户的稿子）。
 */
@Serializable
data class Article(
    val id: String = newId(),
    val projectId: String = "",
    val title: String = "",
    val body: String = "",
    /** 自由分类：正文 / 设定 / 大纲 / 随笔。不做枚举，用户自己起名字 */
    val category: String = "正文",
    /**
     * 标签。多值、自由文本。
     *
     * ── 和 [category] / [book] 的分工 ──────────────────────────
     *
     * book 是「这篇属于哪一卷」——结构，一篇只能在一个地方。
     * category 是「这是什么类型」——单值，但也是结构性的（正文 / 设定 / 大纲）。
     * tags 是「这篇里有谁、什么主题」——多值、跨卷、跨分类。
     *
     * 一篇「玄武门」可以同时是 #唐 #权谋 #兄弟相残，它只属于一卷。
     * 用 book 或 category 表达这个关系，只能硬塞。
     */
    val tags: List<String> = emptyList(),
    /** 卷名。旧稿的自由分组保持原样，归属由 workId 单独指定。 */
    val book: String = "",
    /** 同一作品、卷内的顺序，越小越前 */
    val order: Int = 0,
    val linkedOcIds: List<String> = emptyList(),
    val linkedWorldIds: List<String> = emptyList(),
    /** 旧稿只有时刻。新稿选择具体事件后，时间以事件的当前日期为准。 */
    val stamp: Stamp? = null,
    val eventId: String? = null,
    val workId: String? = null,
    val chapterOutline: String = "",
    val updatedAt: Long = nowMs(),
    val scenes: List<ChapterScene> = emptyList(),
) {
    /** 字数：只数非空白字符，中英文都按「一个字」算 —— 这是作者关心的那个数 */
    val wordCount: Int get() = body.count { !it.isWhitespace() }
}

/**
 * 一天写了多少字。
 *
 * ── 为什么按天存一条，而不是在文章上记 ──────────────────────
 *
 * 「今天写了多少」问的是**当天全部文章的正增长之和**，跨文章。记在文章上
 * 就没法回答这个问题，除非每次统计都扫一遍全部文章并和昨天的快照相减 ——
 * 那还得处理「昨天没打开过 App」。
 *
 * ── 为什么只累计正增长 ──────────────────────────────────────
 *
 * 删掉一段、改写一段都会让总字数变小。如果按净变化算，作者辛苦写了两小时、
 * 回头删了三个不满意的段落，今日字数会变成「-800」—— 那是羞辱，不是激励。
 * 所以只记「写了多少」，不记「减了多少」。
 */
@Serializable
data class WritingLog(
    /** `"{projectId}_{yyyy-MM-dd}"`，见 [logId] */
    val id: String = "",
    val projectId: String = "",
    /** yyyy-MM-dd */
    val day: String = "",
    val words: Int = 0,
)

/**
 * 统计记录的 id。
 *
 * 用 id 而不是 (企划, 日期) 联合索引，是为了和整套同步协议保持同一形态：
 * 所有 kind 都是「一个 id 一份 payload」。字符集也落在服务端 uuidLike 的
 * `[A-Za-z0-9_-]{8,64}` 里。
 */
fun logId(projectId: String, day: String): String = "${projectId}_$day"
