package com.whitemoon319.ocvault.data.time

import com.whitemoon319.ocvault.data.db.*
import com.whitemoon319.ocvault.data.model.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

@Serializable internal data class RevisionEntry(val id: String, val at: Long, val selected: String,
    val expected: String, val lines: List<String>, val actions: Int, val side: String = "",
    val baseline: String = "", val operations: List<String> = emptyList())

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
            changed.map { it.name.ifBlank { it.id } }.distinct(),old.studio.acts.size,side,TimeTrack.stamp(old),
            if (next == null) emptyList() else ((old.studio.acts - next.studio.acts.toSet()) +
                (next.studio.acts - old.studio.acts.toSet())).map { it.id }.distinct())
        val raw = TimeTrack.bytes(old)
        blocks.put("#snapshot:${entry.id}","timeSnapshot",raw.decodeToString())
        dao.upsert(ItemEntity(scope,"#revision:${entry.id}","timeRevision",payload=trialJson.encodeToString(entry),dirty=false))
        if (side.isEmpty()) for (prior in entries().filter { it.side.isEmpty() && it.id != entry.id }.drop(11)) {
            blocks.remove("#snapshot:${prior.id}")
            dao.removeLocal(scope,"#revision:${prior.id}")
        }
        return entry
    }

    suspend fun inverse(book: ProjectLines, entry: RevisionEntry, axis: Timeline): ProjectLines {
        require(entry.side.isEmpty() && entry.expected.isNotBlank())
        val old = read(entry)
        val after = if (TimeTrack.stamp(book) == entry.expected) book else {
            val following = entries().firstOrNull { it.baseline == entry.expected } ?: throw TrialConflict()
            read(following).also { require(TimeTrack.stamp(it) == entry.expected) }
        }
        return book.reverseEdit(old,after,axis)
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
    val base = ForkBase(TimeAnchor(main.history,cut),view,emptyMap(),facts=line.localFacts(),carries=line.freezeIdentities(view))
    var branch = at(main.id).branch(base,line.name.ifBlank { line.id },name)
    for (version in line.versions) branch = branch.write(version.value)
    return branch
}

@Serializable internal enum class ImageChoice { Omit, Local, Server }

/** Older snapshots have no deletion marker. A one-sided projection may be a revocation, not an
 * addition. Never reintroduce its audience or learned text just by merging unrelated records. */
internal fun Studio.imageDifferences(other: Studio): Map<String, Pair<Encounter?,Encounter?>> {
    val a = links.filter { it.projection }.associateBy { it.id }
    val b = other.links.filter { it.projection }.associateBy { it.id }
    return (a.keys + b.keys).filter { a[it] != b[it] }.associateWith { a[it] to b[it] }
}

@Serializable internal data class TrackSelection(val start: Int, val end: Int, val serverLines: Set<String>,
    val remoteClock: Boolean = false, val remoteRecords: Set<String> = emptySet(), val images: Map<String,ImageChoice> = emptyMap())

internal fun Studio.recordLabels() = buildMap {
    for (scene in scenes) put(scene.id,scene.title)
    for (link in links) put(link.id,link.caption)
    for (chat in chats) put(chat.room.id,chat.room.title)
    for (chat in direct) put(chat.id,chat.name)
    for (lane in lanes) put(lane.id,lane.label)
    for (cause in causes) put(cause.id,cause.text.take(60))
}

/** A clock, line, conversation or transfer is always selected whole. Never synthesize turns,
 * grants or a half swap. Keep additions on either side and replay the suffix under the chosen clock. */
internal fun ProjectLines.resolveRange(remote: ProjectLines, pick: TrackSelection): ProjectLines {
    require(projectId == remote.projectId)
    val other = remote.lines.associateBy { it.id }
    val ids = lines.map { it.id }.toSet()
    require(other.keys.containsAll(pick.serverLines))
    val clock = if (pick.remoteClock) remote.studio.nodes else studio.nodes
    val limit = maxOf(studio.end,remote.studio.end)
    require(pick.start in 0..limit && pick.end in pick.start..limit)
    val interval = pick.start..pick.end
    val combined = studio.acts.filter { it.node !in interval } + remote.studio.acts.filter { it.node in interval }
    val chosen = lines.map { if (it.id in pick.serverLines) other.getValue(it.id) else it } + remote.lines.filter { it.id !in ids }
    fun <T> merge(local: List<T>, cloud: List<T>, key: (T) -> String): List<T> {
        val table = cloud.associateBy(key)
        val existing = local.mapTo(hashSetOf(),key)
        return local.map { row -> if (key(row) in pick.remoteRecords) table[key(row)] ?: row else row } +
            cloud.filter { key(it) !in existing }
    }
    val peer = remote.studio
    val differences = studio.imageDifferences(peer)
    require(differences.keys.containsAll(pick.images.keys))
    val links = merge(studio.links,peer.links) { it.id }.mapNotNull { link ->
        val sides = differences[link.id]
        when {
            sides == null -> link
            pick.images[link.id] == ImageChoice.Local -> requireNotNull(sides.first)
            pick.images[link.id] == ImageChoice.Server -> requireNotNull(sides.second)
            else -> null
        }
    }.toMutableList()
    // Dropping a source must not leave a forwarded copy which becomes live again later.
    val dropped = differences.keys - links.map { it.id }.toSet()
    val omitted = dropped.toMutableSet()
    while (links.removeAll { link ->
        if (link.image?.parent !in omitted) false else { omitted.add(link.id); true }
    }) { /* descendants may precede their source */ }
    val transfers = (studio.transfers.keys + peer.transfers.keys).mapNotNull { key ->
        val source = key.substringBefore('/')
        val owner = if (source in pick.serverLines || source !in ids) peer else studio
        owner.transfers[key]?.let { key to it }
    }.toMap()
    val shared = studio.copy(nodes=clock,acts=combined.sortedBy { it.node },transfers=transfers,
        links=links,scenes=merge(studio.scenes,peer.scenes) { it.id },
        lanes=merge(studio.lanes,peer.lanes) { it.id },causes=merge(studio.causes,peer.causes) { it.id },
        chats=merge(studio.chats,peer.chats) { it.room.id },direct=merge(studio.direct,peer.direct) { it.id },
        retired=studio.retired + peer.retired)
    val result=copy(lines=chosen,studio=shared).checked(projectId)
    val expected = studio.replay(this).record.filter { it.action.node !in interval } +
        peer.replay(remote).record.filter { it.action.node in interval }
    require(result.studio.replay(result).record == expected.sortedBy { it.action.node })
    return result.recordEdit(remote)
}

