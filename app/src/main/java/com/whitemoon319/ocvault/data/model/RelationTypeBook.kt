package com.whitemoon319.ocvault.data.model

import kotlinx.serialization.Serializable

/** The name is the exact wire value, not a case-folded key or a split display label. */
@Serializable
data class RelationTypeEntry(val name: String, val archived: Boolean = false)

internal sealed interface TypeEdit {
    data class Add(val name: String) : TypeEdit
    data class Move(val name: String, val step: Int) : TypeEdit
    data class Archive(val name: String, val archived: Boolean) : TypeEdit
    data class Rename(val sources: Set<String>, val target: String) : TypeEdit
}

/** The dialog and transaction use the same ordering, including old, phase-only and view-only names. */
internal class TypeCatalog(
    val projectId: String, private val settings: Settings, relations: List<Relation>, views: List<RelationView>,
) {
    private val bonds = relations.filter { it.projectId == projectId }.sortedBy { it.id }
    private val records = views.filter { it.projectId == projectId }.sortedBy { it.id }
    private val embedded = settings.relationGraphViewSets[projectId]?.views.orEmpty()
    private val mirror = settings.relationGraphViews[projectId]
    private val stored = settings.relationTypeBooks[projectId].orEmpty()
    val uses = bonds.flatMap { r -> (r.typeList + r.phases.map { it.name }).distinct() }
        .groupingBy { it }.eachCount()
    val entries = buildList {
        addAll(stored)
        fun names(values: Iterable<String>) = values.forEach { add(RelationTypeEntry(it)) }
        names(Relation.TYPES)
        names(settings.relTypes)
        names(uses.keys)
        names(settings.relationTypeStyles[projectId].orEmpty().keys.sorted())
        names(mirror?.typeFilter.orEmpty())
        embedded.forEach { names(it.typeFilter) }
        records.forEach { names(it.typeFilter) }
    }.filter { it.name.isNotBlank() }.distinctBy { it.name }
    val active = entries.filterNot { it.archived }.map { it.name }
    val archived = entries.filter { it.archived }.map { it.name }.toSet()

    /** Keep existing picks removable; archived names still work in historical graph filters. */
    fun options(picked: Collection<String>, filtering: Boolean = false): List<String> =
        (active + archived.filter { filtering && it in uses } + picked).filter { it.isNotBlank() }.distinct()

    /** Keep the spelling of imported names intact; reject a new use of a retired stage name. */
    fun stageName(input: String, previous: String?): String? {
        val name = if (input == previous || input in active) input else input.trim()
        return name.takeUnless { it != previous && it in archived }
    }

    /** List only types actually drawn. Never reorder the labels on a relationship itself. */
    fun legendOrder(): List<String> = (active + archived).filter { it in uses }

    fun plan(edit: TypeEdit): TypePlan? {
        if (projectId.isBlank()) return null
        val next = when (edit) {
            is TypeEdit.Add -> {
                if (edit.name.isBlank() || edit.name.trim() != edit.name || entries.any { it.name == edit.name }) return null
                entries + RelationTypeEntry(edit.name)
            }
            is TypeEdit.Move -> {
                val i = active.indexOf(edit.name)
                if (i < 0 || edit.step !in setOf(-1, 1)) return null
                val other = active.getOrNull(i + edit.step) ?: return null
                entries.map { when (it.name) {
                    edit.name -> RelationTypeEntry(other)
                    other -> RelationTypeEntry(edit.name)
                    else -> it
                } }
            }
            is TypeEdit.Archive -> {
                if (entries.none { it.name == edit.name && it.archived != edit.archived }) return null
                entries.map { if (it.name == edit.name) it.copy(archived = edit.archived) else it }
            }
            is TypeEdit.Rename -> {
                val (sources, target) = edit
                val merge = target in active
                if (target.isBlank() || target in sources || target in archived || sources.isEmpty() ||
                    !active.containsAll(sources) || !merge && (sources.size != 1 || target.trim() != target)) return null
                // Keep the target position on merge. Archive the old spelling(s) so built-ins and
                // old global favourites cannot silently reappear. Restoring them never undoes a merge.
                val book = entries.flatMap {
                    if (it.name !in sources) listOf(it)
                    else listOfNotNull(if (merge) null else RelationTypeEntry(target), it.copy(archived = true))
                }
                val affected = bonds.filter { r -> r.typeList.any { it in sources } || r.phases.any { it.name in sources } }
                val filtered = records.filter { it.typeFilter.any { name -> name in sources } }
                val defaults = embedded.filter { it.typeFilter.any { name -> name in sources } }.toMutableList()
                if (mirror?.typeFilter?.any { it in sources } == true && defaults.none { it.id == DEFAULT_RELATION_GRAPH_VIEW_ID }) {
                    defaults.add(RelationGraphNamedView(DEFAULT_RELATION_GRAPH_VIEW_ID, typeFilter = mirror.typeFilter))
                }
                return TypePlan(projectId, settings, edit, book, merge, affected, filtered, defaults)
            }
        }
        return TypePlan(projectId, settings, edit, next)
    }
}

