package com.whitemoon319.ocvault.ui.article

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.roleplay.guardedExit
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
    adding: Boolean, close: () -> Unit, update: WorkUpdate,
    editChapter: (Article) -> Unit, createChapter: () -> Unit, open: (String) -> Unit,
) {
    var category by rememberSaveable { mutableStateOf(PlanType.All) }
    val dialogs = writingDialogs(timeline.projectId)
    val saving by dialogs.saving
    var note by dialogs.note
    var summary by dialogs.summary
    var choose by remember { mutableStateOf(false) }
    var localAdd by remember { mutableStateOf(false) }
    val filter = if (work == null) PlanType.Chapter else category
    val showGeneral = filter == PlanType.All || filter == PlanType.General
    val showChapters = filter == PlanType.All || filter == PlanType.Chapter
    val outlines = chapters.filter { showChapters && it.chapterOutline.isNotBlank() }
    val scenes = chapters.filter { showChapters && it.scenes.isNotEmpty() }
    val sceneEvents = sceneLabels(timeline)
    val plans = work?.plans.orEmpty().filter { filter == PlanType.All || it.kind == filter }
    val ocLabels = people.ocOptions().toMap()
    val eventLabels = timeline.eventOptions().toMap()
    if (work != null) WorkFilters(PlanType.entries.map { it.label }, filter.ordinal) { category = PlanType.entries[it] }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = Spacing.xxl)) {
        if (showGeneral && work != null && work.outline.isNotBlank()) item {
            NoteRow(tr(R.string.work_plan), work.outline) { summary = work }
        }
        items(outlines, key = { it.id }) { a ->
            NoteRow(listOf(a.book, a.title.ifBlank { tr(R.string.art_untitled) }).filter { it.isNotBlank() }
                .joinToString(" › "), a.chapterOutline, tr(R.string.work_by_chapter)) { editChapter(a) }
        }
        items(scenes, key = { "scenes-${it.id}" }) { article ->
            val entries = article.scenes.mapIndexed { i, card ->
                val source = card.eventId?.let { sceneEvents[it] ?: tr(R.string.plan_missing) }
                listOfNotNull("${i + 1}   ${card.title}", source).joinToString(" · ")
            }
            Column(Modifier.fillMaxWidth().clickable { open(article.id) }.padding(Spacing.md),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Text(article.title.ifBlank { tr(R.string.art_untitled) } + " · " + tr(R.string.scene_count, entries.size),
                    style = MaterialTheme.typography.titleMedium)
                entries.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
            }
            WorkDivider()
        }
        items(plans, key = { it.id }) { n ->
            val source = when {
                n.ocId != null -> ocLabels[n.ocId] ?: tr(R.string.chapter_missing_cast)
                n.eventId != null -> eventLabels[n.eventId] ?: tr(R.string.work_event_gone)
                else -> null
            }
            NoteRow(n.title, n.text, listOfNotNull(tr(n.kind.label), source).joinToString(" · ")) { if (work != null) note = work to n }
        }
        if (scenes.isEmpty() && outlines.isEmpty() && plans.isEmpty() && (!showGeneral || work?.outline.isNullOrBlank())) item {
            WorkEmpty(R.string.work_no_plan, R.string.work_add_plan, icon = Icons.Outlined.Description) { localAdd = true }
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
            LaunchedEffect(Unit) { dismiss(); if (work != null) note = work to WorkPlan() }
        } else OcDialog(onDismissRequest = ::dismiss, title = { Text(tr(R.string.work_add_plan)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    types.forEach { label ->
                        Text(tr(label), Modifier.fillMaxWidth().clickable {
                            dismiss()
                            when (label) {
                                R.string.work_plan -> summary = work
                                R.string.work_by_chapter -> choose = true
                                else -> {
                                    category = PlanType.entries.first { it.label == label }
                                    if (work != null) note = work to WorkPlan()
                                }
                            }
                        }.padding(vertical = Spacing.md))
                    }
                }
            }, confirmButton = { TextButton(tr(R.string.cancel), onClick = ::dismiss) })
    }
    if (choose) WorkPicker(R.string.work_by_chapter, chapters.chapterOptions(), { choose = false },
        R.string.chapter_new, { choose = false; createChapter() }) { id ->
        choose = false
        chapters.firstOrNull { it.id == id }?.let(editChapter)
    }
    summary?.let { original ->
        val changed = work != null && work.outline != original.outline
        var text by rememberSaveable { mutableStateOf(original.outline) }
        val exit = guardedExit(text != original.outline, dialogs.saving.value) { summary = null }
        OcDialog(onDismissRequest = exit, title = { Text(tr(R.string.work_plan)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    TextField(text, { text = it }, Modifier.fillMaxWidth(), enabled = !saving, minLines = 5, maxLines = 12)
                    if (work != null && changed) ReviewChange(work.outline, saving) { summary = work }
                }
            },
            confirmButton = { TextButton(tr(R.string.action_save), enabled = !saving && !changed, onClick = {
                val outline = text
                update(original, { summary = null }) { it.copy(outline = outline) }
            }) },
            dismissButton = { TextButton(tr(R.string.cancel), onClick = exit) })
    }
    note?.let { (original, n) ->
        val existing = original.plans.any { it.id == n.id }
        val kind = if (existing) n.kind else category
        var target by rememberSaveable { mutableStateOf(n.ocId ?: n.eventId) }
        val latest = work?.plans?.find { it.id == n.id }
        val changed = existing && latest != n
        NoteEditor(kind.label, n.title, n.text, { note = null },
            valid = !changed && (kind == PlanType.General || target != null),
            saving = saving, referencesChanged = target != (n.ocId ?: n.eventId),
            remove = if (!existing || changed) null else { { update(original, { note = null }) { w -> w.copy(plans = w.plans - n) } } },
            fields = { reviewText ->
                if (changed && latest != null) {
                    val label = ocLabels[latest.ocId] ?: eventLabels[latest.eventId]
                    ReviewChange(listOfNotNull(latest.title, label, latest.text).joinToString("\n"), saving) {
                        reviewText(latest.title, latest.text)
                        if (target == (n.ocId ?: n.eventId)) target = latest.ocId ?: latest.eventId
                        note = work to latest
                    }
                } else if (changed) Text(tr(R.string.work_gone))
                if (kind == PlanType.Character || kind == PlanType.Event) {
                    val oc = kind == PlanType.Character
                    ReferenceField(if (oc) R.string.chapter_add_cast else R.string.art_moment_pick,
                        if (oc) people.ocOptions() else timeline.eventOptions(), target) { target = it }
                }
            }) { title, text ->
            val next = n.copy(title = title, text = text, ocId = target.takeIf { kind == PlanType.Character },
                eventId = target.takeIf { kind == PlanType.Event })
            update(original, { note = null }) { w -> w.copy(plans = if (existing) w.plans.map { if (it.id == n.id) next else it } else w.plans + next) }
        }
    }
}

