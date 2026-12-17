package com.whitemoon319.ocvault.data.roleplay

import com.whitemoon319.ocvault.data.model.*
import java.util.BitSet

internal data class WorldGraph(val depth: Map<String, Int>, val links: List<WorldNote>, val limited: Boolean)

internal fun WorldSnapshot.graph(center: String, label: String?, limit: Int = 40): WorldGraph {
    require(limit in 1..100)
    val nodes = linkedMapOf(center to 0)
    val queue = ArrayDeque(listOf(center))
    val edges = linkedMapOf<String, WorldNote>()
    var trimmed = false
    while (queue.isNotEmpty()) {
        val id = queue.removeFirst()
        val distance = nodes.getValue(id)
        for (n in adjacent[id].orEmpty()) {
            if (n.kind != NoteKind.Link || label != null && n.label != label) continue
            val peer = when (id) {
                n.ownerId -> n.targetId ?: continue
                n.targetId -> n.ownerId
                else -> continue
            }
            if (peer !in nodes) {
                if (distance == 2) continue
                if (nodes.size >= limit) { trimmed = true; continue }
                nodes[peer] = distance + 1
                queue.addLast(peer)
            }
            if (edges.size < 100) edges[n.id] = n else if (n.id !in edges) trimmed = true
        }
    }
    return WorldGraph(nodes, edges.values.toList(), trimmed)
}

internal enum class HitType { Entry, Person, Event, Document, Link, Note }
internal data class WorldHit(val type: HitType, val id: String, val title: String, val snippet: String, val related: Boolean)

/** Snapshot-local bigram postings. Hash collisions are checked against the original string.
 * If the memory budget fills, scan remaining rows rather than dropping results. */
internal class WorldSearch(private val snapshot: WorldSnapshot, private val maxRows: Int = 16384) {
    private data class Row(val type: HitType, val id: String, val title: String, val body: String)
    private val rows = mutableListOf<Row>()
    private val postings = arrayOfNulls<BitSet>(2048)
    private val aliases = snapshot.notes.filter { it.confirmed && it.kind == NoteKind.Alias }.groupBy { it.ownerId }
    private fun key(a: Char, b: Char) = (a.uppercaseChar().lowercaseChar().code * 31 +
        b.uppercaseChar().lowercaseChar().code) and 2047

    init {
        fun row(t: HitType, id: String, name: String, body: String) {
            val i = rows.size
            rows.add(Row(t, id, name, body))
            if (i >= maxRows) return
            for (s in listOf(name, body)) for (j in 1 until s.length) {
                val k = key(s[j-1], s[j])
                (postings[k] ?: BitSet().also { postings[k] = it }).set(i)
            }
        }
        with(snapshot) {
            entries.values.forEach { w ->
                row(HitType.Entry, w.id, w.title, listOf(w.category, w.tags.joinToString(" "), w.describedText(),
                    aliases[w.id].orEmpty().joinToString(" ") { it.label }).joinToString("\n"))
            }
            cast.forEach { c -> row(HitType.Person,c.id,c.name, listOf(c.role, c.subtitle,
                c.fields.joinToString("\n") { it.name + " " + it.value }).joinToString("\n")) }
            history.forEach { row(HitType.Event,it.id,it.title,it.group + " " + it.action) }
            docs.forEach { row(HitType.Document,it.id,it.title,it.body) }
            notes.forEach { row(if (it.kind == NoteKind.Link) HitType.Link else HitType.Note,it.ownerId,heading(it),it.text) }
        }
    }

    fun search(input: String, related: Boolean, limit: Int = 80): List<WorldHit> {
        val terms = input.trim().split(Regex("\\s+")).filter(String::isNotEmpty).distinct()
        if (terms.isEmpty()) return emptyList()
        val indexed = minOf(rows.size, maxRows)
        val candidates = BitSet().apply { set(0, indexed) }
        for (word in terms) for (j in 1 until word.length)
            candidates.and(postings[key(word[j-1],word[j])] ?: BitSet())
        candidates.set(indexed, rows.size)
        val ranked = mutableListOf<Pair<Int,Row>>()
        var i = candidates.nextSetBit(0)
        while (i >= 0) {
            val r = rows[i]
            if (terms.all { r.title.contains(it,true) || r.body.contains(it,true) }) {
                val score = if (r.title.equals(input.trim(),true)) 100 else terms.count { r.title.contains(it,true) } * 5
                ranked.add(score to r)
            }
            i = candidates.nextSetBit(i+1)
        }
        val best = ranked.sortedByDescending { it.first }.take(limit).map { it.second }
        val neighbours = if (related) best.filter { it.type == HitType.Entry }.take(5).flatMap { row ->
            snapshot.adjacent[row.id].orEmpty().filter { it.confirmed && it.kind == NoteKind.Link &&
                (it.ownerId == row.id || it.targetId == row.id) }.map { if (it.ownerId == row.id) it.targetId else it.ownerId }
        }.toSet() else emptySet()
        val extra = if (neighbours.isEmpty()) emptyList() else rows.asSequence()
            .filter { it.type != HitType.Note && it.type != HitType.Link && it.id in neighbours && it !in best }.take(12).toList()
        return (best + extra).mapIndexed { idx, r ->
            val start = (terms.map { r.body.indexOf(it, ignoreCase = true) }.filter { it >= 0 }.minOrNull() ?: 0)
                .minus(28).coerceAtLeast(0)
            WorldHit(r.type,r.id,r.title,r.body.substring(start,minOf(start+130,r.body.length))
                .dropWhile { it.isLowSurrogate() }.dropLastWhile { it.isHighSurrogate() },idx >= best.size)
        }
    }
}
