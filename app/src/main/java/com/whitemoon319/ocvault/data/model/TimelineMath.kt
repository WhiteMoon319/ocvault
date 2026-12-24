package com.whitemoon319.ocvault.data.model

/**
 * 时间轴的全部计算。
 *
 * 这里只有纯函数 —— 没有 Android、没有 Compose、没有 IO。理由很实际：
 * 年龄差和国祚这种算错一天就全错的逻辑，必须能单独推敲、单独验证；
 * 混进 Composable 之后就只剩「肉眼看看对不对」这一条路。
 *
 * ── 唯一的坐标轴：绝对年 ────────────────────────────────────────
 *
 * 用户看到的是「公元 618 年」「开元 5 年」「第三纪元 12 年」，这些**互相不可比**。
 * 所有比较、相减都先把时间点换成绝对年（[absoluteYear]），算完再换回用户的语言。
 *
 * ── 月日为 0 的含义 ────────────────────────────────────────────
 *
 * 0 = 不知道，不是 1 月 1 日。年龄计算里只有两边都给了月日才做「生日过了没有」
 * 的修正；一边没给就按整年算 —— 宁可差一岁，也不凭一个编出来的日期给出精确答案。
 */
object TimelineMath {

    /** 排序用的复合键：年 × 10000 + 月 × 100 + 日。月日缺省按 0，会排在同年的最前面 */
    private const val MONTH_SCALE = 100L
    private const val YEAR_SCALE = 10_000L

    /** 纪元不存在时回退到第一个 —— 宁可算在默认纪元，也不返回 null 让整页空白 */
    /**
     * 按 id 找纪元。
     *
     * ── 为什么空 id 回退、非空但不认识的不回退 ────────────────
     *
     * `Stamp.eraId` 为空字符串的约定是「用第一个纪元」（只有一个纪元时用户
     * 不必选），这种情况必须回退。
     *
     * 但**非空却找不到**是数据异常：纪元被另一台设备删了、或者导入的 JSON
     * 对不上。这时候回退到第一个纪元，会把「开元三年」当成「公元三年」参与
     * 计算 —— 角色在某一刻的样子静默算错，事后完全看不出来。
     *
     * 返回 null 让调用方自己决定。`absoluteYear` 会跟着返回 null，
     * `overridesAt` 于是跳过这条事件 —— 那里的注释本来就是这么写的，
     * 但之前 `orderKey` 永远不会返回 null，那段防御根本走不到。
     */
    fun eraOf(eras: List<Era>, eraId: String): Era? =
        if (eraId.isEmpty()) eras.firstOrNull()
        else eras.firstOrNull { it.id == eraId }

    /**
     * 时间点 → 绝对年。
     *
     * 公式：`startAbsolute + (year - 1)`。纪元第 1 年就是它的起点本身。
     * 公元 618 年 → 1 + 617 = 618 ✓；第三纪元（起点 3001）1 年 → 3001 ✓。
     */
    fun absoluteYear(eras: List<Era>, stamp: Stamp): Long? {
        val era = eraOf(eras, stamp.eraId) ?: return null
        return try {
            Math.addExact(era.startAbsolute, Math.subtractExact(stamp.year, 1L))
        } catch (_: ArithmeticException) { null }
    }

    /** 排序/比较键。纪元未知时返回 null，调用方应当跳过这条而不是当成 0 */
    fun orderKey(eras: List<Era>, stamp: Stamp): Long? {
        val y = absoluteYear(eras, stamp) ?: return null
        val m = stamp.month.coerceIn(0, 12)
        val d = stamp.day.coerceIn(0, 31)
        return try {
            Math.addExact(Math.multiplyExact(y, YEAR_SCALE), m * MONTH_SCALE + d)
        } catch (_: ArithmeticException) { null }
    }

    /**
     * 两个时间点之间差多少年。
     *
     * 用于国祚（建立 → 灭亡）和「至今」。**只数整年**：618 到 630 是 12 年，
     * 中间有没有跨具体的某一天不影响「国祚 12 年」这个说法。
     */
    fun yearsBetween(eras: List<Era>, from: Stamp, to: Stamp): Long? {
        val a = absoluteYear(eras, from) ?: return null
        val b = absoluteYear(eras, to) ?: return null
        return b - a
    }

