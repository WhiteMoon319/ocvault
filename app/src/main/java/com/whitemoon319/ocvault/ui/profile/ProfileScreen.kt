package com.whitemoon319.ocvault.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.text.tr
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.data.model.Oc
import com.whitemoon319.ocvault.data.model.normalizedAccent
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.components.ListItemDivider
import com.whitemoon319.ocvault.ui.components.OcAvatar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(vm: VaultViewModel, onOpen: (String) -> Unit) {
    val ocs by vm.ocs.collectAsStateWithLifecycle()
    val projects by vm.projects.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    var creating by remember { mutableStateOf(false) }

    /*
     * 角色卡上要标「他属于哪个企划」。
     *
     * 档案页本来就只显示当前企划的角色，但作者经常在同一批人里来回切
     * （同名角色分布在不同世界线的情况很常见），卡上有个企划名，比让
     * 他退出去看标题更省事。先建索引，别在每张卡里 firstOrNull。
     */
    // tr() 是 @Composable，不能写进 remember 的 lambda 里（remember 的 block 标了
    // @DisallowComposableCalls）。先取出来，再把它当成 remember 的 key 之一 ——
    // 文风一换，索引跟着重建成新名字，不会留着旧文风的字符串。
    val unnamed = tr(R.string.proj_unnamed)
    val projectName = remember(projects, unnamed) {
        projects.associate { it.id to it.name.ifBlank { unnamed } }
    }

    val shown = remember(ocs, query) {
        val q = query.trim()
        if (q.isEmpty()) ocs
        else ocs.filter { oc ->
            oc.name.contains(q, true) ||
                oc.subtitle.contains(q, true) ||
                oc.fields.any { it.value.contains(q, true) }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(tr(R.string.prof_title), style = MaterialTheme.typography.headlineMedium)
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    if (creating) return@ExtendedFloatingActionButton
                    creating = true
                    vm.createOc { id ->
                        creating = false
                        onOpen(id)
                    }
                },
                icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                text = { Text(tr(R.string.prof_new)) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                placeholder = { Text(tr(R.string.prof_search_hint)) },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
            )

            Spacer(Modifier.height(12.dp))

            if (shown.isEmpty()) {
                EmptyHint(hasAny = ocs.isNotEmpty())
            } else {
                /*
                 * 通讯录式列表：不套卡片，行直接铺在页面底色上，靠分隔线划分。
                 *
                 * 之前每个角色一张 Card —— elevation 抬起来 + 圆角 + 卡片底色，
                 * 十几个角色就是十几个浮起的小方块，视觉上是「一堆贴纸」。
                 * 现在整块连续，只有 0.5dp 的分隔线，滚动时也不会每帧重算
                 * 十几张卡片的圆角与裁剪。
                 */
                LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
                    itemsIndexed(shown, key = { _, oc -> oc.id }) { index, oc ->
                        OcRow(
                            oc = oc,
                            projectName = projectName[oc.projectId],
                            onClick = { onOpen(oc.id) },
                        )
                        if (index != shown.lastIndex) {
                            // 缩进到头像右缘，让分隔线从名字左边开始
                            ListItemDivider(startInset = 72.dp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OcRow(oc: Oc, projectName: String?, onClick: () -> Unit) {
    val accent = Color(oc.colorArgb.normalizedAccent().toInt())

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OcAvatar(oc = oc, size = 44.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = oc.name.ifBlank { tr(R.string.label_untitled) },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(Modifier.width(8.dp))
                RolePill(oc.role)
            }
            /*
             * 「一句话定位」和「所属企划」合成一行，不新起 Text。
             *
             * 每多一个带 maxLines + Ellipsis 的 Text，滚动时就要多做一轮
             * 「在哪断字、省略号放哪」的测量。拼成一行既省测量，又不会让
             * 行变高（高度一变，LazyColumn 就要重新算位置）。
             */
            val meta = buildString {
                if (oc.subtitle.isNotBlank()) append(oc.subtitle)
                if (projectName != null) {
                    if (isNotEmpty()) append("  ·  ")
                    append(projectName)
                }
            }
            if (meta.isNotEmpty()) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(7.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                val total = oc.fields.size.coerceAtLeast(1)
                val filled = oc.filledCount
                Box(
                    Modifier
                        .weight(1f)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(filled.toFloat() / total)
                            .height(3.dp)
                            .background(accent)
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    "$filled/$total",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun RolePill(role: String) {
    Box(
        Modifier
            .clip(MaterialTheme.shapes.extraSmall)
            .background(MaterialTheme.colorScheme.primaryContainer)
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            role,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
    }
}

@Composable
private fun EmptyHint(hasAny: Boolean) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.TopCenter) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(64.dp))
            Text(
                if (hasAny) tr(R.string.prof_not_found) else tr(R.string.prof_empty),
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                if (hasAny) tr(R.string.prof_not_found_hint)
                else tr(R.string.prof_empty_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}