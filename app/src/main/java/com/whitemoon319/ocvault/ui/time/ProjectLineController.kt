package com.whitemoon319.ocvault.ui.time

import com.whitemoon319.ocvault.BuildConfig
import com.whitemoon319.ocvault.OcApp
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.time.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

internal data class LineState(val project: String = "", val book: ProjectLines? = null,
    val busy: Boolean = false, val problem: Int = 0)

/** Activity lifetime like the regular TimelineEditor, shared by the shelf, profiles and timeline. */
internal class ProjectLineController(private val app: OcApp, private val scope: CoroutineScope,
    private val project: StateFlow<String>) {
    private val store = ProjectLineStore(app.db, app.repo.uid)
    private val mutable = MutableStateFlow(LineState())
    val state = mutable.asStateFlow()
    private var generation = 0L
    private val pending = MutableStateFlow<Focus?>(null)
    val destination = pending.asStateFlow()

    fun locate(book: ProjectLines, at: Focus, leave: () -> Unit) {
        run(book, { leave(); pending.value = at }) { it.select(book, at.line) }
    }
    fun arrived(at: Focus) { pending.compareAndSet(at, null) }

    init {
        if (BuildConfig.MULTI_TIMELINE) scope.launch { project.collect { load(it) } }
    }

    private fun load(pid: String) {
        generation++
        pending.value = null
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
                LineState(start.project, book)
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
                mutable.value = next
                if (next.problem == 0) done()
            }
        }
    }

    suspend fun knowledge(book: ProjectLines) = try { store.knowledge(book) }
    catch (cancel: CancellationException) { throw cancel }
    catch (_: Exception) { null }

    suspend fun packet(book: ProjectLines) = store.packet(book)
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
