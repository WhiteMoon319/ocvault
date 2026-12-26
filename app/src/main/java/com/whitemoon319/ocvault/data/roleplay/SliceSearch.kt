package com.whitemoon319.ocvault.data.roleplay

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*

internal enum class SliceTool(val wire: String) {
    Knowledge("search_knowledge"),
    Relations("search_relationships"),
    World("search_world"),
}

/** Only author-reviewed, typed records from the fixed casting can be deferred. */
internal val Detail.sliceTool: SliceTool?
    get() {
        if (sourceId.isNullOrBlank() || knowledgeMode == KnowledgeMode.Secret) return null
        return when (kind) {
            TraitKind.Fact, TraitKind.Belief -> SliceTool.Knowledge
            TraitKind.Relation -> SliceTool.Relations.takeUnless { peerId.isNullOrBlank() }
            TraitKind.World -> SliceTool.World
            else -> null
        }
    }

internal const val MAX_LOOKUP = 64_000
internal val RoleplaySession.lookupSize get() = if (lookup.isEmpty()) 0 else Json.encodeToString(lookup).length
internal fun RoleplaySession.supported() =
    (if (anchor.eventId == null) orderDigest == null else anchor.validFrozenDate(era)) && validTemplate()

private fun RoleplaySession.validTemplate() = when (template) {
    in 1..3 -> rootId == null && lookup.isEmpty()
    5 -> !rootId.isNullOrBlank() && lookup.all { it.sliceTool != null } && lookupSize <= MAX_LOOKUP
    4 -> rootId == null && lookup.isNotEmpty() && lookup.all { it.sliceTool != null } && lookupSize <= MAX_LOOKUP
    else -> false
}

/** Do not load live records, traverse a link or expose internal IDs to the provider. */
internal class SliceSearch(session: RoleplaySession) {
    private val isPartner = session::isPartnerRelation
    private val rows = session.lookup.groupBy { requireNotNull(it.sliceTool) }
    val available get() = rows.keys

    init {
        require(session.supported())
    }

    fun find(tool: SliceTool, query: String): JsonArray {
        require(query.isNotBlank() && query.length <= 64)
        val entries = rows.getValue(tool)
        val matches = entries.asSequence()
            .filter { it.label.contains(query, true) || it.text.contains(query, true) }
            .sortedByDescending {
                when {
                    isPartner(it) -> 3
                    it.label.equals(query, true) -> 2
                    it.label.contains(query, true) -> 1
                    else -> 0
                }
            }.take(3)
        return buildJsonArray {
            for (detail in matches) addJsonObject {
                when (tool) {
                    SliceTool.Knowledge -> {
                        put("mode", when {
                            detail.knowledgeMode == KnowledgeMode.Rumor -> "Rumor"
                            detail.kind == TraitKind.Belief -> "Belief"
                            else -> "Known"
                        })
                        put("statement", detail.label.around(query, 400))
                    }
                    SliceTool.Relations -> {
                        put("person", detail.label.around(query, 96))
                        put("isPartner", isPartner(detail))
                        put("myView", detail.text.around(query, 300))
                        detail.intensity?.let { put("intensity", it.coerceIn(1, 5)) }
                    }
                    SliceTool.World -> {
                        put("title", detail.label.around(query, 96))
                        put("background", detail.text.around(query, 400))
                    }
                }
            }
        }
    }
}

internal fun String.around(query: String, limit: Int = 240): String {
    val at = indexOf(query, ignoreCase = true)
    val start = (at - minOf(80, limit - query.length)).coerceIn(0, (length - limit).coerceAtLeast(0))
    val end = minOf(start + limit, length)
    return (if (start > 0) "…" else "") +
        substring(start, end).dropWhile { it.isLowSurrogate() }.dropLastWhile { it.isHighSurrogate() } +
        (if (end < length) "…" else "")
}
