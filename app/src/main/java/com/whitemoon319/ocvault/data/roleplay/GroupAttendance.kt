package com.whitemoon319.ocvault.data.roleplay

internal data class Attendance(
    val present: Set<String>, val excluded: Set<String>, val disputed: Set<String>,
)

internal fun replayAttendance(room: GroupRoom, lines: List<GroupLine>): Attendance {
    val present = room.initial.toMutableSet()
    val excluded = mutableSetOf<String>()
    val disputed = mutableSetOf<String>()
    val prior = mutableMapOf<String, GroupLine>()
    for (batch in lines.groupBy { it.sequence }.values) {
        if (batch.size > 1) batch.mapTo(disputed) { it.id }
        val moved = batch.filterNot { it.spoken }
        for (line in batch) {
            val id = line.speaker
            val valid = when (line.action) {
                GroupAction.Enter -> id != null && id !in present && line.audience == present + id
                GroupAction.Leave -> id in present && present.size > 1 && line.audience == present
                else -> moved.isEmpty() && line.audience == present
            }
            val ref = line.replyTo
            val parent = prior[ref]
            val invalidQuote = ref != null && (ref in excluded || parent?.complete != true ||
                (line.action == GroupAction.Speech && id !in parent.audience))
            if (!valid || invalidQuote) {
                disputed += line.id
                excluded += line.id
            }
        }
        // Never infer continued presence from a malformed departure. An exit wins over
        // a simultaneous entry until the author explicitly brings that member back.
        for (change in moved) if (change.action == GroupAction.Enter && change.id !in excluded) {
            change.speaker?.let(present::add)
        }
        for (change in moved) if (change.action == GroupAction.Leave) change.speaker?.let(present::remove)
        batch.associateByTo(prior) { it.id }
    }
    return Attendance(present, excluded, disputed)
}

/** Old clients may already have synced a pending line. Keep the remote terminal record
 * and preserve the late complete answer separately under its original hearing scope. */
internal fun GroupLine.recoveryCopy(remote: GroupLine): GroupLine? {
    if (!complete || action != GroupAction.Speech || remote.state == TurnState.Pending ||
        (state == remote.state && text == remote.text) || recoveredFrom != null ||
        copy(text = remote.text, state = remote.state, favorite = remote.favorite) != remote) return null
    return copy(id = java.util.UUID.nameUUIDFromBytes("group-recovery/$id/$text".toByteArray()).toString(),
        recoveredFrom = id)
}
