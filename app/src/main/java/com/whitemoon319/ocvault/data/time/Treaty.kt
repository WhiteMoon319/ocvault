package com.whitemoon319.ocvault.data.time

import com.whitemoon319.ocvault.data.db.ItemEntity
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.roleplay.KnowledgeNote
import com.whitemoon319.ocvault.data.roleplay.Perspective
import com.whitemoon319.ocvault.data.roleplay.digest
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal val trialJson = Json { encodeDefaults = true }

@Serializable
internal data class SourceRow(val id: String, val kind: String, val payload: String) {
    fun entity() = ItemEntity(Treaty.owner, id, kind, rev = 1, payload = payload, dirty = false)
}

/** A reproducible 2.9 project. No caller-supplied account, remote target or real vault is used. */
internal object Treaty {
    const val owner = "trial_local"
    const val project = "treaty_630"
    val main = HistoryRef.main(project)
    val day = Stamp(Timeline.DEFAULT_ERA_ID, 630, 8, 10)
    val cast = listOf("a", "b")
    val meeting = TimelineEvent("meet", day, "两国会盟", actorIds = cast,
        overrides = mapOf("a" to mapOf("role" to "盟使")), updatedAt = 1)
    val letter = TimelineEvent("letter", day, "收到密信", actorIds = listOf("a"), updatedAt = 2)
    val cuts = listOf("meet", "letter").flatMap { id -> listOf(true, false).map { TimeAnchor(main, day, it, id) } }
    val defaultCut = cuts[2]
    val reigns = listOf(
        CountryReigns(project, "zhao", periods = listOf(
            ReignPeriod("景和", Stamp(year = 618), "jinghe", Stamp(year = 630, month = 7, day = 1)),
            ReignPeriod("承明", Stamp(year = 630, month = 7, day = 1), "chengming"))),
        CountryReigns(project, "shuo", periods = listOf(ReignPeriod("永安", Stamp(year = 625), "yongan"))),
    )
    private inline fun <reified T> row(id: String, kind: Kind, value: T) =
        SourceRow(id, kind.wire, trialJson.encodeToString(value))

    val source = listOf(
        row(project, Kind.Project, Project(project, "八月会盟", createdAt = 1, updatedAt = 1)),
        row("timeline-$project", Kind.Timeline, Timeline(project, events = listOf(letter, meeting), updatedAt = 2,
            dayOrders = listOf(DayOrder(day, listOf(listOf("meet"), listOf("letter")))))),
        row("a", Kind.Oc, Oc("a", project, "甲", role = "书记", birth = day.copy(year = 610), createdAt = 1, updatedAt = 1)),
        row("b", Kind.Oc, Oc("b", project, "乙", role = "使节", createdAt = 1, updatedAt = 1)),
        row("bond", Kind.Relation, Relation("bond", project, "a", "b", type = "同盟", startEventId = "meet", updatedAt = 1)),
        row("chapter", Kind.Article, Article("chapter", project, "会盟记", linkedOcIds = cast, eventId = "meet", updatedAt = 1)),
        row("treaty_note", Kind.Knowledge, KnowledgeNote("treaty_note", project, "a",
            Perspective("密约", day, eventId = "letter", eventDigest = letter.digest()))),
        row("zhao", Kind.World, WorldEntry("zhao", project, title = "大昭", linkedOcIds = cast, updatedAt = 1)),
        row("shuo", Kind.World, WorldEntry("shuo", project, title = "北朔", linkedOcIds = cast, updatedAt = 1)),
    ) + reigns.map { row(it.id, Kind.CountryReigns, it) }

    val bases by lazy {
        val legacy = readMainline(owner, project, source.map { it.entity() }, emptySet()) as MainlineRead.Ready
        cuts.associateWith { checkNotNull(legacy.freeze(it, cast)) }
    }
    fun initial() = TrialBook(listOf(StoryTrack(main, "主线", bases.getValue(cuts.last()), emptyList())))
}
