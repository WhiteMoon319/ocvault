package com.whitemoon319.ocvault.data.time

import java.io.InputStream
import java.security.MessageDigest
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

/** Self-contained trial format. No token, target, sync cursor or device selection travels with it. */
@Serializable
private data class TrialContent(val format: String, val owner: String, val source: List<SourceRow>, val book: TrialBook)

@Serializable
private data class TrialPacket(val content: TrialContent, val sha256: String)

internal object TrialArchive {
    // Leaves room for a complete local recovery row within Android's SQLite cursor window.
    const val limit = 768 * 1024
    private const val format = "oc-treaty-1"
    private fun content(book: TrialBook) = TrialContent(format, Treaty.owner, Treaty.source, book.checked())
    private fun hash(data: TrialContent) = MessageDigest.getInstance("SHA-256")
        .digest(trialJson.encodeToString(data).toByteArray()).joinToString("") { "%02x".format(it) }
    fun digest(book: TrialBook) = hash(content(book))
    fun encode(book: TrialBook): ByteArray {
        val data = content(book)
        val bytes = trialJson.encodeToString(TrialPacket(data, hash(data))).toByteArray()
        if (bytes.size > limit) throw TrialFull()
        return bytes
    }
    fun decode(bytes: ByteArray): TrialBook {
        require(bytes.size in 1..limit)
        val packet = trialJson.decodeFromString<TrialPacket>(bytes.decodeToString(throwOnInvalidSequence = true))
        val book = packet.content.book
        require(packet.content == content(book) && hash(packet.content) == packet.sha256)
        // Reject missing fields that would be supplied by a constructor, duplicate keys and lossy input.
        require(encode(book).contentEquals(bytes))
        return book
    }
    fun read(input: InputStream): TrialBook {
        val bytes = ByteArray(limit + 1)
        var count = 0
        while (count < bytes.size) {
            val n = input.read(bytes, count, bytes.size - count)
            if (n < 0) break
            require(n > 0)
            count += n
        }
        return decode(bytes.copyOf(count))
    }
}
