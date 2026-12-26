package com.whitemoon319.ocvault.data.model

import com.whitemoon319.ocvault.data.roleplay.*
import com.whitemoon319.ocvault.data.sync.*
import com.whitemoon319.ocvault.data.net.SyncStatResponse
import com.whitemoon319.ocvault.data.repo.EraMigration
import com.whitemoon319.ocvault.data.db.ItemEntity
import org.junit.Assert.*
import org.junit.Test
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString

class WorldHubTest {
    private val day1 = Stamp(year = 105, month = 1, day = 1)
    private val day5 = day1.copy(day = 5)
    private val actor = Oc("person_a","p",name="甲")
    private val root = WorldEntry("root","p", title="甲界", content="世界概述")
    private val peer = root.copy(id="mirror", title="镜界", content="镜线机密", linkedOcIds=listOf(actor.id))
    private val city = root.copy(id="city",parentId=root.id,title="国都",content="旧都",linkedOcIds=listOf(actor.id))
    private val event = TimelineEvent("change",day1,"迁都",overrides=mapOf(city.id to mapOf("content" to "新都")))
    private val future = TimelineEvent("future",day5,"未来",actorIds=listOf(actor.id),causeIds=listOf(event.id))
    private val axis = Timeline("p",events=listOf(future,event))
    private val article = Article("doc","p","来源","史书",linkedWorldIds=listOf(city.id),eventId=event.id)
    private val link = WorldNote("edge","p","root","city",NoteKind.Link,"治所",target=TargetKind.World,
        targetId=root.id,eventId=event.id,until=day5,confirmed=true)
    private val rule = WorldNote("rule","p","root","city",NoteKind.Rule,"通行","宵禁",confirmed=true)
    private val list = listOf(root,peer,city)
    private fun index(notes:List<WorldNote> = listOf(link,rule), tl:Timeline=axis) =
        WorldIndex(root,list,listOf(actor),listOf(article),tl,notes)
    private fun archive() = CharacterArchive(Project("p"),actor,mapOf(actor.id to actor),axis,emptyList(),
        list,emptyList(),emptyList(),emptyList(),false,worldNotes=listOf(rule,link))

    @Test fun moveChecksDescendantReferencesAndPreservesSameRootReordering() {
        val child = city.copy(id="child",parentId=city.id)
        val tree = WorldTree(list + child)
        assertFalse(tree.leavesRoot(child.id,root.id))
        assertTrue(tree.leavesRoot(city.id,null))
        assertTrue(tree.leavesRoot(city.id,peer.id))
        val incoming = link.copy(ownerId=root.id,targetId=child.id)
        assertTrue(tree.hasLinkedMaterial(city.id,listOf(incoming),emptyList()))
        val file = WorldFile(projectId="p",rootId=root.id,ownerId=child.id,name="m",size=1,digest="x",pdf=false)
        assertTrue(tree.hasLinkedMaterial(city.id,emptyList(),listOf(file)))
        assertFalse(tree.hasLinkedMaterial(peer.id,listOf(incoming),listOf(file)))
    }

    @Test fun rootAndProjectAreNotInterchangeable() {
        val i = WorldIndex(root,list + city.copy(id="other",projectId="q"),listOf(actor),listOf(article),
            axis,listOf(link,rule.copy(projectId="q"),link.copy(rootId="mirror")))
        assertEquals(setOf(root.id,city.id),i.ids)
        assertEquals(listOf(link),i.valid)
        assertEquals(WorldIssue.Missing,i.issue(link.copy(targetId=peer.id)))
        assertEquals(WorldIssue.Missing,i.issue(link.copy(ownerId=peer.id)))
        assertEquals(WorldIssue.Missing,i.issue(link.copy(targetId="gone")))
    }

    @Test fun eventAndIntervalReprojectWhenEventMoves() {
        val i = index()
        assertFalse(link in WorldSnapshot(i,SliceAnchor(day1,true)).notes)
        assertTrue(link in WorldSnapshot(i,SliceAnchor(day1)).notes)
        assertTrue(link in WorldSnapshot(i,SliceAnchor(day5,true)).notes)
        assertFalse(link in WorldSnapshot(i,SliceAnchor(day5)).notes)
        val later = index(tl=axis.copy(events=listOf(event.copy(stamp=day1.copy(day=3)))))
        assertFalse(link in WorldSnapshot(later,SliceAnchor(day1)).notes)
        assertEquals(WorldIssue.Missing,index(tl=axis.copy(events=emptyList())).issue(link))
        assertEquals(WorldIssue.Interval,i.issue(link.copy(until=day1)))
    }