    /**
     * 某人在某一刻多大，考虑卒年。
     *
     * ── 为什么包一层，不直接把 [ageYears] 拿去用 ────────────────
     *
     * ageYears 处理的是「生日还没到就减一岁」这类精度问题，它不知道卒年。
     * 而时间轴上报年龄必须考虑卒年：不封顶的话，看公元 900 年的事件时，
     * 公元 626 年就死了的人会显示 274 岁。
     *
     * 封顶的做法是「把目标时刻截到卒年，再交给 ageYears」—— 月日那套
     * 逻辑一行都不用重复写。
     */
    fun ageAt(eras: List<Era>, birth: Stamp?, death: Stamp?, at: Stamp): Int? {
        val b = birth ?: return null
        val target = if (death != null) {
            val d = absoluteYear(eras, death)
            val t = absoluteYear(eras, at)
            if (d != null && t != null && t > d) death else at
        } else {
            at
        }
        return ageYears(eras, b, target)
    }

    /**
     * 年龄。
     *
     * 规则：
     *   1. 目标时间早于出生 → null（还没出生，显示「—」，不是 0 岁）
     *   2. 两边都给了月（且出生给了日）→ 还没过生日就减一岁
     *   3. 任一边缺月日 → 按整年差算
     *
     * 第 3 条是有意的取舍。举个具体例子：生日是公元 600 年 6 月 18 日，
     * 目标点是「公元 620 年」（月日未知，因为用户只记到年）——
     * 这时答案是 20 岁，而不是「19 岁（如果那天在 6 月 18 日之前）」。
     * 给一个确定的 20，比给一个「可能 19 可能 20」的区间更有用。
     */
    fun ageYears(eras: List<Era>, birth: Stamp, at: Stamp): Int? {
        val born = absoluteYear(eras, birth) ?: return null
        val now = absoluteYear(eras, at) ?: return null
        if (now < born) return null
        var age = now - born
        if (birth.month > 0 && at.month > 0) {
            val beforeBirthday = at.month < birth.month ||
                (at.month == birth.month && birth.day > 0 && at.day > 0 && at.day < birth.day)
            if (beforeBirthday) age -= 1
        }
        return age.coerceAtLeast(0).toInt()
    }

    // A field created at a previous moment has a generated id "ov-<name>".
    // Fold later edits into its creation entry so projection cannot resurrect it.
    private fun mergeFields(acc: MutableMap<String, String>, changes: Map<String, String>) {
        changes.forEach { (key, value) ->
            val added = when {
                key.startsWith("f:ov-") -> "+" + key.removePrefix("f:ov-")
                key.startsWith("-ov-") -> "+" + key.removePrefix("-ov-")
                else -> null
            }
            when {
                added == null || added !in acc -> acc[key] = value
                key.startsWith(KEY_FIELD_DEL) -> acc.remove(added)
                else -> acc[added] = value
            }
        }
    }

    /** Project the whole cast with one chronological traversal, before searching or sorting. */
    fun castAt(ocs: List<Oc>, timeline: Timeline, at: Stamp?): List<Oc> {
        val key = at?.let { orderKey(timeline.eras, it) } ?: return ocs
        val changes = mutableMapOf<String, MutableMap<String, String>>()
        for (event in sorted(timeline.eras, timeline.events)) {
            val time = orderKey(timeline.eras, event.stamp) ?: continue
            if (time > key) break
            event.overrides.forEach { (id, fields) ->
                mergeFields(changes.getOrPut(id) { linkedMapOf() }, fields)
            }
        }
        return ocs.map { oc -> changes[oc.id]?.let { applyOverrides(oc, it) } ?: oc }
    }

