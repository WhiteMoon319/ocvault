package com.whitemoon319.ocvault.data.time

import com.whitemoon319.ocvault.data.db.*
import com.whitemoon319.ocvault.data.model.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

@Serializable internal data class RevisionEntry(val id: String, val at: Long, val selected: String,
    val expected: String, val lines: List<String>, val actions: Int, val side: String = "")

/** Stored in the same owner scope as the local cursor so project deletion covers every page.
 * Keep conflict candidates separately from the rolling edit history. Caller owns the transaction. */
internal class RevisionLog(private val dao: ItemDao, uid: String, private val pid: String) {
    private val scope = "$uid/project-lines/$pid"
    private val blocks = LineBlocks(dao,scope)
    suspend fun entries() = dao.listKind(scope,"timeRevision").map {
        trialJson.decodeFromString<RevisionEntry>(it.payload)
    }.sortedByDescending { it.at }

    suspend fun append(old: ProjectLines, next: ProjectLines?, side: String = ""): RevisionEntry {
        require(old.projectId == pid)
        val changed = (old.lines + next?.lines.orEmpty()).distinct().filter { it !in old.lines || it !in next?.lines.orEmpty() }
        val entry = RevisionEntry(newId(),nowMs(),old.selected,next?.let(TimeTrack::stamp).orEmpty(),
            changed.map { it.name.ifBlank { it.id } }.distinct(),old.studio.acts.size,side)
        val raw = TimeTrack.bytes(old)
        blocks.put("#snapshot:${entry.id}","timeSnapshot",raw.decodeToString())
        dao.upsert(ItemEntity(scope,"#revision:${entry.id}","timeRevision",payload=trialJson.encodeToString(entry),dirty=false))
        if (side.isEmpty()) for (prior in entries().filter { it.side.isEmpty() && it.id != entry.id }.drop(11)) {
            blocks.remove("#snapshot:${prior.id}")
            dao.removeLocal(scope,"#revision:${prior.id}")
        }
        return entry
    }

    suspend fun read(entry: RevisionEntry): ProjectLines {
        require(entry in entries())
        val row = requireNotNull(dao.get(scope,"#snapshot:${entry.id}"))
        require(row.kind == "timeSnapshot")
        return trialJson.decodeFromString<ProjectLines>(blocks.read(row)).checked(pid).at(entry.selected)
    }
}

/** Copy the visible history into a fresh branch. Never replay old identities into the live studio. */
internal fun ProjectLines.repairBranch(prior: ProjectLines, axis: Timeline, name: String): ProjectLines {
    require(prior.projectId == projectId && accepts(name))
    val line = prior.active
    val view = line.axis(axis)
    val cut = line.base?.cut?.stamp ?: view.events.lastOrNull()?.stamp ?: Stamp()
    val base = ForkBase(TimeAnchor(main.history,cut),view,emptyMap(),facts=line.localFacts())
    var branch = at(main.id).branch(base,line.name.ifBlank { line.id },name)
    for (version in line.versions) branch = branch.write(version.value)
    return branch
}

@Serializable internal data class TrackSelection(val start: Int, val end: Int, val serverLines: Set<String>)

/** Rebuild from both displayed candidates. Accept complete operations only, replaying the suffix
 * as well as the disputed interval. A change to a clock or conversation needs explicit side selection. */
internal fun ProjectLines.resolveRange(remote: ProjectLines, pick: TrackSelection): ProjectLines {
    require(projectId == remote.projectId && studio.nodes == remote.studio.nodes)
    require(studio.copy(acts=emptyList(),revisions=emptyList()) == remote.studio.copy(acts=emptyList(),revisions=emptyList()))
    val other = remote.lines.associateBy { it.id }
    require(lines.map { it.id }.toSet() == other.keys && other.keys.containsAll(pick.serverLines))
    require(pick.start in 0..studio.end && pick.end in pick.start..studio.end)
    val interval = pick.start..pick.end
    val combined = studio.acts.filter { it.node !in interval } + remote.studio.acts.filter { it.node in interval }
    val chosen = lines.map { if (it.id in pick.serverLines) other.getValue(it.id) else it }
    return copy(lines=chosen,studio=studio.copy(acts=combined.sortedBy { it.node })).checked(projectId).recordEdit(remote)
}
