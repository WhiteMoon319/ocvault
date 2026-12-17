package com.whitemoon319.ocvault.data.model

/** A read-only index over one project. Broken parent chains never disappear from the editor. */
internal class WorldTree(entries: List<WorldEntry>) {
    data class Row(val entry: WorldEntry, val depth: Int)
    private val children = entries.groupBy { it.parentId }
    val roots = children[null].orEmpty().mapTo(mutableSetOf()) { it.id }
    private val byId = entries.associateBy { it.id }
    private val reachable = descendants(roots)
    val unplaced = entries.filterNot { it.id in reachable }

    val rootById: Map<String, String> by lazy {
        buildMap {
            for (root in roots) for (id in descendants(listOf(root))) put(id, root)
        }
    }

    fun hasChildren(id: String) = !children[id].isNullOrEmpty()

    fun descendants(start: Collection<String>): Set<String> {
        val seen = mutableSetOf<String>()
        val pending = ArrayDeque(start)
        while (pending.isNotEmpty()) {
            val id = pending.removeLast()
            if (seen.add(id)) children[id]?.forEach { pending.add(it.id) }
        }
        return seen
    }

    fun hasLinkedMaterial(id: String, notes: List<WorldNote>, files: List<WorldFile>): Boolean {
        val moving = descendants(listOf(id))
        return files.any { it.ownerId in moving } || notes.any {
            it.ownerId in moving || it.rootId in moving || it.target == TargetKind.World && it.targetId in moving
        }
    }

    fun leavesRoot(id: String, parent: String?): Boolean {
        val root = rootById[id] ?: return false
        return root != (parent?.let(rootById::get) ?: id)
    }

    fun canMove(id: String, parent: String?): Boolean {
        val entry = byId[id] ?: return false
        return parent == null || (parent in reachable && byId[parent]?.projectId == entry.projectId &&
            parent !in descendants(listOf(id)))
    }

    fun rows(open: Set<String>? = null, exclude: String? = null): List<Row> {
        val out = mutableListOf<Row>()
        val pending = ArrayDeque<Row>()
        fun push(parent: String?, depth: Int) {
            val items = children[parent] ?: return
            val sorted = if (exclude == null) items.sortedBy { it.updatedAt } else items.sortedBy { it.title }
            sorted.asReversed().forEach { if (it.id != exclude) pending.add(Row(it, depth)) }
        }
        push(null, 0)
        val seen = mutableSetOf<String>()
        while (pending.isNotEmpty()) {
            val row = pending.removeLast()
            if (!seen.add(row.entry.id)) continue
            out += row
            if (open == null || row.entry.id in open) push(row.entry.id, row.depth + 1)
        }
        return out
    }
}