/** Invert one recorded transaction without restoring unrelated later writes. Any overlap with a
 * later edit of the same object needs manual repair. Validate the surviving playback, including
 * speakers of later actions, before presenting the preview. */
internal fun ProjectLines.reverseEdit(before: ProjectLines, after: ProjectLines, axis: Timeline): ProjectLines {
    require(projectId == before.projectId && projectId == after.projectId)
    fun <T> revert(live: T, old: T, changed: T): T {
        if (old == changed) return live
        require(live == changed)
        return old
    }
    fun <T : Any> rows(live: List<T>, old: List<T>, changed: List<T>, key: (T) -> String): List<T> {
        if (old == changed) return live
        if (live == changed) return old
        val a = old.associateBy(key)
        val b = changed.associateBy(key)
        val now = live.associateBy(key)
        val touched = (a.keys + b.keys).filter { a[it] != b[it] }.toSet()
        require(touched.isNotEmpty() && touched.all { now[it] == b[it] })
        require(old.map(key).filter { it in b } == changed.map(key).filter { it in a })
        val kept = live.mapNotNull { if (key(it) in touched) a[key(it)] else it }.toMutableList()
        for ((i,item) in old.withIndex()) if (key(item) !in b) {
            val prev = old.take(i).lastOrNull { source -> kept.any { key(it) == key(source) } }
            val index = if (prev == null) 0 else kept.indexOfFirst { key(it) == key(prev) } + 1
            kept.add(index,item)
        }
        return kept
    }
    val a = before.lines.associateBy { it.id }
    val b = after.lines.associateBy { it.id }
    val current = lines.associateBy { it.id }
    require(b.keys.containsAll(a.keys))
    val removed = b.keys - a.keys
    require(removed.all { current[it] == b[it] })
    val updated = lines.filterNot { it.id in removed }.map { line ->
        val old = a[line.id] ?: return@map line
        val changed = b.getValue(line.id)
        if (old == changed) return@map line
        val events = rows(line.added,old.added,changed.added) { it.id }
        val versions = revert(line.versions,old.versions,changed.versions)
        fun ProjectLine.structure() = copy(added=emptyList(),versions=emptyList(),revisions=emptyList())
        revert(line.structure(),old.structure(),changed.structure()).copy(added=events,versions=versions,revisions=line.revisions)
    }
    require(a.keys.filter { a[it] != b[it] }.all { it in current })
    val x = before.studio
    val y = after.studio
    val live = studio
    val shared = live.copy(nodes=revert(live.nodes,x.nodes,y.nodes),
        acts=rows(live.acts,x.acts,y.acts) { it.id },links=rows(live.links,x.links,y.links) { it.id },
        scenes=rows(live.scenes,x.scenes,y.scenes) { it.id },chats=rows(live.chats,x.chats,y.chats) { it.room.id },
        direct=rows(live.direct,x.direct,y.direct) { it.id },lanes=rows(live.lanes,x.lanes,y.lanes) { it.id },
        causes=rows(live.causes,x.causes,y.causes) { it.id },transfers=revert(live.transfers,x.transfers,y.transfers),
        retired=live.retired + removed)
    val result=copy(lines=updated,studio=shared,selected=if (selected in removed) before.selected else selected).checked(projectId)
    require(result != this)
    val past = live.replay(this).record.associateBy { it.action.id }
    val later = shared.replay(result).record.associateBy { it.action.id }
    for (op in live.acts) if (op !in y.acts) require(past[op.id] == later[op.id])
    fun valid(point: Focus) = point.current(result,axis) || result.suspended(point)
    require(live.acts.filterNot { it in y.acts }.all { op -> listOfNotNull(op.at,op.arrival?.point).all(::valid) })
    require(live.scenes.filterNot { it in y.scenes }.all { valid(it.at) })
    require(live.links.filterNot { it in y.links }.all { it.isCurrent(result,axis) })
    require(live.causes.filterNot { it in y.causes }.all { it.current(result,axis) })
    require(live.chats.filterNot { it in y.chats }.all { valid(it.at) && it.validNow(this,axis) == it.validNow(result,axis) })
    require(live.direct.filterNot { it in y.direct }.all { valid(it.at) && it.available(this,axis) == it.available(result,axis) })
    for (line in updated) if (line != current[line.id]) line.added.forEach { line.withEvent(it,it) }
    return result
}
