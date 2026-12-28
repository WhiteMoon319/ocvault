package com.whitemoon319.ocvault.data.time

import com.whitemoon319.ocvault.data.db.AppDb
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.roleplay.KnowledgeNote
import com.whitemoon319.ocvault.data.webdav.DavFiles
import com.whitemoon319.ocvault.data.webdav.WebDavClient
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.io.InputStream
import java.security.MessageDigest

private val sourceTypes = listOf(Kind.Oc, Kind.World, Kind.Relation, Kind.Article, Kind.Knowledge,
    Kind.CountryReigns, Kind.WorldNote).map { it.wire }

internal suspend fun AppDb.timePacket(uid: String, lines: ProjectLines): TimePacket {
    val pid = lines.projectId
    val dao = items()
    val rows = listOfNotNull(dao.get(uid, pid), dao.get(uid, "timeline-$pid")) +
        dao.archiveCandidates(uid, pid, sourceTypes).filter {
            trialJson.parseToJsonElement(it.payload).jsonObject["projectId"]?.jsonPrimitive?.content == pid
        }
    val open = conflicts().openIds()
    if (rows.any { it.deleted || it.id in open }) throw TrialConflict()
    return TimePacket(rows.sortedBy { it.id }.map { SourceRow(it.id, it.kind, it.payload) }, lines).validate()
}

@Serializable
internal data class TimePacket(val source: List<SourceRow>, val book: ProjectLines) {
    val title get() = trialJson.decodeFromString<Project>(source.single { it.kind == Kind.Project.wire }.payload).name
    fun validate(): TimePacket {
        val pid = book.projectId
        require(pid.matches(Regex("[A-Za-z0-9_-]{1,64}")) && source.size in 1..20000)
        require(source.map { it.id }.distinct().sorted() == source.map { it.id })
        for (row in source) {
            require(row.id.isNotBlank() && row.payload.toByteArray().size <= TrialArchive.limit)
            val text = row.payload
            val match = when (row.kind) {
                Kind.Project.wire -> row.id == pid && trialJson.decodeFromString<Project>(text).id == pid
                Kind.Timeline.wire -> row.id == "timeline-$pid" && trialJson.decodeFromString<Timeline>(text).projectId == pid
                Kind.Oc.wire -> trialJson.decodeFromString<Oc>(text).let { it.id == row.id && it.projectId == pid }
                Kind.World.wire -> trialJson.decodeFromString<WorldEntry>(text).let { it.id == row.id && it.projectId == pid }
                Kind.Relation.wire -> trialJson.decodeFromString<Relation>(text).let { it.id == row.id && it.projectId == pid }
                Kind.Article.wire -> trialJson.decodeFromString<Article>(text).let { it.id == row.id && it.projectId == pid }
                Kind.Knowledge.wire -> trialJson.decodeFromString<KnowledgeNote>(text).let { it.id == row.id && it.projectId == pid }
                Kind.CountryReigns.wire -> trialJson.decodeFromString<CountryReigns>(text).let { it.id == row.id && it.projectId == pid && it.validIdentity() }
                Kind.WorldNote.wire -> trialJson.decodeFromString<WorldNote>(text).let { it.id == row.id && it.projectId == pid }
                else -> false
            }
            require(match)
        }
        val original = readMainline(Treaty.owner, pid, source.map { it.entity() }, emptySet())
        require(original is MainlineRead.Ready)
        book.checked(pid)
        val index = LineIndex(book.lines.map { it.id }, book.selected, book.studio)
        if (trialJson.encodeToString(index).toByteArray().size > TimeArchive.limit) throw TrialFull()
        for (line in book.lines) {
            require(line.id.matches(Regex("[A-Za-z0-9_-]{1,64}")))
            require(trialJson.encodeToString(line).toByteArray().size <= TimeArchive.limit)
            val axis = line.raw(original.axis)
            require(axis.eras.isNotEmpty() && axis.events.all { it.stamp.reignRange(axis.eras) != null })
            // A peer may have changed the mainline since clipping. Retain the exact old
            // events as recoverable material, without hiding a newer occurrence by ID.
            if (line != book.main) require(line.clips.all { piece -> piece.events.all { it in axis.events } })
        }
        return this
    }
    fun merge(remote: TimePacket): TimePacket {
        if (source != remote.source) throw TrialConflict()
        return copy(book = book.mergeFrom(remote.book)).validate()
    }
}

