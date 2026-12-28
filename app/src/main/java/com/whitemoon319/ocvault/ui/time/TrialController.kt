package com.whitemoon319.ocvault.ui.time

import android.app.Application
import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.runtime.*
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.time.*
import com.whitemoon319.ocvault.data.webdav.DavException
import kotlinx.coroutines.*

internal enum class Page { Story, Compare, Fork, Edit, Versions, Copies, Dav, Preview }

internal class TrialController(app: Application, private val store: TrialStore, preferenceFile: String) : AndroidViewModel(app) {
    constructor(app: Application) : this(app, TrialStore.open(app), "treaty-reader")
    private val preferences = app.getSharedPreferences(preferenceFile, 0)
    private val resolver = app.contentResolver
    var book by mutableStateOf<TrialBook?>(null)
        private set
    var selected by mutableStateOf(preferences.getString("line", null))
        private set
    var page by mutableStateOf(Page.Story)
        private set
    var busy by mutableStateOf(false)
        private set
    @get:StringRes var notice by mutableIntStateOf(0)
        private set
    var preview by mutableStateOf<TrialBook?>(null)
        private set
    var plan by mutableStateOf<TrialSync.Plan?>(null)
        private set
    var editing by mutableStateOf<Outcome?>(null)
        private set

    init { reload() }
    override fun onCleared() { store.close() }

    private fun <T> task(
        @StringRes failure: Int = R.string.trial_failed, block: suspend () -> T, done: (T) -> Unit,
    ) {
        if (busy) return
        busy = true
        notice = 0
        viewModelScope.launch {
            try {
                done(withContext(Dispatchers.IO) { block() })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notice = when {
                    e is TrialConflict || e is DavException && e.isPreconditionFailed -> R.string.trial_conflict
                    e is TrialFull -> R.string.trial_full
                    else -> failure
                }
            } finally { busy = false }
        }
    }

    fun go(target: Page) {
        if (busy) return
        preview = null
        plan = null
        editing = null
        notice = 0
        page = target
    }

    private fun pick(id: String) {
        selected = id
        preferences.edit { putString("line", id) }
    }
    fun select(track: StoryTrack) {
        if (busy) return
        pick(track.id)
        notice = 0
    }
    fun edit(from: Outcome?) {
        if (busy) return
        go(Page.Edit)
        editing = from
    }
    private fun show(next: TrialBook, id: String?, @StringRes message: Int) {
        book = next
        pick(id?.takeIf { next.find(it) != null } ?: next.main.id)
        editing = null
        preview = null
        plan = null
        page = Page.Story
        notice = message
    }
    fun reload() = task(block = { store.load() }) { show(it, selected, 0) }
    fun fork(before: TrialBook, name: String, cut: TimeAnchor) = task(block = { store.fork(before, name, cut) }) { next ->
        show(next, next.tracks.single { before.find(it.id) == null }.id, R.string.trial_fork_done)
    }
    fun write(track: StoryTrack, value: Outcome) = task(block = { store.write(track, value) }) {
        show(it, track.id, R.string.trial_saved)
    }
    fun backup(before: TrialBook) = task(block = { store.saveBackup(before) }) { notice = R.string.trial_backed }

    fun export(uri: Uri) {
        val snapshot = book ?: return
        task(block = {
            val bytes = TrialArchive.encode(snapshot)
            checkNotNull(resolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
            check(checkNotNull(resolver.openInputStream(uri)).use(TrialArchive::read) == snapshot)
        }) { notice = R.string.trial_exported }
    }

    fun review(uri: Uri? = null) = task(R.string.trial_invalid, {
        val from = if (uri == null) store.readBackup()
            else checkNotNull(resolver.openInputStream(uri)).use(TrialArchive::read)
        from?.let { TrialStore.stage(getApplication(), it) }
    }) {
        if (it == null) notice = R.string.trial_none else {
            preview = it
            page = Page.Preview
        }
    }

    fun checkDav(before: TrialBook, address: String, user: String, password: String) = task(R.string.trial_dav_error, {
        check(before == store.load())
        val result = TrialSync.connect(address, user, password).preview(before)
        TrialStore.stage(getApplication(), result.next)
        result
    }) {
        plan = it
        preview = it.next
        page = Page.Preview
    }

    fun confirm(only: String?) {
        val before = book ?: return
        val candidate = preview ?: return
        val sync = plan
        task(if (sync == null) R.string.trial_failed else R.string.trial_dav_error, {
            if (before != store.load()) throw TrialConflict()
            if (sync != null) check(only == null && sync.local == before && sync.confirm() == candidate)
            val next = if (only == null) candidate
                else TrialStore.stage(getApplication(), before.restoreBranch(candidate, only))
            store.replace(before, next, sync != null)
        }) { show(it, only ?: selected, if (sync == null) R.string.trial_restored else R.string.trial_synced) }
    }
}