    fun replaceMoment(timeline: Timeline, target: String, stamp: Stamp,
                      overlay: Map<String, String>, clear: Boolean = false, independent: Boolean = false): Timeline {
        val key = orderKey(timeline.eras, stamp) ?: return timeline
        val same = timeline.events.filter { orderKey(timeline.eras, it.stamp) == key }
        val owner = same.filter { target in it.overrides }.maxByOrNull { it.id }
            ?: if (independent) null else same.maxByOrNull { it.id }
        if (owner == null) {
            if (overlay.isEmpty()) return timeline
            val event = TimelineEvent(stamp = stamp, overrides = mapOf(target to overlay))
            return timeline.copy(events = timeline.events + event)
        }
        // Keep existing fields on their original event when several events share a stamp.
        val lastOwner = mutableMapOf<String, String>()
        same.sortedBy { it.id }.forEach { event ->
            event.overrides[target].orEmpty().keys.forEach { lastOwner[it] = event.id }
        }
        val events = timeline.events.mapNotNull { event ->
            if (orderKey(timeline.eras, event.stamp) != key) return@mapNotNull event
            val fields = event.overrides[target].orEmpty().filterKeys { it in overlay }.toMutableMap()
            overlay.forEach { (key, value) ->
                if ((lastOwner[key] ?: owner.id) == event.id) fields[key] = value
            }
            val next = if (fields.isEmpty()) event.overrides - target
                else event.overrides + (target to fields)
            if (next == event.overrides && !(clear && event.id == owner.id)) return@mapNotNull event
            if (clear && next.isEmpty() && event.title.isBlank() && event.note.isBlank() &&
                event.action.isBlank() && event.group.isBlank() && event.actorIds.isEmpty() &&
                event.causeIds.isEmpty() && timeline.events.none { event.id in it.causeIds }) {
                return@mapNotNull null
            }
            event.copy(overrides = next, updatedAt = nowMs())
        }
        return timeline.copy(events = events)
    }

    /**
     * 某一时刻，某个条目的**状态覆盖**（累加值）。
     *
     * ── 为什么是「累加」而不是「取最近一条」 ────────────────────
     * 原来的实现只取 ≤ 目标时刻的最后一条事件，于是：
     *
     * ```
     * 618 年：{ role: 皇子 }
     * 630 年：{ name: 李二郎 }        ← 只写了改名
     * 查 640 年 → { name: 李二郎 }     ← role 掉回基线「主角」，错
     * ```
     *
     * 用户写第二条时想的是「在 618 那条的基础上，只改名字」。所以正确语义是
     * 把 ≤ 目标时刻的所有覆盖**按时间顺序叠上去**，后写的同名字段覆盖先写的。
     *
     * 这也正是「增量存储 + 各时间点分开存」能成立的原因：每条事件只记自己带了
     * 什么变化，读的时候才合成完整形态。
     *
     * 目标时刻早于所有事件 → 空 map，表示「还是基线形态」。
     */
    fun overridesAt(
        eras: List<Era>,
        events: List<TimelineEvent>,
        at: Stamp,
        targetId: String,
    ): Map<String, String> {
        val atKey = orderKey(eras, at) ?: return emptyMap()
        val acc = LinkedHashMap<String, String>()
        sorted(eras, events).forEach { e ->
            /*
             * 时刻落在已删除的纪元上 → 这个事件没有可用的时间坐标，跳过。
             *
             * 它仍然会出现在时间轴页面上（`sorted` 把它排在末尾），只是不参与
             * 「某一刻长什么样」的合成 —— 一个没有坐标的时刻，没法判断它在目标
             * 时刻之前还是之后，硬塞进去只会得到随机结果。
             *
             * 如果用户重建了同名纪元，坐标会重新对上，它自动恢复参与计算。
             */
            val k = orderKey(eras, e.stamp) ?: return@forEach
            if (k <= atKey) e.overrides[targetId]?.let { mergeFields(acc, it) }
        }
        return acc
    }

    /**
     * 事件按时间升序。
     *
     * 坐标算不出来的（纪元被删了）排在末尾 —— 排序上不丢弃，是为了让时间轴页面
     * 仍然把它们显示出来；但计算「某一刻的形态」时会被 [overridesAt] 跳过，
     * 两条路径对这种情况的处理**不同且有意不同**。
     */
    fun sorted(eras: List<Era>, events: List<TimelineEvent>): List<TimelineEvent> =
        events.sortedWith(
            compareBy({ orderKey(eras, it.stamp) ?: Long.MAX_VALUE }, { it.id })
        )

    /* ═════════════════════ 人物生平 ═════════════════════ */

