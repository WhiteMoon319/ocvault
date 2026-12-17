package com.whitemoon319.ocvault.data.model

import kotlinx.serialization.Serializable

/** The label and order belong to the baseline. Time changes address only this stable ID. */
@Serializable
data class WorldSection(val id: String, val title: String, val body: String = "") {
    val key: String get() = PREFIX + id

    companion object {
        const val PREFIX = "section:"
    }
}

internal fun WorldEntry.addSections(names: List<String>): WorldEntry {
    val existing = sections.mapTo(mutableSetOf()) { it.title.trim().lowercase() }
    val added = names.map(String::trim).filter { it.isNotEmpty() && existing.add(it.lowercase()) }
    return copy(sections = sections + added.map { WorldSection(id = newId(), title = it) })
}

internal fun WorldEntry.editSection(section: WorldSection): WorldEntry {
    val label = section.title.trim()
    if (label.isBlank() || sections.any { it.id != section.id && it.title.equals(label, true) }) return this
    return copy(sections = sections.map { if (it.id == section.id) section.copy(title = label) else it })
}

internal fun WorldEntry.moveSection(id: String, offset: Int): WorldEntry {
    val from = sections.indexOfFirst { it.id == id }
    val to = from + offset
    if (from < 0 || to !in sections.indices) return this
    return copy(sections = sections.toMutableList().apply { add(to, removeAt(from)) })
}

internal fun WorldEntry.describedText(): String = buildString {
    append(content)
    for (section in sections) {
        if (section.body.isBlank()) continue
        if (isNotEmpty()) append("\n\n")
        append("【").append(section.title).append("】\n").append(section.body)
    }
}

internal fun WorldEntry.matchingSection(query: String) =
    sections.firstOrNull { it.title.contains(query, true) || it.body.contains(query, true) }

internal fun Timeline.sectionInUse(target: String, key: String) =
    events.any { key in it.overrides[target].orEmpty() }

/** Compare the author's edits with the latest row, including changes made while offline. */
internal fun WorldEntry.mergeWorldDraft(base: WorldEntry, draft: WorldEntry): WorldEntry? {
    if (id != base.id || id != draft.id || projectId != base.projectId || projectId != draft.projectId) return null
    var conflict = false
    fun <T> merge(old: T, next: T, live: T): T {
        if (old == next) return live
        if (old != live && live != next) conflict = true
        return next
    }
    val latest = sections.associateBy { it.id }
    val before = base.sections.associateBy { it.id }
    val after = draft.sections.associateBy { it.id }
    val order = merge(base.sections.map { it.id }, draft.sections.map { it.id }, sections.map { it.id })
    val merged = (before.keys + after.keys + latest.keys).associateWith { key ->
        merge(before[key], after[key], latest[key])
    }
    val result = copy(
        title = merge(base.title, draft.title, title),
        category = merge(base.category, draft.category, category),
        content = merge(base.content, draft.content, content),
        founded = merge(base.founded, draft.founded, founded),
        ended = merge(base.ended, draft.ended, ended),
        parentId = merge(base.parentId, draft.parentId, parentId),
        tags = merge(base.tags, draft.tags, tags),
        linkedOcIds = merge(base.linkedOcIds, draft.linkedOcIds, linkedOcIds),
        sections = order.map { key -> merged[key] ?: return null },
    )
    return result.takeUnless { conflict }
}
