package com.whitemoon319.ocvault.data.time

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/** Wire operation only. The server never stores this as a book. A line is compared against its
 * own exact prior bytes and the shared structure. Edits spanning several lines commit together. */
@Serializable internal data class LineDelta(val id: String, val was: String, val data: String)
@Serializable internal data class LineCommit(val format: Int, val projectId: String, val studio: String,
    val edits: List<LineDelta>, val manifest: TimeTrack? = null)

internal fun ProjectLines.lineCommit(base: ProjectLines, head: TimeTrack): JsonObject? {
    if (projectId != base.projectId || studio != base.studio || lines.map { it.id } != base.lines.map { it.id }) return null
    val edits = mutableListOf<LineDelta>()
    for ((index,now) in lines.withIndex()) {
        val old = base.lines[index]
        if (now == old) continue
        if (old.copy(added=now.added,revisions=now.revisions,versions=now.versions) != now ||
            now.revisions.size <= old.revisions.size || now.revisions.take(old.revisions.size) != old.revisions) return null
        val wire = if (head.format == 2) "" else trialJson.encodeToString(now)
        edits += LineDelta(now.id,TimeTrack.hash(trialJson.encodeToString(old).encodeToByteArray()),wire)
    }
    if (edits.isEmpty() || edits.size > 128) return null
    val op = LineCommit(3,projectId,TimeTrack.hash(trialJson.encodeToString(studio).encodeToByteArray()),edits,head.takeIf { it.format==2 })
    val raw = trialJson.encodeToString(op)
    if (raw.encodeToByteArray().size > 768 * 1024) return null
    return trialJson.parseToJsonElement(raw).jsonObject
}
