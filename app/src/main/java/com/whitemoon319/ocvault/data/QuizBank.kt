package com.whitemoon319.ocvault.data

import com.whitemoon319.ocvault.data.model.Oc
import com.whitemoon319.ocvault.data.model.Question
import java.time.LocalDate

/**
 * 内置题库。
 *
 * ── 好问题和坏问题的区别 ────────────────────────────────────────
 *
 * 坏：「他的童年是什么样的」
 *   —— 太大，答不出来，答出来也是套话。
 *
 * 好：「他第一次用火焰伤人时，手在抖吗」
 *   —— 切口小、必须做选择、答完人物立刻多一个细节。
 *
 * 这里每一道都按后者的标准写：问的是具体场景下的具体反应，
 * 而不是让作者做人物小传。
 */
object QuizBank {

    // all 放在四个题库后面声明：Kotlin 的属性按书写顺序初始化，
    // 写在前面会在 anyQuestions 还没赋值时就读它（K2 直接编译不过）。

    /** 每天一道：用日期做种子，保证同一天多次打开是同一道，换天才换 */
    fun todayQuestion(pool: List<Question>, date: String = LocalDate.now().toString()): Question? {
        if (pool.isEmpty()) return null
        val idx = (date.hashCode().toLong() and 0x7fffffff).mod(pool.size.toLong()).toInt()
        return pool[idx]
    }

    /**
     * 今天应该问什么。
     *
     * 优先「今天还没答过的」；全答过了就退回全量按日期轮换，
     * 而不是返回 null —— 用户打开看到「今天没有题目」是最差的体验。
     */
    fun pickForToday(
        custom: List<Question>,
        answeredTexts: Set<String>,
        date: String = LocalDate.now().toString(),
        skippedTexts: Set<String> = emptySet(),
    ): Question? {
        val pool = all + custom
        if (pool.isEmpty()) return null
        val unAnswered = pool.filter { it.text !in answeredTexts }
        /*
         * 跳过只是「今天先不答这道」，不是「永久黑名单」：
         * 全部题都被跳过时退回「没答过的」，再退回整个题库 ——
         * 宁可重复一道，也不能给用户一个空白的问答页。
         */
        val fresh = unAnswered.filter { it.text !in skippedTexts }
        return todayQuestion(fresh.ifEmpty { unAnswered.ifEmpty { pool } }, date)
    }

    /**
     * 把题目里的占位符换成具体的人。
     *
     * 题库里写 {他} 而不是写死名字 —— 同一个问题问十个人，
     * 得到的十个答案才是档案的真正价值。
     */
    fun render(text: String, oc: Oc?): String {
        // 没选具体的人时用「TA」，不要留一个裸的 {他} 在屏幕上
        val name = oc?.name?.takeIf { it.isNotBlank() } ?: "TA"
        return renderName(text, name)
    }

    internal fun renderName(text: String, name: String): String =
        text.replace("{他}", name.ifBlank { "TA" }).replace("{name}", name.ifBlank { "TA" })

    fun answeredTemplates(custom: List<Question>, logs: List<com.whitemoon319.ocvault.data.model.AnswerLog>): Set<String> {
        val byName = logs.groupBy { it.ocName }.mapValues { (_, answers) ->
            answers.mapTo(mutableSetOf()) { it.questionText }
        }
        return (all + custom).mapNotNullTo(mutableSetOf()) { q ->
            q.text.takeIf { byName.any { (name, texts) -> renderName(q.text, name) in texts } }
        }
    }