    /**
     * 把一个角色的生平拼成一篇纯文本。
     *
     * ── 为什么放在这里而不是 UI ────────────────────────────────
     *
     * 它只是数据组织：角色 + 参与的事件 → 一段文字。不碰 Compose、不碰数据库，
     * 所以能单测，也能被别处复用（比如将来导成 docx）。
     *
     * ── 收什么、不收什么 ──────────────────────────────────────
     *
     * 只收**和他有关**的事件：他在场（`actorIds`），或者这一刻他的状态变了
     * （`overrides` 里有他）。时间轴上别的千军万马跟他无关，塞进来就不叫
     * 「他的生平」了。
     *
     * ── 为什么直接写中文 ──────────────────────────────────────
     *
     * 生成出来的是一篇**文章正文**，不是界面文案。走 `tr()` 会让「切换雅言」
     * 把这个人的生平也一起改掉 —— 那是他写的东西，不是 App 的话术。
     */
    fun biographyOf(eras: List<Era>, events: List<TimelineEvent>, oc: Oc): String {
        val name = oc.name.ifBlank { "未命名" }
        val sb = StringBuilder()

        sb.append(name)
        if (oc.subtitle.isNotBlank()) sb.append("，").append(oc.subtitle)
        sb.append("\n\n")

        val birthLabel = oc.birth?.let { timelineStampLabel(eras, it) }
        val death = oc.death
        val deathLabel = death?.let { timelineStampLabel(eras, it) }
        when {
            birthLabel != null && death != null && deathLabel != null -> {
                val age = ageAt(eras, oc.birth, death, death)
                sb.append("生于").append(birthLabel).append("，卒于").append(deathLabel)
                if (age != null) sb.append("，年").append(age)
                sb.append("。\n\n")
            }
            birthLabel != null -> sb.append("生于").append(birthLabel).append("。\n\n")
            else -> Unit
        }

        val related = sorted(
            eras,
            events.filter { e -> e.overrides.containsKey(oc.id) || oc.id in e.actorIds },
        )

        if (related.isEmpty()) {
            sb.append("（时间轴上还没有关于").append(name).append("的事件。）\n")
            return sb.toString()
        }

        related.forEach { e ->
            sb.append("【").append(timelineStampLabel(eras, e.stamp)).append("】")
            if (e.title.isNotBlank()) sb.append(" ").append(e.title)
            sb.append("\n")

            if (oc.id in e.actorIds && e.action.isNotBlank()) {
                sb.append("· ").append(e.action).append("\n")
            }

            /*
             * 他变成了什么。
             *
             * 用 deltaAt 而不是直接读 overrides：后者是「这一刻设成了 X」，
             * 读者想知道的是「从什么变成了什么」。
             */
            deltaAt(eras, events, e)
                .filter { it.targetId == oc.id }
                .forEach { ch ->
                    sb.append("· ").append(fieldLabelOf(oc, ch.key)).append("：")
                    if (ch.from.isBlank()) {
                        sb.append(ch.to)
                    } else {
                        sb.append(ch.from).append(" → ").append(ch.to)
                    }
                    sb.append("\n")
                }

            if (e.note.isNotBlank()) sb.append("· ").append(e.note).append("\n")
            sb.append("\n")
        }

        return sb.toString().trimEnd() + "\n"
    }

    /**
     * 覆盖表里的字段 key → 人话。
     *
     * 只用于生成的文章正文，所以是固定的中文（理由见 [biographyOf]）。
     */
    private fun fieldLabelOf(oc: Oc, key: String): String = when {
        key == "name" -> "名字"
        key == "subtitle" -> "定位"
        key == "role" -> "身份"
        key == "colorArgb" -> "主题色"
        key == "avatar" -> "头像"
        key == "projectId" -> "所属企划"
        key.startsWith("f:") ->
            oc.fields.firstOrNull { "f:" + it.id == key }?.name?.takeIf { it.isNotBlank() } ?: "字段"
        key.startsWith("+") -> key.removePrefix("+")
        key.startsWith("-") -> "移除"
        else -> key
    }

    /**
     * 某条目在时间轴上出现过的所有时刻 —— UI 用来显示「他一生的关键节点」。
     */
    fun momentsOf(eras: List<Era>, events: List<TimelineEvent>, targetId: String): List<TimelineEvent> =
        sorted(eras, events.filter { it.overrides.containsKey(targetId) })
    /* ══════════════ 覆盖键的约定 ══════════════
     *
     * 前三个是内置字段，直接写字段名；其余以符号开头，用符号区分「改一个已有
     * 字段」和「增删一个字段」—— 只写名字的话，`性格` 到底是改第三条字段
     * 还是新加一条，没法区分。
     */
    const val KEY_NAME = "name"
    const val KEY_SUBTITLE = "subtitle"
    const val KEY_ROLE = "role"
    /** 自由补充（不对应任何条目），时间轴卡片单独渲染 */
    const val KEY_FREE = "_free"
    /** `f:<OcField.id>` → 把这个字段的值改成覆盖值 */
    const val KEY_FIELD_EDIT = "f:"
    /** `+<字段名>` → 新增一个字段 */
    const val KEY_FIELD_ADD = "+"
    /** `-<OcField.id>` → 删除这个字段 */
    const val KEY_FIELD_DEL = "-"

