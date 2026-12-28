package com.whitemoon319.ocvault.data.time

import com.whitemoon319.ocvault.data.model.*
import java.io.InputStream

/** The reader receives one committed history. Never traverse an external link or include editor notes,
 * author-only viewpoint names, private memory, hidden overrides, earlier endings or a chapter body. */
internal fun ProjectLines.readingCopy(mainAxis: Timeline, heading: String, includeEnding: Boolean): String {
    val axis = active.axis(mainAxis)
    val rows = axis.chronological()
    require(rows.size == axis.events.size && rows.distinctBy { it.id }.size == rows.size)
    return buildString {
        appendLine(heading)
        for (event in rows) {
            val date = event.stamp
            val era = requireNotNull(TimelineMath.eraOf(axis.eras, date.eraId))
            require(date.reignRange(axis.eras) != null)
            appendLine()
            append(era.name).append(' ').append(date.year)
            if (date.month != 0) append('-').append(date.month.toString().padStart(2, '0'))
            if (date.day != 0) append('-').append(date.day.toString().padStart(2, '0'))
            append(" · ").appendLine(event.title)
            if (event.action.isNotBlank()) appendLine(event.action)
        }
        if (includeEnding) active.ending?.let { appendLine(); appendLine(it.text) }
    }
}

internal fun InputStream.matchesReadingCopy(bytes: ByteArray): Boolean {
    val buffer = ByteArray(8192)
    var pos = 0
    while (pos < bytes.size) {
        val n = read(buffer, 0, minOf(bytes.size - pos, buffer.size))
        if (n <= 0) return false
        for (i in 0 until n) if (buffer[i] != bytes[pos++]) return false
    }
    return read() == -1
}