@Composable
internal fun WorkClues(
    work: StoryWork, chapters: List<Article>, adding: Boolean, close: () -> Unit, saving: Boolean,
    update: WorkUpdate, open: (String) -> Unit,
) {
    val labels = chapters.chapterOptions()
    val names = labels.toMap()
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var editing by writingDialogs(work.id).clue
    fun resolved(c: WorkClue) = c.resolvedIn(names.keys)
    val shown = work.clues.filter { filter == 0 || resolved(it) == (filter == 2) }
    WorkFilters(listOf(R.string.art_all_cats, R.string.work_pending, R.string.work_resolved), filter) { filter = it }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = Spacing.xxl)) {
        if (shown.isEmpty()) item { WorkEmpty(R.string.work_no_clues, R.string.work_add_clue, icon = Icons.Outlined.Link) { editing = work to WorkClue() } }
        items(shown, key = { it.id }) { clue ->
            NoteRow(clue.title, clue.text, tr(if (resolved(clue)) R.string.work_resolved else R.string.work_pending),
                onClick = { editing = work to clue }, footer = {
                    listOf(R.string.work_setup to clue.setupId, R.string.work_payoff to clue.payoffId).forEach { (label, id) ->
                        val target = if (id == null) tr(R.string.work_not_set) else names[id] ?: tr(R.string.work_chapter_gone)
                        Text(tr(label) + "  ·  " + target, Modifier.fillMaxWidth().clickable {
                            if (id != null && id in names) open(id) else editing = work to clue
                        }.padding(vertical = Spacing.snug), style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary)
                    }
                })
        }
    }
    LaunchedEffect(adding) { if (adding) { editing = work to WorkClue(); close() } }
    editing?.let { (original, clue) ->
        val existing = original.clues.any { it.id == clue.id }
        var setup by rememberSaveable { mutableStateOf(clue.setupId) }
        var payoff by rememberSaveable { mutableStateOf(clue.payoffId) }
        var intentional by rememberSaveable { mutableStateOf(clue.intentionalReverse) }
        var confirmPair by rememberSaveable { mutableStateOf(false) }
        val latest = work.clues.find { it.id == clue.id }
        val changed = existing && latest != clue
        NoteEditor(R.string.work_clues, clue.title, clue.text, { editing = null },
            valid = !changed && !confirmPair, saving = saving, referencesChanged = setup != clue.setupId || payoff != clue.payoffId || intentional != clue.intentionalReverse,
            remove = if (!existing || changed) null else { { update(original, { editing = null }) { w -> w.copy(clues = w.clues - clue) } } },
            fields = { reviewText ->
                if (changed && latest != null) {
                    val localFlag = tr(if (intentional) R.string.proof_intended else R.string.proof_not_intended)
                    Text(tr(R.string.proj_current) + " · " + localFlag)
                    val reverse = tr(if (latest.intentionalReverse) R.string.proof_intended else R.string.proof_not_intended)
                    ReviewChange(listOf(latest.title, latest.text,
                        tr(R.string.work_setup) + " · " + (names[latest.setupId] ?: tr(R.string.work_not_set)),
                        tr(R.string.work_payoff) + " · " + (names[latest.payoffId] ?: tr(R.string.work_not_set)),
                        reverse).joinToString("\n"), saving) {
                        reviewText(latest.title, latest.text)
                        val reviewed = latest.reviewLinks(clue, clue.copy(setupId = setup, payoffId = payoff, intentionalReverse = intentional))
                        confirmPair = reviewed.intentionalReverse && (reviewed.setupId != clue.setupId || reviewed.payoffId != clue.payoffId)
                        setup = reviewed.setupId
                        payoff = reviewed.payoffId
                        intentional = reviewed.intentionalReverse
                        editing = work to latest
                    }
                } else if (changed) Text(tr(R.string.work_gone))
                ReferenceField(R.string.work_setup, labels, setup) {
                    if (setup != it) { intentional = false; confirmPair = false }
                    setup = it
                }
                ReferenceField(R.string.work_payoff, labels, payoff) {
                    if (payoff != it) { intentional = false; confirmPair = false }
                    payoff = it
                }
                val first = chapters.indexOfFirst { it.id == setup }
                val last = chapters.indexOfFirst { it.id == payoff }
                if (intentional || last in 0 until first) {
                    ProofToggle(tr(R.string.proof_intended), intentional, !saving) {
                        intentional = it
                        confirmPair = false
                    }
                    if (confirmPair) TextButton(tr(R.string.proof_confirm_pair), { confirmPair = false }, enabled = !saving)
                }
            }) { title, text ->
            val next = clue.copy(title = title, text = text, setupId = setup, payoffId = payoff, intentionalReverse = intentional)
            update(original, { editing = null }) { w -> w.copy(clues = if (existing) w.clues.map { if (it.id == clue.id) next else it } else w.clues + next) }
            filter = 0
        }
    }
}

