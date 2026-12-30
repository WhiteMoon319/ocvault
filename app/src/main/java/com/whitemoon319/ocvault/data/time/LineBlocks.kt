package com.whitemoon319.ocvault.data.time

import com.whitemoon319.ocvault.data.db.ItemDao
import com.whitemoon319.ocvault.data.db.ItemEntity
import java.security.MessageDigest
import java.util.Base64
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

/** Local-only fragments, scoped to one project. All operations run inside the owning Room transaction.
 * Small rows stay byte-compatible. A manifest can never be interpreted as an empty legacy index. */
internal class LineBlocks(private val dao: ItemDao, private val scope: String) {
    @Serializable private data class Manifest(val size: Int, val digest: String) {
        init { require(size in (TrialArchive.limit + 1)..TimeArchive.limit && digest.length == 64) }
        val count get() = (size + PART - 1) / PART
    }
    private companion object {
        const val PREFIX = "#line-blocks-v1:"
        const val PART = 384 * 1024
    }
    private fun digest(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
        .joinToString("") { "%02x".format(it) }
    private fun part(id: String, i: Int) = "#part:$id:$i"
    private fun manifest(payload: String): Manifest? = if (payload.startsWith(PREFIX))
        trialJson.decodeFromString<Manifest>(payload.removePrefix(PREFIX)) else null

    suspend fun read(row: ItemEntity, deletedAt: Long? = null): String {
        fun eligible(item: ItemEntity) = item.ownerUid == scope && !item.dirty &&
            if (deletedAt == null) !item.deleted else item.deleted && item.updatedAt == deletedAt
        require(eligible(row))
        val header = manifest(row.payload) ?: return row.payload
        val output = ByteArray(header.size)
        repeat(header.count) { i ->
            val chunk = checkNotNull(dao.get(scope, part(row.id, i)))
            check(chunk.kind == "timeChunk" && eligible(chunk))
            val offset = i * PART
            val n = minOf(PART, header.size - offset)
            check(chunk.payload.length == (n + 2) / 3 * 4)
            val bytes = Base64.getDecoder().decode(chunk.payload)
            check(bytes.size == n && Base64.getEncoder().encodeToString(bytes) == chunk.payload)
            bytes.copyInto(output, offset)
        }
        check(digest(output) == header.digest)
        return output.decodeToString(throwOnInvalidSequence = true)
    }

    private suspend fun trim(id: String, keep: Int) {
        val count = dao.get(scope, id)?.let { manifest(it.payload)?.count } ?: 0
        for (i in keep until count) dao.removeLocal(scope, part(id, i))
    }
    suspend fun remove(id: String) {
        trim(id, 0)
        dao.removeLocal(scope, id)
    }
    suspend fun put(id: String, kind: String, text: String) {
        require(id.startsWith("#round:") || id.startsWith("#snapshot:") || id == "#index" || !id.startsWith('#'))
        val bytes = text.encodeToByteArray(throwOnInvalidSequence = true)
        if (bytes.size > TimeArchive.limit) throw TrialFull()
        val header = if (bytes.size > TrialArchive.limit) Manifest(bytes.size, digest(bytes)) else null
        trim(id, header?.count ?: 0)
        if (header != null) repeat(header.count) { i ->
            val data = bytes.copyOfRange(i * PART, minOf((i + 1) * PART, bytes.size))
            val payload = Base64.getEncoder().encodeToString(data)
            dao.upsert(ItemEntity(scope, part(id, i), "timeChunk", payload = payload, dirty = false))
        }
        val payload = if (header == null) text else PREFIX + trialJson.encodeToString(header)
        dao.upsert(ItemEntity(scope, id, kind, payload = payload, dirty = false))
    }
}
