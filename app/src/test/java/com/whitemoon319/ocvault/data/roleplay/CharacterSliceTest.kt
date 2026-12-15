package com.whitemoon319.ocvault.data.roleplay

import com.whitemoon319.ocvault.data.db.ItemEntity
import com.whitemoon319.ocvault.data.model.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class CharacterSliceTest {
    private val at = Stamp(year = 20)
    private val old = Stamp(year = 19)
    private val future = Stamp(year = 21)
    private val a = Oc(id = "a", projectId = "p", name = "小林", birth = Stamp(year = 5),
        gallery = listOf("binary"), fields = listOf(OcField("1", "语气", "慢"), OcField("2", "语气", "柔")))
    private val events = listOf(
        TimelineEvent(id = "1", stamp = old, actorIds = listOf("a"), action = "出发", note = "秘密"),
        TimelineEvent(id = "2", stamp = at, overrides = mapOf("a" to mapOf("f:1" to "快"),
            "b" to mapOf("name" to "新名"), "w" to mapOf("title" to "新城"))),
        TimelineEvent(id = "3", stamp = at, overrides = mapOf("a" to mapOf("role" to "医师"))),
        TimelineEvent(id = "4", stamp = future, actorIds = listOf("a"), action = "未来"),
    )
    private inline fun <reified T> row(id: String, kind: Kind, value: T) =
        ItemEntity("local", id, kind.wire, payload = Json.encodeToString(value))
    private val timeline = Timeline("p", events = events)
    private val rows = listOf(
        row("p", Kind.Project, Project(id = "p")), row("a", Kind.Oc, a),
        row("b", Kind.Oc, Oc(id = "b", name = "旧名", projectId = "p")),
        row("timeline-p", Kind.Timeline, timeline),
        row("r", Kind.Relation, Relation("r", "p", "b", "a", fromView = "秘密", toView = "信任", since = at)),
        row("s", Kind.Relation, Relation("s", "p", "a", "b", until = at)),
        row("w", Kind.World, WorldEntry("w", "p", parentId = "parent", linkedOcIds = listOf("a"), founded = at)),
        row("parent", Kind.World, WorldEntry("parent", "p", title = "国家")),
        row("doc", Kind.Article, Article("doc", "p", title = "生平", linkedOcIds = listOf("a"), body = "秘密")),
        row("q", Kind.Answer, AnswerLog("q", "other", ocId = "a", answer = "秘密")),
    )
    private val archive = (readArchive("p", "a", rows, emptySet()) as ArchiveRead.Ready).archive
    private fun slice(before: Boolean) =
        (archive.resolve(SliceAnchor(at, before)) as SliceResult.Ready).value

    @Test fun chapterUsesLinkedEventTimeAndExplicitCastForCharacterSlice() {
        val chapter = Article("linked", "p", title = "未来章节", linkedOcIds = listOf("a"),
            workId = "work", eventId = "4", stamp = old)
        val other = chapter.copy(id = "other", title = "另一个角色", linkedOcIds = listOf("b"))
        val updated = (readArchive("p", "a", rows + listOf(row("linked", Kind.Article, chapter),
            row("other", Kind.Article, other)), emptySet()) as ArchiveRead.Ready).archive
        assertEquals(future, updated.articles.single { it.id == chapter.id }.stamp)
        assertFalse(updated.articles.any { it.id == other.id })
        assertFalse("未来章节" in (updated.resolve(SliceAnchor(at)) as SliceResult.Ready).value.articleTitles)
        assertTrue("未来章节" in (updated.resolve(SliceAnchor(future)) as SliceResult.Ready).value.articleTitles)
    }

    @Test fun castingIsAnExplicitSnapshotNotAnArchive() {
        val cast = slice(false).casting("p", "a", SliceAnchor(at), timeline.eras.first())
        assertEquals(cast, archive.casting(SliceAnchor(at)))
        assertNotEquals(cast, archive.copy(relations = emptyList()).casting(SliceAnchor(at)))
        assertNull(archive.casting(SliceAnchor(at.copy(eraId = "removed"))))
        assertNull(archive.casting(SliceAnchor(Stamp(year = 1))))
        val selected = cast.defaults.filterNot { cast.options[it].text == "柔" }
        val session = cast.freeze(selected, "初见")
        val text = RoleplayPrompt.system(session)
        listOf("快", "信任", "新名", "医师", "初见").forEach { assertTrue(it, it in text) }
        listOf("秘密", "柔", "生平", "新城", "出发", "binary").forEach { assertFalse(it, it in text) }
        assertEquals(session, Json.decodeFromString<RoleplaySession>(Json.encodeToString(session)))
        val prior = slice(true).casting("p", "a", SliceAnchor(at, true), timeline.eras.first())
        val early = RoleplayPrompt.system(prior.freeze(prior.defaults, ""))
        assertTrue("旧名" in early && "医师" !in early && "新名" !in early)
    }

    @Test fun identityUsesProjectedNameAndOnlySelectedOutgoingPerspective() {
        val peer = archive.cast.getValue("b").copy(birth = at, fields = listOf(OcField(value = "私密字段")))
        val archive = archive.copy(cast = archive.cast + listOf("b" to peer,
            "c" to peer.copy(id = "c", birth = null, death = at),
            "d" to peer.copy(id = "d", birth = null, name = "新名")))
        val before = archive.casting(SliceAnchor(at, true))!!
        assertEquals(setOf("c", "d"), before.contacts.map { it.id }.toSet())
        val cast = archive.casting(SliceAnchor(at))!!
        val contact = cast.contacts.single { it.id == "b" }
        assertEquals("新名", contact.name)
        assertEquals(setOf("b", "d"), cast.contacts.map { it.id }.toSet())
        val who = Identity(IdentityMode.Character, contact = contact)
        val session = cast.freeze(cast.defaults, "初雪", who, "轻声交谈")
        val prompt = RoleplayPrompt.system(session)
        assertTrue("信任" in prompt.substringAfter("对话者关系 [").substringBefore("]"))
        for (s in listOf("秘密", "私密字段", "peerId", "sourceId")) assertFalse(s in prompt)
        assertTrue("轻声交谈" in prompt && "intensity" in prompt)
        assertEquals(session, Json.decodeFromString<RoleplaySession>(Json.encodeToString(session)))
        val omitted = RoleplayPrompt.system(cast.freeze(emptyList(), "", who))
        assertTrue("对话者关系 []" in omitted)
        assertFalse("信任" in omitted.substringAfter("对话者关系 []"))
        val other = who.copy(contact = cast.contacts.single { it.id == "d" })
        assertTrue("对话者关系 []" in RoleplayPrompt.system(cast.freeze(cast.defaults, "", other)))
        assertTrue(runCatching { before.freeze(emptyList(), "", who) }.isFailure)
    }

    @Test fun dialogueOnlyUsesWholeCompletedTurnsOfThisSession() {
        val cast = slice(true).casting("p", "a", SliceAnchor(at, true), timeline.eras.first())
        val session = cast.freeze(emptyList(), "")
        val turn = RoleplayTurn("1", "p", session.id, 1, 1, "好", "好", TurnState.Complete)
        val later = turn.copy(id = "2", sequence = 2, createdAt = 0)
        val turns = listOf(later, turn, turn.copy(sessionId = "elsewhere"), turn.copy(projectId = "other"),
            turn.copy(state = TurnState.Failed), turn.copy(state = TurnState.Pending))
        assertEquals(listOf(turn, later), RoleplayPrompt.build(session, turns, "嗯").history)
        val long = later.copy(reply = "长".repeat(RoleplayPrompt.MAX_HISTORY))
        val recent = RoleplayPrompt.build(session, listOf(turn, long), "嗯").history
        assertEquals(turn, recent.first())
        assertEquals(long.input, recent.last().input)
        assertTrue("省略" in recent.last().reply)
    }

    @Test fun excludesWholeMomentAndReversesIntervalEdges() {
        val before = slice(true)
        assertEquals("主角", before.role)
        assertEquals("旧名", before.relations.single().name)
        assertEquals("国家", before.worlds.single().title)
        assertEquals(listOf("出发"), before.experiences.map { it.action })
        val event = before.casting("p", "a", SliceAnchor(at, true), timeline.eras.first())
            .options.single { it.kind == TraitKind.Event }
        assertEquals(EventTime("公元", 19), event.time)
        val after = slice(false)
        assertEquals("医师", after.role)
        assertEquals(15, after.age)
        assertEquals(listOf("快", "柔"), after.fields.map { it.value })
        assertEquals("新名", after.relations.single().name)
        assertEquals("信任", after.relations.single().view)
        assertEquals("新城", after.worlds.first().title)
        assertEquals(3, after.experiences.size)
        assertFalse("秘密" in after.toString() || "未来" in after.toString())
        assertTrue(after.articleTitles.isEmpty())
        assertTrue(archive.answers.isEmpty() && archive.subject.gallery.isEmpty())
    }

    @Test fun invalidSourcesNeverFallBackToBasicProfile() {
        assertEquals(ArchiveRead.Conflict, readArchive("p", "a", rows, setOf("timeline-p")))
        assertEquals(ArchiveRead.TimelineError, readArchive("p", "a", rows.map {
            if (it.kind == "timeline") it.copy(payload = "{") else it
        }, emptySet()))
        assertEquals(ArchiveRead.Unavailable, readArchive("p", "a", rows.map {
            if (it.id == "a") it.copy(deleted = true) else it
        }, emptySet()))
        assertTrue(archive.resolve(SliceAnchor(at.copy(eraId = "lost"))) is SliceResult.Blocked)
        assertTrue(archive.resolve(SliceAnchor(at.copy(year = Long.MAX_VALUE))) is SliceResult.Blocked)
    }

    @Test fun lifecycleAndCalendarBoundaries() {
        val second = Era("second", "新历", 20)
        val source = archive.copy(timeline = timeline.copy(eras = timeline.eras + second))
        val cast = source.casting(SliceAnchor(Stamp("second", 1), true))!!
        val session = cast.freeze(cast.options.indices.toList(), "")
        assertEquals(EventTime("公元", 19), session.persona.details.single { it.kind == TraitKind.Event }.time)
        val prompt = RoleplayPrompt.system(session)
        assertTrue("公元" in prompt && "新历" in prompt && "second" !in prompt)
        assertFalse(session.persona.details.any { it.text == "未来" })
        assertEquals(session, Json.decodeFromString<RoleplaySession>(Json.encodeToString(session)))
        val clock = SliceClock(timeline.eras + second, SliceAnchor(Stamp("second", 1)))
        assertTrue(clock.includes(at))
        assertFalse(clock.includes(future))
        assertFalse(clock.active(old, at.copy(eraId = "lost")))
        assertTrue(archive.resolve(SliceAnchor(a.birth!!, true)) is SliceResult.Blocked)
        val dead = archive.copy(subject = a.copy(death = at))
        assertTrue(dead.resolve(SliceAnchor(at)) is SliceResult.Blocked)
        assertTrue(dead.resolve(SliceAnchor(at, true)) is SliceResult.Ready)
    }

    @Test fun knowledgeRequiresAnExplicitViewAndDoesNotLeakAuthorData() {
        val fact = Perspective("我相信他", at, future, true, "1", events.first().digest())
        val note = KnowledgeNote("note", "p", "a", fact)
        val subject = archive.copy(knowledge = listOf(note, note.copy(ocId = "b"), note.copy(projectId = "x")))
        assertTrue(subject.knownAt(SliceAnchor(at, true)).isEmpty())
        assertEquals(listOf(KnownFact("我相信他", true, "note")), subject.knownAt(SliceAnchor(at)))
        assertEquals(1, subject.knownAt(SliceAnchor(future, true)).size)
        assertTrue(subject.knownAt(SliceAnchor(future)).isEmpty())
        assertFalse(fact.copy(from = Stamp(year = 18)).validFor(timeline))
        assertFalse(fact.copy(until = at).validFor(timeline))
        assertFalse(fact.copy(eventId = "deleted").validFor(timeline))
        val changed = timeline.copy(events = listOf(events.first().copy(note = "另一种真相")))
        assertTrue(subject.copy(timeline = changed).knownAt(SliceAnchor(at)).isEmpty())
        assertTrue(fact.validFor(timeline.copy(events = listOf(events.first().copy(updatedAt = 1)))))
    }

    @Test fun knowledgeModesSurviveLegacyBeliefAndReachTheRoleplayProjection() {
        val rumor = KnowledgeNote("rumor", "p", "a", Perspective("听说他还活着", at, mode = KnowledgeMode.Rumor))
        val secret = KnowledgeNote("secret", "p", "a", Perspective("我不会告诉他", at, mode = KnowledgeMode.Secret))
        val oldBelief = KnowledgeNote("old", "p", "a", Perspective("我猜是这样", at, belief = true))
        val source = archive.copy(knowledge = listOf(rumor, secret, oldBelief))
        val known = source.knownAt(SliceAnchor(at))
        assertEquals(listOf(KnowledgeMode.Rumor, KnowledgeMode.Secret, KnowledgeMode.Belief), known.map { it.mode })
        val cast = source.casting(SliceAnchor(at))!!
        val details = cast.options.filter { it.knowledgeMode != null }
        assertEquals(setOf(KnowledgeMode.Rumor, KnowledgeMode.Secret),
            details.mapNotNull { it.knowledgeMode }.toSet())
        val prompt = RoleplayPrompt.system(cast.freeze(cast.defaults, ""))
        assertTrue("Rumor" in prompt && "我猜是这样" in prompt && "我不会告诉他" !in prompt)
        val selected = cast.freeze(cast.options.indices.toList(), "")
        assertEquals(3, selected.template)
        assertTrue("Secret" in RoleplayPrompt.system(selected) && "我不会告诉他" in RoleplayPrompt.system(selected))
        assertEquals(selected, Json.decodeFromString<RoleplaySession>(Json.encodeToString(selected)))
        assertEquals(KnowledgeMode.Belief, Json.decodeFromString<Perspective>(
            """{"text":"旧判断","from":{"year":1},"belief":true}""").effectiveMode)
    }

    @Test fun lookupIsAFrozenTimeBoundProjectionWithNoReverseViewOrSecret() {
        val source = archive.copy(knowledge = listOf(
            KnowledgeNote("past", "p", "a", Perspective("旧时猜测", old, at, belief = true)),
            KnowledgeNote("rumor", "p", "a", Perspective("听说城门已开", at, mode = KnowledgeMode.Rumor)),
            KnowledgeNote("secret", "p", "a", Perspective("隐瞒的消息", old, mode = KnowledgeMode.Secret)),
            KnowledgeNote("later", "p", "a", Perspective("未来消息", future)),
            KnowledgeNote("other", "p", "b", Perspective("他人消息", old)),
        ))
        fun snapshot(before: Boolean): RoleplaySession {
            val cast = source.casting(SliceAnchor(at, before))!!
            val selected = cast.options.indices.filter { cast.options[it].sliceTool != null && cast.options[it].sourceId != "parent" }
            val partner = Identity(IdentityMode.Character, contact = cast.contacts.single())
            val frozen = cast.freeze(selected, "", partner, onDemand = selected)
            val secret = cast.options.indexOfFirst { it.knowledgeMode == KnowledgeMode.Secret }
            assertTrue(secret >= 0)
            assertTrue(runCatching { cast.freeze(listOf(secret), "", onDemand = listOf(secret)) }.isFailure)
            assertTrue(runCatching { cast.freeze(emptyList(), "", onDemand = selected) }.isFailure)
            assertFalse(frozen.compareWith(cast).changed)
            assertEquals(selected, cast.reselect(frozen, lookupOnly = true))
            assertEquals(4, frozen.template)
            assertTrue(frozen.persona.details.isEmpty())
            assertFalse(frozen.copy(template = 3).supported())
            return Json.decodeFromString<RoleplaySession>(Json.encodeToString(frozen))
        }
        val early = SliceSearch(snapshot(true))
        assertFalse(SliceTool.World in early.available)
        assertTrue("Belief" in early.find(SliceTool.Knowledge, "猜测").toString())
        assertTrue(early.find(SliceTool.Knowledge, "城门").isEmpty())
        assertTrue(early.find(SliceTool.Relations, "新名").isEmpty())
        val later = snapshot(false)
        val search = SliceSearch(later)
        assertTrue("Rumor" in search.find(SliceTool.Knowledge, "城门").toString())
        assertTrue(search.find(SliceTool.Knowledge, "消息").isEmpty())
        assertTrue(search.find(SliceTool.Knowledge, "猜测").isEmpty())
        assertTrue(search.find(SliceTool.World, "国家").isEmpty())
        assertTrue("新城" in search.find(SliceTool.World, "城").toString())
        val relation = search.find(SliceTool.Relations, "新名").toString()
        assertTrue("信任" in relation && "\"isPartner\":true" in relation)
        listOf("秘密", "peerId", "sourceId").forEach { assertFalse(it in relation) }
        val prompt = RoleplayPrompt.system(later)
        listOf("听说城门已开", "新城", "隐瞒的消息").forEach { assertFalse(it in prompt) }
        val changed = source.copy(knowledge = emptyList()).casting(SliceAnchor(at))!!
        assertTrue(later.compareWith(changed).changed)
        assertTrue(changed.reselect(later, true).none { changed.options[it].kind == TraitKind.Belief })
        assertTrue("听说城门已开" in search.find(SliceTool.Knowledge, "城门").toString())
    }

    @Test fun lookupPrioritizesBoundPartnerWithoutTreatingNamesakesAsThem() {
        val cast = archive.casting(SliceAnchor(at))!!
        val contact = cast.contacts.single()
        val sameName = (1..4).map {
            Detail(TraitKind.Relation, contact.name, "旁人$it", "other-$it", "peer-$it", 3)
        }
        val options = sameName + cast.options.single { it.kind == TraitKind.Relation }
        val indices = options.indices.toList()
        val selected = cast.copy(options = options).freeze(indices, "",
            Identity(IdentityMode.Character, contact = contact), onDemand = indices)
        assertEquals(listOf(options.last()), selected.lookup.filter(selected::isPartnerRelation))
        val mixed = cast.copy(options = options + options.last().copy(sourceId = "r2", text = "戒备"))
            .freeze(indices + options.size, "", selected.identity, onDemand = indices)
        val prompt = RoleplayPrompt.system(mixed)
        assertTrue("戒备" in prompt.substringAfter("对话者关系 [").substringBefore("]"))
        assertFalse("信任" in prompt.substringAfter("对话者关系 ["))
        assertTrue("旁人" !in prompt && "秘密" !in prompt)
        assertFalse(mixed.copy(identity = Identity(IdentityMode.Stranger)).isPartnerRelation(options.last()))
        val found = SliceSearch(selected).find(SliceTool.Relations, contact.name)
        assertEquals(3, found.size)
        assertTrue("信任" in found.first().toString())
        assertEquals(1, found.count { "\"isPartner\":true" in it.toString() })
        val stranger = SliceSearch(selected.copy(identity = Identity(IdentityMode.Stranger)))
        assertFalse("\"isPartner\":true" in stranger.find(SliceTool.Relations, contact.name).toString())
    }

    @Test fun worldSearchHonorsSameInstantOverridesAndEndsWithoutSplittingEmoji() {
        val body = "早年记录" + "🌙".repeat(401) + "渡船" + "🌙".repeat(401) + "结尾"
        val world = archive.worlds.single { it.id == "w" }.copy(founded = old, ended = future, content = "尚无渡船")
        val change = TimelineEvent(id = "w-change", stamp = at, overrides = mapOf("w" to mapOf("content" to body)))
        val source = archive.copy(worlds = listOf(world), timeline = timeline.copy(events = events + change))
        fun lookup(anchor: SliceAnchor): RoleplaySession {
            val cast = source.casting(anchor)!!
            val indices = cast.options.indices.filter { cast.options[it].kind == TraitKind.World }
            return cast.freeze(indices, "", onDemand = indices)
        }
        val early = SliceSearch(lookup(SliceAnchor(at, true))).find(SliceTool.World, "渡船").toString()
        assertTrue("尚无渡船" in early && "🌙" !in early)
        val opened = lookup(SliceAnchor(at))
        val hits = SliceSearch(opened).find(SliceTool.World, "渡船").toString()
        assertTrue("渡船" in hits && "尚无" !in hits && "早年" !in hits && "结尾" !in hits)
        assertEquals(hits, hits.toByteArray().decodeToString())
        assertTrue(hits.length < 500)
        assertTrue(lookup(SliceAnchor(future, true)).lookup.isNotEmpty())
        assertTrue(lookup(SliceAnchor(future)).lookup.isEmpty())
        val large = opened.copy(lookup = listOf(opened.lookup.single().copy(text = "长".repeat(MAX_LOOKUP))))
        assertFalse(large.supported())
        assertTrue(runCatching { RoleplayPrompt.build(large, emptyList(), "问") }.isFailure)
    }

    @Test fun visibilityPrecedesSelectionAndRetrievalWithoutChangingAuthorViews() {
        val raw = archive.authorCasting(SliceAnchor(at))!!
        val rules = mapOf(
            "Field:1" to PlayVisibility(from = at, until = future),
            "Field:2" to PlayVisibility(hidden = true),
            "role" to PlayVisibility(from = at.copy(eraId = "lost")),
            "World:w" to PlayVisibility(partnerId = "b"),
            "Relation:r" to PlayVisibility(partnerId = "missing"),
        )
        val oc = a.copy(playVisibility = rules)
        // Match VaultRepo so time-based defaults are always included in the round trip.
        val codec = Json { encodeDefaults = true }
        assertEquals(oc, codec.decodeFromString<Oc>(codec.encodeToString(oc)))
        val source = archive.copy(subject = oc, cast = archive.cast + ("a" to oc))
        assertEquals(raw, source.authorCasting(SliceAnchor(at)))
        fun atTime(s: Stamp, before: Boolean) = source.casting(SliceAnchor(s, before))!!
        assertTrue(atTime(at, true).options.none { it.kind == TraitKind.Field })
        assertEquals("快", atTime(future, true).options.single { it.kind == TraitKind.Field }.text)
        assertTrue(atTime(future, false).options.none { it.kind == TraitKind.Field })
        val cast = atTime(at, false)
        assertTrue(cast.options.none { it.kind == TraitKind.Role || it.kind == TraitKind.Relation })
        val world = cast.options.indexOfFirst { it.sourceId == "w" }
        assertTrue(world >= 0)
        val partner = Identity(IdentityMode.Character, contact = cast.contacts.single())
        val shown = cast.freeze(listOf(world), "", partner, onDemand = listOf(world))
        assertTrue(cast.accepts(shown))
        assertFalse(cast.accepts(shown.copy(identity = Identity())))
        assertTrue(runCatching { cast.freeze(listOf(world), "", Identity(IdentityMode.Stranger)) }.isFailure)
        assertTrue(runCatching { cast.freeze(listOf(world), "", onDemand = listOf(world)) }.isFailure)
        val previous = raw.freeze(raw.options.indices.toList(), "")
        assertTrue(previous.compareWith(cast).changed)
        assertFalse(world in cast.reselect(previous))
        assertFalse(cast.accepts(previous))
        assertFalse("柔" in RoleplayPrompt.system(cast.freeze(cast.defaults, "")))
    }

    @Test fun recheckDoesNotSilentlyIncludeEditedExcludedOrNewDetails() {
        val cast = archive.casting(SliceAnchor(at))!!
        val selected = cast.defaults.filter { cast.options[it].text != "柔" }
        val session = cast.freeze(selected, "初雪", Identity(IdentityMode.Character, contact = cast.contacts.first()))
        val original = RoleplayPrompt.system(session)
        assertFalse(session.compareWith(cast).changed)
        val field = cast.options.first { it.text == "快" }
        val next = cast.copy(options = cast.options.map {
            if (it == field) it.copy(text = "新内容") else it
        } + Detail(TraitKind.Field, "语气", "新字段", "3"))
        assertEquals("新内容", session.compareWith(next).changes.single().current?.text)
        val fresh = next.freeze(next.reselect(session), "")
        assertTrue(fresh.persona.details.any { it.kind == TraitKind.Relation })
        assertTrue(fresh.persona.details.none { it.kind == TraitKind.Field })
        assertEquals(original, RoleplayPrompt.system(session))
        assertTrue(session.compareWith(cast.copy(contacts = emptyList())).peerChanged)
        assertTrue(session.compareWith(cast.copy(options = cast.options + field)).sourcesChanged)
        assertNull(session.compareWith(cast.copy(era = cast.era.copy(startAbsolute = 2))).current)
        val legacy = session.copy(template = 1, sourceDigest = null, identity = Identity(),
            persona = session.persona.copy(details = listOf(field.copy(sourceId = null))))
        assertFalse(legacy.compareWith(cast).changed)
        assertNull(legacy.compareWith(next).changes.single().current)
        assertTrue(next.reselect(legacy).isEmpty())
    }

    @Test fun authorReviewSeesAllStagesAndRelatedTextOnly() {
        val answer = AnswerLog("answer", "p", ocId = "a", questionText = "问题", answer = "回答")
        val full = (readArchive("p", "a", rows + listOf(
            row("answer", Kind.Answer, answer),
            row("foreign", Kind.Article, Article("foreign", "other", linkedOcIds = listOf("a"), body = "越界")),
            row("extra", Kind.Article, Article("extra", "p", linkedOcIds = listOf("b"), body = "无关")),
            row("note", Kind.Knowledge, KnowledgeNote("note", "p", "a", Perspective("主观内容", old))),
        ), emptySet()) as ArchiveRead.Ready).archive
        val req = full.lintPlan().requests.single()
        val text = req.entry.values.single()
        assertEquals("archive", req.mode)
        listOf("未来", "秘密", "信任", "新城", "生平", "主观内容", "回答", "#1 语气", "#2 语气")
            .forEach { assertTrue(it, it in text) }
        listOf("越界", "无关", "binary").forEach { assertFalse(it in text) }
    }

    @Test fun longArticlesSplitWithoutDroppingTextOrBreakingEmoji() {
        val value = "🌳".repeat(22000) + "终章"
        val plan = archive.copy(articles = listOf(archive.articles.single().copy(body = value))).lintPlan()
        assertTrue(plan.requests.size > 2)
        val texts = plan.requests.map { it.entry.values.single() }
        assertTrue(texts.all { it.length <= 12000 && it == it.toByteArray().decodeToString() })
        assertEquals(22000, texts.sumOf { text -> text.count { it.isHighSurrogate() } })
        assertTrue("终章" in texts.last())
        assertTrue(plan.requests.drop(1).all { it.digest.values.single().contains("小林") })
    }

    @Test fun changedSourceNeedsExplicitReselection() {
        val original = events.first()
        val reviewed = Perspective("亲眼所见", at, eventId = original.id, eventDigest = original.digest())
        val changed = original.copy(action = "另一件事")
        val updated = timeline.copy(events = listOf(changed))
        assertFalse(reviewed.copy(text = "只改正文").validFor(updated))
        assertTrue(reviewed.copy(eventDigest = changed.digest()).validFor(updated))
    }

    @Test fun birthdayOnlyCountsWhenSliceIncludesTheDay() {
        val born = a.copy(birth = Stamp(year = 5, month = 6, day = 1))
        val source = archive.copy(subject = born, cast = archive.cast + ("a" to born))
        fun age(day: Int, before: Boolean) =
            (source.resolve(SliceAnchor(at.copy(month = 6, day = day), before)) as SliceResult.Ready).value.age
        assertEquals(14, age(1, true))
        assertEquals(15, age(1, false))
        assertEquals(15, age(2, true))
        assertEquals(15, slice(true).age)
    }

    @Test fun otherProjectsCannotMarkTheArchiveIncomplete() {
        fun incomplete(input: List<ItemEntity>, conflict: String) =
            (readArchive("p", "a", input, setOf(conflict)) as ArchiveRead.Ready).archive.incomplete
        assertFalse(incomplete(rows, "q"))
        assertTrue(incomplete(rows, "r"))
        fun broken(project: String) = rows.dropLast(1) +
            rows.last().copy(payload = """{"projectId":"$project","answer":[]}""")
        assertFalse(incomplete(broken("other"), ""))
        assertTrue(incomplete(broken("p"), ""))
    }

    @Test fun legacyGlobalAnswersDoNotAffectProjectArchives() {
        val legacy = row("legacy", Kind.Answer, AnswerLog(id = "legacy", ocId = "a", answer = "old"))
        val ready = readArchive("p", "a", rows + legacy, setOf("legacy")) as ArchiveRead.Ready
        assertTrue(ready.archive.answers.isEmpty())
        assertFalse(ready.archive.incomplete)
    }

    @Test fun boundDetailsNeedFreshOptInEvenWhenRecastingAsTheSamePartner() {
        val original = archive.authorCasting(SliceAnchor(at))!!
        val partner = Identity(IdentityMode.Character, contact = original.contacts.single())
        val index = original.options.indexOfFirst { it.sourceId == "w" }
        val restricted = original.copy(audiences = mapOf(original.options[index].ruleKey to partner.contact!!.id))
        for (deferred in listOf(emptyList(), listOf(index))) {
            val session = original.freeze(listOf(index), "", partner, onDemand = deferred)
            assertTrue(session.compareWith(restricted).changed)
            assertTrue(restricted.reselect(session).isEmpty())
            assertTrue(restricted.reselect(session, true).isEmpty())
            assertTrue(restricted.reselect(restricted.freeze(listOf(index), "", partner)).isEmpty())
        }
    }

    @Test fun legacyKnowledgeNoticesWhenTheSameTextBecomesSecretOrRumor() {
        val old = Detail(TraitKind.Fact, "same", "unchanged")
        val cast = archive.casting(SliceAnchor(at))!!.copy(options = listOf(old))
        val legacy = cast.freeze(listOf(0), "").copy(template = 1, sourceDigest = null)
        for (mode in listOf(KnowledgeMode.Secret, KnowledgeMode.Rumor)) {
            val now = cast.copy(options = listOf(old.copy(sourceId = "new", knowledgeMode = mode)))
            assertTrue(legacy.compareWith(now).changed)
            assertTrue(now.reselect(legacy).isEmpty())
        }
    }

    @Test fun lostChapterEventDoesNotBecomeAnUndatedBaselineArticle() {
        val chapter = Article("lost", "p", title = "missing", linkedOcIds = listOf("a"),
            eventId = "removed", stamp = future)
        val source = (readArchive("p", "a", rows + row("lost", Kind.Article, chapter),
            emptySet()) as ArchiveRead.Ready).archive
        assertTrue(source.incomplete)
        val titles = (source.resolve(null) as SliceResult.Ready).value.articleTitles
        assertTrue("生平" in titles)
        assertFalse("missing" in titles)
    }
}
