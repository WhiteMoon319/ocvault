package com.whitemoon319.ocvault.data.time

import com.whitemoon319.ocvault.data.db.ItemDao
import com.whitemoon319.ocvault.data.db.ItemEntity
import com.whitemoon319.ocvault.data.model.Kind
import com.whitemoon319.ocvault.data.model.nowMs
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.io.ByteArrayOutputStream
import java.util.Base64

/** One project-scoped immutable block. The ordered manifest is the only visible commit. */
@Serializable internal data class TrackPart(val projectId: String, val data: String) {
    val id get() = "tb-" + TimeTrack.hash("$projectId:$data".encodeToByteArray()).take(56)
    fun decode(expected: String, pid: String): ByteArray {
        require(projectId == pid && pid.matches(Regex("[A-Za-z0-9_-]{1,64}")) && data.length in 1..393216 && id == expected)
        val bytes = Base64.getDecoder().decode(data)
        require(bytes.size in 1..LIMIT && Base64.getEncoder().encodeToString(bytes) == data)
        return bytes
    }
    companion object {
        const val LIMIT = 288 * 1024
        fun read(key: String, raw: String, pid: String? = null): ByteArray {
            val part = trialJson.decodeFromString<TrackPart>(raw)
            return part.decode(key,pid ?: part.projectId)
        }
    }
}

internal fun TimeTrack.parts(expected: String): List<String> {
    require(id == expected && id == TimeTrack.key(projectId) && projectId.matches(Regex("[A-Za-z0-9_-]{1,64}")))
    require(format == 2 && size in 1..TimeArchive.limit && digest.matches(Regex("[a-f0-9]{64}")))
    require(data.length <= 256 * 60)
    return data.split(',').also { ids -> require(ids.size in 1..256 && ids.all { it.matches(Regex("tb-[a-f0-9]{56}")) }) }
}

internal suspend fun TimeTrack.assemble(expected: String, fetch: suspend (String) -> String): ProjectLines {
    if (format == 1) return unpack(expected)
    val ids = parts(expected)
    val out = ByteArrayOutputStream(size)
    for (key in ids) {
        val bytes = TrackPart.read(key,fetch(key),projectId)
        require(out.size() + bytes.size <= size)
        out.write(bytes)
    }
    val raw = out.toByteArray()
    require(raw.size == size && TimeTrack.hash(raw) == digest)
    val book = trialJson.decodeFromString<ProjectLines>(raw.decodeToString(throwOnInvalidSequence = true)).checked(projectId)
    require(book.selected == book.main.id && TimeTrack.bytes(book).contentEquals(raw))
    return book
}

internal suspend fun ItemDao.readBook(uid: String, key: String, raw: String) =
    trialJson.decodeFromString<TimeTrack>(raw).assemble(key) { part ->
        val row = get(uid,part) ?: throw TrialConflict()
        require(!row.deleted && row.kind == Kind.TimeBlock.wire)
        row.payload
    }

internal suspend fun ItemDao.checkBook(uid: String, key: String, raw: String, deleted: Boolean) {
    if (deleted && raw == "{}") TimeTrack.validate(key,raw,true) else readBook(uid,key,raw)
}

/** Never send a feature the previous engine cannot replay through the legacy channel. */
internal fun ProjectLines.requiresParts() = studio.retired.isNotEmpty() || lines.any { line ->
    !line.base?.carries.isNullOrEmpty() || line.local != LineEdits() || !line.round?.kept.isNullOrEmpty() ||
    line.clips.any { it.placed.isNotEmpty() || it.followed.isNotEmpty() || it.routes.isNotEmpty() } } ||
    studio.nodes.any { it.label.isNotEmpty() } || studio.acts.any { it.arrival != null || it.move == Move.Revive || it.move == Move.Reclaim } ||
    studio.links.any { it.image != null || it.sourceEffect != null || it.targetEffect != null } ||
    studio.scenes.any { it.revealChapter != null || it.observedAs.isNotEmpty() || it.witness != null || it.corrected != null }

/** Align chunks to line boundaries to reuse untouched histories. */
internal suspend fun ItemDao.stageBook(uid: String, book: ProjectLines, queue: Boolean): TimeTrack {
    book.checked(book.projectId)
    if (!book.requiresParts()) try { return TimeTrack.pack(book) } catch (_: TrialFull) { /* fall through to chunked transfer */ }
    val raw = TimeTrack.bytes(book)
    if (raw.size > TimeArchive.limit) throw TrialFull()
    val pid = book.projectId
    val cuts = mutableSetOf<Int>()
    if (book.lines.size <= 160) {
        var cursor = "{\"lines\":[".length
        for (line in book.lines) {
            cursor += trialJson.encodeToString(line).encodeToByteArray().size + 1
            if (cursor in 1 until raw.size) cuts.add(cursor)
        }
    }
    val ids = mutableListOf<String>()
    var from = 0
    for (cut in cuts.sorted() + raw.size) while (from < cut) {
        val until = minOf(cut,from + TrackPart.LIMIT)
        val part = TrackPart(pid, Base64.getEncoder().encodeToString(raw.copyOfRange(from,until)))
        val id = part.id
        val old = get(uid,id)
        val payload = trialJson.encodeToString(part)
        require(old == null || !old.deleted && old.kind == Kind.TimeBlock.wire && trialJson.decodeFromString<TrackPart>(old.payload) == part)
        if (old == null || queue && old.rev == 0 && !old.dirty) {
            val ts = nowMs()
            upsert(ItemEntity(uid,id,Kind.TimeBlock.wire,payload=payload,dirty=queue,clientUpdatedAt=ts,updatedAt=ts))
        }
        ids += id
        from = until
    }
    return TimeTrack(TimeTrack.key(pid),pid,2,raw.size,TimeTrack.hash(raw),ids.joinToString(","))
}

/** Blocks are retained for undo, trash and merge bases. Only a live manifest owns an export
 * or upload. Read one header at a time so a collection of large inline books stays bounded. */
internal data class TrackSelectionForTransfer(val heads: Set<String>, val blocks: Set<String>)

internal suspend fun ItemDao.transferableTracks(uid: String, pendingOnly: Boolean): TrackSelectionForTransfer {
    val heads = hashSetOf<String>()
    val result = hashSetOf<String>()
    val keys = if (pendingOnly) pendingTrackIds(uid) else idsByKind(uid, Kind.TimeTrack.wire)
    for (key in keys) {
        val row = get(uid, key) ?: continue
        val head = trialJson.decodeFromString<TimeTrack>(row.payload)
        val project = get(uid, head.projectId)
        if (project?.kind != Kind.Project.wire || project.deleted) continue
        require(head.id == key && TimeTrack.key(project.id) == key)
        heads.add(key)
        if (head.format == 2) result.addAll(head.parts(key))
    }
    return TrackSelectionForTransfer(heads, result)
}

/** Called in the transaction that changes the target or prepares a push. No payload is erased. */
internal suspend fun ItemDao.refreshBlockQueue(uid: String) {
    val pending = queuedBlocks(uid).toSet()
    val needed = transferableTracks(uid, pendingOnly = true).blocks
    for (ids in (pending - needed).chunked(400)) setBlockQueue(uid, ids, false)
    for (ids in (needed - pending).chunked(400)) setBlockQueue(uid, ids, true)
}
