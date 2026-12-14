package com.whitemoon319.ocvault.data.roleplay

import com.whitemoon319.ocvault.data.model.PlayVisibility

/** A renamed field or a belief later confirmed as true keeps its rule. Never match by label. */
internal val Detail.ruleKey: String get() = when (kind) {
    TraitKind.Role -> "role"
    TraitKind.Subtitle -> "subtitle"
    TraitKind.Fact, TraitKind.Belief -> "knowledge:$pathSafeId"
    else -> "${kind.name}:$pathSafeId"
}

// PayloadDelta splits version and conflict paths at '/'. Each rule must stay a single key.
private val Detail.pathSafeId get() = sourceId.orEmpty().replace("%", "%25").replace("/", "%2F")

internal fun Casting.restrict(rules: Map<String, PlayVisibility>, clock: SliceClock): Casting {
    if (rules.isEmpty()) return this
    val audience = mutableMapOf<String, String>()
    val allowed = options.filter { item ->
        val rule = rules[item.ruleKey] ?: return@filter true
        if (rule.hidden || !clock.active(rule.from, rule.until)) return@filter false
        rule.partnerId?.let { id ->
            if (id.isBlank() || contacts.none { it.id == id }) return@filter false
            audience[item.ruleKey] = id
        }
        true
    }
    return copy(options = allowed, audiences = audience)
}

internal fun Casting.permits(item: Detail, identity: Identity): Boolean {
    val partner = audiences[item.ruleKey] ?: return true
    return identity.mode == IdentityMode.Character && identity.contact?.id == partner &&
        identity.contact in contacts
}

internal fun Casting.accepts(session: RoleplaySession): Boolean {
    val who = session.identity
    if (session.ocId != ocId || session.projectId != projectId || session.anchor != anchor ||
        session.era != era || session.persona.name != name || session.persona.age != age) return false
    if (who.mode == IdentityMode.Character) {
        if (who.contact == null || who.contact !in contacts) return false
    } else if (who.contact != null) return false
    return (session.persona.details + session.lookup).all { it in options && permits(it, who) }
}
