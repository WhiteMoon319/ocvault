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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Search
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.outlined.Settings
import com.whitemoon319.ocvault.ui.design.OcDialog
import com.whitemoon319.ocvault.ui.design.Button
import com.whitemoon319.ocvault.ui.design.Checkbox
import com.whitemoon319.ocvault.ui.design.OcDropdownMenu
import com.whitemoon319.ocvault.ui.design.OcDropdownMenuItem
import com.whitemoon319.ocvault.ui.design.Surface
import com.whitemoon319.ocvault.ui.design.TextButton
import com.whitemoon319.ocvault.ui.design.OcExtendedFab
import com.whitemoon319.ocvault.ui.design.OcAssistChip
import com.whitemoon319.ocvault.ui.design.OcFilterChip
import com.whitemoon319.ocvault.ui.design.Icon
import com.whitemoon319.ocvault.ui.design.IconButton
import androidx.compose.material3.MaterialTheme
import com.whitemoon319.ocvault.ui.design.TextField
import com.whitemoon319.ocvault.ui.design.Scaffold
import com.whitemoon319.ocvault.ui.design.Text
import com.whitemoon319.ocvault.ui.design.TopAppBar
import androidx.compose.runtime.Composable
import com.whitemoon319.ocvault.ui.time.showHistoryIfActive
import com.whitemoon319.ocvault.ui.time.Shelf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.res.stringResource
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.time.label
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.design.OcTopAppBar
import com.whitemoon319.ocvault.ui.design.OcTextButtonEx
import com.whitemoon319.ocvault.data.model.Stamp
import com.whitemoon319.ocvault.data.model.TimelineMath
import com.whitemoon319.ocvault.ui.timeline.StampDialog
import com.whitemoon319.ocvault.ui.timeline.stampText
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.project.ProjectSwitcher
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import com.whitemoon319.ocvault.ui.components.Tag
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.calculateEndPadding

