package com.whitemoon319.ocvault.data.time

import com.whitemoon319.ocvault.data.model.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.Base64
import java.util.zip.DeflaterOutputStream
import java.util.zip.Inflater

/** A bounded, atomic snapshot. Selection stays on this device. Both sides of an edit fit in
 * one SQLite conflict row. Check the declared and actual lengths before accepting any bytes. */
@Serializable
internal data class TimeTrack(val id: String, val projectId: String, val format: Int,
    val size: Int, val digest: String, val data: String) {
    companion object {
        private const val MAX_BASE64 = 768 * 1024
        internal fun hash(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }
        fun key(pid: String) = "time-" + hash(pid.encodeToByteArray()).take(56)
        internal fun bytes(book: ProjectLines) = trialJson.encodeToString(book.copy(selected = book.main.id)).encodeToByteArray()
        fun stamp(book: ProjectLines) = hash(bytes(book))
        fun pack(book: ProjectLines): TimeTrack {
            val pid = book.projectId
            require(pid.matches(Regex("[A-Za-z0-9_-]{1,64}")))
            val raw = bytes(book.checked(pid))
            if (raw.size > TimeArchive.limit) throw TrialFull()
            val stream = ByteArrayOutputStream()
            DeflaterOutputStream(stream).use { it.write(raw) }
            val data = Base64.getEncoder().encodeToString(stream.toByteArray())
            if (data.length > MAX_BASE64) throw TrialFull()
            return TimeTrack(key(pid), pid, 1, raw.size, hash(raw), data)
        }
        fun read(id: String, raw: String): ProjectLines = trialJson.decodeFromString<TimeTrack>(raw).unpack(id)
        fun validate(id: String, raw: String, deleted: Boolean) {
            if (deleted && raw == "{}") require(id.matches(Regex("time-[0-9a-f]{56}"))) else {
                val head = trialJson.decodeFromString<TimeTrack>(raw)
                if (head.format == 2) head.parts(id) else head.unpack(id)
            }
        }
    }

    fun unpack(expected: String): ProjectLines {
        require(format == 1 && id == expected && projectId.matches(Regex("[A-Za-z0-9_-]{1,64}")) && id == key(projectId))
        require(size in 1..TimeArchive.limit && data.length in 1..MAX_BASE64)
        val compressed = Base64.getDecoder().decode(data)
        require(Base64.getEncoder().encodeToString(compressed) == data)
        val bytes = ByteArray(size + 1)
        val reader = Inflater()
        try {
            reader.setInput(compressed)
            var count = 0
            while (!reader.finished()) {
                val n = reader.inflate(bytes, count, bytes.size - count)
                require(n > 0 && count + n <= size)
                count += n
            }
            require(count == size && reader.remaining == 0)
        } finally { reader.end() }
        val raw = bytes.copyOf(size)
        require(hash(raw) == digest)
        val book = trialJson.decodeFromString<ProjectLines>(raw.decodeToString(throwOnInvalidSequence = true)).checked(projectId)
        require(book.selected == book.main.id && bytes(book).contentEquals(raw))
        return book
    }
}

/** Resolve only edits with an exact common ancestor. Structural state is indivisible.
 * Explicitly refusing concurrent removals avoids resurrecting a fork after an undo. */
internal fun ProjectLines.combineTracks(base: ProjectLines, remote: ProjectLines): ProjectLines {
    require(base.projectId == projectId && remote.projectId == projectId)
    if (this == remote || remote == base) return this
    if (this == base) return remote
    val origin = base.lines.associateBy { it.id }
    val here = lines.associateBy { it.id }
    val there = remote.lines.associateBy { it.id }
    require(here.keys.containsAll(origin.keys) && there.keys.containsAll(origin.keys))
    fun <T> choose(was: T?, left: T?, right: T?): T = when {
        left == right || was == right -> requireNotNull(left)
        was == left -> requireNotNull(right)
        else -> throw TrialConflict()
    }
    val merged = (there.keys + here.keys).map { id -> choose(origin[id], here[id], there[id]) }
    val shared = choose(base.studio, studio, remote.studio)
    // A structural edit can silently change who controls a body in a concurrently edited scene.
    // Only auto-combine independent histories when neither side changed the shared structure.
    if (shared != base.studio) throw TrialConflict()
    return ProjectLines(merged, main.id, shared).checked(projectId)
}
