package com.whitemoon319.ocvault.ui.quiz

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.AssistChip
import com.whitemoon319.ocvault.ui.design.Card
import androidx.compose.material3.CardDefaults
import com.whitemoon319.ocvault.ui.design.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import com.whitemoon319.ocvault.ui.design.HorizontalDivider
import com.whitemoon319.ocvault.ui.design.Icon
import com.whitemoon319.ocvault.ui.design.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import com.whitemoon319.ocvault.ui.design.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.data.QuizBank
import com.whitemoon319.ocvault.data.net.QuizQuestion
import com.whitemoon319.ocvault.data.model.AnswerLog
import com.whitemoon319.ocvault.data.model.Question
import com.whitemoon319.ocvault.data.model.Oc
import com.whitemoon319.ocvault.data.model.todayKey
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.components.ListItemDivider
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.text.tr

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuizScreen(vm: VaultViewModel) {
    val question by vm.todayQuestion.collectAsStateWithLifecycle()
    val todayAnswered by vm.todayAnswers.collectAsStateWithLifecycle()
    val allAnswers by vm.answers.collectAsStateWithLifecycle()
    val ocs by vm.ocs.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val project by vm.currentProject.collectAsStateWithLifecycle()

    var answerText by remember { mutableStateOf("") }
    var pickedOcId by remember { mutableStateOf<String?>(null) }
    var showAddQuestion by remember { mutableStateOf(false) }
    var newQuestionText by remember { mutableStateOf("") }

    val pickedOc: Oc? = ocs.firstOrNull { it.id == pickedOcId }

    /* ── AI 出题（手动触发）── */
    val aiQuestions by vm.aiQuestions.collectAsStateWithLifecycle()
    val aiBusy by vm.aiBusy.collectAsStateWithLifecycle()
    val aiNote by vm.aiNote.collectAsStateWithLifecycle()
    var aiPicked by remember { mutableStateOf<QuizQuestion?>(null) }
    /* 正在改的那条回答（点任意一条记录打开） */
    var editingAnswer by remember { mutableStateOf<AnswerLog?>(null) }
    /*
     * 今天被「换一题」排掉几道。
     *
     * 只在 skippedDate 就是今天时才算数 —— 昨天跳过的题今天该回来。
     */
    val skippedCount = remember(settings.skippedDate, settings.skippedQuestions) {
        if (settings.skippedDate == todayKey()) settings.skippedQuestions.size else 0
    }

    val q = question
    /*
     * AI 的题优先。
     *
     * 作者点了那一行，就是要用这道题作答 —— 如果还让本地题库盖在上面，
     * 他会以为点了没反应。清掉选择（再点一次同一道 / 收起）才回到本地题。
     */
    val prompt = when {
        aiPicked != null -> aiPicked!!.text
        q != null -> QuizBank.render(q.text, pickedOc)
        else -> ""
    }

    // 回看：按日期分组，最近的在前。
    //
    // 排除今天 —— 今天的已经在上面「今天记了 N 条」完整显示过了。
    // 不排除的话，同一条 AnswerLog 会在两个区块里各渲染一次，
    // 而 LazyColumn 要求 key 全局唯一，重复 key 会直接抛异常崩掉。
    val grouped = remember(allAnswers) {
        val today = todayKey()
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
            TopAppBar(
                title = {
                    Column {
                        Text(tr(R.string.quiz_title), style = MaterialTheme.typography.headlineMedium)
                        Text(
                            tr(R.string.quiz_streak, todayKey(), settings.streak),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { pad ->
        LazyColumn(
            modifier = Modifier.padding(pad).fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 16.dp, end = 16.dp, bottom = 40.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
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
                            Spacer(Modifier.height(8.dp))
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
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AssistChip(
                            onClick = {
                                if (aiBusy) return@AssistChip
                                if (aiQuestions.isNotEmpty()) {
                                    vm.clearAi()
                                    aiPicked = null
                                } else {
                                    vm.requestAiQuestions()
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
                            selected = aiPicked?.text == qa.text,
                            onClick = {
                                aiPicked = if (aiPicked?.text == qa.text) null else qa
                            },
                        )
                        if (i != aiQuestions.lastIndex) ListItemDivider(startInset = 16.dp)
                    }
                }

                if (ocs.isNotEmpty()) {
                    item {
                        Text(
                            tr(R.string.quiz_who, project?.name?.ifBlank { tr(R.string.ed_untitled) } ?: tr(R.string.quiz_proj_none)),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(6.dp))
                        /*
                         * 横向滚动而不是 take(4)：角色多一点就选不到后面的人，
                         * 而「问谁」恰恰是这个功能的核心 —— 问十个人得到十个答案，
                         * 才是档案真正的价值。
                         */
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            item {
                                FilterChip(
                                    selected = pickedOcId == null,
                                    onClick = { pickedOcId = null },
                                    label = { Text(tr(R.string.quiz_any)) },
                                )
                            }
                            items(ocs, key = { it.id }) { oc ->
                                FilterChip(
                                    selected = pickedOcId == oc.id,
                                    onClick = {
                                        pickedOcId = if (pickedOcId == oc.id) null else oc.id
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
                    OutlinedTextField(
                        value = answerText,
                        onValueChange = { answerText = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text(tr(R.string.quiz_answer_hint)) },
                        minLines = 4,
                        maxLines = 12,
                        shape = MaterialTheme.shapes.medium,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default),
                    )
                }

                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AssistChip(
                            onClick = {
                                if (answerText.isBlank()) return@AssistChip
                                /*
                                 * 选中的 AI 题临时包一个 Question 走同一条作答路径。
                                 *
                                 * 不落题库（builtin = false 只是不让它被当成内置题），
                                 * id 用 text 的 hashCode 是为了同一道题重复作答时有稳定的
                                 * 去重依据；真正的 id 由 answerToday 里重新生成的 AnswerLog 持有。
                                 */
                                val target = aiPicked?.let { a ->
                                    Question(
                                        id = "ai-${a.text.hashCode()}",
                                        text = a.text,
                                        scope = a.scope,
                                        builtin = false,
                                    )
                                } ?: q
                                if (target == null) return@AssistChip
                                vm.answerToday(target, answerText, pickedOc)
                                answerText = ""
                                pickedOcId = null
                                aiPicked = null
                            },
                            label = { Text(tr(R.string.quiz_save)) },
                            leadingIcon = { Icon(Icons.Outlined.Check, contentDescription = null) },
                        )
                        AssistChip(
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
                        if (q != null && aiPicked == null) {
                            AssistChip(
                                onClick = { vm.skipQuestion(q) },
                                label = { Text(tr(R.string.quiz_skip)) },
                                leadingIcon = {
                                    Icon(Icons.Outlined.Refresh, contentDescription = null)
                                },
                            )
                        }
                    }
                    if (skippedCount > 0) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                tr(R.string.quiz_skipped_n, skippedCount),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            TextButton(onClick = { vm.clearSkippedQuestions() }) {
                                Text(
                                    tr(R.string.quiz_restore_skipped),
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                        }
                    }
                }

                if (showAddQuestion) {
                    item {
                        Column {
                            OutlinedTextField(
                                value = newQuestionText,
                                onValueChange = { newQuestionText = it },
                                modifier = Modifier.fillMaxWidth(),
                                placeholder = { Text(tr(R.string.quiz_own_hint)) },
                                minLines = 2,
                                shape = MaterialTheme.shapes.medium,
                            )
                            Spacer(Modifier.height(8.dp))
                            AssistChip(
                                onClick = {
                                    if (newQuestionText.isBlank()) return@AssistChip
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
                    Spacer(Modifier.height(8.dp))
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
                    Spacer(Modifier.height(16.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                    Spacer(Modifier.height(16.dp))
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
                        Spacer(Modifier.height(10.dp))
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
            onSave = { vm.updateAnswer(log, it); editingAnswer = null },
            onDelete = { vm.deleteAnswer(log.id); editingAnswer = null },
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
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text(qa.text, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(5.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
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
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text(
            log.questionText,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))
        Text(log.answer, style = MaterialTheme.typography.bodyMedium)
        if (log.ocName.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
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
    onSave: (String) -> Unit,
    onDelete: () -> Unit,
) {
    var text by remember(log.id) { mutableStateOf(log.answer) }
    var confirming by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(R.string.ans_edit_title)) },
        text = {
            Column {
                Text(
                    log.questionText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 4,
                    maxLines = 12,
                )
                if (confirming) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        tr(R.string.ans_delete_confirm),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(text) }, enabled = text.isNotBlank()) {
                Text(tr(R.string.ans_save))
            }
        },
        dismissButton = {
            TextButton(onClick = { if (confirming) onDelete() else confirming = true }) {
                Text(
                    if (confirming) tr(R.string.ans_delete_yes) else tr(R.string.ans_delete),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
    )
}