/** Frozen preview: keep the actual rows, not just counts. Only a freshly rebuilt equal plan can run. */
internal data class TypePlan(
    val projectId: String, val before: Settings, val edit: TypeEdit, val book: List<RelationTypeEntry>,
    val merge: Boolean = false, val relations: List<Relation> = emptyList(),
    val views: List<RelationView> = emptyList(), val embedded: List<RelationGraphNamedView> = emptyList(),
) {
    private val rename = edit as? TypeEdit.Rename
    val sources = rename?.sources.orEmpty()
    val phaseCount = relations.sumOf { r -> r.phases.count { it.name in sources } }
    val viewCount = views.size + embedded.size

    private fun replaced(names: List<String>): List<String> {
        val target = rename?.target ?: return names
        if (names.none { it in sources }) return names
        var seen = false
        return names.mapNotNull {
            if (it != target && it !in sources) it
            else if (seen) null else target.also { seen = true }
        }
    }

    fun change(r: Relation): Relation {
        if (r.projectId != projectId || rename == null) return r
        val base = if (r.typeList.any { it in sources }) r.withTypes(replaced(r.typeList)) else r
        return base.copy(phases = r.phases.map { if (it.name in sources) it.copy(name = rename.target) else it })
    }

    fun change(v: RelationGraphNamedView) = v.copy(typeFilter = replaced(v.typeFilter))

    fun change(v: RelationView) = if (v.projectId != projectId) v else v.copy(typeFilter = replaced(v.typeFilter))

    /** Also usable on top of an unrelated optimistic UI edit (e.g. reminder or node position). */
    fun applyTo(settings: Settings): Settings {
        val pid = projectId
        var result = settings.copy(relationTypeBooks = settings.relationTypeBooks + (pid to book))
        if (rename == null) return result
        if (!merge) {
            // Capture effective defaults too: renaming a built-in must not recolor the graph.
            val style = settings.relationTypeStyle(pid, sources.single())
            val styles = settings.relationTypeStyles[pid].orEmpty() + (rename.target to style)
            result = result.copy(relationTypeStyles = settings.relationTypeStyles + (pid to styles))
        }
        val set = settings.relationGraphViewSets[pid]
        if (set != null) {
            val migrated = set.copy(views = set.views.map { change(it) })
            result = result.copy(relationGraphViewSets = settings.relationGraphViewSets + (pid to migrated))
        }
        val mirror = settings.relationGraphViews[pid]
        if (mirror != null) {
            val next = mirror.copy(typeFilter = replaced(mirror.typeFilter))
            result = result.copy(relationGraphViews = settings.relationGraphViews + (pid to next))
        }
        return result
    }
}

/** An archived built-in must not be assigned implicitly by the create dialog. */
internal fun Settings.initialRelationType(projectId: String): String =
    if (relationTypeBooks[projectId].orEmpty().any { it.name == "朋友" && it.archived }) "" else "朋友"
