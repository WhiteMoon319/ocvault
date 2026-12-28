package com.whitemoon319.ocvault.data.roleplay

import androidx.room.withTransaction
import com.whitemoon319.ocvault.data.db.AppDb
import com.whitemoon319.ocvault.data.db.ItemEntity
import com.whitemoon319.ocvault.data.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** 作者资料。包含基线、未来和作者私有信息，不能直接用作人物记忆。 */
internal data class CharacterArchive(
    val project: Project,
    val subject: Oc,
    val cast: Map<String, Oc>,
    val timeline: Timeline,
    val relations: List<Relation>,
    val worlds: List<WorldEntry>,
    val articles: List<Article>,
    val answers: List<AnswerLog>,
    val knowledge: List<KnowledgeNote>,
    val incomplete: Boolean,
    val worldData: List<WorldEntry> = worlds,
    val worldNotes: List<WorldNote> = emptyList(),
    val worldArticles: List<Article> = articles,
)

internal sealed interface ArchiveRead {
    data object Loading : ArchiveRead
    data object Unavailable : ArchiveRead
    data object TimelineError : ArchiveRead
    data object Conflict : ArchiveRead
    data class Ready(val archive: CharacterArchive) : ArchiveRead
}

/** Read the timeline (including its tombstone), dependent items and conflicts at one revision. */
internal suspend fun AppDb.characterRows(uid: String, projectId: String, ocId: String? = null) = withTransaction {
    val timelineId = "timeline-$projectId"
    val items = items()
    val rows = listOfNotNull(items.get(uid, projectId), items.get(uid, timelineId)) +
        items.archiveCandidates(uid, projectId, archiveKinds)
    val ids = rows.mapTo(mutableSetOf(projectId, timelineId)) { it.id }
    if (ocId != null) ids.add(ocId)
    rows to conflicts().openIds().intersect(ids)
}

internal class CharacterSource(private val db: AppDb, private val uid: String) {
    private suspend fun rows(projectId: String, ocId: String) = db.characterRows(uid, projectId, ocId)

    suspend fun current(projectId: String, ocId: String): ArchiveRead {
        val (rows, conflicts) = rows(projectId, ocId)
        return readArchive(projectId, ocId, rows, conflicts)
    }

    fun observe(projectId: String, ocId: String) =
        db.invalidationTracker.createFlow("oc_item", "oc_conflict").map {
            rows(projectId, ocId)
        }.distinctUntilChanged().map { (rows, conflicts) ->
            readArchive(projectId, ocId, rows, conflicts)
        }.flowOn(Dispatchers.Default)
}

private val archiveKinds = listOf(Kind.Oc, Kind.Relation, Kind.World, Kind.Article, Kind.Answer, Kind.Knowledge, Kind.WorldNote)
    .map { it.wire }

private val archiveJson = Json { ignoreUnknownKeys = true }

internal fun readArchive(
    projectId: String, ocId: String, rows: List<ItemEntity>, conflicts: Set<String>,
): ArchiveRead {
    val timelineId = "timeline-$projectId"
    if (listOf(projectId, ocId, timelineId).any { it in conflicts }) return ArchiveRead.Conflict
    val active = rows.filterNot { it.deleted }.groupBy { it.kind }
    var incomplete = false
    fun <T : Any> decode(
        kind: Kind, parse: (String) -> T, id: (T) -> String, owner: (T) -> String,
    ): List<T> =
        active[kind.wire].orEmpty().mapNotNull { row ->
            val value = runCatching { parse(row.payload) }.getOrNull()
            val scope = if (value != null) owner(value) else runCatching {
                val raw = archiveJson.parseToJsonElement(row.payload) as? JsonObject
                (raw?.get("projectId") as? JsonPrimitive)?.takeIf { it.isString }?.content
            }.getOrNull()
            // 早期的全局问答没有企划归属，保留在问答回顾中，不计入任何角色档案。
            if (kind == Kind.Answer && value != null && scope.isNullOrBlank()) return@mapNotNull null
            if (!scope.isNullOrBlank() && scope != projectId) return@mapNotNull null
            if (scope != projectId || value == null || id(value) != row.id || row.id in conflicts) {
                incomplete = true
                null
            } else value
        }

    val project = decode(Kind.Project, { archiveJson.decodeFromString<Project>(it) }, Project::id, Project::id)
        .singleOrNull { it.id == projectId } ?: return ArchiveRead.Unavailable
    val cast = decode(Kind.Oc, { archiveJson.decodeFromString<Oc>(it).copy(gallery = emptyList(), avatar = "") }, Oc::id, Oc::projectId)
        .associateBy { it.id }
    val subject = cast[ocId] ?: return ArchiveRead.Unavailable
    val row = rows.firstOrNull { it.id == timelineId }
    val timeline = if (row == null) Timeline(projectId = projectId, updatedAt = 0) else {
        if (row.deleted || row.kind != Kind.Timeline.wire) return ArchiveRead.TimelineError
        runCatching { archiveJson.decodeFromString<Timeline>(row.payload) }.getOrNull()
            ?.takeIf { it.projectId == projectId && it.eras.isNotEmpty() &&
                it.eras.distinctBy(Era::id).size == it.eras.size &&
                it.events.distinctBy(TimelineEvent::id).size == it.events.size }
            ?: return ArchiveRead.TimelineError
    }
    val relations = decode(Kind.Relation, { archiveJson.decodeFromString<Relation>(it)
            .copy(dialogueLinks = emptyList()) }, Relation::id, Relation::projectId)
        .filter { it.fromId == ocId || it.toId == ocId }
        .filter { (it.fromId in cast && it.toId in cast).also { ok -> if (!ok) incomplete = true } }
    val allWorlds = decode(Kind.World, { archiveJson.decodeFromString<WorldEntry>(it) }, WorldEntry::id, WorldEntry::projectId)
        .associateBy { it.id }
    val worlds = linkedMapOf<String, WorldEntry>()
    for (entry in allWorlds.values.filter { ocId in it.linkedOcIds }) {
        var next: String? = entry.id
        val visited = mutableSetOf<String>()
        while (next != null) {
            val world = allWorlds[next]
            if (world == null || !visited.add(next)) {
                incomplete = true
                break
            }
            if (world.id in worlds) break
            worlds[world.id] = world
            next = world.parentId
        }
    }
    val chapterTimeline = ChapterTimeline(timeline)
    val allArticles = decode(Kind.Article, { archiveJson.decodeFromString<Article>(it) }, Article::id, Article::projectId)
    val articles = allArticles.filter { ocId in it.linkedOcIds }
        .map { article ->
            if (article.eventId == null) article
            else {
                val moment = chapterTimeline.moment(article)
                if (moment == null) incomplete = true
                article.copy(stamp = moment)
            }
        }
    val answers = decode(Kind.Answer, { archiveJson.decodeFromString<AnswerLog>(it) }, AnswerLog::id, AnswerLog::projectId)
        .filter { it.ocId == ocId }
    val knowledge = decode(Kind.Knowledge, { archiveJson.decodeFromString<KnowledgeNote>(it).normalized() }, KnowledgeNote::id, KnowledgeNote::projectId)
        .filter { it.ocId == ocId }
    val notes = decode(Kind.WorldNote, { archiveJson.decodeFromString<WorldNote>(it) }, WorldNote::id, WorldNote::projectId)
    return ArchiveRead.Ready(CharacterArchive(project, subject, cast, timeline, relations,
        worlds.values.toList(), articles, answers, knowledge, incomplete, allWorlds.values.toList(), notes, allArticles))
}
