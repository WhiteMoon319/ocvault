package com.whitemoon319.ocvault.ui.roleplay

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.ai.AiConfig
import com.whitemoon319.ocvault.data.roleplay.*
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.profile.levelColor
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.Spacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

@Composable
internal fun ArchiveLintPanel(vm: VaultViewModel, archive: CharacterArchive) {
    val controller = vm.archiveLint
    val active by controller.review.collectAsStateWithLifecycle()
    val review = active?.takeIf { it.ocId == archive.subject.id && it.projectId == archive.project.id }
    val config by AiConfig.state.collectAsStateWithLifecycle()
    val session by vm.session.collectAsStateWithLifecycle()
    var confirm by remember(archive, config, session?.userId) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        if (active?.busy != true) OcTextButtonEx(tr(R.string.slice_lint), { confirm = true })
        else if (review == null) Hint(tr(R.string.hint_lint_running))
        if (review != null) {
            Text(tr(R.string.slice_lint_progress, review.done, review.total))
            Hint(tr(R.string.slice_lint_old))
            if (review.incomplete) Text(tr(R.string.slice_lint_partial), color = MaterialTheme.colorScheme.error)
            review.error?.let { error ->
                val message = when (review.errorCode) {
                    "provider_changed", "ai_config_changed" -> tr(R.string.slice_lint_changed)
                    "ai_format" -> tr(R.string.slice_lint_format)
                    else -> error.ifBlank { tr(R.string.slice_lint_failed) }
                }
                Text(message, color = MaterialTheme.colorScheme.error)
            }
            if (!review.busy && !review.incomplete && review.issues.isEmpty()) Text(tr(R.string.ed_lint_clean))
            review.issues.forEach { (batch, issue) ->
                Text(tr(R.string.slice_lint_batch, batch) + " · " + issue.message, color = levelColor(issue.level))
                Hint(if (issue.evidence.isBlank()) tr(R.string.ed_lint_no_evidence) else issue.evidence)
            }
            if (!review.busy) OcTextButtonEx(tr(R.string.slice_lint_clear), controller::clear)
            else if (review.done + 1 < review.total) {
                OcTextButtonEx(tr(R.string.slice_lint_stop), controller::stop, enabled = !review.stopping)
            }
        }
    }
    if (!confirm) return
    val plan by produceState<ArchiveLintPlan?>(null, archive) {
        value = withContext(Dispatchers.Default) { archive.lintPlan() }
    }
    val host = AiConfig.chatEndpoint(config.baseUrl).toHttpUrlOrNull()?.host
    val available = if (config.useOwnKey) config.hasApiKey && host != null else session != null
    val provider = if (config.useOwnKey) "$host · ${config.model}" else tr(R.string.slice_lint_builtin)
    OcDialog(
        onDismissRequest = { confirm = false },
        title = { Text(tr(R.string.slice_lint)) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Text(tr(R.string.slice_lint_scope))
                val ready = plan
                if (ready == null) Hint(tr(R.string.slice_loading)) else {
                    Text(tr(R.string.slice_lint_sources, ready.eventCount, archive.relations.size,
                        archive.worlds.size, archive.knowledge.size, archive.answers.size, archive.articles.size))
                    if (ready.incomplete) Text(tr(R.string.slice_partial), color = MaterialTheme.colorScheme.error)
                    Text(tr(R.string.slice_lint_cost, ready.characters, ready.requests.size))
                    Text(if (available) tr(R.string.slice_lint_provider, provider) else tr(R.string.slice_lint_unavailable))
                }
            }
        },
        confirmButton = {
            OcTextButtonEx(tr(R.string.slice_lint_send), {
                plan?.let { controller.start(archive.project.id, archive.subject.id, it, config, session?.userId) }
                confirm = false
            }, enabled = available && plan != null && active?.busy != true)
        },
        dismissButton = { OcTextButtonEx(tr(R.string.label_cancel), { confirm = false }) },
    )
}
