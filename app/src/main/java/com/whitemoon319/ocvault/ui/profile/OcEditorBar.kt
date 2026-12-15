package com.whitemoon319.ocvault.ui.profile
import androidx.compose.foundation.background
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.History
import com.whitemoon319.ocvault.ui.design.Icon
import com.whitemoon319.ocvault.ui.design.IconButton
import androidx.compose.material3.MaterialTheme
import com.whitemoon319.ocvault.ui.design.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.text.tr

@Composable
internal fun OcEditorBar(
    name: String,
    canUndo: Boolean,
    onBack: () -> Unit,
    undoLast: () -> Unit,
    onHistory: () -> Unit,
    onBiography: () -> Unit,
    onDelete: () -> Unit,
) {
    TopAppBar(
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = tr(R.string.ed_back))
            }
        },
        title = name.ifBlank { tr(R.string.ed_untitled) },
        actions = {
            /*
             * 撤销。
             *
             * 可撤销与否直接看栈深度（≥ 2 才有一对「现在 / 上一步」），
             * 不另存一个布尔 —— 两份状态迟早会走岔，那时候按钮亮着却
             * 点不动，比按钮灰着更让人困惑。
             */
            IconButton(onClick = undoLast, enabled = canUndo) {
                Icon(
                    Icons.AutoMirrored.Outlined.Undo,
                    contentDescription = tr(R.string.ed_undo),
                    tint = if (canUndo) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    },
                )
            }
            /*
             * 历史（备份）。和关系、世界条目同一个位置、同一个图标。
             *
             * 只置一个标志：真正的 loadVersions 在下面那个
             * `LaunchedEffect(showHistory)` 里做（它本来就有）。
             * 这里再 launch 一次就是重复读库。
             */
            IconButton(onClick = onHistory) {
                Icon(
                    Icons.Outlined.History,
                    contentDescription = tr(R.string.label_history),
                )
            }
            /*
             * 生平：把他的一生（从生卒到参与的每个事件）拼成一篇文章。
             *
             * 放在历史旁边 —— 两者都是「回顾这个人」，一个看改动记录，
             * 一个看人生轨迹。
             */
            IconButton(onClick = onBiography) {
                Icon(
                    Icons.AutoMirrored.Outlined.MenuBook,
                    contentDescription = tr(R.string.biog_generate),
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Outlined.DeleteOutline,
                    contentDescription = tr(R.string.ed_delete),
                    tint = MaterialTheme.colorScheme.error,
                )
            }
        },
        color = MaterialTheme.colorScheme.background,
    )
}
