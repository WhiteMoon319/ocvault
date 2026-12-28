package com.whitemoon319.ocvault.ui.folio

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr

/** Drafts belong to one project and the lifetime of the open vault. No network calls. */
internal class Rehearsal {
    var dialogue by mutableStateOf<Boolean?>(null)
    var actor by mutableStateOf("")
    var source by mutableStateOf("")
    var question by mutableStateOf("")
    val notes = mutableStateMapOf<String, String>()
    val spoken = mutableStateListOf<Pair<String, String>>()
}

@Composable internal fun RehearsalPage(a: LeafActions, project: Project) {
    val people by a.vm.ocs.collectAsStateWithLifecycle()
    val articles by a.vm.articles.collectAsStateWithLifecycle()
    val cast = people.filter { it.projectId == project.id }
    val chapters = articles.filter { it.projectId == project.id }
    val draft = remember(project.id) { a.vm.rehearsal(project.id) }
    val who = cast.find { it.id == draft.actor } ?: cast.firstOrNull()
    val talk = draft.dialogue ?: (who != null)
    val selected = chapters.find { it.id == draft.source }
    var modal by remember { mutableStateOf("") }
    val close = { modal = "" }
    if (modal.isNotEmpty()) com.whitemoon319.ocvault.ui.theme.OpaqueTheme { OcDialog(onDismissRequest = close,
        title = { Text(tr(when(modal) {
            "speaker" -> R.string.folio_scene
            "source" -> R.string.folio_choose
            else -> R.string.folio_source
        })) }, text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                when(modal) {
                    "speaker" -> cast.forEach { oc -> Passage(oc.name, oc.role, { Disc(oc) }) { draft.actor = oc.id; close() } }
                    "source" -> chapters.forEach { ch -> Passage(ch.title, tr(R.string.art_words_n, ch.wordCount), {}) { draft.source = ch.id; close() } }
                    else -> {
                        Text(tr(if (talk) R.string.folio_local_note else R.string.folio_scope), color = muted)
                        if (!talk) {
                            Text(draft.question, Modifier.padding(vertical = 12.dp))
                            Text(selected?.body?.take(1600).orEmpty())
                        }
                    }
                }
            }
        }, confirmButton = { TextButton(tr(R.string.label_close), close) })
    }
    Folio(a, 5, tr(R.string.folio_local), shortcuts = {
        Link(tr(R.string.rp_hub_play)) { a.navigate("ai-pick/Play") }
        Link(tr(R.string.gp_title)) { a.navigate(com.whitemoon319.ocvault.ui.roleplay.groupRoute(project.id)) }
        Link(tr(R.string.leaf_daily)) { a.navigate("daily") }
    }) {
        item {
            Tabs(listOf(tr(R.string.folio_question), tr(R.string.folio_dialogue)), if (talk) 1 else 0) { draft.dialogue = it == 1 }
            Spacer(Modifier.height(13.dp))
        }
        if (talk) {
            item {
                Box(Modifier.fillMaxWidth().heightIn(min = 116.dp).panel().background(ink.copy(.045f))) {
                    val shade = if (modern) panelColor else if (isDark) Color(0xff25352c) else Color(0xffefeada)
                    Box(Modifier.matchParentSize(), contentAlignment = Alignment.CenterEnd) {
                        Wash(R.drawable.wash_sparrow, Modifier.fillMaxWidth(.47f).fillMaxHeight())
                        Spacer(Modifier.fillMaxSize().background(Brush.horizontalGradient(.52f to shade, .77f to Color.Transparent)))
                    }
                    Frame()
                    Column(Modifier.fillMaxWidth(.72f).padding(15.dp)) {
                        Text(tr(R.string.folio_local), style = face.labelMedium, color = cinnabar)
                        Text(tr(R.string.folio_dialogue), style = face.headlineMedium, modifier = Modifier.padding(vertical = 4.dp))
                        Text(tr(R.string.folio_speak), style = face.bodySmall)
                    }
                }
                Section(tr(R.string.folio_scene)) {
                    if (who != null) Link(who.name.ifBlank { tr(R.string.label_untitled) }, Glyph.Down) { modal = "speaker" }
                }
                Rule()
            }
            if (who == null) item {
                Link(tr(R.string.folio_add_person), Glyph.Add) { a.vm.createOc { a.navigate("oc/$it") } }
            } else {
                items(draft.spoken.toList()) { (speaker, line) ->
                    cast.find { it.id == speaker }?.let { person ->
                        Row(Modifier.padding(vertical = 15.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Disc(person)
                            Column(Modifier.weight(1f)) {
                                Text(person.name, style = face.bodySmall, color = cinnabar)
                                Text(line, Modifier.padding(top = 6.dp), style = face.bodyLarge.copy(lineHeight = 29.sp))
                            }
                        }
                        Rule()
                    }
                }
                item {
                    val line = draft.notes[who.id].orEmpty()
                    Row(Modifier.padding(top = 15.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        val hint = tr(R.string.folio_line, who.name)
                        BasicTextField(line, { draft.notes[who.id] = it }, Modifier.weight(1f).testTag("dialogue-line")
                            .border(1.dp, muted.copy(.67f)).padding(12.dp), textStyle = face.bodyMedium.copy(color = ink),
                            maxLines = 5, cursorBrush = SolidColor(cinnabar), decorationBox = { field ->
                                Box { if (line.isEmpty()) Text(hint, color = muted, style = face.bodyMedium); field() }
                            })
                        val action = tr(R.string.folio_record)
                        Box(Modifier.size(48.dp).background(if (modern) cinnabar else Color(0xff993d2c), actionShape).semantics { contentDescription = action }
                            .testTag("speak").clickable(enabled = line.isNotBlank()) {
                                draft.spoken.add(who.id to line.trim()); draft.notes.remove(who.id)
                            }, contentAlignment = Alignment.Center) { Mark(Glyph.Ink, 21.dp, if (modern) sheetColors.onPrimary else Color.White) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(tr(R.string.folio_memory), Modifier.weight(1f).padding(end = 9.dp), color = muted, style = face.labelSmall)
                        Link(tr(R.string.folio_source), Glyph.Go) { modal = "preview" }
                    }
                }
            }
        } else item {
            if (chapters.isEmpty()) EmptyLeaf(Glyph.Write, tr(R.string.folio_none_works)) else {
                Section(selected?.title ?: tr(R.string.folio_no_source)) {
                    Link(tr(R.string.folio_choose), Glyph.Down) { modal = "source" }
                }
                selected?.let { Text(it.body.take(1600), color = muted, style = face.bodyMedium, maxLines = 5) }
                TextField(draft.question, { draft.question = it }, Modifier.fillMaxWidth().padding(vertical = 14.dp),
                    placeholder = tr(R.string.folio_question_hint), minLines = 3, maxLines = 7)
                Text(tr(R.string.folio_scope), color = muted, style = face.bodySmall)
                TextButton(tr(R.string.folio_check), { modal = "preview" }, enabled = selected != null && draft.question.isNotBlank())
            }
        }
        item {
            Column(Modifier.fillMaxWidth().padding(top = 27.dp)) {
                Rule()
                Column(Modifier.fillMaxWidth().background(ink.copy(.026f)).padding(14.dp)) {
                    Text(tr(R.string.set_ai), color = cinnabar, style = face.labelLarge)
                    Text(tr(R.string.folio_local_note), Modifier.padding(top = 9.dp), color = muted, style = face.bodyMedium)
                }
                Rule()
            }
        }
    }
}
