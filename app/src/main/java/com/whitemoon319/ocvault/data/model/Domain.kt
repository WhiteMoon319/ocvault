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
    val colorArgb: Long = 0xFF6C5CE7,
    val createdAt: Long = nowMs(),
    val updatedAt: Long = nowMs(),
) {
    companion object {
        val COLORS = listOf(
            0xFF6C5CE7L, 0xFFE05A6DL, 0xFF2FA8A0L, 0xFFE0913AL,
            0xFF5B8DEFL, 0xFF9B59B6L, 0xFF4CAF7DL, 0xFF8A8F98L,
        )
    }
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
    /** ARGB，存 Long 是因为 Compose 的 Color 不能直接序列化 */
    val colorArgb: Long = 0xFF7C6FF0,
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
    val type: String = "朋友",
    /** 他怎么看对方 */
    val fromView: String = "",
    /** 对方怎么看他 —— 双向关系常常不对称，这正是好看的地方 */
    val toView: String = "",
    val intensity: Int = 3,
    val note: String = "",
    val updatedAt: Long = nowMs(),
) {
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
    val lastActiveDate: String = "",
    val streak: Int = 0,
    val ownerUid: String = "local",
    /** 上次打开的企划。重启后直接回到这里，不用每次重新点 */
    val currentProjectId: String = "",
)
