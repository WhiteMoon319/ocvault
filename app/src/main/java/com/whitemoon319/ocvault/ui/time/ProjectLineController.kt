package com.whitemoon319.ocvault.ui.time

import com.whitemoon319.ocvault.BuildConfig
import com.whitemoon319.ocvault.OcApp
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.time.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

internal data class TimelinePosition(val first: String?, val offset: Int, val groups: Set<String>,
    val lanes: Set<String>, val day: com.whitemoon319.ocvault.data.model.Stamp?)

internal data class LineState(val project: String = "", val book: ProjectLines? = null,
    val busy: Boolean = false, val problem: Int = 0, val storage: LineStorage = LineStorage.Local, val editingPaused: Boolean = false) {
    val canWrite get() = !busy && !editingPaused && storage != LineStorage.Conflict
}

/** Activity lifetime like the regular TimelineEditor, shared by the shelf, profiles and timeline. */
internal class ProjectLineController(private val app: OcApp, private val scope: CoroutineScope,
    private val project: StateFlow<String>) {
    private val store = ProjectLineStore(app.db, app.repo.uid)
    private val mutable = MutableStateFlow(LineState())
    val state = mutable.asStateFlow()
    private var generation = 0L
    suspend fun deletionSummary(pid: String): Triple<Int, Int, Int>? = try {
        val lines = store.load(pid).lines
        val rounds = lines.count { it.round != null }
        Triple(lines.size - rounds, rounds, lines.sumOf { it.versions.size })
    } catch (cancel: CancellationException) { throw cancel }
      catch (_: Exception) { null }

    suspend fun roundDraft(book: ProjectLines) = store.pendingRound(book)
    private val bookmarks = mutableMapOf<HistoryRef,TimelinePosition>()
    fun bookmark(history: HistoryRef?) = bookmarks[history]
    fun rememberPosition(history: HistoryRef, position: TimelinePosition) {
        bookmarks[history] = position
    }
    private val checkpoint = MutableStateFlow<Int?>(null)
    val point = checkpoint.asStateFlow()
    fun viewPoint(index: Int?) { checkpoint.value = index }
    private val pending = MutableStateFlow<Focus?>(null)
    val destination = pending.asStateFlow()

    private val moment = MutableStateFlow<Triple<HistoryRef, String, Boolean>?>(null)
    val position = moment.asStateFlow()
    fun moveTo(history: HistoryRef, event: String, before: Boolean) {
        if (state.value.book?.active?.history == history) moment.value = Triple(history, event, before)
    }

    fun locate(book: ProjectLines, at: Focus, leave: () -> Unit) {
        run(book, { leave(); pending.value = at }) { it.select(book, at.line) }
    }
    fun arrived(at: Focus) { pending.compareAndSet(at, null) }

    init {
        if (BuildConfig.MULTI_TIMELINE) scope.launch {
            project.collectLatest { pid ->
                load(pid)
                if (pid.isBlank()) return@collectLatest
                // Pull, conflict resolution and a local edit all invalidate this same Room record.
                app.db.items().observeItem(app.repo.uid, TimeTrack.key(pid)).distinctUntilChanged().collect {
                    val start = state.first { !it.busy }
                    if (start.project != pid) return@collect
                    val refreshed = try {
                        withContext(Dispatchers.IO) { start.copy(book = store.load(pid), storage = store.storage(pid), editingPaused = store.editingPaused(pid)) }
                    } catch (cancel: CancellationException) { throw cancel }
                    catch (_: Exception) { start.copy(problem = R.string.lines_changed) }
                    if (project.value == pid) mutable.compareAndSet(start, refreshed)
                }
            }
        }
    }

    private fun load(pid: String) {
        generation++
        checkpoint.value = null
        pending.value = null
        moment.value = null
        mutable.value = LineState(pid)
        if (pid.isNotBlank()) run(null, {}) { store.load(pid) }
    }
    fun retry() = load(project.value)
    fun dismiss() { mutable.value = mutable.value.copy(problem = 0) }

    fun run(expected: ProjectLines, done: () -> Unit = {}, work: suspend (ProjectLineStore) -> ProjectLines) =
        run(expected.projectId, done) {
            if (mutable.value.book != expected) throw TrialConflict()
            work(store)
        }

    private fun run(shown: String?, done: () -> Unit, work: suspend () -> ProjectLines) {
        val start = mutable.value
        if (start.busy || start.project != project.value || shown != null && start.project != shown) return
        val token = generation
        mutable.value = start.copy(busy = true, problem = 0)
        scope.launch {
            val next = try {
                val book = withContext(Dispatchers.Default) { work() }
                LineState(start.project, book, storage = store.storage(start.project), editingPaused = store.editingPaused(start.project))
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (e: Exception) {
                start.copy(problem = when (e) {
                    is TrialConflict -> R.string.lines_changed
                    is TrialFull -> R.string.lines_full
                    is IllegalArgumentException -> R.string.lines_invalid
                    else -> R.string.trial_failed
                })
            }
            if (generation == token && project.value == start.project) {
                if (next.book?.studio?.end != start.book?.studio?.end) checkpoint.value = null
                mutable.value = next
                if (next.problem == 0) done()
            }
        }
    }

    suspend fun knowledge(book: ProjectLines) = try { store.knowledge(book) }
    catch (cancel: CancellationException) { throw cancel }
    catch (_: Exception) { null }

    suspend fun facts(book: ProjectLines, axis: com.whitemoon319.ocvault.data.model.Timeline) =
        withContext(Dispatchers.Default) { store.facts(book, axis) }
    suspend fun review(book: ProjectLines, axis: com.whitemoon319.ocvault.data.model.Timeline) =
        withContext(Dispatchers.Default) { store.review(book, axis) }
    suspend fun history(book: ProjectLines) = store.history(book)
    suspend fun inverse(book: ProjectLines, entry: RevisionEntry) = store.inverse(book,entry)
    suspend fun version(book: ProjectLines, entry: RevisionEntry) = store.version(book,entry)
    suspend fun undoPreview(book: ProjectLines) = withContext(Dispatchers.Default) { store.undoPreview(book) }
    suspend fun exportPacket(book: ProjectLines) = store.exportPacket(book)
    suspend fun enrollmentPreview(book: ProjectLines) = store.enrollmentPreview(book)
    suspend fun packet(book: ProjectLines) = store.packet(book)
    suspend fun saveSingle(packet: TimePacket, name: String) = store.saveSingle(packet,name)
    suspend fun importNew(packet: TimePacket) {
        require(BuildConfig.MULTI_TIMELINE)
        store.install(packet, null)
    }

    private var copying = false
    fun sample(result: (Boolean) -> Unit) {
        if (copying || !BuildConfig.MULTI_TIMELINE) return
        copying = true
        scope.launch {
            val ok = try {
                withContext(Dispatchers.IO) {
                    val selected = app.getSharedPreferences("treaty-reader", 0).getString("line", null)
                    val old = TrialStore.open(app).use { it.load() }
                    store.addSample(old, selected)
                }
                true
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { false }
            finally { copying = false }
            result(ok)
        }
    }
}
