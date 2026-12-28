package com.whitemoon319.ocvault.data.time

import com.whitemoon319.ocvault.data.model.newId
import kotlinx.serialization.Serializable

@Serializable
internal data class Outcome(val text: String, val death: Boolean, val allianceEnds: Boolean, val fall: Boolean)

@Serializable
internal data class EndingVersion(val id: String, val previous: String?, val value: Outcome)

/** Only the ending is editable in this trial. Each version references the previous one on this line. */
@Serializable
internal data class StoryTrack(
    val history: HistoryRef, val name: String, val base: ForkBase, val versions: List<EndingVersion>,
) {
    val id get() = history.trackId
    val head get() = versions.lastOrNull()
    val ending get() = head?.value
    val allied get() = "bond" in base.people.getValue("a").bonds && ending?.allianceEnds != true && alive
    val alive get() = ending?.death != true
    val countryExists get() = "zhao" in base.people.getValue("a").countries && ending?.fall != true
    val knowsLetter get() = base.people.getValue("a").knowledge.isNotEmpty()
    fun occurrences() = base.past.events.map { OccurrenceRef(history, it.id) } +
        listOfNotNull(head?.let { OccurrenceRef(history, "ending") })
}

internal class TrialConflict : Exception()
internal class TrialFull : Exception()

private val validId = Regex("[a-zA-Z0-9_-]{8,64}")
internal fun String.validStoryText() = isNotBlank() && '\u0000' !in this && toByteArray().decodeToString() == this

// Both display names must stay unambiguous after a locale change or a cross-device restore.
internal fun String.validBranchName() = this != "主线" && !equals("Main line", ignoreCase = true) &&
    length <= 32 && this == trim() && validStoryText() && none { it.isISOControl() }

@Serializable
internal data class TrialBook(val tracks: List<StoryTrack>) {
    val main get() = tracks.first()
    fun find(id: String) = tracks.singleOrNull { it.id == id }

    fun checked(): TrialBook {
        require(main.history == Treaty.main && main.name == "主线" && main.base.cut == Treaty.cuts.last())
        val ids = mutableSetOf<String>()
        val names = mutableSetOf<String>()
        for (track in tracks) {
            require(validId.matches(track.id) && ids.add(track.id))
            require(track.history == Treaty.main.copy(trackId = track.id))
            require((track.history == Treaty.main || track.name.validBranchName()) && names.add(track.name))
            require(Treaty.bases[track.base.cut] == track.base)
            var parent: String? = null
            for (version in track.versions) {
                require(validId.matches(version.id) && ids.add(version.id) && version.previous == parent)
                require(version.value.text.validStoryText() && version.value.text.length <= 12000)
                require(!version.value.allianceEnds || "bond" in track.base.people.getValue("a").bonds)
                parent = version.id
            }
        }
        return this
    }

    fun fork(name: String, cut: TimeAnchor, id: String = newId()): TrialBook {
        val base = requireNotNull(Treaty.bases[cut])
        val track = StoryTrack(Treaty.main.copy(trackId = id), name.trim(), base, emptyList())
        return TrialBook(tracks + track).checked()
    }

    fun write(expected: StoryTrack, value: Outcome): TrialBook {
        if (find(expected.id) != expected) throw TrialConflict()
        if (value == expected.ending) return this
        val next = EndingVersion(newId(), expected.head?.id, value)
        return TrialBook(tracks.map { if (it == expected) it.copy(versions = it.versions + next) else it }).checked()
    }

    /** Select a single branch from a validated backup. Keep unrelated revisions, including main.
     * Restoring a prior text on an existing line appends a new draft so its history is retained. */
    fun restoreBranch(copy: TrialBook, id: String): TrialBook {
        val restored = copy.checked().find(id) ?: throw TrialConflict()
        if (id == main.id) throw TrialConflict()
        val local = find(id)
        if (local == null) {
            if (tracks.any { it.name == restored.name }) throw TrialConflict()
            return TrialBook(tracks + restored).checked()
        }
        if (local.name != restored.name || local.base != restored.base) throw TrialConflict()
        // Keep the backup's IDs when it continues this exact draft chain. Recreating its
        // newest version would discard intermediate drafts and conflict on the next sync.
        val continuesLocal = restored.versions.take(local.versions.size) == local.versions
        val value = restored.ending
        if (!continuesLocal && value != null) return write(local, value)
        return TrialBook(tracks.map { if (it.id == id) restored else it }).checked()
    }

    /** Fast-forward per track. Identical names with different identities and divergent revisions
     * require a decision. Never synthesize an ending out of two independently written texts. */
    fun merge(other: TrialBook): TrialBook {
        checked()
        other.checked()
        val combined = tracks.associateByTo(linkedMapOf()) { it.id }
        for (remote in other.tracks) {
            val local = combined[remote.id]
            if (local != null) {
                val count = minOf(local.versions.size, remote.versions.size)
                if (local.copy(versions = local.versions.take(count)) != remote.copy(versions = remote.versions.take(count)))
                    throw TrialConflict()
                if (local.versions.size >= remote.versions.size) continue
            } else if (combined.values.any { it.name == remote.name }) throw TrialConflict()
            combined[remote.id] = remote
        }
        return TrialBook(listOf(main.let { combined.getValue(it.id) }) +
            combined.values.filterNot { it.history == Treaty.main }.sortedBy { it.id }).checked()
    }
}
