package com.whitemoon319.ocvault.ui.article

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import com.whitemoon319.ocvault.ui.roleplay.guardedExit
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.Spacing

private enum class PlanType(val label: Int) {
    All(R.string.work_all), Chapter(R.string.work_by_chapter), Event(R.string.work_by_event),
    Character(R.string.work_by_oc), General(R.string.work_by_general),
}

private val WorkPlan.kind get() = when {
    eventId != null -> PlanType.Event
    ocId != null -> PlanType.Character
    else -> PlanType.General
}

@Composable
internal fun WorkOutlines(
    work: StoryWork?, chapters: List<Article>, people: List<Oc>, timeline: Timeline,
    adding: Boolean, close: () -> Unit, update: ((StoryWork) -> StoryWork) -> Unit,
    editChapter: (Article) -> Unit, createChapter: () -> Unit,
) {
    var category by rememberSaveable { mutableStateOf(PlanType.All) }
    var note by remember { mutableStateOf<WorkPlan?>(null) }
    var summary by remember { mutableStateOf(false) }
    var choose by remember { mutableStateOf(false) }
    var localAdd by remember { mutableStateOf(false) }
    val filter = if (work == null) PlanType.Chapter else category
    val showGeneral = filter == PlanType.All || filter == PlanType.General
    val showChapters = filter == PlanType.All || filter == PlanType.Chapter
    val outlines = chapters.filter { showChapters && it.chapterOutline.isNotBlank() }
    val plans = work?.plans.orEmpty().filter { filter == PlanType.All || it.kind == filter }
    val ocLabels = people.ocOptions().toMap()
    val eventLabels = timeline.eventOptions().toMap()
    if (work != null) WorkFilters(PlanType.entries.map { it.label }, filter.ordinal) { category = PlanType.entries[it] }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
        if (showGeneral && work != null && work.outline.isNotBlank()) item {
            NoteRow(tr(R.string.work_plan), work.outline) { summary = true }
        }
        items(outlines, key = { it.id }) { a ->
            NoteRow(listOf(a.book, a.title.ifBlank { tr(R.string.art_untitled) }).filter { it.isNotBlank() }
                .joinToString(" › "), a.chapterOutline, tr(R.string.work_by_chapter)) { editChapter(a) }
        }
        items(plans, key = { it.id }) { n ->
            val source = when {
                n.ocId != null -> ocLabels[n.ocId] ?: tr(R.string.chapter_missing_cast)
                n.eventId != null -> eventLabels[n.eventId] ?: tr(R.string.work_event_gone)
                else -> null
            }
            NoteRow(n.title, n.text, listOfNotNull(tr(n.kind.label), source).joinToString(" · ")) { note = n }
        }
        if (outlines.isEmpty() && plans.isEmpty() && (!showGeneral || work?.outline.isNullOrBlank())) item {
            WorkEmpty(R.string.work_no_plan, R.string.work_add_plan) { localAdd = true }
        }
    }
    fun dismiss() { localAdd = false; close() }
    if (adding || localAdd) {
        val types = when (filter) {
            PlanType.All -> listOf(R.string.work_plan) + PlanType.entries.drop(1).map { it.label }
            PlanType.General -> listOf(R.string.work_plan, R.string.work_by_general)
            else -> listOf(filter.label)
        }
        if (types.size == 1 && filter == PlanType.Chapter) {
            LaunchedEffect(Unit) { dismiss(); choose = true }
        } else if (types.size == 1) {
            LaunchedEffect(Unit) { dismiss(); note = WorkPlan() }
        } else OcDialog(onDismissRequest = ::dismiss, title = { Text(tr(R.string.work_add_plan)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    types.forEach { label ->
                        Text(tr(label), Modifier.fillMaxWidth().clickable {
                            dismiss()
                            when (label) {
                                R.string.work_plan -> summary = true
                                R.string.work_by_chapter -> choose = true
                                else -> {
                                    category = PlanType.entries.first { it.label == label }
                                    note = WorkPlan()
                                }
                            }
                        }.padding(vertical = 12.dp))
                    }
                }
            }, confirmButton = { TextButton(tr(R.string.cancel), onClick = ::dismiss) })
    }
    if (choose) WorkPicker(R.string.work_by_chapter, chapters.chapterOptions(), { choose = false },
        R.string.chapter_new, { choose = false; createChapter() }) { id ->
        choose = false
        chapters.firstOrNull { it.id == id }?.let(editChapter)
    }
    if (summary && work != null) {
        var text by rememberSaveable { mutableStateOf(work.outline) }
        OcDialog(onDismissRequest = { summary = false }, title = { Text(tr(R.string.work_plan)) },
            text = { TextField(text, { text = it }, Modifier.fillMaxWidth(), minLines = 5, maxLines = 12) },
            confirmButton = { TextButton(tr(R.string.action_save), onClick = {
                val outline = text
                update { it.copy(outline = outline) }
                summary = false
            }) },
            dismissButton = { TextButton(tr(R.string.cancel), onClick = { summary = false }) })
    }
    note?.let { n ->
        val existing = work?.plans?.any { it.id == n.id } == true
        val kind = if (existing) n.kind else category
        var target by remember { mutableStateOf(n.ocId ?: n.eventId) }
        NoteEditor(kind.label, n.title, n.text, { note = null },
            valid = kind == PlanType.General || target != null,
            remove = if (!existing) null else { { update { w -> w.copy(plans = w.plans - n) } } },
            fields = {
                if (kind == PlanType.Character || kind == PlanType.Event) {
                    val oc = kind == PlanType.Character
                    ReferenceField(if (oc) R.string.chapter_add_cast else R.string.art_moment_pick,
                        if (oc) people.ocOptions() else timeline.eventOptions(), target) { target = it }
                }
            }) { title, text ->
            val next = n.copy(title = title, text = text, ocId = target.takeIf { kind == PlanType.Character },
                eventId = target.takeIf { kind == PlanType.Event })
            update { w -> w.copy(plans = if (existing) w.plans.map { if (it.id == n.id) next else it } else w.plans + next) }
        }
    }
}

