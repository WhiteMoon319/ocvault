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

internal data class MemoryAction(val query: String? = null, val proposal: MemoryProposal? = null)
internal data class MemoryResult(val hits: JsonArray?, val proposal: MemoryProposal?)

/** No repository access. The caller supplies only the transcript approved at send time. */
internal class MemoryTools(
    private val session: RoleplaySession,
    private val turns: List<RoleplayTurn>,
    val onResult: (MemoryResult) -> Unit,
) {
    private fun omitted(history: List<RoleplayTurn>): Sequence<RoleplayTurn> {
        val included = history.associateBy { it.id }
        return turns.asSequence().filter { it.usableBy(session) && included[it.id] != it }
    }

    fun canSearch(history: List<RoleplayTurn>) = omitted(history).any()

    fun run(action: MemoryAction, history: List<RoleplayTurn>): MemoryResult {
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
        return MemoryResult(hits, action.proposal)
    }

    private fun String.around(query: String): String {
        val at = indexOf(query, ignoreCase = true)
        val start = (at - 80).coerceIn(0, (length - 240).coerceAtLeast(0))
        val end = minOf(start + 240, length)
        return (if (start > 0) "…" else "") +
            substring(start, end).dropWhile { it.isLowSurrogate() }.dropLastWhile { it.isHighSurrogate() } +
            (if (end < length) "…" else "")
    }
}