    @Test fun sourceChangeQuarantinesConfirmedData() {
        val sourced = rule.copy(sourceId=article.id,sourceHash=article.evidenceHash())
        val i=index(listOf(sourced))
        assertEquals(listOf(sourced),i.valid)
        assertTrue(WorldSnapshot(i,SliceAnchor(day1,true)).notes.isEmpty())
        assertEquals(listOf(sourced),WorldSnapshot(i,SliceAnchor(day1)).notes)
        assertEquals(WorldIssue.Source,i.issue(sourced.copy(sourceHash=article.copy(body="修订").evidenceHash())))
        assertEquals(WorldIssue.Source,i.issue(sourced.copy(sourceId="missing")))
    }

    @Test fun historyAndReverseReferencesStayBoundToIds() {
        val i=index(listOf(link,rule,link.copy(id="bound",eventId=null,until=null,target=TargetKind.Event,targetId=future.id)))
        assertEquals(listOf(link),i.references[event.id])
        assertEquals(listOf(link),i.references[root.id])
        val early=WorldSnapshot(i,SliceAnchor(day1,true))
        val late=WorldSnapshot(i,SliceAnchor(day5))
        assertTrue(early.history.isEmpty())
        assertEquals(listOf(future.id),late.effects[event.id])
        assertTrue(early.changes(late).any { "旧都 → 新都" in it.second })
        assertTrue("新都" in late.guide())
        assertFalse("镜线机密" in late.guide())
    }

    @Test fun diagnosesOverlapsButNotTouchingIntervals() {
        val next=rule.copy(id="other",text="解禁",since=day5)
        assertTrue(index(listOf(rule,next)).diagnostics().contains(WorldIssue.Overlap to next.id))
        assertFalse(index(listOf(rule.copy(until=day5),next)).diagnostics().any { it.first==WorldIssue.Overlap })
        val double = event.copy(id="e2",overrides=mapOf(city.id to mapOf("content" to "另一个值")))
        assertTrue(index(tl=axis.copy(events=listOf(event,double))).diagnostics().contains(WorldIssue.Collision to city.id))
    }

    @Test fun noUnconfirmedOrOtherWorldMaterialInPreview() {
        val secret=rule.copy(id="pending",text="未审核",confirmed=false)
        val s=WorldSnapshot(index(listOf(secret,rule,link)),SliceAnchor(day1))
        val packet=WorldContextBuilder.author(s,city.id,WorldTask.Organize,"",article.id)
        val raw=packet.request().input
        assertTrue("宵禁" in raw && "史书" in raw && "新都" in raw)
        assertFalse("未来" in raw || "未审核" in raw || "镜线机密" in raw)
        val small=WorldContextBuilder.author(s,city.id,WorldTask.Organize,"",budget=40)
        assertTrue(small.skipped>0)
        assertTrue(small.excerpts.sumOf { it.title.length+it.text.length }<=40)
    }

    @Test fun authorBudgetCountsEscapedJsonAndKeepsEvidenceNumbers() {
        val s=WorldSnapshot(index(listOf(rule.copy(text="😀\n".repeat(1000)))),null)
        val p=WorldContextBuilder.author(s,city.id,WorldTask.Retrieve,"国都")
        assertNull(p.limitedTo(1))
        val clipped=p.limitedTo(p.inputBytes()-300)!!
        assertTrue(clipped.inputBytes()<=p.inputBytes()-300)
        assertEquals(p.excerpts.first(),clipped.excerpts.first())
        assertTrue(clipped.excerpts.none { it.text.last().isHighSurrogate() })
    }