@Composable
internal fun WorkClues(
    work: StoryWork, chapters: List<Article>, adding: Boolean, close: () -> Unit,
    update: ((StoryWork) -> StoryWork) -> Unit, open: (String) -> Unit,
) {
    val labels = chapters.chapterOptions()
    val names = labels.toMap()
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf<WorkClue?>(null) }
    fun resolved(c: WorkClue) = c.resolvedIn(names.keys)
    val shown = work.clues.filter { filter == 0 || resolved(it) == (filter == 2) }
    WorkFilters(listOf(R.string.art_all_cats, R.string.work_pending, R.string.work_resolved), filter) { filter = it }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
        if (shown.isEmpty()) item { WorkEmpty(R.string.work_no_clues, R.string.work_add_clue) { editing = WorkClue() } }
        items(shown, key = { it.id }) { clue ->
            NoteRow(clue.title, clue.text, tr(if (resolved(clue)) R.string.work_resolved else R.string.work_pending),
                onClick = { editing = clue }, footer = {
                    listOf(R.string.work_setup to clue.setupId, R.string.work_payoff to clue.payoffId).forEach { (label, id) ->
                        val target = if (id == null) tr(R.string.work_not_set) else names[id] ?: tr(R.string.work_chapter_gone)
                        Text(tr(label) + "  ·  " + target, Modifier.fillMaxWidth().clickable {
                            if (id != null && id in names) open(id) else editing = clue
                        }.padding(vertical = 9.dp), style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary)
                    }
                })
        }
    }
    LaunchedEffect(adding) { if (adding) { editing = WorkClue(); close() } }
    editing?.let { clue ->
        val existing = work.clues.any { it.id == clue.id }
        var setup by remember { mutableStateOf(clue.setupId) }
        var payoff by remember { mutableStateOf(clue.payoffId) }
        NoteEditor(R.string.work_clues, clue.title, clue.text, { editing = null },
            remove = if (!existing) null else { { update { w -> w.copy(clues = w.clues - clue) } } },
            fields = {
                ReferenceField(R.string.work_setup, labels, setup) { setup = it }
                ReferenceField(R.string.work_payoff, labels, payoff) { payoff = it }
            }) { title, text ->
            val next = clue.copy(title = title, text = text, setupId = setup, payoffId = payoff)
            update { w -> w.copy(clues = if (existing) w.clues.map { if (it.id == clue.id) next else it } else w.clues + next) }
            filter = 0
        }
    }
}