@Composable
private fun NoteRow(
    title: String, text: String, category: String? = null, footer: @Composable () -> Unit = {}, onClick: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = Spacing.listHorizontal, vertical = Spacing.md),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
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
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
        val current = if (value == null) null else choices.firstOrNull { it.first == value }?.second ?: tr(R.string.work_gone)
        Text(listOfNotNull(tr(label), current).joinToString(" · "), Modifier.weight(1f)
            .clickable { picking = true }.padding(vertical = Spacing.md), color = MaterialTheme.colorScheme.primary)
        if (value != null) TextButton(tr(R.string.stamp_clear), onClick = { select(null) })
    }
    if (picking) WorkPicker(label, choices, { picking = false }) { select(it); picking = false }
}

@Composable
private fun NoteEditor(
    label: Int, initialTitle: String, initialText: String, dismiss: () -> Unit, valid: Boolean = true,
    saving: Boolean, referencesChanged: Boolean, remove: (() -> Unit)?,
    fields: @Composable ((String, String) -> Unit) -> Unit, save: (String, String) -> Unit,
) {
    var title by rememberSaveable { mutableStateOf(initialTitle) }
    var text by rememberSaveable { mutableStateOf(initialText) }
    var confirm by remember { mutableStateOf(false) }
    val exit = guardedExit(referencesChanged || title != initialTitle || text != initialText, saving, close = dismiss)
    OcDialog(onDismissRequest = exit, title = { Text(tr(label)) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            TextField(title, { title = it }, Modifier.fillMaxWidth(), enabled = !saving, label = tr(R.string.work_note_title), singleLine = true)
            TextField(text, { text = it }, Modifier.fillMaxWidth(), enabled = !saving, label = tr(R.string.work_note_text), minLines = 3, maxLines = 8)
            if (!saving) fields { newTitle, newText ->
                if (title == initialTitle) title = newTitle
                if (text == initialText) text = newText
                confirm = false
            }
            if (remove != null) OcTextButtonEx(tr(if (confirm) R.string.ans_delete_confirm else R.string.label_delete),
                enabled = !saving, onClick = { if (confirm) { remove() } else confirm = true },
                contentColor = MaterialTheme.colorScheme.error)
        }
    }, confirmButton = { TextButton(tr(R.string.action_save), enabled = !saving && valid && title.isNotBlank(),
        onClick = { save(title.trim(), text) }) },
        dismissButton = { TextButton(tr(R.string.cancel), onClick = exit) })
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

@Composable
private fun ReviewChange(latest: String, saving: Boolean, accept: () -> Unit) {
    Text(tr(R.string.work_review_new), style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.error)
    androidx.compose.foundation.text.selection.SelectionContainer { Text(latest) }
    TextButton(tr(R.string.work_keep_draft), enabled = !saving, onClick = accept)
}