@Composable
@OptIn(ExperimentalLayoutApi::class)
fun ProfileScreen(
    vm: VaultViewModel,
    onOpen: (String) -> Unit,
    onSlice: (String, String, Stamp?) -> Unit,
    onSearch: () -> Unit,
    onManageProjects: () -> Unit,
    onOpenSettings: () -> Unit,
    /**
     * 多选状态上报。
     *
     * 多选时这一页会占住 Scaffold.bottomBar 放操作条，而外层 VaultApp 还画着
     * 全局悬浮底栏 —— 那条栏只看当前路由，不知道里面在选东西，会把操作条
     * 盖住。所以把状态报上去，让底栏让位。
     */
    onSelectionChange: (Boolean) -> Unit = {},
    onTimeline: () -> Unit = {},
) {
    if (showHistoryIfActive(vm, Shelf.Cast)) return
    val ocs by vm.ocs.collectAsStateWithLifecycle()
    val projects by vm.projects.collectAsStateWithLifecycle()
    val projectId by vm.currentProjectId.collectAsStateWithLifecycle()
    var query by remember(projectId) { mutableStateOf("") }
    var creating by remember { mutableStateOf(false) }
    /* 当前选中的标签；null = 不过滤 */
    var activeTag by remember(projectId) { mutableStateOf<String?>(null) }
    /* 角色定位筛选；null = 全部 */
    var roleFilter by remember(projectId) { mutableStateOf<String?>(null) }
    var sort by remember { mutableStateOf(OcSort.Recent) }
    var sortMenu by remember { mutableStateOf(false) }
    /*
     * 档案的「时刻」。
     *
     * `null` = 不加时间过滤，每人显示自己当前的样子（老行为）。
     * 选了某一刻之后，整页换成那一刻的全员 —— 名字、定位、角色定位、字段值
     * 都跟着走。覆盖是增量的，那一刻没提过的字段原样保留。
     */
    val main by vm.timeline.collectAsStateWithLifecycle()
    val lineState by vm.projectLines.state.collectAsStateWithLifecycle()
    val branch = lineState.book?.takeIf { it.projectId == projectId && main.projectId == projectId }?.active
    val timeline = remember(main, branch) { branch?.axis(main) ?: main }
    var atStamp by remember(projectId, branch?.id) {
        val latest = if (branch?.base == null) null else timeline.events.maxByOrNull {
            TimelineMath.orderKey(timeline.eras, it.stamp) ?: Long.MIN_VALUE
        }?.stamp
        mutableStateOf(latest)
    }
    var showStampPicker by remember(projectId, branch?.id) { mutableStateOf(false) }
    var roleMenu by remember { mutableStateOf(false) }
    /* 时刻 / 标签两个新下拉的展开状态 */
    var stampMenu by remember { mutableStateOf(false) }
    var tagMenu by remember { mutableStateOf(false) }
    /* 多选：进入后每行前面出现勾选框，顶栏换成「已选 N 项」 */
    var selecting by remember(projectId) { mutableStateOf(false) }
    /*
     * 告诉外层（VaultApp）现在是不是多选模式。
     *
     * onDispose 里复位是必须的：从档案页导航走之后这个 Composable 会被销毁，
     * 如果不复位，selectionMode 会一直停在 true，别的页面底栏就再也不出现了。
     */
    LaunchedEffect(selecting) { onSelectionChange(selecting) }
    DisposableEffect(Unit) { onDispose { onSelectionChange(false) } }
    val selected = remember(projectId) { mutableStateListOf<String>() }
    androidx.activity.compose.BackHandler(enabled = selecting) {
        selected.clear()
        selecting = false
    }
    var bulkMoveMenu by remember(projectId) { mutableStateOf(false) }
    var confirmBulkDelete by remember(projectId) { mutableStateOf(false) }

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

    /*
     * 当前企划里出现过的全部标签。
     *
     * 在内存里扫一遍就够 —— 标签藏在 payload 的 JSON 里，要用 SQL 拿只能上
     * json_extract（索引全废）；几百条记录扫一次是微秒级的事。
     */
    val allTags = remember(ocs) { ocs.flatMap { it.tags }.distinct().sorted() }

    /*
     * 搜索与标签是「与」关系：先按标签过一遍，再在里面找关键词。
     * 两者都为空时原样返回，不做无意义的 copy —— LazyColumn 的 key 没变，
     * 列表就不会重建。
     */
    val cast = remember(ocs, atStamp, timeline) { TimelineMath.castAt(ocs, timeline, atStamp) }
    val shown = remember(cast, query, activeTag, roleFilter, sort) {
        val q = query.trim()
        val filtered = cast.filter { oc ->
            (activeTag == null || activeTag in oc.tags) &&
                (roleFilter == null || oc.role == roleFilter) &&
                (
                    q.isEmpty() ||
                        oc.name.contains(q, true) ||
                        oc.subtitle.contains(q, true) ||
                        oc.fields.any { it.value.contains(q, true) }
                    )
        }
        /*
         * 排序。
         *
         * 「按名字」时没名字的排最后 —— 否则一堆空名字会挤在列表最前面，
         * 而那些恰恰是最没内容可看的记录。用 '\uFFFF' 顶上去比写自定义
         * Comparator 干净：它比任何正常字符都大。
         */
        when (sort) {
            OcSort.Recent -> filtered.sortedByDescending { it.updatedAt }
            OcSort.Name -> filtered.sortedBy { it.name.ifBlank { "\uFFFF" } }
            OcSort.Filled -> filtered.sortedByDescending {
                it.filledCount.toFloat() / it.fields.size.coerceAtLeast(1)
            }
        }
    }

    LaunchedEffect(shown) {
        if (selecting) selected.retainAll(shown.mapTo(hashSetOf()) { it.id })
    }

    if (showStampPicker) {
        StampDialog(
            initial = atStamp,
            eras = timeline.eras,
            /* 时间轴上已有的时刻可以直接挑，不用手填 */
            suggestions = TimelineMath.sorted(timeline.eras, timeline.events),
            onDismiss = { showStampPicker = false },
            onConfirm = { atStamp = it; showStampPicker = false },
        )
    }

    /*
     * 悬浮底栏压在内容上的高度。
     *
     * 它要交给 Scaffold 的 contentWindowInsets：FAB 的位置是按「内容区底部」
     * 算的，content 不让位，FAB 就会贴到屏幕底、直接压在胶囊上（盖住右侧
     * 两个图标）。content 自己**不消费**这个 bottom —— 列表要一路铺到屏幕底，
     * 玻璃才有东西可透。
     */
    val barInset = com.whitemoon319.ocvault.ui.components.LocalFloatingBarInset.current
    val barInsetPx = with(androidx.compose.ui.platform.LocalDensity.current) {
        barInset.roundToPx()
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, barInsetPx),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            if (selecting) {
                /*
                 * 选择模式下的顶栏：整条换成「已选 N 项 + 全选 + 退出」。
                 *
                 * 不保留原顶栏再加一条工具栏 —— 顶部两条栏会把列表压掉一小截，
                 * 而在选择模式下「这是谁的列表」已经不重要了。
                 */
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = {
                            selecting = false
                            selected.clear()
                        }) {
                            Icon(Icons.Outlined.Close, contentDescription = tr(R.string.bulk_exit))
                        }
                    },
                    title = tr(R.string.bulk_selected_n, selected.size),
                    actions = {
                        TextButton(tr(R.string.bulk_select_all), onClick = {
                            if (shown.isNotEmpty() && selected.size == shown.size && shown.all { it.id in selected }) {
                                selected.clear()
                            } else {
                                selected.clear()
                                selected.addAll(shown.map { it.id })
                            }
                        })
                    },
                    color = MaterialTheme.colorScheme.background,
                )
            } else {
                OcTopAppBar(
                    titleContent = {
                        Column {
                            Text(
                                tr(R.string.prof_title),
                                style = MaterialTheme.typography.headlineMedium,
                            )
                            /*
                             * 企划切换器就挂在标题下面。
                             *
                             * 它从底栏搬下来之后，这里是唯一的切换入口 —— 而档案页
                             * 本来就是「切完企划第一个要看的东西」，放这儿顺路。
                             */
                            ProjectSwitcher(vm = vm, onManage = onManageProjects)
                        }
                    },
                    actions = {
                        /* 全局搜索的入口。列表里那个搜索框只筛当前企划，子集，两件事 */
                        IconButton(onClick = onSearch) {
                            Icon(
                                Icons.Outlined.Search,
                                contentDescription = tr(R.string.search_title),
                            )
                        }
                        IconButton(onClick = {
                            selecting = true
                            selected.clear()
                        }) {
                            Icon(
                                Icons.Outlined.CheckCircle,
                                contentDescription = tr(R.string.bulk_select),
                            )
                        }
                        /*
                         * 设置。
                         *
                         * 企划撤出底栏的时候漏了这件事 —— 设置原来只挂在企划页右上角，
                         * 而企划页现在要「档案 → 下拉 → 管理企划」才到得了。一个
                         * 全局设置藏在三层之下，等于没有。
                         */
                        IconButton(onClick = onOpenSettings) {
                            Icon(
                                Icons.Outlined.Settings,
                                contentDescription = tr(R.string.set_title),
                            )
                        }
                    },
                )
            }
        },
        floatingActionButton = {
            /* 选择模式下不显示「新建」—— 那只手在挑东西，不想新建 */
            if (!selecting) {
                OcExtendedFab(
                    onClick = {
                        if (creating) return@OcExtendedFab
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
            }
        },
        /*
         * 选择模式下的操作条。
         *
         * 放在 bottomBar 而不是 FAB 的位置：这里是两个并列动作（移动 / 删除），
         * 没有主次之分，塞进一个 FAB 会变成「点开再选」的两步操作。
         */
        bottomBar = {
            if (selecting) {
                /*
                 * 选择模式下的操作条。
                 *
                 * 层级用 surfaceContainerHigh 而不是 surface：M3 里 surface 与
                 * background 同值（98% 白），这条条会和列表底完全糊在一起；
                 * 玻璃模式下 surface 族还是 0.82 透明度，会透出底下的内容。
                 * OpaqueTheme 负责在玻璃模式换回不透明配色。
                 *
                 * 两个动作都用文字按钮：它们并列、没有主次，重量必须一致。
                 * 只用颜色区分危险度 —— 删除是 error 色。
                 */
                OpaqueTheme {
                    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = Spacing.lg, vertical = Spacing.sm),

                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box {
                            OcTextButtonEx(
                                text = tr(R.string.bulk_move),
                                onClick = { bulkMoveMenu = true },
                                enabled = selected.isNotEmpty(),
                                /* 提示「这一下是展开菜单」，不是直接移动 */
                                trailingIcon = {
                                    Icon(
                                        Icons.Outlined.ExpandMore,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                },
                            )
                            OcDropdownMenu(
                                expanded = bulkMoveMenu,
                                onDismissRequest = { bulkMoveMenu = false },
                            ) {
                                projects.forEach { p ->
                                    OcDropdownMenuItem(
                                        text = { Text(p.name.ifBlank { tr(R.string.proj_unnamed) }) },
                                        onClick = {
                                            vm.moveOcsTo(selected.toList(), p.id)
                                            bulkMoveMenu = false
                                            selecting = false
                                            selected.clear()
                                        },
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        OcTextButtonEx(
                            text = tr(R.string.bulk_delete),
                            onClick = { confirmBulkDelete = true },
                            enabled = selected.isNotEmpty(),
                            contentColor = MaterialTheme.colorScheme.error,
                        )
                    }
                    }
                }
            }
        },
    ) { pad ->
        Column(
            Modifier
                .padding(
                    start = pad.calculateStartPadding(androidx.compose.ui.platform.LocalLayoutDirection.current),
                    top = pad.calculateTopPadding(),
                    end = pad.calculateEndPadding(androidx.compose.ui.platform.LocalLayoutDirection.current),
                )
                .fillMaxSize(),
        ) {
            if (branch?.base != null) Text(tr(R.string.lines_profile),
                modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.xs),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            TextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.lg),
                label = tr(R.string.prof_search_hint),

                useLabelAsPlaceholder = true,
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.padding(start = Spacing.lg, end = Spacing.sm)) },
                singleLine = true,
            )

            Spacer(Modifier.height(Spacing.md))

            /*
             * 时刻条。
             *
             * 和搜索框并排会把它挤窄，所以单独一行。一个企划里的人少则几个、
             * 多则几十，用 chip 横着排比下拉菜单快 —— 换时刻是浏览动作。
             */
            /*
             * 筛选条：一行四个下拉。
             *
             * 原来是三块各占一行：
             *   1. 「全部时刻」+「选时刻」两个 chip —— 两段式，清空还得再点一次；
             *   2. 标签横向滚动条 —— 标签一多，最后一个被屏幕右缘硬切；
             *   3. 排序 + 定位 —— 这两个本来就是下拉。
             *
             * 现在统一成「一个维度一个按钮，点开是菜单」，和关系页一致：
             * 默认只占一行，当前值直接写在按钮上，不点开也知道筛的是什么。
             */
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.listHorizontal),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                if (branch != null) {
                    com.whitemoon319.ocvault.ui.time.StudioEntry(vm, com.whitemoon319.ocvault.ui.time.Desk.Cast)
                    OcAssistChip(onClick = onTimeline, label = {
                        Text(tr(R.string.trial_title) + " · " + branch.label(),
                            maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    })
                }
                /* ── 时刻 ── */
                Box {
                    OcAssistChip(
                        onClick = { stampMenu = true },
                        label = {
                            val at = atStamp
                            Text(
                                if (at == null) {
                                    tr(R.string.prof_at_all)
                                } else {
                                    stampText(timeline.eras, at)
                                },
                                maxLines = 1,
                            )
                        },
                        trailingIcon = {
                            Icon(Icons.Outlined.ExpandMore, contentDescription = null)
                        },
                    )
                    OcDropdownMenu(
                        expanded = stampMenu,
                        onDismissRequest = { stampMenu = false },
                    ) {
                        OcDropdownMenuItem(
                            text = { Text(tr(R.string.prof_at_all)) },
                            onClick = {
                                atStamp = null
                                stampMenu = false
                            },
                        )
                        OcDropdownMenuItem(
                            text = { Text(tr(R.string.prof_at_pick)) },
                            onClick = {
                                stampMenu = false
                                showStampPicker = true
                            },
                        )
                    }
                }

                /* ── 标签（一个标签都没有时整块不出现）── */
                if (allTags.isNotEmpty()) {
                    Box {
                        OcAssistChip(
                            onClick = { tagMenu = true },
                            label = {
                                Text(activeTag ?: tr(R.string.label_tags), maxLines = 1)
                            },
                            trailingIcon = {
                                Icon(Icons.Outlined.ExpandMore, contentDescription = null)
                            },
                        )
                        OcDropdownMenu(
                            expanded = tagMenu,
                            onDismissRequest = { tagMenu = false },
                        ) {
                            OcDropdownMenuItem(
                                text = { Text(tr(R.string.filter_all)) },
                                onClick = {
                                    activeTag = null
                                    tagMenu = false
                                },
                            )
                            allTags.forEach { t ->
                                OcDropdownMenuItem(
                                    text = { Text(t) },
                                    onClick = {
                                        activeTag = if (activeTag == t) null else t
                                        tagMenu = false
                                    },
                                )
                            }
                        }
                    }
                }

                /* ── 排序 ── */
                Box {
                    OcFilterChip(
                        selected = sort != OcSort.Recent,
                        onClick = { sortMenu = true },
                        label = { Text(tr(sort.labelRes)) },
                    )
                    OcDropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                        OcSort.entries.forEach { s ->
                            OcDropdownMenuItem(
                                text = { Text(tr(s.labelRes)) },
                                onClick = {
                                    sort = s
                                    sortMenu = false
                                },
                            )
                        }
                    }
                }

                /* ── 定位 ── */
                Box {
                    OcFilterChip(
                        selected = roleFilter != null,
                        onClick = { roleMenu = true },
                        label = { Text(roleFilter ?: tr(R.string.filter_role)) },
                    )
                    OcDropdownMenu(expanded = roleMenu, onDismissRequest = { roleMenu = false }) {
                        OcDropdownMenuItem(
                            text = { Text(tr(R.string.filter_all)) },
                            onClick = {
                                roleFilter = null
                                roleMenu = false
                            },
                        )
                        Oc.ROLES.forEach { r ->
                            OcDropdownMenuItem(
                                text = { Text(r) },
                                onClick = {
                                    roleFilter = r
                                    roleMenu = false
                                },
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(Spacing.xs))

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
                val portrait = com.whitemoon319.ocvault.ui.theme.LocalPaper.current != null && !selecting
                var expanded by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(true) }
                LazyColumn(contentPadding = PaddingValues(bottom = barInset + Spacing.fabClearance)) {
                    if (portrait) item {
                        val subject = shown.first()
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(tr(R.string.paper_bio), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                                TextButton(tr(if (expanded) R.string.paper_fold else R.string.paper_expand), { expanded = !expanded })
                            }
                            if (expanded) Row(Modifier.fillMaxWidth().clickable { onOpen(subject.id) }.padding(vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                OcAvatar(oc = subject, size = 78.dp)
                                Column(Modifier.weight(1f).padding(start = 16.dp)) {
                                    Text(subject.name.ifBlank { tr(R.string.label_untitled) },
                                        style = MaterialTheme.typography.headlineLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    val description = subject.subtitle.ifBlank { subject.role }
                                    if (description.isNotBlank()) Text(description, style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 3, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            ListItemDivider()
                        }
                    }
                    itemsIndexed(shown, key = { _, oc -> oc.id }) { index, oc ->
                        OcRow(
                            oc = oc,
                            projectName = projectName[oc.projectId],
                            selecting = selecting,
                            checked = oc.id in selected,
                            onSlice = { onSlice(oc.projectId, oc.id, atStamp.takeIf { branch?.base == null }) },
                            onClick = {
                                if (selecting) {
                                    if (oc.id in selected) selected.remove(oc.id) else selected.add(oc.id)
                                } else {
                                    onOpen(oc.id)
                                }
                            },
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
    /*
     * 批量删除确认。
     *
     * 不做「长按即删」：批量删除的代价是成片消失，必须有一次明确的确认。
     * 文案里写清「可以去回收站恢复」，让人敢按下去 —— 也让人知道自己随时能反悔。
     */
    if (confirmBulkDelete) {
        OpaqueTheme {
            OcDialog(
                onDismissRequest = { confirmBulkDelete = false },
                title = { Text(tr(R.string.bulk_delete)) },
                text = { Text(tr(R.string.bulk_delete_confirm, selected.size)) },
                confirmButton = {
                    OcTextButtonEx(tr(R.string.label_delete), onClick = {
                        val ids = selected.toList()
                        confirmBulkDelete = false
                        selecting = false
                        selected.clear()
                        vm.deleteOcs(ids)
                    }, contentColor = MaterialTheme.colorScheme.error)
                },
                dismissButton = {
                    TextButton(tr(R.string.label_cancel), onClick = { confirmBulkDelete = false })
                },
            )
        }
    }
}

@Composable
private fun OcRow(
    oc: Oc,
    onSlice: () -> Unit,
    projectName: String?,
    selecting: Boolean,
    checked: Boolean,
    onClick: () -> Unit,
) {
    val accent = Color(oc.colorArgb.normalizedAccent().toInt())

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = Spacing.lg, vertical = Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selecting) {
            Checkbox(checked = checked, onCheckedChange = { onClick() })
            Spacer(Modifier.width(Spacing.xs))
        }
        OcAvatar(oc = oc, size = 44.dp)
        Spacer(Modifier.width(Spacing.md))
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
                Spacer(Modifier.width(Spacing.sm))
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
            /*
             * 标签行：最多三个，多出来的折成 +N。
             *
             * 只显示前三个而不是全显示 —— 行高固定，卡片才等距。想看全部就点进去，
             * 那里有完整的标签编辑区。
             */
            if (oc.tags.isNotEmpty()) {
                Spacer(Modifier.height(5.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),

                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    oc.tags.take(3).forEach { t -> Tag(text = t) }
                    if (oc.tags.size > 3) {
                        Tag(text = "+${oc.tags.size - 3}")
                    }
                }
            }
            if (selecting) Spacer(Modifier.height(Spacing.sm))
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
                Spacer(Modifier.width(Spacing.sm))
                Text(
                    "$filled/$total",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!selecting) {
                    Spacer(Modifier.width(Spacing.sm))
                    OcTextButtonEx(tr(R.string.slice_entry), onClick = onSlice,
                        contentPadding = PaddingValues(horizontal = Spacing.sm, vertical = Spacing.xs))
                }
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
            .padding(horizontal = Spacing.tight, vertical = 2.dp)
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
            Spacer(Modifier.height(Spacing.tight))
            Text(
                if (hasAny) tr(R.string.prof_not_found_hint)
                else tr(R.string.prof_empty_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * 列表排序方式。
 *
 * `labelRes` 存资源 id 而不是字符串：`ProfileScreen` 里要在 remember 的
 * 计算块之外取文案（`tr()` 是 @Composable，不能进 remember 的 lambda）。
 */
private enum class OcSort(val labelRes: Int) {
    Recent(R.string.sort_recent),
    Name(R.string.sort_name),
    Filled(R.string.sort_filled),
}