@Composable
private fun NoteRow(
    title: String, text: String, category: String? = null, footer: @Composable () -> Unit = {}, onClick: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)) {
        if (category != null) Text(category, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        if (text.isNotBlank()) Text(text, style = MaterialTheme.typography.bodyMedium, maxLines = 4,
            overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
        footer()
    }
    WorkDivider()
}

@Composable
private fun ReferenceField(
    label: Int, choices: List<Pair<String, String>>, value: String?, select: (String?) -> Unit,
) {
    var picking by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        val current = if (value == null) null else choices.firstOrNull { it.first == value }?.second ?: tr(R.string.work_gone)
        Text(listOfNotNull(tr(label), current).joinToString(" · "), Modifier.weight(1f)
            .clickable { picking = true }.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.primary)
        if (value != null) TextButton(tr(R.string.stamp_clear), onClick = { select(null) })
    }
    if (picking) WorkPicker(label, choices, { picking = false }) { select(it); picking = false }
}

@Composable
private fun NoteEditor(
    label: Int, initialTitle: String, initialText: String, dismiss: () -> Unit, valid: Boolean = true,
    remove: (() -> Unit)?, fields: @Composable () -> Unit, save: (String, String) -> Unit,
) {
    var title by remember { mutableStateOf(initialTitle) }
    var text by remember { mutableStateOf(initialText) }
    var confirm by remember { mutableStateOf(false) }
    OcDialog(onDismissRequest = dismiss, title = { Text(tr(label)) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            TextField(title, { title = it }, Modifier.fillMaxWidth(), label = tr(R.string.work_note_title), singleLine = true)
            TextField(text, { text = it }, Modifier.fillMaxWidth(), label = tr(R.string.work_note_text), minLines = 3, maxLines = 8)
            fields()
            if (remove != null) OcTextButtonEx(tr(if (confirm) R.string.ans_delete_confirm else R.string.label_delete),
                onClick = { if (confirm) { remove(); dismiss() } else confirm = true },
                contentColor = MaterialTheme.colorScheme.error)
        }
    }, confirmButton = { TextButton(tr(R.string.action_save), enabled = valid && title.isNotBlank(),
        onClick = { save(title.trim(), text); dismiss() }) },
        dismissButton = { TextButton(tr(R.string.cancel), onClick = dismiss) })
}

@Composable
internal fun ChapterOutlineEditor(chapter: Article, creating: Boolean, dismiss: () -> Unit, saving: Boolean, save: (Article) -> Unit) {
    var title by rememberSaveable { mutableStateOf(chapter.title) }
    var outline by rememberSaveable { mutableStateOf(chapter.chapterOutline) }
    val exit = guardedExit(title != chapter.title || outline != chapter.chapterOutline, saving, close = dismiss)
    OcDialog(onDismissRequest = exit, title = { Text(tr(R.string.work_by_chapter)) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            TextField(title, { title = it }, Modifier.fillMaxWidth(), enabled = !saving, label = tr(R.string.chapter_title), singleLine = true)
            TextField(outline, { outline = it }, Modifier.fillMaxWidth(), enabled = !saving, label = tr(R.string.work_by_chapter),
                minLines = 5, maxLines = 12)
        }
    }, confirmButton = { TextButton(tr(R.string.action_save), enabled = !saving && (!creating || outline.isNotBlank()),
        onClick = { save(chapter.copy(title = title, chapterOutline = outline)) }) },
        dismissButton = { TextButton(tr(R.string.cancel), onClick = exit) })
}
