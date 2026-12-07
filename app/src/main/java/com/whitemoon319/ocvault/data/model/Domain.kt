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
    World("world"),
    Answer("answer"),
    Question("question"),
    QuestionQueue("questionQueue"),
    Setting("setting"),
}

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
    val createdAt: Long = nowMs(),
    val updatedAt: Long = nowMs(),
) {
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
data class Oc(
    val id: String = newId(),
    /** 归属企划。空字符串 = 还没归类（首次启动的旧数据会被自动挂到默认企划） */
    val projectId: String = "",
    val name: String = "",
    /** 一句话定位，列表里显示在名字下面 */
    val subtitle: String = "",
    val role: String = "主角",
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
    /** 他怎么看对方 */
    val fromView: String = "",
    /** 对方怎么看他 —— 双向关系常常不对称，这正是好看的地方 */
    val toView: String = "",
    val intensity: Int = 3,
    val note: String = "",
    val updatedAt: Long = nowMs(),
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
    val tags: List<String> = emptyList(),
    val linkedOcIds: List<String> = emptyList(),
    val updatedAt: Long = nowMs(),
) {
    companion object {
        /** 输入建议，不是限制 */
        val SUGGESTED = listOf(
            "世界", "地区", "城市", "地点", "组织", "势力", "门派",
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
)