    private val anyQuestions = listOf(
        q("他的手在紧张时会做什么？不是搓手那种通用答案，要具体的。"),
        q("他独处时最常待的地方是哪里？为什么是那里而不是别处？"),
        q("他有没有一件舍不得扔的旧东西？是谁留下的？"),
        q("他撒谎的时候，是眼神先动，还是语速先变？"),
        q("他半夜醒过来，第一个念头通常是什么？"),
        q("别人怎么称呼他，和希望别人怎么称呼他，是同一件事吗？"),
        q("他上一次哭是什么时候？当时只有自己一个人吗？"),
        q("他闻到他最讨厌的气味时，会皱眉还是直接走开？"),
        q("他有没有一个从来不对任何人提起的习惯？"),
        q("他被人当面夸奖时，是接受得自然，还是会别扭地岔开话题？"),
        q("他身上哪一处伤是最不愿意被看到的？"),
        q("如果只能保留一样东西陪他到最后，他会留下什么？"),
        q("他答应过别人的事里，有没有一件至今没做到的？"),
        q("他心情最差的时候，会不会刻意对谁更好一点？"),
        q("{他}生气的时候是变安静，还是变吵？"),
        q("{他}会在什么情况下破例，做一件自己平时绝不会做的事？"),
        q("{他}记得住别人的生日吗？记得住谁的？"),
        q("{他}第一次杀人（或第一次做无法挽回的事）之后，睡了多久才睡着？"),
        q("{他}有没有一件事，做了之后从未后悔，但从不主动提起？"),
        q("{他}对「家」这个字的第一反应，是哪一幅画面？"),
        q("{他}被人误解时，会解释吗？解释给谁听？"),
        q("{他}身上有没有一个小动作，是模仿某个人的？"),
        q("{他}最怕被人看见的是哪一面？"),
        q("{他}对陌生人开口的第一句话通常是什么？"),
    )

    private val ocQuestions = listOf(
        q("{他}的名字是谁取的？取名的人现在还活着吗？", "OC"),
        q("{他}身上最不像自己的一处，是什么？", "OC"),
        q("{他}最难改掉的毛病，是别人指出过很多次的吗？", "OC"),
        q("{他}二十五岁和十五岁时，最不一样的地方是什么？", "OC"),
        q("{他}被逼到绝境时，最先放弃的是什么？尊严、还是某个具体的人？", "OC"),
        q("{他}有没有一个自己都不太相信的信念，却一直照着做？", "OC"),
        q("{他}的能力有没有代价？代价是什么时候开始显形的？", "OC"),
        q("{他}最擅长的事，是喜欢做的吗？", "OC"),
    )

    private val relationQuestions = listOf(
        q("{他}和那个人之间，谁先低过头？", "RELATION"),
        q("如果 {他} 和那个人只能有一个活下来，{他}会怎么选？选完之后会怎么活？", "RELATION"),
        q("{他}对那个人的称呼，和对别人有什么不同？", "RELATION"),
        q("{他}和那个人之间有没有一件事，两个人都记得，但谁都不提？", "RELATION"),
        q("那个人做错了事，{他}是当场说穿，还是替他兜着？", "RELATION"),
        q("{他}有多久没和那个人说过话了？最后一次说的是什么？", "RELATION"),
        q("那个人身上，有没有一处 {他} 特别看不惯、却又偷偷学了的？", "RELATION"),
    )

    private val worldQuestions = listOf(
        q("这个世界里，撒谎这件事有代价吗？"),
        q("在这个世界，最不能做的一件事是什么？谁定的这条规矩？"),
        q("普通人一天中最重要的一顿饭是什么时候？吃什么？"),
        q("这个世界里，一个人死了之后，别人会怎么处理他的东西？"),
        q("有没有一个地方，所有身份的人都不许进去？为什么？"),
        q("这个世界的规矩里，哪一条是所有人都表面遵守、私下都在破的？"),
        q("一个外乡人来到这里，最先会注意到什么不对？"),
    )

    private fun q(text: String, scope: String = "ANY") = Question(
        // 内置题用固定 id，换个设备也指向同一道题，不会重复计数
        id = "builtin:" + text.hashCode().toUInt().toString(16),
        text = text,
        scope = scope,
        builtin = true,
    )

    /** 内置题库全量。声明位置必须在四个题库之后，见文件顶部注释 */
    val all: List<Question> = buildList {
        addAll(anyQuestions)
        addAll(ocQuestions)
        addAll(relationQuestions)
        addAll(worldQuestions)
    }
}