    /**
     * 基线 + 覆盖 → 那一刻的「虚拟角色」。
     *
     * 返回的是一个 `Oc` 副本，`id` 不变 —— 它仍然是同一个人，只是某个时刻的形态。
     * 不要把它写回库：覆盖是独立的，永远只存在事件里。
     *
     * 顺序必须是 删 → 改 → 增：
     *   · 先删：如果同一层覆盖里既删又改同一个字段，以删为准；
     *   · 后增：新增字段的 id 由名字决定（`ov-<字段名>`），所以反复应用得到
     *     同一个 id，Compose 不会因为每帧换 key 而丢掉输入框焦点。
     */
    fun applyOverrides(base: Oc, ov: Map<String, String>): Oc {
        if (ov.isEmpty()) return base
        var fields = base.fields

        val gone = ov.keys
            .filter { it.startsWith(KEY_FIELD_DEL) }
            .map { it.removePrefix(KEY_FIELD_DEL) }
            .toSet()
        if (gone.isNotEmpty()) fields = fields.filterNot { it.id in gone }

        val edit = ov.filterKeys { it.startsWith(KEY_FIELD_EDIT) }
        if (edit.isNotEmpty()) {
            fields = fields.map { f ->
                val v = edit[KEY_FIELD_EDIT + f.id] ?: return@map f
                f.copy(value = v)
            }
        }

        ov.forEach { (k, v) ->
            if (!k.startsWith(KEY_FIELD_ADD)) return@forEach
            val nm = k.removePrefix(KEY_FIELD_ADD)
            if (nm.isBlank()) return@forEach
            val fid = "ov-$nm"
            fields = fields.filterNot { it.id == fid } + OcField(id = fid, name = nm, value = v)
        }

        return base.copy(
            name = ov[KEY_NAME] ?: base.name,
            subtitle = ov[KEY_SUBTITLE] ?: base.subtitle,
            role = ov[KEY_ROLE] ?: base.role,
            fields = fields,
        )
    }

    /** 一处字段变化。`from` 为空字符串 = 之前没被覆盖过（基线值或本来就没有） */
    data class FieldChange(
        val targetId: String,
        val key: String,
        val from: String,
        val to: String,
    )

    /**
     * 某条事件相对「它之前的所有时刻」的净变更 —— 时间轴页的摘要就靠它。
     *
     * 只认**严格早于**该事件的事件：同一时刻的多条事件之间谁也不比谁早，
     * 互相当作基线会算出一堆假变化。
     *
     * 值没变的不返回：用户复制一条事件改个标题，不该让整条轴多出十几行「没变」。
     */
    fun deltaAt(
        eras: List<Era>,
        events: List<TimelineEvent>,
        event: TimelineEvent,
    ): List<FieldChange> {
        val key = orderKey(eras, event.stamp) ?: return emptyList()
        val before = HashMap<String, MutableMap<String, String>>()
        sorted(eras, events).forEach { e ->
            val k = orderKey(eras, e.stamp) ?: return@forEach
            if (k >= key) return@forEach
            e.overrides.forEach { (t, ov) ->
                mergeFields(before.getOrPut(t) { HashMap() }, ov)
            }
        }
        val out = ArrayList<FieldChange>()
        event.overrides.forEach { (t, ov) ->
            ov.forEach { (k, v) ->
                val from = before[t]?.get(k).orEmpty()
                if (from != v) out.add(FieldChange(t, k, from, v))
            }
        }
        return out
    }

    /* 世界条目的覆盖键。和角色的分开命名 —— 同一个 targetId 只会是一种东西，
       但字段名撞了就分不清「title 是国号还是角色名」。 */
    const val KEY_TITLE = "title"
    const val KEY_CONTENT = "content"
    const val KEY_CATEGORY = "category"

