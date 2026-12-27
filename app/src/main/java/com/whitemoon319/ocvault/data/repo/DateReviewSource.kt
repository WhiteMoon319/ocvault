package com.whitemoon319.ocvault.data.repo

import androidx.room.withTransaction
import com.whitemoon319.ocvault.data.db.AppDb
import com.whitemoon319.ocvault.data.db.ItemEntity
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.roleplay.KnowledgeNote
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private val kinds = listOf(Kind.Article, Kind.Relation, Kind.CountryReigns, Kind.Knowledge,
    Kind.WorldNote, Kind.RoleplaySession, Kind.GroupRoom).map { it.wire }
private val json = Json { ignoreUnknownKeys = true }

// Decode only fields that affect this review. Even a very long draft stays out of the UI state.
@Serializable
private data class ReviewChapter(
    val id: String, val projectId: String, val title: String = "", val stamp: Stamp? = null,
    val eventId: String? = null, val scenes: List<ReviewScene> = emptyList(),
) {
    fun asArticle() = Article(id, projectId, title, stamp = stamp, eventId = eventId, updatedAt = 0,
        scenes = scenes.map { ChapterScene(it.id, it.title, eventId = it.eventId) })
}

@Serializable
private data class ReviewScene(val id: String, val title: String = "", val eventId: String? = null)

/** One consistent, project-scoped read. No write, conflict resolution or synchronization here. */
internal class DateReviewSource(private val db: AppDb, private val uid: String) {
    suspend fun current(project: String): DateSources? {
        val (rows, conflicts) = db.withTransaction {
            val items = db.items()
            val records = items.getByIds(uid, listOf(project, "timeline-$project")) +
                items.archiveCandidates(uid, project, kinds)
            val open = db.conflicts().openIds().toSet()
            // An unresolved local deletion can still hide an active reference on the other device.
            val removed = open.chunked(400).flatMap { items.getByIds(uid, it) }
                .filter { it.deleted && it.kind in kinds }
            (records + removed) to open
        }
        return readDateSources(project, rows, conflicts)
    }

    fun observe(project: String) = db.invalidationTracker.createFlow("oc_item", "oc_conflict")
        .map { current(project) }.distinctUntilChanged().flowOn(Dispatchers.Default)
}

internal fun readDateSources(pid: String, rows: List<ItemEntity>, conflicts: Set<String>): DateSources? {
    if (pid.isBlank() || pid in conflicts || "timeline-$pid" in conflicts) return null
    val active = rows.filter { !it.deleted || it.id in conflicts }.groupBy { it.kind }
    val project = active[Kind.Project.wire]?.singleOrNull { it.id == pid }?.let {
        runCatching { json.decodeFromString<Project>(it.payload) }.getOrNull()
    }?.takeIf { it.id == pid } ?: return null
    val timeline = active[Kind.Timeline.wire]?.singleOrNull { it.id == "timeline-$pid" }?.let {
        runCatching { json.decodeFromString<Timeline>(it.payload) }.getOrNull()
    }?.takeIf { it.projectId == pid && it.eras.isNotEmpty() } ?: return null
    val versions = mutableMapOf<String, DateVersion>()
    fun track(row: ItemEntity) {
        versions[row.id] = DateVersion(row.rev, row.serverSeq, row.clientUpdatedAt, row.updatedAt)
    }
    rows.filter { it.id == pid || it.id == "timeline-$pid" }.forEach(::track)
    var incomplete = false
    // The SQL filter is approximate. Reject mismatched IDs and never show rows from another project.
    fun <T : Any> read(kind: Kind, decode: (String) -> T, owner: (T) -> String, id: (T) -> String) =
        active[kind.wire].orEmpty().mapNotNull { row ->
            val value = runCatching { decode(row.payload) }.getOrNull()
            when {
                value != null && owner(value).isNotBlank() && owner(value) != pid -> null
                value == null || owner(value) != pid || id(value) != row.id || row.id in conflicts -> {
                    incomplete = true
                    null
                }
                else -> value.also { track(row) }
            }
        }
    val openings = listOf(Kind.RoleplaySession, Kind.GroupRoom).flatMap { kind ->
        read(kind, { json.decodeFromString<OpeningLink>(it) }, OpeningLink::projectId, OpeningLink::id)
    }
    val notes = read(Kind.Knowledge, { json.decodeFromString<KnowledgeNote>(it) }, KnowledgeNote::projectId, KnowledgeNote::id)
    return DateSources(timeline, project.works,
        chapters = read(Kind.Article, { json.decodeFromString<ReviewChapter>(it).asArticle() }, Article::projectId, Article::id),
        relations = read(Kind.Relation, { json.decodeFromString<Relation>(it) }, Relation::projectId, Relation::id),
        reigns = read(Kind.CountryReigns, { json.decodeFromString<CountryReigns>(it) }, CountryReigns::projectId, CountryReigns::id),
        knowledge = notes.mapNotNull { n -> n.fact.eventId?.let { EvidenceLink(n.id, n.ocId, it) } },
        worldNotes = read(Kind.WorldNote, { json.decodeFromString<WorldNote>(it).copy(image = null, text = "") }, WorldNote::projectId, WorldNote::id),
        openings = openings, incomplete = incomplete, versions = versions)
}
