package com.whitemoon319.ocvault.data.time

import com.whitemoon319.ocvault.data.db.AppDb
import com.whitemoon319.ocvault.data.db.ItemEntity
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.roleplay.*
import kotlinx.serialization.json.*

/** A failed read must never supply a new base for a branch. Only an absent row has no version. */
internal sealed interface MainlineRead {
    enum class Fault {
        ProjectUnavailable, Conflict, Deleted, WrongRecord, Corrupt, MissingId, DuplicateId,
        NoEras, UnknownEra, InvalidDate, InvalidOrder,
    }
    data class Issue(val fault: Fault, val id: String, val detail: String? = null)
    data class Blocked(val issues: List<Issue>) : MainlineRead

    class Ready internal constructor(
        val axis: Timeline, val version: DateVersion?, private val rows: List<ItemEntity>,
        private val conflicts: Set<String>,
    ) : MainlineRead {
        val history = HistoryRef.main(axis.projectId)

        /** Use the same frozen read for character, relation, world, knowledge and chapter sources. */
        fun resolve(ocId: String, anchor: TimeAnchor): SliceResult? {
            if (anchor.history != history || ocId.isBlank()) return null
            val result = readArchive(history.projectId, ocId, rows, conflicts) as? ArchiveRead.Ready ?: return null
            // On the original run an occurrence has exactly the legacy event ID. SliceClock rejects
            // a moved, unresolved or unconfirmed event instead of substituting the end of that day.
            return result.archive.copy(timeline = axis)
                .resolve(SliceAnchor(anchor.stamp, anchor.before, anchor.occurrenceId))
        }
    }
}

internal suspend fun AppDb.readMainline(uid: String, projectId: String): MainlineRead {
    val (rows, conflicts) = characterRows(uid, projectId)
    return readMainline(uid, projectId, rows, conflicts)
}

private val legacyJson = Json { ignoreUnknownKeys = true }

internal fun readMainline(
    uid: String, projectId: String, rows: List<ItemEntity>, conflicts: Set<String>,
): MainlineRead {
    val key = "timeline-$projectId"
    fun blocked(fault: MainlineRead.Fault, id: String = key) =
        MainlineRead.Blocked(listOf(MainlineRead.Issue(fault, id)))
    val owned = rows.filter { it.ownerUid == uid }
    val project = owned.singleOrNull { it.id == projectId }
    if (projectId in conflicts) return blocked(MainlineRead.Fault.Conflict, projectId)
    if (projectId.isBlank() || project == null || project.deleted || project.kind != Kind.Project.wire ||
        runCatching { legacyJson.decodeFromString<Project>(project.payload).id }.getOrNull() != projectId)
        return blocked(MainlineRead.Fault.ProjectUnavailable, projectId)
    if (key in conflicts) return blocked(MainlineRead.Fault.Conflict)
    val matches = owned.filter { it.id == key }
    if (matches.isEmpty()) return MainlineRead.Ready(Timeline(projectId, updatedAt = 0), null, owned, conflicts.toSet())
    val row = matches.singleOrNull() ?: return blocked(MainlineRead.Fault.DuplicateId)
    if (row.deleted) return blocked(MainlineRead.Fault.Deleted)
    if (row.kind != Kind.Timeline.wire) return blocked(MainlineRead.Fault.WrongRecord)

    // The legacy constructors generate IDs for new editor objects. A missing ID in stored JSON
    // must not silently generate a different occurrence or era each time the project is opened.
    val raw = runCatching { legacyJson.parseToJsonElement(row.payload).jsonObject }.getOrNull()
        ?: return blocked(MainlineRead.Fault.Corrupt)
    val missing = buildList {
        for (field in listOf("eras", "events", "pendingEvents")) {
            val entries = raw[field] as? JsonArray ?: continue
            for ((i, entry) in entries.withIndex()) {
                val id = (entry as? JsonObject)?.get("id") as? JsonPrimitive
                if (id == null || !id.isString || id.content.isBlank())
                    add(MainlineRead.Issue(MainlineRead.Fault.MissingId, key, "$field[$i]"))
            }
        }
    }
    if (missing.isNotEmpty()) return MainlineRead.Blocked(missing)
    val decoded = runCatching { legacyJson.decodeFromJsonElement<Timeline>(raw) }.getOrNull()
        ?: return blocked(MainlineRead.Fault.Corrupt)
    if (decoded.projectId != projectId) return blocked(MainlineRead.Fault.WrongRecord)
    val issues = decoded.checkMainline()
    if (issues.isNotEmpty()) return MainlineRead.Blocked(issues)
    val events = raw["events"] as? JsonArray
    val axis = decoded.copy(
        updatedAt = if ("updatedAt" in raw) decoded.updatedAt else row.clientUpdatedAt,
        events = decoded.events.mapIndexed { i, e ->
            if (events?.get(i)?.jsonObject?.containsKey("updatedAt") == true) e else e.copy(updatedAt = 0)
        },
    )
    val version = DateVersion(row.rev, row.serverSeq, row.clientUpdatedAt, row.updatedAt)
    return MainlineRead.Ready(axis, version, owned, conflicts.toSet())
}

private fun Timeline.checkMainline() = buildList {
    if (eras.isEmpty()) add(MainlineRead.Issue(MainlineRead.Fault.NoEras, projectId))
    fun unique(ids: List<String>, field: String) {
        for ((id, count) in ids.groupingBy { it }.eachCount()) if (count > 1)
            add(MainlineRead.Issue(MainlineRead.Fault.DuplicateId, id, field))
    }
    unique(eras.map { it.id }, "eras")
    unique(events.map { it.id } + pendingEvents.map { it.id }, "events")
    fun check(stamp: Stamp, id: String) {
        if (stamp.eraId.isNotEmpty() && TimelineMath.eraOf(eras, stamp.eraId) == null)
            add(MainlineRead.Issue(MainlineRead.Fault.UnknownEra, id, stamp.eraId))
        else if (stamp.reignRange(eras) == null) add(MainlineRead.Issue(MainlineRead.Fault.InvalidDate, id))
    }
    for (event in events) {
        check(event.stamp, event.id)
        event.duration?.until?.let { check(it, event.id) }
    }
    if (dayOrders.isNotEmpty()) {
        val days = DayIndex(this@checkMainline)
        for (order in dayOrders) {
            check(order.day, projectId)
            if (days.groups(order.day) == null)
                add(MainlineRead.Issue(MainlineRead.Fault.InvalidOrder, projectId, order.day.toString()))
        }
    }
}
