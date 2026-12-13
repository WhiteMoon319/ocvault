package com.whitemoon319.ocvault.ui.roleplay

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.ai.AiConfig
import com.whitemoon319.ocvault.data.roleplay.ArchiveLintPlan
import com.whitemoon319.ocvault.data.roleplay.CharacterArchive
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.profile.levelColor
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.Spacing
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal fun LazyListScope.archiveReview(
    archive: CharacterArchive, active: Review?, config: AiConfig.State, account: String?,
    confirming: Boolean, plan: ArchiveLintPlan?, onConfirm: (Boolean) -> Unit,
    onSend: () -> Unit, onClear: () -> Unit, onStop: () -> Unit,
) {
    val review = active?.takeIf { it.ocId == archive.subject.id && it.projectId == archive.project.id }
    item("scope") {
        SectionTitle(tr(R.string.slice_lint))
        Text(tr(R.string.slice_lint_scope), style = MaterialTheme.typography.bodyMedium)
    }
    if (active?.busy != true) {
        if (confirming) item("confirmation") {
            ReviewConfirmation(archive, plan, config, account, onSend, { onConfirm(false) })
        } else item("prepare") {
            Button(onClick = { onConfirm(true) }) { Text(tr(R.string.slice_lint_prepare)) }
        }
    } else if (review == null) item { Hint(tr(R.string.hint_lint_running)) }
    if (review == null || confirming) return
    item("progress") {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            SectionTitle(tr(R.string.slice_lint_progress, review.done, review.total))
            Hint(tr(R.string.slice_lint_old))
            if (review.stopped) Hint(tr(R.string.slice_lint_stopped))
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
            if (!review.busy) OcTextButtonEx(tr(R.string.slice_lint_clear), onClear)
            else if (review.stopping) Hint(tr(R.string.slice_lint_stopping))
            else if (review.done + 1 < review.total) OcTextButtonEx(tr(R.string.slice_lint_stop), onStop)
        }
    }
    items(review.issues) { (batch, issue) ->
        val level = when (issue.level) {
            "error" -> R.string.slice_lint_error
            "warn" -> R.string.slice_lint_warn
            else -> R.string.slice_lint_info
        }
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Text(tr(level) + " · " + tr(R.string.slice_lint_batch, batch),
                style = MaterialTheme.typography.titleSmall, color = levelColor(issue.level))
            Text(issue.message, style = MaterialTheme.typography.bodyLarge)
            Hint(if (issue.evidence.isBlank()) tr(R.string.ed_lint_no_evidence)
                else tr(R.string.slice_lint_evidence, issue.evidence))
        }
    }
}

@Composable
private fun ReviewConfirmation(
    archive: CharacterArchive, plan: ArchiveLintPlan?, config: AiConfig.State, account: String?,
    send: () -> Unit, cancel: () -> Unit,
) {
    val host = AiConfig.chatEndpoint(config.baseUrl).toHttpUrlOrNull()?.host
    val available = if (config.useOwnKey) config.hasApiKey && host != null else account != null
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        if (plan == null) Hint(tr(R.string.slice_loading)) else {
            Text(tr(R.string.slice_lint_sources, plan.eventCount, archive.relations.size,
                archive.worlds.size, archive.knowledge.size, archive.answers.size, archive.articles.size))
            if (plan.incomplete) Text(tr(R.string.slice_partial), color = MaterialTheme.colorScheme.error)
            Text(tr(R.string.slice_lint_cost, plan.characters, plan.requests.size))
            if (available) {
                val provider = if (config.useOwnKey) "$host · ${config.model}" else tr(R.string.slice_lint_builtin)
                Text(tr(R.string.slice_lint_provider, provider), style = MaterialTheme.typography.titleMedium)
            } else Text(tr(R.string.slice_lint_unavailable), color = MaterialTheme.colorScheme.error)
        }
        Actions {
            OcTextButtonEx(tr(R.string.label_cancel), cancel)
            Button(onClick = send, enabled = available && plan != null) { Text(tr(R.string.slice_lint_send)) }
        }
    }
}
