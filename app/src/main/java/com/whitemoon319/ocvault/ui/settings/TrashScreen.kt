package com.whitemoon319.ocvault.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import com.whitemoon319.ocvault.ui.design.Icon
import com.whitemoon319.ocvault.ui.design.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import com.whitemoon319.ocvault.ui.design.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.repo.TrashItem
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.components.ListItemDivider
import com.whitemoon319.ocvault.ui.components.Tag
import com.whitemoon319.ocvault.ui.text.tr
import java.text.DateFormat
import java.util.Date

/**
 * 回收站。
 *
 * ── 为什么现在才做 ────────────────────────────────────────────────
 *
 * 删除一直是「打墓碑 + 等同步」，数据从来没真的离开数据库，但界面上没有任何
 * 地方列墓碑 —— 于是「我删错了一个人」在体验上等于永久丢失。这个页面只是
 * 把一直存在的东西摆出来，恢复走 `VaultRepo.restoreItem` 那条专门的路径。
 *
 * ── 为什么不分页 ────────────────────────────────────────────────
 *
 * 回收站里的东西是「删掉的」，不是「攒着的」。真到几百条的时候，用户想要的是
 * 「清空」而不是「翻页」，而清空目前不做（服务端没有物理删除，清了也会被
 * 下一次 pull 拉回来 —— 与其做一个假按钮，不如不做）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrashScreen(vm: VaultViewModel, onBack: () -> Unit) {
    val rows by vm.trash.collectAsStateWithLifecycle()

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Outlined.ArrowBack, contentDescription = tr(R.string.label_close))
                    }
                },
                title = {
                    Text(
                        tr(R.string.trash_title),
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { pad ->
        if (rows.isEmpty()) {
            Box(
                Modifier.padding(pad).fillMaxSize(),
                contentAlignment = Alignment.TopCenter,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(top = 96.dp, start = 40.dp, end = 40.dp),
                ) {
                    Text(
                        tr(R.string.trash_empty),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        tr(R.string.trash_empty_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.padding(pad).fillMaxSize(),
                contentPadding = PaddingValues(bottom = 40.dp),
            ) {
                /*
                 * 列表非空时也要说清保留期。
                 *
                 * 只在空状态显示这句，等于「东西真在里面的时候反而看不到」——
                 * 而恰恰是这时候用户才会想「这些会一直留着吗」。
                 */
                item {
                    Text(
                        tr(R.string.trash_empty_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                    )
                }
                items(rows, key = { it.id }) { row ->
                    TrashRow(row = row, onRestore = { vm.restoreFromTrash(row.id) })
                    ListItemDivider()
                }
            }
        }
    }
}

@Composable
private fun TrashRow(row: TrashItem, onRestore: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                /*
                 * 类型用「小标签」而不是一个新列：回收站里一眼要看的是
                 * 「这是谁」，类型只是辅助信息，占一列会把标题挤成两行。
                 */
                Tag(text = tr(kindLabel(row.kind)))
                Text(
                    text = row.title.ifBlank { tr(R.string.label_untitled) },
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (row.subtitle.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = row.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(3.dp))
            Text(
                text = fmtTime(row.at),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
            )
        }
        Spacer(Modifier.width(8.dp))
        TextButton(onClick = onRestore) {
            Text(tr(R.string.trash_restore))
        }
    }
}

/**
 * 种类 → 文案 key。
 *
 * 返回 Int（资源 id）而不是 String：`tr()` 是 @Composable，只能在这里的
 * 上层调用处求值。返回字符串的话，这个函数就得自己拿 Context，也就绕开了
 * 文风开关。
 */
private fun kindLabel(kind: String): Int = when (kind) {
    "oc" -> R.string.label_character
    "world" -> R.string.label_lore
    "relation" -> R.string.label_relation
    "article" -> R.string.label_article
    "project" -> R.string.label_project
    "timeline" -> R.string.label_timeline
    else -> R.string.trash_kind_other
}

/** 用系统 locale 的短格式，不自己拼「M月d日」——那会把英文用户也带上中文 */
private fun fmtTime(at: Long): String =
    if (at <= 0L) "" else DateFormat.getDateTimeInstance(
        DateFormat.SHORT,
        DateFormat.SHORT,
    ).format(Date(at))
