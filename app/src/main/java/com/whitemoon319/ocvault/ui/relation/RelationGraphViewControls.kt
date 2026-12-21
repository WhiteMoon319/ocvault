package com.whitemoon319.ocvault.ui.relation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.DialogProperties
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.DEFAULT_RELATION_GRAPH_VIEW_ID
import com.whitemoon319.ocvault.data.model.RelationGraphNamedView
import com.whitemoon319.ocvault.data.model.RelationGraphViewSet
import com.whitemoon319.ocvault.ui.design.HorizontalDivider
import com.whitemoon319.ocvault.ui.design.Icon
import com.whitemoon319.ocvault.ui.design.IconButton
import com.whitemoon319.ocvault.ui.design.OcAssistChip
import com.whitemoon319.ocvault.ui.design.OcDialog
import com.whitemoon319.ocvault.ui.design.OcDropdownMenu
import com.whitemoon319.ocvault.ui.design.OcDropdownMenuItem
import com.whitemoon319.ocvault.ui.design.Text
import com.whitemoon319.ocvault.ui.design.TextButton
import com.whitemoon319.ocvault.ui.design.TextField
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.ui.theme.Spacing

@Composable
internal fun RelationGraphViewControls(
    views: List<RelationGraphNamedView>,
    activeViewId: String,
    onSelect: (String) -> Unit,
    onCreate: (String) -> Boolean,
    onRename: (String, String) -> Boolean,
    onDuplicate: (String) -> Boolean,
    onDelete: (String) -> Boolean,
    modifier: Modifier = Modifier,
) {
    var menuOpen by remember { mutableStateOf(false) }
    var dialog by rememberSaveable { mutableStateOf<String?>(null) }
    var draft by rememberSaveable { mutableStateOf("") }
    var deleteTarget by rememberSaveable { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    val active = views.firstOrNull { it.id == activeViewId } ?: views.firstOrNull()
    val displayName = active?.name?.ifBlank { null } ?: tr(R.string.rel_view_default)
    /* 在 composable 里取好文案：onClick 的普通 lambda 里不能调 @Composable 的 tr() */
    val copySuffix = tr(R.string.rel_view_copy_suffix)

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                tr(R.string.rel_view),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OcAssistChip(
                onClick = { menuOpen = true },
                label = { Text(displayName, maxLines = 1) },
                trailingIcon = { Icon(Icons.Outlined.ExpandMore, contentDescription = null) },
            )
            OcDropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                views.forEach { view ->
                    OcDropdownMenuItem(
                        text = { Text(view.name.ifBlank { tr(R.string.rel_view_default) }) },
                        onClick = {
                            onSelect(view.id)
                            menuOpen = false
                        },
                        leadingIcon = if (view.id == activeViewId) {
                            { Icon(Icons.Outlined.Check, contentDescription = null) }
                        } else {
                            null
                        },
                        reserveIconSpace = true,
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                OcDropdownMenuItem(
                    text = { Text(tr(R.string.rel_view_copy)) },
                    onClick = {
                        menuOpen = false
                        draft = RelationGraphViewSet(views = views).suggestCopyName(displayName, copySuffix)
                        failed = false
                        dialog = "duplicate"
                    },
                    reserveIconSpace = false,
                )
            }
        }
        IconButton(
            onClick = {
                draft = ""
                failed = false
                dialog = "create"
            },
        ) {
            Icon(Icons.Outlined.Add, contentDescription = tr(R.string.rel_view_new))
        }
        if (active != null && active.id != DEFAULT_RELATION_GRAPH_VIEW_ID) {
            IconButton(
                onClick = {
                    draft = active.name
                    failed = false
                    dialog = active.id
                },
            ) {
                Icon(Icons.Outlined.Edit, contentDescription = tr(R.string.rel_view_rename))
            }
            IconButton(onClick = { deleteTarget = active.id }) {
                Icon(Icons.Outlined.DeleteOutline, contentDescription = tr(R.string.rel_view_delete))
            }
        }
    }

    dialog?.let { target ->
        OpaqueTheme {
            OcDialog(
                properties = DialogProperties(decorFitsSystemWindows = false),
                onDismissRequest = { dialog = null },
                title = {
                    Text(
                        when (target) {
                            "create" -> tr(R.string.rel_view_new)
                            "duplicate" -> tr(R.string.rel_view_copy_title)
                            else -> tr(R.string.rel_view_rename)
                        },
                    )
                },
                text = {
                    Column(Modifier.imePadding(), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        TextField(
                            value = draft,
                            onValueChange = { draft = it; failed = false },
                            label = tr(R.string.rel_view_name_hint),
                            singleLine = true,
                        )
                        if (target == "duplicate") {
                            Text(
                                tr(R.string.rel_view_copy_note),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (failed) {
                            Text(
                                tr(R.string.rel_view_name_duplicate),
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        tr(R.string.action_save),
                        enabled = draft.trim().isNotBlank(),
                        onClick = {
                            val ok = when (target) {
                                "create" -> onCreate(draft)
                                "duplicate" -> onDuplicate(draft)
                                else -> onRename(target, draft)
                            }
                            if (ok) dialog = null else failed = true
                        },
                    )
                },
                dismissButton = {
                    TextButton(tr(R.string.label_cancel), onClick = { dialog = null })
                },
            )
        }
    }

    deleteTarget?.let { target ->
        OpaqueTheme {
            OcDialog(
                onDismissRequest = { deleteTarget = null },
                title = { Text(tr(R.string.rel_view_delete_title)) },
                text = { Text(tr(R.string.rel_view_delete_body)) },
                confirmButton = {
                    TextButton(
                        tr(R.string.label_delete),
                        onClick = {
                            onDelete(target)
                            deleteTarget = null
                        },
                    )
                },
                dismissButton = {
                    TextButton(tr(R.string.label_cancel), onClick = { deleteTarget = null })
                },
            )
        }
    }
}
