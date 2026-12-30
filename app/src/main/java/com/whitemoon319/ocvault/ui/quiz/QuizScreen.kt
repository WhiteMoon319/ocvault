package com.whitemoon319.ocvault.ui.quiz

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import com.whitemoon319.ocvault.ui.design.OcAssistChip
import com.whitemoon319.ocvault.ui.design.Card
import androidx.compose.material3.CardDefaults
import com.whitemoon319.ocvault.ui.design.CircularProgressIndicator
import com.whitemoon319.ocvault.ui.design.OcFilterChip
import com.whitemoon319.ocvault.ui.design.HorizontalDivider
import com.whitemoon319.ocvault.ui.design.Icon
import com.whitemoon319.ocvault.ui.design.IconButton
import androidx.compose.material3.MaterialTheme
import com.whitemoon319.ocvault.ui.design.TextField
import com.whitemoon319.ocvault.ui.design.Scaffold
import com.whitemoon319.ocvault.ui.design.Text
import com.whitemoon319.ocvault.ui.design.OcTopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import com.whitemoon319.ocvault.ui.design.OcDialog
import com.whitemoon319.ocvault.ui.design.TextButton
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.saveable.rememberSaveable
import com.whitemoon319.ocvault.data.QuizBank
import com.whitemoon319.ocvault.data.net.QuizQuestion
import com.whitemoon319.ocvault.data.model.AnswerLog
import com.whitemoon319.ocvault.data.model.Oc
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.components.ListItemDivider
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.design.OcTextButtonEx
import com.whitemoon319.ocvault.ui.text.tr

