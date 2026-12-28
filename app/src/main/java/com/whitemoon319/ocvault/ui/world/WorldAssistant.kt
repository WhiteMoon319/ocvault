package com.whitemoon319.ocvault.ui.world

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.roleplay.*
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.timeline.StampField
import com.whitemoon319.ocvault.ui.timeline.stampText
import kotlinx.coroutines.launch

import androidx.compose.ui.platform.LocalContext
import com.whitemoon319.ocvault.OcApp
import com.whitemoon319.ocvault.data.ai.AiConfig
import com.whitemoon319.ocvault.data.ai.RoleplayClient
import com.whitemoon319.ocvault.data.ai.DialogueUsage
import com.whitemoon319.ocvault.ui.roleplay.*
import kotlinx.coroutines.*

@Composable
internal fun WorldAssistant(vm: VaultViewModel, s: WorldSnapshot, initialOwner: String) {
    if (!com.whitemoon319.ocvault.ui.time.originalScope(vm, s.index.project)) return Hint(tr(R.string.mt_main_scope))
    val app = LocalContext.current.applicationContext as OcApp
    val session by vm.session.collectAsStateWithLifecycle()
    val account = session?.userId
    val config by AiConfig.state.collectAsStateWithLifecycle()
    val provider = dialogueProvider(config, account)
    val root = s.index.root
    var owner by rememberSaveable(initialOwner) { mutableStateOf(initialOwner) }
    var article by rememberSaveable { mutableStateOf<String?>(null) }
    var goal by rememberSaveable { mutableStateOf("") }
    var task by rememberSaveable { mutableStateOf(WorldTask.Organize) }
    var budget by rememberSaveable { mutableIntStateOf(16384) }
    val packet by key(s, owner, task, goal, article, budget) {
        produceState<WorldPacket?>(null) {
            val (entry, doc, limit) = Triple(owner,article,budget)
            val instruction = goal
            val mode = task
            delay(130)
            value = withContext(Dispatchers.Default) {
                if (entry in s.entries && (doc == null || s.docs.any { it.id == doc }))
                    WorldContextBuilder.author(s,entry,mode,instruction,doc).limitedTo(limit)
                else null
            }
        }
    }
    val settings = config
    val scope = rememberCoroutineScope()
    var reviewing by remember(s.at, account, settings) { mutableStateOf<WorldPacket?>(null) }
    var options by remember(reviewing, account, settings) { mutableStateOf<List<WorldSuggestion>?>(null) }
    var selected by remember(reviewing, account, settings) { mutableStateOf<Pair<Int,WorldNote>?>(null) }
    var batching by remember(reviewing) { mutableStateOf(false) }
    var submitted by remember(reviewing) { mutableStateOf(emptySet<Int>()) }
    var job by remember { mutableStateOf<Job?>(null) }
    var usage by remember(reviewing) { mutableStateOf<DialogueUsage?>(null) }
    var failed by remember { mutableStateOf(false) }
    DisposableEffect(reviewing, account, settings) { onDispose { job?.cancel() } }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (reviewing == null) {
            Actions {
                listOf(WorldTask.Retrieve to R.string.hub_retrieve, WorldTask.Organize to R.string.hub_organize, WorldTask.Extract to R.string.hub_extract,
                    WorldTask.Check to R.string.hub_audit, WorldTask.Expand to R.string.hub_expand).forEach { (k, r) ->
                    OcFilterChip(task == k, { task = k }, { Text(tr(r)) })
                }
            }
            HubPicker(tr(R.string.hub_owners), s.entries.mapValues { it.value.title }, owner) { owner = requireNotNull(it) }
            HubPicker(tr(R.string.hub_source), s.docs.associate { it.id to it.title }, article, true) { article = it }
            TextField(goal, { if (it.length <= 500) goal = it }, Modifier.fillMaxWidth(), minLines = 2, label = tr(R.string.hub_task))
            Hint(tr(R.string.hub_budget))
            Actions {
                for (limit in listOf(4096,8192,16384)) OcFilterChip(limit == budget, { budget = limit },
                    { Text("${limit/1024} KiB") })
            }
            if (packet == null) Hint(tr(R.string.hub_blocked))
            TextButton(tr(R.string.hub_preview), { reviewing = packet; failed = false }, enabled = packet != null)
        } else {
            val p = requireNotNull(reviewing)
            Hint(tr(if (s.at == null) R.string.hub_no_date else R.string.hub_time_note))
            Hint(tr(R.string.hub_bytes,p.inputBytes()))
            usage?.let { u -> Hint(tr(R.string.hub_usage,u.input?.toString() ?: "—",u.output?.toString() ?: "—")) }
            if (provider != null) Hint(tr(R.string.hub_cost, provider, p.skipped)) else Hint(tr(R.string.hub_unavailable))
            if (goal.isNotBlank()) Text(goal)
            p.excerpts.forEachIndexed { i, e -> HubCard("${i+1} · " + e.title, "") { Text(e.text) } }
            if (packet != p && options == null) Hint(tr(R.string.hub_changed))
            if (failed) Text(tr(R.string.hub_fail), color = MaterialTheme.colorScheme.error)
            if (job != null) TextButton(tr(R.string.rp_stop), { job?.cancel() })
            else {
                if (options == null) TextButton(tr(R.string.hub_send), {
                    if (job != null || packet != p) return@TextButton
                    failed = false
                    job = scope.launch {
                        try {
                            check(vm.currentProjectId.value == p.axis.projectId && vm.worldSourcesCurrent(root.id, p))
                            val measured = DialogueUsage()
                            val result = withContext(Dispatchers.IO) {
                                val text = StringBuilder()
                                val state = RoleplayClient.sendWorld(app, settings, account, newId(), p.request(), measured) {
                                    text.append(it)
                                    require(text.length <= 24000)
                                }
                                check(state == TurnState.Complete)
                                p.parse(text.toString())
                            }
                            ensureActive()
                            check(vm.currentProjectId.value == p.axis.projectId && vm.worldSourcesCurrent(root.id, p))
                            usage = measured
                            options = result
                        } catch (e: CancellationException) { throw e }
                        catch (_: Exception) { failed = true }
                        finally { job = null }
                    }
                }, enabled = provider != null && p == packet && p.excerpts.size >= if (task == WorldTask.Check) 2 else 1)
                TextButton(tr(R.string.hub_reset), { reviewing = null; options = null; failed = false })
            }
            if (options?.isEmpty() == true) Hint(tr(R.string.hub_none))
            options?.forEachIndexed { i, suggestion ->
                HubCard(suggestion.label, tr(if (i in submitted) R.string.hub_recorded else R.string.hub_draft)) {
                    Text(suggestion.text)
                    Hint(tr(R.string.hub_evidence) + " · " + suggestion.evidence.joinToString())
                    if (s.at == null && i !in submitted) TextButton(tr(R.string.hub_review), {
                        selected = i to WorldNote(projectId = root.projectId, rootId = root.id, ownerId = owner,
                            kind = NoteKind.Summary, label = suggestion.label, text = suggestion.text,
                            sourceId = p.citedBy(suggestion)?.id, sourceHash = p.citedBy(suggestion)?.evidenceHash(),
                            evidence = suggestion.evidence.map { j ->
                                val e = p.excerpts[j - 1]
                                e.title + "\n" + e.text
                            })
                    })
                }
            }
            val suggestions = options.orEmpty().withIndex().filter { it.index !in submitted }
            if (s.at == null && suggestions.isNotEmpty()) {
                TextButton(tr(R.string.hub_batch), { batching = true })
                if (batching) WorldBatch(vm, s.index, p, owner, suggestions.map { it.value }, { batching = false }) { ids ->
                    submitted = submitted + ids.map { suggestions[it].index }
                    batching = false
                }
            }
            selected?.let { (i, note) ->
                WorldNoteEditor(vm, s.index, note, null, { selected = null }) { n ->
                    val ok = vm.changeWorldNote(null, n, p)
                    if (ok) submitted = submitted + i
                    ok
                }
            }
        }
    }
}