    /**
     * 世界条目的「那一刻」。
     *
     * 标题、概述、类型和分区正文可单独覆盖。分区结构归基线，按 ID 寻址。
     * [WorldEntry.founded] / [WorldEntry.ended] 不参与覆盖 —— 它们描述的是这个
     * 条目本身的存续区间，不是「某一刻它长什么样」。给国号做时间切片的正确做法是
     * 在 content 里写「618 年改国号为唐」，或者另建一个条目。
     */
    fun applyOverrides(base: WorldEntry, ov: Map<String, String>): WorldEntry {
        if (ov.isEmpty()) return base
        return base.copy(
            title = ov[KEY_TITLE] ?: base.title,
            content = ov[KEY_CONTENT] ?: base.content,
            category = ov[KEY_CATEGORY] ?: base.category,
            sections = base.sections.map { section ->
                ov[section.key]?.let { section.copy(body = it) } ?: section
            },
        )
    }

    /** 世界条目的差异，规则同角色的那份 */
    fun overlayDiff(
        base: WorldEntry,
        prev: Map<String, String>,
        draft: WorldEntry,
    ): Map<String, String> {
        val cur = applyOverrides(base, prev)
        val out = LinkedHashMap<String, String>()
        if (draft.title != cur.title) out[KEY_TITLE] = draft.title
        if (draft.content != cur.content) out[KEY_CONTENT] = draft.content
        if (draft.category != cur.category) out[KEY_CATEGORY] = draft.category
        val byId = cur.sections.associateBy { it.id }
        draft.sections.forEach { section ->
            val before = byId[section.id] ?: return@forEach
            if (section.body != before.body) out[section.key] = section.body
        }
        return out
    }

    /**
     * 把一份草稿压成「这一刻的覆盖层」。
     *
     * [prev] 是**排除本刻事件之后**、该时刻的累加覆盖 —— 也就是「这一刻之前他长什么样」。
     * 只写和它不同的字段：用户改了一个字，结果要是一个字，不是整份快照。
     * 否则下一个时刻继承下来的东西会越滚越大，改一次就再也回不去了。
     *
     * 字段名变了转成「删 + 增」：覆盖层的值是一个字符串，塞不下「名字也变了」。
     *
     * 返回空 map 是合法的，表示「这一刻和上一刻没有区别」。
     */
    fun overlayDiff(base: Oc, prev: Map<String, String>, draft: Oc): Map<String, String> {
        val cur = applyOverrides(base, prev)
        val out = LinkedHashMap<String, String>()
        if (draft.name != cur.name) out[KEY_NAME] = draft.name
        if (draft.subtitle != cur.subtitle) out[KEY_SUBTITLE] = draft.subtitle
        if (draft.role != cur.role) out[KEY_ROLE] = draft.role

        val before = cur.fields.associateBy { it.id }
        val after = draft.fields.associateBy { it.id }
        /* 删掉的：先记下来，同名的「删 + 增」会覆盖它 */
        cur.fields.forEach { f -> if (f.id !in after) out[KEY_FIELD_DEL + f.id] = "" }
        draft.fields.forEach { f ->
            val old = before[f.id]
            when {
                old == null -> out[KEY_FIELD_ADD + f.name] = f.value
                old.name != f.name -> {
                    out[KEY_FIELD_DEL + f.id] = ""
                    out[KEY_FIELD_ADD + f.name] = f.value
                }
                old.value != f.value -> out[KEY_FIELD_EDIT + f.id] = f.value
            }
        }
        return out
    }

    /**
     * 把这个角色的时间线压成一段给模型看的文字。
     *
     * 只列**变化了的字段**，不列每刻的全貌：模型要判断的是「变化合不合理」，
     * 给它十份完整快照只会把 token 花在重复上。
     *
     * 每行标上相对上一刻的年差 —— 「+12 年」这种信号模型很敏感，
     * 一串裸的年号它反而不敏感。
     *
     * 用固定中文而不是 tr()：这段文字是给模型吃的，不是给人看的，
     * 跟着文风开关变来变去只会让 prompt 不稳定。
     */
    fun timelineDigest(eras: List<Era>, events: List<TimelineEvent>, oc: Oc): String {
        val moments = momentsOf(eras, events, oc.id)
        if (moments.isEmpty()) return ""
        val sb = StringBuilder()
        sb.append("角色：").append(oc.name.ifBlank { "（未命名）" }).append('\n')
        oc.birth?.let { sb.append("出生：").append(digestLabel(eras, it)).append('\n') }
        var prev = oc.birth?.let { absoluteYear(eras, it) }
        moments.forEach { ev ->
            val changes = deltaAt(eras, events, ev).filter { it.targetId == oc.id }
            if (changes.isEmpty()) return@forEach
            val y = absoluteYear(eras, ev.stamp)
            val gap = if (prev != null && y != null) "（+${y - prev} 年）" else ""
            sb.append(digestLabel(eras, ev.stamp)).append(gap).append("  ")
            sb.append(changes.joinToString("；") { "${digestField(oc, it.key)}=${it.to}" })
            sb.append('\n')
            if (y != null) prev = y
        }
        return sb.toString()
    }