@Composable
fun QuizScreen(vm: VaultViewModel, onBack: () -> Unit) {
    val question by vm.todayQuestion.collectAsStateWithLifecycle()
    val todayAnswered by vm.todayAnswers.collectAsStateWithLifecycle()
    val allAnswers by vm.answers.collectAsStateWithLifecycle()
    val roster by vm.ocs.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val project by vm.currentProject.collectAsStateWithLifecycle()

    val day by vm.quizDay.collectAsStateWithLifecycle()
    val projectId by vm.currentProjectId.collectAsStateWithLifecycle()
    val drafts = vm.answerDrafts
    val ocs = remember(roster, projectId) { roster.filter { it.projectId == projectId } }
    val q = question
    val draftKey = drafts.current(projectId, day, q?.id)
    val pickedOcId = draftKey.ocId
    val aiPicked = draftKey.generated
    val answerText = drafts[draftKey]
    val missing = pickedOcId != null && ocs.none { it.id == pickedOcId }
    fun select(qa: QuizQuestion?, id: String?) {
        drafts.select(AnswerDraftKey(projectId, day, if (qa == null) q?.id else null, qa, id))
    }
    var showAddQuestion by rememberSaveable(projectId) { mutableStateOf(false) }
    var newQuestionText by rememberSaveable(projectId) { mutableStateOf("") }

    val pickedOc: Oc? = ocs.firstOrNull { it.id == pickedOcId }

    /* ── AI 出题（手动触发）── */
    val aiQuestions by vm.ai.aiQuestions.collectAsStateWithLifecycle()
    val aiBusy by vm.ai.aiBusy.collectAsStateWithLifecycle()
    val aiNote by vm.ai.aiNote.collectAsStateWithLifecycle()
    /* 正在改的那条回答（点任意一条记录打开） */
    var editingAnswer by remember { mutableStateOf<AnswerLog?>(null) }
    var reviewing by remember(projectId) { mutableStateOf<AnswerDraftKey?>(null) }
    reviewing?.let { key ->
        drafts.snapshot(key)?.let { saved ->
            OcDialog(onDismissRequest = { reviewing = null }, title = { Text(tr(R.string.quiz_drafts)) },
                text = {
                    androidx.compose.foundation.text.selection.SelectionContainer {
                        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                            Text(listOf(key.date, saved.who.ifBlank { key.ocId ?: tr(R.string.quiz_any) }).joinToString(" · "))
                            Text(saved.prompt)
                            Spacer(Modifier.height(Spacing.sm))
                            Text(saved.text)
                        }
                    }
                }, confirmButton = { TextButton(tr(R.string.label_close), { reviewing = null }) })
        }
    }
    /*
     * 今天被「换一题」排掉几道。
     *
     * 只在 skippedDate 就是今天时才算数 —— 昨天跳过的题今天该回来。
     */
    val skippedCount = remember(day, settings.skippedDate, settings.skippedQuestions) {
        if (settings.skippedDate == day) settings.skippedQuestions.size else 0
    }

    /*
     * AI 的题优先。
     *
     * 作者点了那一行，就是要用这道题作答 —— 如果还让本地题库盖在上面，
     * 他会以为点了没反应。清掉选择（再点一次同一道 / 收起）才回到本地题。
     */
    val prompt = drafts.snapshot(draftKey)?.prompt?.takeIf { it.isNotBlank() } ?: when {
        aiPicked != null -> aiPicked.text
        q != null -> QuizBank.render(q.text, pickedOc)
        else -> ""
    }

    // 回看：按日期分组，最近的在前。
    //
    // 排除今天 —— 今天的已经在上面「今天记了 N 条」完整显示过了。
    // 不排除的话，同一条 AnswerLog 会在两个区块里各渲染一次，
    // 而 LazyColumn 要求 key 全局唯一，重复 key 会直接抛异常崩掉。
    val grouped = remember(allAnswers, day) {
        val today = day
        allAnswers
            .filter { it.date != today }
            .groupBy { it.date }
            .toList()
            .sortedByDescending { it.first }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            OcTopAppBar(
                title = tr(R.string.quiz_title),
                subtitle = tr(R.string.quiz_streak, day, settings.streak),
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, tr(R.string.label_back)) }
                },
            )
        },
    ) { pad ->
        LazyColumn(
            modifier = Modifier.padding(pad).fillMaxSize().navigationBarsPadding().imePadding(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 16.dp, end = 16.dp,
                bottom = Spacing.sectionGap,
            ),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            val unfinished = drafts.unfinished(projectId, day).filter {
                q == null || it != draftKey && (it.generated == null || it.generated !in aiQuestions || it.ocId != it.generated.targetOcId)
            } + drafts.previousDays(projectId, day)
            if (unfinished.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        Text(tr(R.string.quiz_drafts), style = MaterialTheme.typography.labelMedium)
                        unfinished.forEach { key ->
                            val saved = drafts.snapshot(key) ?: return@forEach
                            val label = listOf(key.date, saved.who.ifBlank { key.ocId.orEmpty() }, saved.prompt)
                                .filter { it.isNotBlank() }.joinToString(" · ")
                            if (key.generated != null && key.date == day && q != null) {
                                OcTextButtonEx(label.take(80) + " · " + saved.text.take(24), { drafts.select(key) })
                            } else {
                                OcTextButtonEx(label.take(80) + " · " + saved.text.take(24), { reviewing = key })
                            }
                        }
                    }
                }
            }
            /* ------------------------ 今天的问题 ------------------------ */
            if (q != null) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                        ),
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Column(Modifier.padding(18.dp)) {
                            Text(
                                tr(R.string.quiz_today_pick),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f),
                            )
                            Spacer(Modifier.height(Spacing.sm))
                            Text(
                                prompt,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                }

                /* ─────────────────── AI 出题（手动触发） ─────────────────── */
                item {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(Spacing.snug),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OcAssistChip(
                            onClick = {
                                if (aiBusy) return@OcAssistChip
                                if (aiQuestions.isNotEmpty()) {
                                    vm.ai.clearAi()
                                    select(null, null)
                                } else {
                                    vm.ai.requestAiQuestions()
                                }
                            },
                            label = {
                                Text(if (aiQuestions.isNotEmpty()) tr(R.string.quiz_collapse) else tr(R.string.quiz_ai_make))
                            },
                            enabled = !aiBusy,
                        )
                        if (aiBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                            )
                            Text(
                                tr(R.string.quiz_ai_reading),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                if (!aiNote.isNullOrBlank()) {
                    item {
                        Text(
                            aiNote.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (aiQuestions.isNotEmpty()) {
                    item {
                        Text(
                            tr(R.string.quiz_pick_hint),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    itemsIndexed(
                        items = aiQuestions,
                        key = { i, qa -> "ai-$i-${qa.text.hashCode()}" },
                    ) { i, qa ->
                        AiQuestionRow(
                            qa = qa,
                            selected = aiPicked == qa,
                            onClick = {
                                if (aiPicked == qa) select(null, null) else select(qa, qa.targetOcId)
                            },
                        )
                        if (i != aiQuestions.lastIndex) ListItemDivider(startInset = 16.dp)
                    }
                }

                if (aiPicked != null && aiPicked !in aiQuestions) {
                    item { OcTextButtonEx(tr(R.string.quiz_today_pick), { select(null, null) }) }
                }
                if (missing) {
                    item { Text(tr(R.string.quiz_missing_oc), color = MaterialTheme.colorScheme.error) }
                }
                if (ocs.isNotEmpty() || missing) {
                    item {
                        Text(
                            tr(R.string.quiz_who, project?.name?.ifBlank { tr(R.string.ed_untitled) } ?: tr(R.string.quiz_proj_none)),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(Spacing.tight))
                        /*
                         * 横向滚动而不是 take(4)：角色多一点就选不到后面的人，
                         * 而「问谁」恰恰是这个功能的核心 —— 问十个人得到十个答案，
                         * 才是档案真正的价值。
                         */
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                            item {
                                OcFilterChip(
                                    selected = pickedOcId == null,
                                    onClick = { select(aiPicked, null) },
                                    label = { Text(tr(R.string.quiz_any)) },
                                )
                            }
                            items(ocs, key = { it.id }) { oc ->
                                OcFilterChip(
                                    selected = pickedOcId == oc.id,
                                    onClick = {
                                        select(aiPicked, oc.id.takeUnless { it == pickedOcId })
                                    },
                                    label = {
                                        Text(
                                            oc.name.ifBlank { tr(R.string.ed_untitled) },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                )
                            }
                        }
                    }
                }

                item {
                    TextField(
                        value = answerText,
                        onValueChange = { drafts.edit(draftKey, it, prompt, pickedOc?.name.orEmpty()) },
                        enabled = drafts.pending != draftKey,
                        modifier = Modifier.fillMaxWidth(),
                        label = tr(R.string.quiz_answer_hint),

                        useLabelAsPlaceholder = true,
                        minLines = 4,
                        maxLines = 12,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default),
                    )
                }

                item {
                    /*
                     * 三个操作横向排开，放不下就换行。
                     *
                     * 原来用的是 Row：中文标签（「记下来」「自己出一题」「换一题」）
                     * 加上前置图标后，三者宽度和在窄屏上必然超出一行。Row 不会换行，
                     * 第三枚被压到只剩图标宽度 —— 文字逐字折成竖排三行，
                     * 还会溢出到屏幕外被裁掉半截。
                     *
                     * FlowRow 会在放不下时把「换一题」整体挪到第二行，
                     * 每个 chip 保持自己的自然宽度。
                     */
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(Spacing.snug),
                        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                    ) {
                        OcAssistChip(
                            onClick = { vm.answerToday(draftKey, prompt, answerText, pickedOc) },
                            enabled = drafts.pending == null && answerText.isNotBlank(),
                            label = { Text(tr(if (missing) R.string.quiz_save_any else R.string.quiz_save)) },
                            leadingIcon = { Icon(Icons.Outlined.Check, contentDescription = null) },
                        )
                        OcAssistChip(
                            onClick = { showAddQuestion = !showAddQuestion },
                            label = { Text(if (showAddQuestion) tr(R.string.quiz_collapse) else tr(R.string.quiz_own)) },
                            leadingIcon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                        )
                        /*
                         * 换一题。
                         *
                         * 只在「系统出的那道」上出现：AI 挑的题是用户自己选的，
                         * 觉得不合适换一道 AI 的就行，不必再记一笔跳过。
                         */
                        if (aiPicked == null) {
                            OcAssistChip(
                                onClick = { vm.skipQuestion(q) },
                                label = { Text(tr(R.string.quiz_skip)) },
                                leadingIcon = {
                                    Icon(Icons.Outlined.Refresh, contentDescription = null)
                                },
                            )
                        }
                    }
                    if (drafts.failed == draftKey) {
                        Text(tr(R.string.quiz_write_failed), color = MaterialTheme.colorScheme.error)
                    }
                    if (skippedCount > 0) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                tr(R.string.quiz_skipped_n, skippedCount),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            OcTextButtonEx(tr(R.string.quiz_restore_skipped), onClick = { vm.clearSkippedQuestions() })
                        }
                    }
                }

                if (showAddQuestion) {
                    item {
                        Column {
                            TextField(
                                value = newQuestionText,
                                onValueChange = { newQuestionText = it },
                                modifier = Modifier.fillMaxWidth(),
                                label = tr(R.string.quiz_own_hint),

                                useLabelAsPlaceholder = true,
                                minLines = 2,
                            )
                            Spacer(Modifier.height(Spacing.sm))
                            OcAssistChip(
                                onClick = {
                                    if (newQuestionText.isBlank()) return@OcAssistChip
                                    vm.addCustomQuestion(newQuestionText)
                                    newQuestionText = ""
                                    showAddQuestion = false
                                },
                                label = { Text(tr(R.string.quiz_add_bank)) },
                            )
                        }
                    }
                }
            }

            /* ------------------------ 今天已答 ------------------------ */
            if (todayAnswered.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(Spacing.sm))
                    Text(
                        tr(R.string.quiz_today_n, todayAnswered.size),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                itemsIndexed(todayAnswered, key = { _, log -> "today-${log.id}" }) { i, log ->
                    AnswerRow(log, highlighted = true, onClick = { editingAnswer = log })
                    if (i != todayAnswered.lastIndex) {
                        ListItemDivider(startInset = 16.dp)
                    }
                }
            }

            /* ------------------------- 年轮回看 ------------------------- */
            if (grouped.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(Spacing.lg))
                    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                    Spacer(Modifier.height(Spacing.lg))
                    Text(
                        tr(R.string.quiz_review),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        tr(R.string.quiz_review_n, allAnswers.size, grouped.size),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                grouped.forEach { (date, logs) ->
                    item(key = "d-$date") {
                        Spacer(Modifier.height(Spacing.snug))
                        Text(
                            date,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    itemsIndexed(logs, key = { _, log -> "hist-${log.id}" }) { i, log ->
                        AnswerRow(log, highlighted = false, onClick = { editingAnswer = log })
                        if (i != logs.lastIndex) {
                            ListItemDivider(startInset = 16.dp)
                        }
                    }
                }
            } else if (q == null) {
                item {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        Text(
                            tr(R.string.quiz_bank_not_ready),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
    /*
     * 回答的编辑 / 删除。
     *
     * 挂在点击上，不塞一行图标：回看区一天十几条，每条右侧两个按钮会把正文
     * 挤成一条缝。点开再改，是这一页唯一不打扰阅读的做法。
     */
    editingAnswer?.let { log ->
        AnswerEditDialog(
            log = log,
            onDismiss = { editingAnswer = null },
            onCommit = { text, result -> vm.editAnswer(log, text, result) },
        )
    }
}

/**
 * 一行 AI 出题候选。
 *
 * 把 anchor（档案依据）显示出来是刻意的：作者能一眼看出「这题是从哪句话
 * 推出来的」，而不只是相信模型。服务端已经把 anchor 为空的题丢掉了，
 * 所以这里一定拿得到值。
 *
 * 选中时整行压一层 surfaceContainerLow —— 和「今天记了 N 条」的高亮一致，
 * 都是「这一条是当前关注的」。
 */
@Composable
private fun AiQuestionRow(
    qa: QuizQuestion,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .background(
                if (selected) MaterialTheme.colorScheme.surfaceContainerLow
                else Color.Transparent
            )
            .padding(horizontal = Spacing.lg, vertical = Spacing.md)
    ) {
        Text(qa.text, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(5.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(Spacing.snug),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                qa.anchor,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.tertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Text(
                tr(R.string.quiz_difficulty, qa.difficulty),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
            )
        }
    }
}

@Composable
private fun AnswerRow(log: AnswerLog, highlighted: Boolean, onClick: () -> Unit) {
    /*
     * 高亮用整行底色，不用卡片。
     *
     * 原来是每答一条就一张 Card —— 回看区一天十几条，就是十几张浮起的
     * 小卡片，中间还要靠 12dp 间隙分开，滚动时整屏都在动。
     * 现在整块连续，今天的记录用 surfaceContainerLow 压一层底，历史记录
     * 就是干净的行，靠缩进分隔线分条。
     */
    Column(
        Modifier
            .fillMaxWidth()
            .then(
                if (highlighted) {
                    Modifier.background(MaterialTheme.colorScheme.surfaceContainerLow)
                } else {
                    Modifier
                }
            )
            .clickable { onClick() }
            .padding(horizontal = Spacing.lg, vertical = Spacing.md)
    ) {
        Text(
            log.questionText,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(Spacing.tight))
        Text(log.answer, style = MaterialTheme.typography.bodyMedium)
        if (log.ocName.isNotBlank()) {
            Spacer(Modifier.height(Spacing.tight))
            Text(
                "— ${log.ocName}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
            )
        }
    }
}

/**
 * 改 / 删一条回答。
 *
 * 删除做成「点两次」而不是再弹一层确认框：小屏上二次确认会把键盘顶掉一半，
 * 而这是用户自己的记录，误删一条的代价远小于每次删都要多点一层。
 */
@Composable
private fun AnswerEditDialog(
    log: AnswerLog,
    onDismiss: () -> Unit,
    onCommit: (String?, (Boolean, AnswerLog?) -> Unit) -> Unit,
) {
    var text by remember(log.id) { mutableStateOf(log.answer) }
    var confirming by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var current by remember { mutableStateOf<AnswerLog?>(null) }
    fun commit(value: String?) {
        if (pending) return
        pending = true
        onCommit(value) { saved, latest ->
            pending = false
            if (saved) onDismiss() else {
                confirming = false
                failed = true
                current = latest
            }
        }
    }
    OcDialog(
        onDismissRequest = { if (!pending) onDismiss() },
        title = { Text(tr(R.string.ans_edit_title)) },
        text = {
            Column {
                Text(
                    log.questionText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(Spacing.sm))
                TextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 4,
                    maxLines = 12,
                    enabled = !pending,
                )
                if (failed) {
                    Text(tr(R.string.answer_changed), color = MaterialTheme.colorScheme.error)
                    current?.let { Text(it.answer, modifier = Modifier.heightIn(max = 140.dp).verticalScroll(rememberScrollState())) }
                }
                if (confirming) {
                    Spacer(Modifier.height(Spacing.tight))
                    Text(
                        tr(R.string.ans_delete_confirm),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(tr(R.string.ans_save), onClick = { commit(text) }, enabled = !pending && text.isNotBlank())
        },
        dismissButton = {
            OcTextButtonEx(if (confirming) tr(R.string.ans_delete_yes) else tr(R.string.ans_delete), onClick = { if (confirming) commit(null) else if (!pending) confirming = true }, contentColor = MaterialTheme.colorScheme.error)
        },
    )
}
