package com.whitemoon319.ocvault.ui
import com.whitemoon319.ocvault.data.repo.VaultRepo
import com.whitemoon319.ocvault.data.repo.EraChange
import com.whitemoon319.ocvault.data.model.DateChange
import com.whitemoon319.ocvault.data.model.DateResult
import com.whitemoon319.ocvault.data.model.DayOrderChange
import com.whitemoon319.ocvault.data.model.OrderResult
import com.whitemoon319.ocvault.data.model.PendingEdit
import com.whitemoon319.ocvault.data.model.EventLinks
import com.whitemoon319.ocvault.data.model.CountryReigns
import com.whitemoon319.ocvault.data.model.Relation
import com.whitemoon319.ocvault.data.model.Timeline
import com.whitemoon319.ocvault.data.model.TimelineEvent
import com.whitemoon319.ocvault.data.model.EventEdit
import com.whitemoon319.ocvault.data.model.WorldEntry
import com.whitemoon319.ocvault.data.model.Oc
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

    internal fun submitMoment(edit: EventEdit, changed: Timeline?, base: Oc, failed: () -> Unit): EventEdit? =
        submitMoment(edit, changed, failed) { base.id == edit.target && repo.saveOcMoment(base, edit.expected, it) }

    internal fun submitMoment(edit: EventEdit, changed: Timeline?, base: WorldEntry, failed: () -> Unit): EventEdit? =
        submitMoment(edit, changed, failed) { base.id == edit.target && repo.saveWorldMoment(base, edit.expected, it) }

    /** Publish promptly for rapid editor switches. Never rebase an edit on a different timeline. */
    private fun submitMoment(edit: EventEdit, changed: Timeline?, failed: () -> Unit,
        save: suspend (Timeline) -> Boolean): EventEdit? {
        val expected = edit.expected
        if (_timeline.value != expected || changed == null) return null
        if (changed == expected) return edit
        val next = changed.copy(updatedAt = nowMs())
        _timeline.value = next
        scope.launch {
            timelineWrites.withLock {
                try {
                    if (save(next)) return@withLock
                    val latest = repo.loadTimeline(expected.projectId)
                    if (_timeline.value === next) _timeline.value = latest
                } catch (e: android.database.sqlite.SQLiteException) {
                    if (_timeline.value === next) _timeline.value = expected
                }
                stale.tryEmit(Unit)
                failed()
            }
        }
        return edit.submitted(next)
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

    internal fun saveDate(change: DateChange,
        result: (DateResult) -> Unit) = scope.launch {
        timelineWrites.withLock {
            val current = _timeline.value
            if (current != change.shown.axis) return@withLock result(DateResult.Stale)
            val outcome = try {
                val (status, latest) = repo.saveDateChange(change)
                if (latest != null && _timeline.value === current) _timeline.value = latest
                status
            } catch (error: android.database.sqlite.SQLiteException) {
                DateResult.Storage
            }
            result(outcome)
        }
    }

    internal fun refreshDate(shown: Timeline) = scope.launch {
        timelineWrites.withLock {
            if (_timeline.value != shown) return@withLock
            val latest = try {
                repo.loadTimeline(shown.projectId)
            } catch (error: android.database.sqlite.SQLiteException) {
                return@withLock
            }
            if (_timeline.value == shown) _timeline.value = latest
        }
    }

    internal fun saveDayOrder(change: DayOrderChange, result: (OrderResult) -> Unit) = scope.launch {
        timelineWrites.withLock {
            val current = _timeline.value
            if (current != change.shown) return@withLock result(OrderResult.Stale)
            val outcome = try {
                var reason = OrderResult.Stale
                val saved = repo.saveDayOrder(change) { reason = OrderResult.Conflict }
                val latest = saved ?: repo.loadTimeline(current.projectId)
                if (_timeline.value === current) _timeline.value = latest
                if (saved == null) reason else OrderResult.Saved
            } catch (error: android.database.sqlite.SQLiteException) {
                OrderResult.Storage
            }
            result(outcome)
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
