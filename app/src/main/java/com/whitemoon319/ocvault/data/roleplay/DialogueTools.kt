package com.whitemoon319.ocvault.data.roleplay

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

internal enum class MemoryField { recap, pinned, attitude }

@Serializable
internal data class MemoryProposal(val field: MemoryField, val text: String) {
    fun preview(notes: SessionMemory): SessionMemory {
        fun append(old: String) = listOf(old, text).filter(String::isNotBlank).joinToString("\n")
        return when (field) {
            MemoryField.recap -> notes.copy(recap = append(notes.recap))
            MemoryField.pinned -> notes.copy(pinned = append(notes.pinned))
            MemoryField.attitude -> notes.copy(attitude = append(notes.attitude))
        }
    }
}

internal data class ToolRequests(
    val query: String? = null,
    val proposal: MemoryProposal? = null,
    val lookups: Map<SliceTool, String> = emptyMap(),
)
internal data class ToolResult(
    val hits: JsonArray?, val proposal: MemoryProposal?,
    val excerpts: Map<SliceTool, JsonArray> = emptyMap(),
)

/** No repository access. The caller supplies only the transcript approved at send time. */
internal class DialogueTools(
    private val session: RoleplaySession,
    private val turns: List<RoleplayTurn>,
    allowMemory: Boolean = true,
    allowLookup: Boolean = false,
    val onResult: (ToolResult) -> Unit,
) {
    val memory = allowMemory && session.memoryTools
    private val search = if (allowLookup && session.lookup.isNotEmpty()) SliceSearch(session) else null
    val available = search?.available.orEmpty()

    private fun omitted(history: List<RoleplayTurn>): Sequence<RoleplayTurn> {
        val included = history.associateBy { it.id }
        return turns.asSequence().filter { it.usableBy(session) && included[it.id]?.asDialogue() != it.asDialogue() }
    }

    fun canSearch(history: List<RoleplayTurn>) = memory && omitted(history).any()

    fun run(action: ToolRequests, history: List<RoleplayTurn>): ToolResult {
        require(memory || (action.query == null && action.proposal == null))
        require(available.containsAll(action.lookups.keys))
        val excerpts = action.lookups.mapValues { (tool, query) -> requireNotNull(search).find(tool, query) }
        val hits = action.query?.let { query ->
            require(canSearch(history))
            val matches = omitted(history)
                .filter { it.input.contains(query, true) || it.reply.contains(query, true) }
                .sortedWith(turnOrder.reversed())
                .take(3)
            buildJsonArray {
                for (turn in matches) addJsonObject {
                    put("turn", turn.sequence)
                    put("user", turn.input.around(query))
                    put("character", turn.reply.around(query))
                }
            }
        }
        return ToolResult(hits, action.proposal, excerpts)
    }
}
