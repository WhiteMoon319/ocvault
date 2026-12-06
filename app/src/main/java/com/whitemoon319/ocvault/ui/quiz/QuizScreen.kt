package com.whitemoon319.ocvault.ui.quiz

import androidx.compose.foundation.background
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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.data.QuizBank
import com.whitemoon319.ocvault.data.model.AnswerLog
import com.whitemoon319.ocvault.data.model.Oc
import com.whitemoon319.ocvault.data.model.todayKey
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.components.ListItemDivider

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
    val q = question
    val prompt = if (q != null) QuizBank.render(q.text, pickedOc) else ""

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
                        Text("每日一问", style = MaterialTheme.typography.headlineMedium)
                        Text(
                            "${todayKey()} · 已连续 ${settings.streak} 天",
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
                                "今天问这个",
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

                if (ocs.isNotEmpty()) {
                    item {
                        Text(
                            "问谁（可不选）· 当前企划：${project?.name?.ifBlank { "未命名" } ?: "未选择"}",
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
                                    label = { Text("不限") },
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
                                            oc.name.ifBlank { "未命名" },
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
                        placeholder = { Text("写下你的答案。一两句也行，不必写成小作文。") },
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
                                vm.answerToday(q, answerText, pickedOc)
                                answerText = ""
                                pickedOcId = null
                            },
                            label = { Text("记下来") },
                            leadingIcon = { Icon(Icons.Outlined.Check, contentDescription = null) },
                        )
                        AssistChip(
                            onClick = { showAddQuestion = !showAddQuestion },
                            label = { Text(if (showAddQuestion) "收起" else "自己出一题") },
                            leadingIcon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                        )
                    }
                }

                if (showAddQuestion) {
                    item {
                        Column {
                            OutlinedTextField(
                                value = newQuestionText,
                                onValueChange = { newQuestionText = it },
                                modifier = Modifier.fillMaxWidth(),
                                placeholder = { Text("写一个切口小、能逼出细节的问题") },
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
                                label = { Text("加入题库") },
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
                        "今天记了 ${todayAnswered.size} 条",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                itemsIndexed(todayAnswered, key = { _, log -> "today-${log.id}" }) { i, log ->
                    AnswerRow(log, highlighted = true)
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
                        "回看",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "一共 ${allAnswers.size} 条，散在 ${grouped.size} 天里。",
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
                        AnswerRow(log, highlighted = false)
                        if (i != logs.lastIndex) {
                            ListItemDivider(startInset = 16.dp)
                        }
                    }
                }
            } else if (q == null) {
                item {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        Text(
                            "题库还没准备好，稍后再说。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AnswerRow(log: AnswerLog, highlighted: Boolean) {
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