internal fun ProjectLines.mergeFrom(remote: ProjectLines): ProjectLines {
    require(remote.projectId == projectId)
    fun <T> choose(local: T, other: T, a: List<String>, b: List<String>): T = when {
        local == other -> local
        a.size < b.size && b.take(a.size) == a -> other
        b.size < a.size && a.take(b.size) == b -> local
        else -> throw TrialConflict()
    }
    // A missing line can mean an explicit undo. Never treat that as an independent addition.
    if (lines.any { it.id in remote.studio.retired } || remote.lines.any { it.id in studio.retired }) throw TrialConflict()
    val combined = lines.associateByTo(linkedMapOf()) { it.id }
    for (other in remote.lines) {
        val own = combined[other.id]
        if (own != null && (own.history != other.history || own.base != other.base)) throw TrialConflict()
        combined[other.id] = if (own == null) other else choose(own, other, own.revisions, other.revisions)
    }
    val merged = choose(studio, remote.studio, studio.revisions, remote.studio.revisions)
    val tracks = combined.values.toList()
    if (tracks.filter { it.round == null }.groupBy { it.name.lowercase() }.any { it.value.size > 1 }) throw TrialConflict()
    if (tracks.groupBy { it.history.trackId to (it.round?.number ?: 1) }.any { it.value.size > 1 }) throw TrialConflict()
    return ProjectLines(tracks, selected, merged).checked(projectId)
}

/** Exact byte serialization. A partial download, missing field or modified payload is rejected. */
internal object TimeArchive {
    const val limit = 12 * 1024 * 1024
    @Serializable private data class Envelope(val format: String, val content: TimePacket, val digest: String)
    fun encode(packet: TimePacket): ByteArray {
        val body = trialJson.encodeToString(packet.validate()).toByteArray()
        val hash = MessageDigest.getInstance("SHA-256").digest(body).joinToString("") { "%02x".format(it) }
        val bytes = trialJson.encodeToString(Envelope("chisu-lines-1", packet, hash)).toByteArray()
        if (bytes.size > limit) throw TrialFull()
        return bytes
    }
    fun decode(bytes: ByteArray): TimePacket {
        require(bytes.size in 1..limit)
        val packet = trialJson.decodeFromString<Envelope>(bytes.decodeToString(throwOnInvalidSequence = true)).content
        require(encode(packet).contentEquals(bytes))
        return packet
    }
    fun read(input: InputStream): TimePacket {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            require(count > 0 && output.size() + count <= limit)
            output.write(buffer, 0, count)
        }
        return decode(output.toByteArray())
    }
}

internal class TimeExchange(private val dav: DavFiles) {
    companion object {
        fun connect(address: String, user: String, pass: String): TimeExchange {
            val url = address.trim().toHttpUrl()
            require(url.isHttps && url.username.isEmpty() && url.password.isEmpty() && url.query == null && url.fragment == null)
            return TimeExchange(WebDavClient(url.toString(), user, pass, TimeArchive.limit))
        }
    }
    private suspend fun fetch(path: String): Pair<TimePacket, String>? {
        val (bytes, tag) = dav.getVersioned(path) ?: return null
        require(tag != null && tag.matches(Regex("\"[!#-~\\x80-\\xFF]+\"")))
        return TimeArchive.decode(bytes) to tag
    }
    suspend fun prepare(local: TimePacket): Plan {
        val path = "chisu-lines-${local.validate().book.projectId}.json"
        val remote = fetch(path)
        val next = if (remote == null) local else local.merge(remote.first)
        return Plan(path, local, next, remote)
    }
    inner class Plan(val path: String, val local: TimePacket, val next: TimePacket,
        private val remote: Pair<TimePacket, String>?) {
        // Preserve both devices’ local order and current selection. Otherwise independent additions
        // cause a needless rewrite on every alternating read.
        private val output = if (remote == null) next else remote.first.merge(local)
        val uploads get() = output != remote?.first
        suspend fun commit(expected: TimePacket): TimePacket {
            if (expected != local) throw TrialConflict()
            if (fetch(path) != remote) throw com.whitemoon319.ocvault.data.webdav.DavException(412,"Remote version changed")
            if (uploads) dav.put(path, TimeArchive.encode(output), ifMatch = remote?.second, createOnly = remote == null)
            val saved = fetch(path) ?: throw TrialConflict()
            if (saved.first != output || uploads && remote != null && saved.second == remote.second) throw TrialConflict()
            return next
        }
    }
}
