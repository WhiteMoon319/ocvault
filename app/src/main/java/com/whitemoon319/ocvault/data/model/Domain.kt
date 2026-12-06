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
    Oc("oc"),
    Relation("relation"),
    World("world"),
    Answer("answer"),
    Question("question"),
    QuestionQueue("questionQueue"),
    Setting("setting"),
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

        fun blank(): Oc = Oc(
            role = "主角",
            fields = PRESET_FIELDS.map { OcField(name = it) },
        )
    }
}

@Serializable
data class Relation(
    val id: String = newId(),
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

@Serializable
data class WorldEntry(
    val id: String = newId(),
    val category: String = "世界",
    val title: String = "",
    val content: String = "",
    val tags: List<String> = emptyList(),
    val linkedOcIds: List<String> = emptyList(),
    val updatedAt: Long = nowMs(),
) {
    companion object {
        val CATEGORIES = listOf("世界", "地区", "组织", "事件", "物品", "规则")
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
)
