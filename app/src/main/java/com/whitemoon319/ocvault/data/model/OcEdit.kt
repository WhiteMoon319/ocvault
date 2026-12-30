package com.whitemoon319.ocvault.data.model

/** Apply only the editor's changes. Identity, timestamps and visibility belong to the stored row. */
internal fun Oc.mergeEdit(base: Oc, draft: Oc): Oc? {
    if (id != base.id || id != draft.id || projectId != base.projectId || projectId != draft.projectId) return null
    var conflict = false
    fun <T> merge(old: T, local: T, stored: T): T {
        if (local == old) return stored
        if (stored != old && stored != local) conflict = true
        return local
    }
    val nextFields = when {
        draft.fields == base.fields -> fields
        base.fields == fields || draft.fields == fields -> draft.fields
        else -> {
            // Preserve an independent reorder or insertion. Never silently undo a deletion.
            val old = base.fields.associateBy { it.id }
            val local = draft.fields.associateBy { it.id }
            val stored = fields.associateBy { it.id }
            if (old.size != base.fields.size || local.size != draft.fields.size || stored.size != fields.size) return null
            val order = merge(old.keys.toList(), local.keys.toList(), stored.keys.toList())
            val values = (old.keys + local.keys + stored.keys).associateWith { key ->
                val a = old[key]
                val b = local[key]
                val c = stored[key]
                if (a != null && b != null && c != null) c.copy(
                    name = merge(a.name, b.name, c.name), value = merge(a.value, b.value, c.value),
                ) else merge(a, b, c)
            }
            order.map { values[it] ?: return null }
        }
    }
    return copy(
        name = merge(base.name, draft.name, name), subtitle = merge(base.subtitle, draft.subtitle, subtitle),
        role = merge(base.role, draft.role, role), birth = merge(base.birth, draft.birth, birth),
        death = merge(base.death, draft.death, death), colorArgb = merge(base.colorArgb, draft.colorArgb, colorArgb),
        avatar = merge(base.avatar, draft.avatar, avatar), gallery = merge(base.gallery, draft.gallery, gallery),
        tags = merge(base.tags, draft.tags, tags), fields = nextFields,
    ).takeUnless { conflict }
}