    @Test fun approvalUsesAuthorIdsSourcesAndDatesAndRejectsBrokenBatches() {
        val data=index()
        val p=WorldContextBuilder.author(WorldSnapshot(data,null),city.id,WorldTask.Extract,"",article.id)
        assertNull(p.citedBy(WorldSuggestion("无关","证言",listOf(1))))
        fun draft(kind:ApprovalKind,title:String)=WorldDraft(WorldSuggestion(title,"证言",listOf(1,requireNotNull(p.articleNumber))),city.id,kind)
        val country=draft(ApprovalKind.Entry,"大昭").copy(category="国家")
        val oc=draft(ApprovalKind.Person,"小明")
        val moved=draft(ApprovalKind.Event,"迁居").copy(stamp=day5)
        val edge=draft(ApprovalKind.Link,"居民").copy(owner=country.id,target=TargetKind.Oc,targetId=oc.id)
        val group=listOf(country,oc,moved,edge)
        val batch=p.approve(data,group)
        assertEquals(7,batch.ids.size)
        assertEquals(day5,batch.events.single().stamp)
        assertEquals(country.id,batch.records.last().ownerId)
        assertTrue(batch.records.all { it.confirmed && it.sourceHash==article.evidenceHash() && it.evidence.first().contains("国都") })
        for (bad in listOf(group-oc,group-country,group+oc,listOf(moved.copy(stamp=null)),listOf(country.copy(category="")),
            listOf(edge.copy(owner=city.id,target=TargetKind.World,targetId=peer.id)),emptyList())) {
            assertTrue(runCatching { p.approve(data,bad) }.isFailure)
        }
    }

    @Test fun reviewReprojectsAgainstCurrentMembershipAndIdentityBeforeSaving() {
        val person = link.copy(target=TargetKind.Oc, targetId=actor.id)
        val old = index(listOf(person,rule))
        val packet = WorldContextBuilder.author(WorldSnapshot(old,SliceAnchor(day1)), city.id,
            WorldTask.Extract,"材料",article.id).limitedTo(4096)!!
        assertTrue(packet.matches(index(listOf(rule,person))))
        val local = rule.copy(id="a-local",ownerId=root.id,kind=NoteKind.Identity,
            label="改名",text="新身份",target=TargetKind.Oc,targetId=actor.id)
        assertFalse(packet.matches(index(listOf(rule,person,local))))
        val other = link.copy(id="b",rootId=peer.id,ownerId=peer.id,target=TargetKind.Event,
            targetId=event.id,eventId=null,until=null)
        assertFalse(packet.matches(index(listOf(rule,person,other))))
    }

    @Test fun reviewRequiresRealDistinctEvidenceAndWellFormedOutput() {
        val p=WorldContextBuilder.author(WorldSnapshot(index(),null),city.id,WorldTask.Check,"")
        fun parse(ids:String)=p.parse("""{"items":[{"label":"a","text":"b","evidence":[$ids]}]}""")
        assertEquals(1,parse("1,2").size)
        for (ids in listOf("1", "1,1", "1,99", "-1,2")) assertTrue(runCatching { parse(ids) }.isFailure)
        assertTrue(runCatching { p.parse("""{"items":[""") }.isFailure)
        assertTrue(runCatching { p.parse("{}") }.isFailure)
    }

    @Test fun strictCastingDoesNotGrantMirrorOrFutureAndHonorsParentVisibility() {
        val at=SliceAnchor(day1)
        val allowed=archive().casting(at,root.id)!!
        assertTrue(allowed.defaults.isEmpty())
        assertFalse(allowed.options.any { "镜线" in it.text || "未来" in it.label })
        val pick=allowed.options.indexOfFirst { it.text=="宵禁" }
        assertTrue(pick>=0)
        val chat=allowed.freeze(listOf(pick),"")
        assertTrue(allowed.accepts(chat))
        val hidden=archive().copy(subject=actor.copy(playVisibility=mapOf("World:city" to PlayVisibility(hidden=true))))
        assertFalse(hidden.casting(at,root.id)!!.accepts(chat))
        assertFalse(archive().casting(at,peer.id)!!.accepts(chat))
        assertNull(archive().casting(at,"gone"))
    }

    @Test fun knowledgeIsAcquiredOnlyOnReceiptAndInvalidatedAfterSourceEdit() {
        val n=KnowledgeNote("n","p",actor.id,Perspective("获知迁都",day5,eventId=event.id,eventDigest=event.digest()))
        val a=archive().copy(knowledge=listOf(n))
        assertFalse(a.casting(SliceAnchor(day5,true),root.id)!!.options.any { it.label=="获知迁都" })
        assertTrue(a.casting(SliceAnchor(day5),root.id)!!.options.any { it.label=="获知迁都" })
        val revised=a.copy(timeline=axis.copy(events=listOf(event.copy(title="变更"))))
        assertFalse(revised.casting(SliceAnchor(day5),root.id)!!.options.any { it.label=="获知迁都" })
    }