    /**
     * 时间点的中文写法。给模型和提示语用，不走 i18n —— 它是数据描述，不是界面文案。
     */
    fun timelineStampLabel(eras: List<Era>, st: Stamp): String = digestLabel(eras, st)

    /** 时间点的中文写法，只给模型看 */
    private fun digestLabel(eras: List<Era>, st: Stamp): String {
        val era = eraOf(eras, st.eraId)?.name.orEmpty()
        val m = if (st.month > 0) "${st.month}月" else ""
        val d = if (st.day > 0) "${st.day}日" else ""
        return "$era${st.year}年$m$d"
    }

    /** 覆盖键 → 人话。模型读得懂 `f:f2` 才有鬼 */
    private fun digestField(oc: Oc, key: String): String = when {
        key == KEY_NAME -> "名字"
        key == KEY_SUBTITLE -> "定位"
        key == KEY_ROLE -> "角色定位"
        key.startsWith(KEY_FIELD_EDIT) -> {
            val id = key.removePrefix(KEY_FIELD_EDIT)
            oc.fields.firstOrNull { it.id == id }?.name ?: "字段"
        }
        key.startsWith(KEY_FIELD_ADD) -> key.removePrefix(KEY_FIELD_ADD)
        key.startsWith(KEY_FIELD_DEL) -> "（删除字段）"
        else -> key
    }

    /**
     * 解析关系实际的生效区间。
     *
     * 事件关联优先：起 / 止若绑定了事件，就以事件的 stamp 为准 —— 事件改期时关系
     * 自动跟随，不需要作者回头改每一条关系。事件被删或时刻不可算时，对应端标记
     * stale，界面必须提示作者确认，不静默把「起于某事件」当成「一开始就存在」。
     */
    data class RelationSpan(
        val since: Stamp?,
        val until: Stamp?,
        val startEventTitle: String? = null,
        val endEventTitle: String? = null,
        val staleStart: Boolean = false,
        val staleEnd: Boolean = false,
    )

    fun relationSpan(eras: List<Era>, events: List<TimelineEvent>, rel: Relation): RelationSpan {
        val byId = events.associateBy { it.id }
        val startEvent = rel.startEventId?.let { byId[it] }
        val endEvent = rel.endEventId?.let { byId[it] }
        val staleStart = rel.startEventId != null &&
            (startEvent == null || orderKey(eras, startEvent.stamp) == null)
        val staleEnd = rel.endEventId != null &&
            (endEvent == null || orderKey(eras, endEvent.stamp) == null)
        return RelationSpan(
            since = if (rel.startEventId == null) rel.since else startEvent?.stamp,
            until = if (rel.endEventId == null) rel.until else endEvent?.stamp,
            startEventTitle = startEvent?.title?.takeIf { it.isNotBlank() },
            endEventTitle = endEvent?.title?.takeIf { it.isNotBlank() },
            staleStart = staleStart,
            staleEnd = staleEnd,
        )
    }

    /**
     * 这段关系在某一时刻存在吗。
     *
     * 两端都可以不填（= 不限）。判断用半开区间 `[since, until)`：
     * 「到 630 年为止」意味着 630 那年起就没了，这符合中文「至贞观四年」的语义。
     *
     * 时间点算不出来（纪元被删）时返回 `true` —— 宁可多画一条线，
     * 也不要在用户眼里把关系凭空弄丢。
     */
    fun relationActiveAt(
        eras: List<Era>,
        events: List<TimelineEvent>,
        rel: Relation,
        at: Stamp,
    ): Boolean {
        val k = orderKey(eras, at) ?: return true
        val span = relationSpan(eras, events, rel)
        span.since?.let { s -> orderKey(eras, s)?.let { if (k < it) return false } }
        span.until?.let { u -> orderKey(eras, u)?.let { if (k >= it) return false } }
        return true
    }

}
