package com.whitemoon319.ocvault.ui.quiz

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FactCheck
import androidx.compose.material.icons.automirrored.outlined.ManageSearch
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.components.LocalFloatingBarInset
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.roleplay.BackgroundGeneration
import com.whitemoon319.ocvault.ui.roleplay.Hint
import com.whitemoon319.ocvault.ui.roleplay.SectionTitle
import com.whitemoon319.ocvault.ui.roleplay.moment
import com.whitemoon319.ocvault.ui.roleplay.sliceRoute
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.Spacing

internal enum class AiTool {
    Play, Review, Structure, Lint, Polish;

    fun route(project: String, id: String): String {
        val target = when (this) {
            Play, Review -> sliceRoute(project, id, null)
            Structure, Lint -> "oc/${Uri.encode(id)}"
            Polish -> "article/${Uri.encode(id)}"
        }
        return "$target?tool=$name"
    }
}

private data class Target(val id: String, val name: String, val subtitle: String)

@Composable
internal fun AiHub(vm: VaultViewModel, navigate: (String) -> Unit) {
    val projectId by vm.currentProjectId.collectAsStateWithLifecycle()
    val project by vm.currentProject.collectAsStateWithLifecycle()
    val ocs by vm.ocs.collectAsStateWithLifecycle()
    val characters = remember(ocs, projectId) { ocs.filter { it.projectId == projectId } }
    fun pick(tool: AiTool) = navigate("ai-pick/${tool.name}")
    val sessions by remember(projectId) { vm.roleplay.sessions(projectId) }
        .collectAsStateWithLifecycle(emptyList())
    val active by vm.dialogue.active.collectAsStateWithLifecycle()
    val liveId = active?.takeIf { it.busy }?.sessionId
    val recent = remember(sessions, characters, liveId) {
        val ids = characters.mapTo(hashSetOf()) { it.id }
        sessions.filter { it.projectId == projectId && it.ocId in ids }.sortedByDescending { it.id == liveId }.take(3)
    }
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            OcTopAppBar(title = tr(R.string.rp_hub), subtitle = project?.takeIf { it.id == projectId }?.name,
                actions = {
                    IconButton(onClick = { navigate("settings/ai") }) {
                        Icon(Icons.Outlined.Settings, tr(R.string.set_ai_service))
                    }
                })
        },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(start = Spacing.listHorizontal, end = Spacing.listHorizontal,
                top = Spacing.sm, bottom = Spacing.sectionGap + LocalFloatingBarInset.current),
            verticalArrangement = Arrangement.spacedBy(Spacing.sectionGap),
        ) {
            active?.takeIf { it.busy }?.let { running ->
                item(key = "active") { BackgroundGeneration(running, vm.dialogue) }
            }
            item {
                ToolGroup(R.string.rp_hub_characters) {
                    ToolRow(Icons.Outlined.Psychology, R.string.rp_hub_play, R.string.rp_hub_play_hint) {
                        pick(AiTool.Play)
                    }
                    ToolRow(Icons.Outlined.Person, R.string.gp_title, R.string.gp_hub_hint) {
                        navigate(com.whitemoon319.ocvault.ui.roleplay.groupRoute(projectId))
                    }
                    ToolRow(Icons.Outlined.AutoAwesome, R.string.rp_hub_daily, R.string.rp_hub_daily_hint) {
                        navigate("daily")
                    }
                    ToolRow(Icons.Outlined.Person, R.string.rp_hub_structure, R.string.rp_hub_structure_hint) {
                        pick(AiTool.Structure)
                    }
                }
            }
            item {
                ToolGroup(R.string.rp_hub_review) {
                    ToolRow(Icons.AutoMirrored.Outlined.FactCheck, R.string.rp_hub_archive, R.string.rp_hub_archive_hint) {
                        pick(AiTool.Review)
                    }
                    ToolRow(Icons.Outlined.Timeline, R.string.rp_hub_lint, R.string.rp_hub_lint_hint) {
                        pick(AiTool.Lint)
                    }
                }
            }
            item {
                ToolGroup(R.string.rp_hub_writing) {
                    ToolRow(Icons.Outlined.EditNote, R.string.rp_hub_proof, R.string.rp_hub_proof_hint) {
                        pick(AiTool.Polish)
                    }
                }
            }
            if (sessions.any { it.projectId == projectId }) item {
                ToolGroup(R.string.rp_hub_recent) {
                    recent.forEach { session ->
                        val name = session.persona.name.ifBlank { tr(R.string.label_untitled) }
                        val title = session.title.ifBlank { name }
                        val prefix = if (session.pinned) tr(R.string.rp_top) + " · " else ""
                        val detail = listOfNotNull(name.takeIf { session.title.isNotBlank() },
                            session.identity.contact?.name, moment(session), session.persona.scene.takeIf { it.isNotBlank() })
                        ToolRow(Icons.Outlined.History, prefix + title,
                            if (active?.sessionId == session.id && active?.busy == true) tr(R.string.rp_writing)
                            else detail.joinToString(" · ")) { navigate("dialogue/${Uri.encode(session.id)}") }
                    }
                    ToolRow(Icons.AutoMirrored.Outlined.ManageSearch, R.string.rp_all, R.string.rp_all_hint) {
                        navigate("dialogues/${Uri.encode(projectId)}")
                    }
                }
            }
        }
    }
}

