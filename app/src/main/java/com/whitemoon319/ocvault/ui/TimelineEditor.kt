package com.whitemoon319.ocvault.ui
import com.whitemoon319.ocvault.data.repo.VaultRepo
import com.whitemoon319.ocvault.data.repo.EraChange
import com.whitemoon319.ocvault.data.model.DayOrderChange
import com.whitemoon319.ocvault.data.model.PendingEdit
import com.whitemoon319.ocvault.data.model.EventLinks
import com.whitemoon319.ocvault.data.model.CountryReigns
import com.whitemoon319.ocvault.data.model.Relation
import com.whitemoon319.ocvault.data.model.Timeline
import com.whitemoon319.ocvault.data.model.TimelineEvent
import com.whitemoon319.ocvault.data.model.TimelineMath
import com.whitemoon319.ocvault.data.model.Stamp
import com.whitemoon319.ocvault.data.model.WorldEntry
import com.whitemoon319.ocvault.data.model.nowMs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock

class TimelineEditor internal constructor(
    private val repo: com.whitemoon319.ocvault.data.repo.VaultRepo,
    private val scope: kotlinx.coroutines.CoroutineScope,
    private val _timeline: MutableStateFlow<Timeline>,
) {
    internal suspend fun load(project: String) = timelineWrites.withLock { repo.loadTimeline(project) }

    /* ═══════════════════ 时间轴 ═══════════════════ */
    /*
     * 状态（_timeline / timeline）声明在类的前面，和 _settings 放在一起 ——
     * 原因见那里的注释：init 会读它，而属性初始化按源码顺序执行。
     */

    /**
     * 重新读当前企划的时间轴。
     *
     * `timeline` 不做成 Flow<List<...>> 那样的响应式订阅：时间轴一条记录、一个企划
     * 一份，改动全部从 VM 自己的函数进来（没有别的地方会写它）。做成 Flow 只会
     * 多一层「库里变了但界面不知道」的复杂度。
     */
    private val timelineWrites = kotlinx.coroutines.sync.Mutex()

    private val stale = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    internal val staleWrites: kotlinx.coroutines.flow.SharedFlow<Unit> = stale

    private fun commitTimeline(next: Timeline) {
        val expected = _timeline.value
        val stamped = next.copy(updatedAt = nowMs())
        _timeline.value = stamped
        scope.launch {
            timelineWrites.withLock {
                if (!repo.saveTimelineIfCurrent(expected, stamped)) {
                    val latest = repo.loadTimeline(expected.projectId)
                    if (_timeline.value === stamped) {
                        _timeline.value = latest
                        stale.tryEmit(Unit)
                    }
                }
            }
        }
    }

    /**
     * 把某个条目在某一时刻的覆盖层写进去。
     *
     * 时间点模式下角色页的每一次自动保存都走这里。
     *
     * ── 为什么先比一次 ──────────────────────────────────────────
     * 「切到某个时间点」这个动作本身会让草稿重建一次，触发一次自动保存；
     * 如果无脑写，来回切两下时间点就产生一串无意义的版本记录。内容一样就原样返回。
     *
     * 空 overlay + 该时刻没有事件 = 什么都不做：不建一个空事件污染时间轴。
     */
    fun setOverlayAt(targetId: String, stamp: Stamp, overlay: Map<String, String>) {
        val cur = _timeline.value
        val next = TimelineMath.replaceMoment(cur, targetId, stamp, overlay)
        if (next != cur) commitTimeline(next)
    }

    /** Publish immediately for rapid moment switches, but only write the exact timeline the editor saw. */
    internal fun editWorldMoment(
        base: WorldEntry, expected: Timeline, stamp: Stamp, overlay: Map<String, String>,
        failed: () -> Unit,
    ) {
        if (_timeline.value != expected || expected.projectId != base.projectId ||
            TimelineMath.orderKey(expected.eras, stamp) == null) return failed()
        // An empty event can still be an anchor for a chapter or knowledge note. Keep its identity.
        val edited = TimelineMath.replaceMoment(expected, base.id, stamp, overlay, independent = true)
        if (edited == expected) return
        val next = edited.copy(updatedAt = nowMs())
        _timeline.value = next
        scope.launch {
            timelineWrites.withLock {
                if (!repo.saveWorldMoment(base, expected, next)) {
                    val latest = repo.loadTimeline(base.projectId)
                    if (_timeline.value === next) _timeline.value = latest
                    failed()
                }
            }
        }
    }

    /**
     * 确保某一时刻存在一个条目（哪怕它还什么都没写）。
     *
     * 「新增时间点」按钮走这条：用户先声明「我要写 620 年的他」，再往里填。
     * 不建这个空壳的话，选择器里不会出现这一格，用户点了按钮看不到任何反应。
     */
    fun ensureMoment(stamp: Stamp) {
        val cur = _timeline.value
        val k = TimelineMath.orderKey(cur.eras, stamp) ?: return
        if (cur.events.any { TimelineMath.orderKey(cur.eras, it.stamp) == k }) return
        commitTimeline(cur.copy(events = cur.events + TimelineEvent(stamp = stamp)))
    }

    /**
     * 删掉某个条目在某一时刻的覆盖 ——「这个时刻算了吧」。
     *
     * ── 为什么不直接 `deleteTimelineEvent` ──────────────────────
     *
     * 一条事件是「这一刻所有条目的变化」，`overrides` 里可能同时挂着三个角色
     * 和两个世界条目。在角色页点删除，本意只是「这个人这一刻的样子不写了」，
     * 删整条事件会把别人的那一刻一起抹掉，而且他们的数据不会出现在这个页面上，
     * 用户没有机会发现自己误伤。
     *
     * 只摘掉 `targetId` 的覆盖。即使事件看起来已空，也可能被其他资料引用；
     * 要移除事件本身需回时间轴检查关联后确认。
     */
    fun clearMoment(targetId: String, stamp: Stamp) {
        val cur = _timeline.value
        val next = TimelineMath.replaceMoment(cur, targetId, stamp, emptyMap(), clear = true)
        if (next != cur) commitTimeline(next)
    }

    internal suspend fun approveWorld(batch: com.whitemoon319.ocvault.data.roleplay.WorldApproval): Boolean =
        timelineWrites.withLock {
            val current = _timeline.value
            if (current != batch.axis) return@withLock false
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                val saved = repo.approveWorld(batch) ?: return@withContext false
                if (_timeline.value === current) _timeline.value = saved
                true
            }
        }

    internal fun saveDayOrder(change: DayOrderChange, result: (Boolean) -> Unit) = scope.launch {
        timelineWrites.withLock {
            val current = _timeline.value
            if (current != change.shown) return@withLock result(false)
            try {
                val saved = repo.saveDayOrder(change)
                val latest = saved ?: repo.loadTimeline(current.projectId)
                if (_timeline.value === current) _timeline.value = latest
                result(saved != null)
            } catch (error: android.database.sqlite.SQLiteException) {
                result(false)
            }
        }
    }

    internal fun editPending(change: PendingEdit, result: (Boolean) -> Unit) = scope.launch {
        timelineWrites.withLock {
            val current = _timeline.value
            if (current != change.shown) return@withLock result(false)
            val saved = repo.editPending(change)
            val latest = saved ?: repo.loadTimeline(current.projectId)
            if (_timeline.value === current) _timeline.value = latest
            result(saved != null)
        }
    }

    internal fun saveWorkEvent(
        shown: Timeline, original: TimelineEvent?, event: TimelineEvent?, pinTo: String?,
        relations: List<Relation>, tables: List<CountryReigns>, result: (Boolean) -> Unit,
    ) = scope.launch {
        timelineWrites.withLock {
            val current = _timeline.value
            // Never substitute a new preview when a sync or another editor won the lock.
            if (current != shown) return@withLock result(false)
            val links = EventLinks.forEvent(shown.projectId, original?.id.orEmpty(), relations, tables)
            val saved = repo.saveWorkEvent(shown, original, event, pinTo, links)
            if (saved != null && _timeline.value === current) _timeline.value = saved
            result(saved != null)
        }
    }

    internal fun saveEra(change: EraChange, onResult: (Boolean) -> Unit) {
        scope.launch {
            timelineWrites.withLock {
                val current = _timeline.value
                if (current != change.shown) return@withLock onResult(false)
                val next = repo.saveEra(change)
                if (next != null && _timeline.value === current) _timeline.value = next
                onResult(next != null)
            }
        }
    }
}
