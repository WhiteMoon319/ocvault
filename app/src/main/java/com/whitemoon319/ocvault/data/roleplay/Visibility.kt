package com.whitemoon319.ocvault.data.roleplay

import com.whitemoon319.ocvault.data.model.PlayVisibility

// A slash is not a valid record ID character. Keep the original World key as the parent gate.
internal const val SECTION_SEPARATOR = "/section/"

/** A renamed field or a belief later confirmed as true keeps its rule. Never match by label. */
internal val Detail.ruleKey: String get() = when (kind) {
    TraitKind.Role -> "role"
    TraitKind.Subtitle -> "subtitle"
    TraitKind.Fact, TraitKind.Belief -> "knowledge:$pathSafeId"
    else -> "${kind.name}:$pathSafeId"
}

// PayloadDelta splits version and conflict paths at '/'. Each rule must stay a single key.
private val Detail.pathSafeId get() = sourceId.orEmpty().replace("%", "%25").replace("/", "%2F")

/** Withhold only the affected options. The speaker's own name is mandatory. */
internal fun Casting.withoutDisputedFields(disputed: Map<String, Set<String>>): Casting? {
    if (disputed.isEmpty()) return this
    val own = disputed[ocId].orEmpty()
    if ("name" in own) return null
    fun reliable(id: String?) = "name" !in disputed[id].orEmpty()
    return copy(contacts = contacts.filter { reliable(it.id) }, options = options.filter { item ->
        when (item.kind) {
            TraitKind.Role -> "role" !in own
            TraitKind.Subtitle -> "subtitle" !in own
            TraitKind.Field -> "f:${item.sourceId}" !in own
            TraitKind.Relation -> reliable(item.peerId)
            TraitKind.World -> item.sourceId?.substringBefore(SECTION_SEPARATOR) !in disputed
            else -> true
        }
    })
}

internal fun Casting.restrict(rules: Map<String, PlayVisibility>, clock: SliceClock): Casting {
    if (rules.isEmpty()) return this
    val audience = mutableMapOf<String, String>()
    val allowed = options.filter { item ->
        val source = item.sourceId.orEmpty()
        val parent = if (item.kind == TraitKind.World && SECTION_SEPARATOR in source)
            item.copy(sourceId = source.substringBefore(SECTION_SEPARATOR)).ruleKey else null
        val applicable = listOfNotNull(parent?.let(rules::get), rules[item.ruleKey])
        if (applicable.any { it.hidden || !clock.active(it.from, it.until) }) return@filter false
        val partners = applicable.mapNotNull { it.partnerId }.distinct()
        if (partners.size > 1) return@filter false
        partners.singleOrNull()?.let { id ->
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
    if (session.orderDigest != orderDigest || session.rootId != rootId || session.ocId != ocId || session.projectId != projectId || session.anchor != anchor ||
        session.era != era || session.persona.name != name || session.persona.age != age) return false
    if (who.mode == IdentityMode.Character) {
        if (who.contact == null || who.contact !in contacts) return false
    } else if (who.contact != null) return false
    return (session.persona.details + session.lookup).all { it in options && permits(it, who) }
}