    @Test fun sharedActorDoesNotInheritUnassignedChangesOrKnowledge() {
        val secret = event.copy(id="private",overrides=mapOf(actor.id to mapOf("role" to "镜线身份")))
        val a=archive().copy(timeline=axis.copy(events=listOf(event,secret)),
            knowledge=listOf(KnowledgeNote("x","p",actor.id,Perspective("无来源",day1))))
        val cast=a.casting(SliceAnchor(day1),root.id)!!
        assertFalse(cast.options.any { "镜线身份" in it.label || "无来源" in it.label })
        val session=cast.freeze(emptyList(),"")
        assertTrue(session.supported())
        assertEquals(5,session.template)
        assertFalse(session.copy(rootId=null).supported())
        assertFalse(session.copy(template=3).supported())
    }

    @Test fun localIdentityIsTimeBoundAndAmbiguityBlocksCasting() {
        val local = rule.copy(kind=NoteKind.Identity,target=TargetKind.Oc,targetId=actor.id,
            label="小甲",text="国师",since=day1,until=day5)
        val a = archive().copy(worldNotes=listOf(local))
        val active = a.casting(SliceAnchor(day1),root.id)!!
        assertEquals("小甲", active.name)
        assertTrue(active.options.any { it.kind==TraitKind.Role && it.label=="国师" })
        val ended = a.casting(SliceAnchor(day5),root.id)!!
        assertEquals(actor.name, ended.name)
        assertFalse(ended.options.any { it.kind==TraitKind.Role })
        assertFalse(ended.accepts(active.freeze(emptyList(),"")))
        val duplicate = a.copy(worldNotes=listOf(local,local.copy(id="conflicting",label="军师")))
        assertNull(duplicate.casting(SliceAnchor(day1),root.id))
        assertTrue(index(duplicate.worldNotes).diagnostics().any { it.first==WorldIssue.Overlap })
    }

    @Test fun foreignAndUnassignedHistoryCannotLeakThroughAnActorOrCitation() {
        val foreign = event.copy(id="private",actorIds=listOf(actor.id),overrides=mapOf(peer.id to mapOf("content" to "秘密")))
        val t=axis.copy(events=axis.events+foreign)
        val shot=WorldSnapshot(index(tl=t), SliceAnchor(day5))
        assertEquals(listOf(event.id), shot.history.map { it.id })
        val delayed=link.copy(target=TargetKind.Event,targetId=future.id,eventId=null,until=null,since=day5.copy(day=6))
        assertFalse(future.id in WorldSnapshot(index(listOf(delayed)),SliceAnchor(day5)).explicit)
        val cite=rule.copy(eventId=future.id)
        assertFalse(future.id in WorldSnapshot(index(listOf(cite)),SliceAnchor(day5)).explicit)
    }

    @Test fun independentMomentDoesNotAttachToAnotherWorldAtSameDate() {
        val old=event.copy(overrides=mapOf(peer.id to mapOf("content" to "镜线")))
        val t=axis.copy(events=listOf(old))
        val changed=TimelineMath.replaceMoment(t,city.id,TimelineEvent(stamp = day1),mapOf("content" to "京师"))
        assertEquals(old, changed.events.first())
        assertEquals(2, changed.events.size)
        val shot=WorldSnapshot(index(emptyList(), changed),SliceAnchor(day1))
        assertEquals("京师",shot.entries[city.id]?.content)
        assertFalse(old.id in shot.explicit)
        assertFalse(old.id in shot.eventNames)
        assertEquals(WorldIssue.Missing,shot.index.issue(link.copy(eventId=old.id)))
    }

    @Test fun brokenCausalOrderAndMissingSectionAreReported() {
        val bad=event.copy(causeIds=listOf(future.id), overrides=mapOf(city.id to mapOf("section:gone" to "曾经")))
        val issues=index(tl=axis.copy(events=listOf(bad,future))).diagnostics()
        assertTrue(WorldIssue.Causality to bad.id in issues)
        assertTrue(WorldIssue.Section to bad.id in issues)
    }

