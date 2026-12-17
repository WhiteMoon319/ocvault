package com.whitemoon319.ocvault.data.roleplay

import com.whitemoon319.ocvault.data.model.*

internal enum class ApprovalKind { Entry, Person, Event, Link, Fact }

internal data class WorldDraft(
    val suggestion: WorldSuggestion, val owner: String, val type: ApprovalKind = ApprovalKind.Fact,
    val id: String = newId(), val noteId: String = newId(), val label: String = suggestion.label,
    val text: String = suggestion.text, val category: String = "", val stamp: Stamp? = null,
    val target: TargetKind = TargetKind.World, val targetId: String? = null,
)

internal data class WorldApproval(
    val entries: List<WorldEntry>, val actors: List<Oc>, val events: List<TimelineEvent>, val records: List<WorldNote>,
    val packet: WorldPacket, val rootId: String,
) {
    val axis get() = packet.axis
    val ids get() = entries.map { it.id } + actors.map { it.id } + events.map { it.id } + records.map { it.id }
}

/** No model-provided IDs, dates, endpoints or confirmation flags. Only author choices bind objects. */
internal fun WorldPacket.approve(index: WorldIndex, drafts: List<WorldDraft>): WorldApproval {
    require(drafts.size in 1..6 && drafts.distinctBy { it.suggestion }.size == drafts.size && index.timeline == axis)
    val entries = mutableListOf<WorldEntry>()
    val actors = mutableListOf<Oc>()
    val events = mutableListOf<TimelineEvent>()
    val records = mutableListOf<WorldNote>()
    val pid = index.project
    val root = index.root.id
    val newEntries = drafts.filter { it.type == ApprovalKind.Entry }.map { it.id }.toSet()
    for (d in drafts) {
        val title = d.label.trim()
        val body = d.text.trim()
        require(title.length in 1..120 && body.length in 1..1200 &&
            (d.owner in index.entries || d.type == ApprovalKind.Link && d.owner in newEntries))
        val refs = d.suggestion.evidence
        require(refs.distinct() == refs && refs.size >= if (task == WorldTask.Check) 2 else 1)
        val evidence = refs.map { i -> excerpts[i-1].let { it.title + "\n" + it.text } }
        val source = citedBy(d.suggestion)
        val note = WorldNote(id=d.noteId,projectId=pid,rootId=root,ownerId=d.owner,kind=NoteKind.Fact,
            label=title,text=body,sourceId=source?.id,sourceHash=source?.evidenceHash(),confirmed=true,evidence=evidence)
        records += when (d.type) {
            ApprovalKind.Entry -> {
                require(d.category.trim().length in 1..80)
                entries += WorldEntry(d.id,pid,parentId=d.owner,category=d.category.trim(),title=title,content=body)
                note.copy(ownerId=d.id,kind=NoteKind.Summary)
            }
            ApprovalKind.Person -> {
                actors += Oc.blank(pid).copy(id=d.id,name=title,role="",subtitle=body)
                note.copy(kind=NoteKind.Link,target=TargetKind.Oc,targetId=d.id)
            }
            ApprovalKind.Event -> {
                val date = requireNotNull(d.stamp)
                require(SliceClock(axis.eras,SliceAnchor(date)).cutoff != null)
                events += TimelineEvent(d.id,date,title,action=body)
                note.copy(kind=NoteKind.Link,target=TargetKind.Event,targetId=d.id,eventId=d.id)
            }
            ApprovalKind.Link -> {
                val targetId = requireNotNull(d.targetId)
                val newTarget = when (d.target) {
                    TargetKind.World -> targetId in newEntries
                    TargetKind.Oc -> drafts.any { it.id == targetId && it.type == ApprovalKind.Person }
                    TargetKind.Event -> drafts.any { it.id == targetId && it.type == ApprovalKind.Event }
                    TargetKind.Article -> false
                }
                val link = note.copy(kind=NoteKind.Link,target=d.target,targetId=targetId)
                require(newTarget || when (d.target) {
                    TargetKind.World -> targetId in index.entries
                    TargetKind.Oc -> targetId in index.cast
                    TargetKind.Event -> targetId in index.events && !index.foreign(index.events.getValue(targetId))
                    TargetKind.Article -> targetId in index.articles
                })
                link
            }
            ApprovalKind.Fact -> note
        }
    }
    require(records.all { it.validShape() })
    val checked = copy(
        used = (used + records.flatMap { listOfNotNull(index.entries[it.ownerId], index.entries[it.targetId]) }).distinctBy { it.id },
        subjects = (subjects + records.mapNotNull { index.cast[it.targetId] }).distinctBy { it.id },
        docs = (docs + records.mapNotNull { index.articles[it.targetId] }).distinctBy { it.id })
    return WorldApproval(entries,actors,events,records,checked,root).also { batch ->
        require(batch.ids.distinct().size == batch.ids.size && batch.ids.none { it in index.events })
    }
}
