package com.whitemoon319.ocvault.ui.project

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDropDown
import com.whitemoon319.ocvault.ui.design.OcDropdownMenu
import com.whitemoon319.ocvault.ui.design.OcDropdownMenuItem
import com.whitemoon319.ocvault.ui.design.HorizontalDivider
import com.whitemoon319.ocvault.ui.design.Icon
import androidx.compose.material3.MaterialTheme
import com.whitemoon319.ocvault.ui.design.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.text.tr

/**
 * 当前企划 + 切换，当作各页标题下面的「副标题」用。
 *
 * ── 为什么它从底栏搬到了这里 ────────────────────────────────
 * 企划本质上是一个**切换器**，不是一块内容：你不会「在企划里待着」，你只会
 * 「切到某个企划，然后看它的档案」。占一个常驻 Tab，等于让一个开关和六个房间
 * 抢同一排位置。
 *
 * 搬下来之后，下拉里必须带着「管理企划」—— 新建、重命名、删除原本都在
 * 那个页面里，不给出入口的话它们就成了孤儿功能。
 */
@Composable
internal fun ProjectSwitcher(
    vm: VaultViewModel,
    onManage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val projects by vm.projects.collectAsStateWithLifecycle()
    val current by vm.currentProject.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }
    val currentName = current?.name?.takeIf { it.isNotBlank() }
        ?: tr(R.string.proj_switch_none)

    Box(modifier) {
        TextButton(
            onClick = { open = true },
            /* 贴着标题左边，不留默认的内边距 —— 它要看起来像是标题的一部分 */
            contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp),
        ) {
            Text(
                currentName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Icon(
                Icons.Outlined.ArrowDropDown,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
        }
        OcDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (projects.isEmpty()) {
                OcDropdownMenuItem(
                    text = { Text(tr(R.string.proj_empty)) },
                    onClick = { open = false; onManage() },
                )
            }
            projects.forEach { p ->
                val label = if (p.name.isBlank()) tr(R.string.ed_untitled) else p.name
                OcDropdownMenuItem(
                    /* 用一个字符代替勾选图标：免得为这点东西再引一个 @Composable 字面量 */
                    text = { Text(if (p.id == current?.id) "✓ $label" else label, maxLines = 1) },
                    onClick = {
                        open = false
                        vm.setCurrentProject(p.id)
                    },
                )
            }
            HorizontalDivider()
            OcDropdownMenuItem(
                text = { Text(tr(R.string.proj_manage)) },
                onClick = { open = false; onManage() },
            )
        }
    }
}