@Composable
internal fun TargetPicker(vm: VaultViewModel, tool: AiTool, close: () -> Unit, open: (String) -> Unit) {
    val projectId by vm.currentProjectId.collectAsStateWithLifecycle()
    val article = tool == AiTool.Polish
    val choices = if (article) {
        val docs by vm.articles.collectAsStateWithLifecycle()
        remember(docs, projectId) {
            docs.filter { it.projectId == projectId }
                .map { Target(it.id, it.title, it.book.ifBlank { it.category }) }
        }
    } else {
        val ocs by vm.ocs.collectAsStateWithLifecycle()
        remember(ocs, projectId) {
            ocs.filter { it.projectId == projectId }
                .map { Target(it.id, it.name, it.role.ifBlank { it.subtitle }) }
        }
    }
    var search by rememberSaveable(projectId, tool) { mutableStateOf("") }
    val duplicates = remember(choices) { choices.groupingBy { it.name }.eachCount() }
    val shown = remember(search, choices) {
        choices.filter { it.name.contains(search.trim(), true) || it.subtitle.contains(search.trim(), true) ||
            it.id.endsWith(search.trim(), ignoreCase = true) }
    }
    val label = when (tool) {
        AiTool.Play -> R.string.rp_hub_play
        AiTool.Structure -> R.string.rp_hub_structure
        AiTool.Review -> R.string.rp_hub_archive
        AiTool.Lint -> R.string.rp_hub_lint
        AiTool.Polish -> R.string.rp_hub_proof
    }
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            OcTopAppBar(title = tr(if (article) R.string.rp_hub_pick_article else R.string.rp_hub_pick_oc),
                subtitle = tr(label), navigationIcon = {
                    IconButton(onClick = close) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, tr(R.string.label_back)) }
                })
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).navigationBarsPadding().imePadding()
            .padding(horizontal = Spacing.listHorizontal), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
            TextField(search, { search = it }, Modifier.fillMaxWidth(),
                label = tr(R.string.search_title), singleLine = true)
            if (choices.isEmpty()) Hint(tr(if (article) R.string.rp_hub_no_article else R.string.rp_hub_no_oc))
            else if (shown.isEmpty()) Hint(tr(R.string.search_empty_hint))
            LazyColumn(Modifier.weight(1f)) {
                items(shown, key = { it.id }) { target ->
                    Column(Modifier.fillMaxWidth().clickable {
                        if (vm.currentProjectId.value == projectId) open(tool.route(projectId, target.id))
                    }.padding(vertical = Spacing.md)) {
                        Text(target.name.ifBlank { tr(R.string.label_untitled) }, style = MaterialTheme.typography.titleMedium)
                        if (target.subtitle.isNotBlank()) Hint(target.subtitle)
                        if (duplicates.getValue(target.name) > 1) Hint("№ " + target.id.takeLast(8))
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }
}

@Composable
private fun ToolGroup(title: Int, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        SectionTitle(tr(title))
        Card(Modifier.fillMaxWidth()) { Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm), content = content) }
    }
}

@Composable
private fun ToolRow(icon: ImageVector, title: Int, hint: Int, open: () -> Unit) =
    ToolRow(icon, tr(title), tr(hint), open)

@Composable
private fun ToolRow(icon: ImageVector, title: String, hint: String, open: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = open).padding(Spacing.md),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.Outlined.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