    @Test fun brokenArticleEventDoesNotBindBySameDate() {
        val invalid=article.copy(eventId="gone",stamp=day1)
        val data=WorldIndex(root,list,listOf(actor),listOf(invalid),axis,emptyList())
        assertEquals(listOf(invalid),WorldSnapshot(data,null).docs)
        assertTrue(WorldSnapshot(data,SliceAnchor(day5)).docs.isEmpty())
    }

    @Test fun worldIndexScaleAndScope() {
        val roots=(1..3).map { root.copy(id="w$it") }
        val entries=roots+(0 until 5000).map { city.copy(id="place$it",parentId=roots[it%3].id) }
        val people=(0 until 1000).map { actor.copy(id="oc$it") }
        val edges=(0 until 10000).map {
            val n=it%5000
            link.copy(id="l$it",rootId=roots[n%3].id,ownerId="place$n",target=TargetKind.Oc,
                targetId="oc${it%1000}",eventId=null,until=null)
        }
        val docs=(0 until 500).map { article.copy(id="a$it",eventId="e$it",body="文".repeat(10000),linkedWorldIds=listOf("place$it")) }
        val timeline=axis.copy(events=(0 until 3000).map { event.copy(id="e$it",overrides=mapOf("place$it" to mapOf("content" to "x"))) })
        val data=WorldIndex(roots.first(),entries,people,docs,timeline,edges)
        val shot=WorldSnapshot(data,SliceAnchor(day5))
        assertEquals(1668,shot.entries.size)
        assertEquals(3334,shot.notes.size)
        assertEquals(167,shot.docs.size)
        assertEquals(1000,shot.history.size)
        assertEquals(2,shot.adjacent["place0"]?.size)
        assertFalse("place1" in shot.entries)
        val graph = shot.graph("oc0", null)
        assertTrue(graph.depth.size <= 40)
        assertTrue(graph.links.all { it.ownerId in shot.entries })
    }

    @Test fun searchFollowsConfirmedAliasesAndGraphEdgesWithinVisibleTime() {
        val alias=rule.copy(id="alias",kind=NoteKind.Alias,label="京师",text="")
        val s=WorldSnapshot(index(listOf(alias,link)), SliceAnchor(day1))
        for (limit in listOf(0,100)) {
            val engine=WorldSearch(s,limit)
            assertTrue(engine.search("京师 新都",true).any { it.id==root.id && it.related })
            assertFalse(engine.search("京师 新都",false).any { it.related })
            assertTrue(engine.search("镜线",true).isEmpty())
        }
        assertEquals(2,s.graph(root.id,link.label).depth.size)
        assertTrue(s.graph(root.id,null,1).limited)
        assertEquals(1,s.graph(root.id,"missing").depth.size)
        val late=WorldSnapshot(s.index, SliceAnchor(day5))
        assertTrue(late.graph(root.id,null).links.isEmpty())
    }

    @Test fun pictureIsNotPartOfTextEvidenceOrExport() {
        val pic=rule.copy(ownerId=root.id,kind=NoteKind.Summary,image="/9j/abcdef",text="",cover=true)
        assertTrue(pic.validShape())
        assertFalse(pic.copy(ownerId=city.id).validShape())
        val s=WorldSnapshot(index(listOf(pic)),null)
        assertFalse("/9j/" in WorldContextBuilder.author(s,root.id,WorldTask.Check,"").request().input)
        assertFalse("/9j/" in s.guide())
    }

    @Test fun protocolAndMigrationKeepRecordsAtomic() {
        val stat=SyncStatResponse()
        assertFalse(stat.canPush("worldNote"))
        assertTrue(stat.copy(kinds=listOf("worldNote")).canPush("worldNote"))
        assertFalse(ConflictMerge.allowsFieldMerge("worldNote"))
        val codec=Json { encodeDefaults=true }
        val row=ItemEntity("local",link.id,"worldNote",rev=1,payload=codec.encodeToString(link))
        assertFalse(row.toSyncOp("{}").merge)
        assertEquals(link,codec.decodeFromString<WorldNote>(row.payload))
        val era=Timeline.DEFAULT_ERA.copy(id="other")
        val migration=EraMigration(axis.copy(eras=axis.eras+era),era.id)
        assertEquals(Timeline.DEFAULT_ERA_ID,migration.migrate(link.copy(until=day5.copy(eraId=era.id))).until?.eraId)
    }
}
