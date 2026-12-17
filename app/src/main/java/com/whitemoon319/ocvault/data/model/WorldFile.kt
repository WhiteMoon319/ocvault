package com.whitemoon319.ocvault.data.model

import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.Base64
import kotlinx.serialization.Serializable

/** Immutable binary data. No device URI, temporary path or permission is synchronized. */
@Serializable
internal data class WorldFile(
    val id: String = newId(), val projectId: String, val rootId: String, val ownerId: String,
    val name: String, val size: Int, val digest: String, val pdf: Boolean, val version: Int = 1,
) {
    val count get() = (size + BLOCK - 1) / BLOCK
    fun partId(i: Int) = "${id}_$i"
    fun valid() = version == 1 && id.matches(Regex("[A-Za-z0-9_-]{8,58}")) &&
        listOf(projectId, rootId, ownerId).all { it.matches(Regex("[A-Za-z0-9_-]{8,64}")) } &&
        name.isNotBlank() && name.length <= 160 && name.none { it.isISOControl() || it in "/\\:" } &&
        size in 1..LIMIT && digest.matches(Regex("[0-9a-f]{64}"))

    /** verify reads strip any partial download before the UI offers it to another application. */
    suspend fun verify(out: OutputStream, fetch: suspend (String) -> WorldPart?): Boolean {
        if (!valid()) return false
        val sha = MessageDigest.getInstance("SHA-256")
        for (i in 0 until count) {
            val p = fetch(partId(i)) ?: return false
            if (p.id != partId(i) || p.fileId != id || p.projectId != projectId || p.index != i ||
                p.version != version || p.data.length > BLOCK * 4 / 3) return false
            val chunk = runCatching { Base64.getDecoder().decode(p.data) }.getOrNull() ?: return false
            if (chunk.size != minOf(BLOCK, size - BLOCK * i) || p.digest != hash(chunk)) return false
            if (i == 0 && pdf && !hasPdfHeader(chunk)) return false
            sha.update(chunk)
            out.write(chunk)
        }
        return sha.digest().hex() == digest
    }

    companion object {
        const val BLOCK = 192 * 1024
        const val LIMIT = 16 * 1024 * 1024
        fun hasPdfHeader(bytes: ByteArray) = bytes.size >= 5 && String(bytes, 0, 5, Charsets.US_ASCII) == "%PDF-"
        private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
        fun hash(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).hex()
        fun stage(project: String, root: String, owner: String, name: String, input: InputStream, out: OutputStream): WorldFile {
            val sha = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(32768)
            val head = ByteArray(5)
            var size = 0
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                require(read > 0 && size + read <= LIMIT)
                if (size < 5) buffer.copyInto(head, size, 0, minOf(5 - size, read))
                sha.update(buffer, 0, read)
                out.write(buffer, 0, read)
                size += read
            }
            val label = name.filterNot { it.isISOControl() || it in "/\\:" }.trim().take(160).dropLastWhile { it.isHighSurrogate() }.ifBlank { "file.bin" }
            return WorldFile(projectId = project, rootId = root, ownerId = owner, name = label,
                size = size, digest = sha.digest().hex(), pdf = hasPdfHeader(head)).also { require(it.valid()) }
        }
    }
}

@Serializable
internal data class WorldPart(
    val id: String, val projectId: String, val fileId: String, val index: Int,
    val data: String, val digest: String, val version: Int = 1,
)

internal suspend fun WorldFile.split(input: InputStream, persist: suspend (WorldPart) -> Unit) {
    require(valid())
    val stream = java.io.DataInputStream(input)
    val hash = MessageDigest.getInstance("SHA-256")
    for (i in 0 until count) {
        val bytes = ByteArray(minOf(WorldFile.BLOCK, size - i * WorldFile.BLOCK))
        stream.readFully(bytes)
        hash.update(bytes)
        persist(WorldPart(partId(i), projectId, id, i, Base64.getEncoder().encodeToString(bytes), WorldFile.hash(bytes)))
    }
    check(stream.read() == -1 && hash.digest().joinToString("") { "%02x".format(it) } == digest)
}
