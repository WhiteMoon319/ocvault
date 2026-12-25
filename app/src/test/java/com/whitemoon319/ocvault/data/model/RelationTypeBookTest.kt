package com.whitemoon319.ocvault.data.model

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class RelationTypeBookTest {
    private val pid = "one"
    private val old = Settings(relTypes = listOf("密友", "契约", "密友", "朋友", "   "))
    private val a = Relation("a", pid, "甲", "乙", type = "盟友", fromAddress = "殿下", note = "盟友")
    private val phase = RelationPhase("night", "盟友", eventId = "meet", toView = "盟友", fromAddress = "先生")
    private val b = Relation("b", pid, "乙", "丙", phases = listOf(phase, phase.copy(id = "day", name = "反目")))
    private val outsider = a.copy(id = "other", projectId = "two", type = "他卷")
    private val view = RelationView("v", pid, "会盟", listOf("盟友", "契约"), "world", Stamp(year = 630),
        graphPos = mapOf("甲" to listOf(.5f, .7f)))
    private val relations = listOf(a, b, outsider)
    private val views = listOf(view, view.copy(id = "v2", projectId = "two", typeFilter = listOf("旧图")))
    private fun catalog(s: Settings = old) = TypeCatalog(pid, s, relations, views)
    private fun doEdit(edit: TypeEdit, s: Settings = old) = requireNotNull(catalog(s).plan(edit)).applyTo(s)
    private val rename = TypeEdit.Rename(setOf("盟友"), "同盟")

    @Test fun oldSettingsKeepExactNamesAndDeduplicateWithoutSplittingLabels() {
        val legacy = Json.decodeFromString<Settings>("""{"relTypes":["密友","朋友","密友","密友、盟友"," "]}""")
        val items = catalog(legacy)
        assertEquals(Relation.TYPES + listOf("密友", "密友、盟友", "盟友", "反目", "契约"), items.active)
        assertEquals(2, items.uses["盟友"])
        assertEquals(1, items.uses["反目"])
        assertFalse("他卷" in items.active || "旧图" in items.active)
        assertTrue(legacy.relationTypeBooks.isEmpty())
        val more = doEdit(TypeEdit.Add("值夜人"), legacy)
        assertEquals(legacy.relTypes, more.relTypes)
        assertEquals(more, Json.decodeFromString<Settings>(Json.encodeToString(more)))
        assertTrue("值夜人" in catalog(more).active)
        assertFalse("值夜人" in TypeCatalog("two", more, relations, views).active)
    }

    @Test fun movesSkipArchivedSlotsAndDoNotChangeOtherProjects() {
        val hide = doEdit(TypeEdit.Archive("挚友", true))
        val moved = doEdit(TypeEdit.Move("同伴", -1), hide)
        assertEquals(listOf("同伴", "朋友", "师徒"), catalog(moved).active.take(3))
        assertEquals(hide, doEdit(TypeEdit.Move("同伴", 1), moved))
        assertEquals(listOf("同伴", "挚友", "朋友"), catalog(doEdit(TypeEdit.Archive("挚友", false), moved)).active.take(3))
        assertEquals(Relation.TYPES, TypeCatalog("two", moved, relations, views).active.take(Relation.TYPES.size))
    }

    @Test fun archiveIsNotDeletionAndDoesNotAssignAnArchivedDefault() {
        val plan = requireNotNull(catalog().plan(TypeEdit.Archive("盟友", true)))
        assertTrue(plan.relations.isEmpty() && plan.views.isEmpty())
        assertEquals(a, plan.change(a)); assertEquals(view, plan.change(view))
        val s = plan.applyTo(old)
        val c = catalog(s)
        assertFalse("盟友" in c.options(emptyList()))
        assertTrue("盟友" in c.options(a.typeList))
        assertTrue("盟友" in c.options(emptyList(), filtering = true))
        assertTrue("已失效" in c.options(listOf("已失效"), filtering = true))
        assertEquals("朋友", s.initialRelationType(pid))
        assertEquals("", doEdit(TypeEdit.Archive("朋友", true), s).initialRelationType(pid))
        assertTrue("盟友" in catalog(doEdit(TypeEdit.Archive("盟友", false), s)).active)
    }

    @Test fun renameHandlesLegacySingleLabelAndPreservesPhaseContentAndIdentity() {
        val plan = requireNotNull(catalog().plan(rename))
        assertFalse(plan.merge); assertEquals(listOf(a,b), plan.relations)
        assertEquals(1, plan.viewCount); assertEquals(1, plan.phaseCount)
        assertEquals(a.withTypes(listOf("同盟")), plan.change(a))
        assertEquals(b.copy(phases = listOf(phase.copy(name = "同盟"), b.phases.last())), plan.change(b))
        assertEquals(view.copy(typeFilter = listOf("同盟", "契约")), plan.change(view))
        val foreign = outsider.copy(type = "盟友")
        assertEquals(foreign, plan.change(foreign)); assertEquals(views.last(), plan.change(views.last()))
        val next = plan.applyTo(old)
        assertEquals(catalog().active.indexOf("盟友"), catalog(next).active.indexOf("同盟"))
        assertTrue("盟友" in catalog(next).archived)
        assertEquals("同盟", plan.change(a).type)
    }

    @Test fun renameKeepsEffectiveDefaultStyleAndDoesNotChangeLegacyFavourites() {
        val styled = old.copy(relationTypeStyles = mapOf(pid to mapOf("利用" to RelationTypeStyle(colorToken = "pink"))))
        val s = doEdit(TypeEdit.Rename(setOf("利用"), "操控"), styled)
        assertEquals(RelationTypeStyle("pink", "dashed"), s.relationTypeStyle(pid, "操控"))
        assertEquals(styled.relationTypeStyle(pid, "利用"), s.relationTypeStyle(pid, "利用"))
        assertEquals(old.relTypes, s.relTypes)
        assertTrue("利用" !in catalog(s).active && "利用" in TypeCatalog("two", s, relations, views).active)
        val scoped = doEdit(TypeEdit.Rename(setOf("密友"), "知交"), s)
        assertTrue("密友" !in catalog(scoped).active && "密友" in TypeCatalog("two", scoped, relations, views).active)
    }

    @Test fun mergingSeveralSourcesDeduplicatesOnlyTargetAndNeverCoalescesStages() {
        val multi = b.withTypes(listOf("盟友", "亲属", "契约", "密友", "亲属", "盟友"))
        val styled = old.copy(relationTypeStyles = mapOf(pid to mapOf("契约" to RelationTypeStyle("red", "dotted"))))
        val plan = requireNotNull(TypeCatalog(pid, styled, listOf(multi), views)
            .plan(TypeEdit.Rename(setOf("密友", "盟友", "反目"), "契约")))
        assertTrue(plan.merge); assertEquals(2, plan.phaseCount)
        val next = plan.change(multi)
        assertEquals(listOf("契约", "亲属", "亲属"), next.typeList)
        assertEquals("契约、亲属、亲属", next.type)
        assertEquals(multi.phases.map { it.copy(name = "契约") }, next.phases)
        assertEquals(listOf("契约"), plan.change(view).typeFilter)
        assertEquals(styled.relationTypeStyles, plan.applyTo(styled).relationTypeStyles)
        assertEquals(setOf("盟友", "密友", "反目"), catalog(plan.applyTo(styled)).archived)
    }

    @Test fun defaultMirrorCountsOnceAndPreservesLegacyEmbeddedLayoutsAndActiveId() {
        val default = view.toNamedView().copy(id = DEFAULT_RELATION_GRAPH_VIEW_ID)
        val topic = default.copy(id = "legacy")
        val set = RelationGraphViewSet("v", listOf(default, topic))
        val s = old.copy(relationGraphViews = mapOf(pid to default.toLegacyView(), "two" to default.toLegacyView()),
            relationGraphViewSets = mapOf(pid to set, "two" to set))
        val plan = requireNotNull(catalog(s).plan(rename))
        assertEquals(3, plan.viewCount)
        val next = plan.applyTo(s.copy(reminderHour = 8))
        val remapped = listOf("同盟", "契约")
        assertEquals(8, next.reminderHour)
        assertEquals(set.copy(views = set.views.map { it.copy(typeFilter = remapped) }), next.relationGraphViewSets[pid])
        assertEquals(default.copy(typeFilter = remapped).toLegacyView(), next.relationGraphViews[pid])
        assertEquals(set, next.relationGraphViewSets["two"])
        assertEquals(default.toLegacyView(), next.relationGraphViews["two"])
        assertEquals("v", next.activeRelationGraphViewId(pid, setOf("v")))
    }

    @Test fun legacyMirrorAndStyleOnlyNamesAreMergeTargets() {
        val s = old.copy(relationGraphViews = mapOf(pid to RelationGraphView(listOf("孤名"))),
            relationTypeStyles = mapOf(pid to mapOf("仅样式" to RelationTypeStyle("red"))))
        val plan = requireNotNull(catalog(s).plan(TypeEdit.Rename(setOf("孤名"), "仅样式")))
        assertTrue(plan.merge); assertEquals(1, plan.viewCount)
        assertEquals(listOf("仅样式"), plan.applyTo(s).defaultRelationGraphView(pid).typeFilter)
        assertTrue(plan.relations.isEmpty())
    }

    @Test fun planningIsStableButRefusesStaleRowsEvenWhenCountsMatch() {
        val plan = requireNotNull(catalog().plan(rename))
        assertEquals(plan, TypeCatalog(pid, old, relations.reversed(), views.reversed()).plan(rename))
        assertNotEquals(plan, TypeCatalog(pid, old, listOf(a.copy(note = "已改"), b), views).plan(rename))
        assertNotEquals(plan, TypeCatalog(pid, old, relations, listOf(view.copy(worldId = null))).plan(rename))
        assertNotEquals(plan, TypeCatalog(pid, old, relations + a.copy(id = "new"), views).plan(rename))
        assertNotEquals(plan, TypeCatalog(pid, old, relations, emptyList()).plan(rename))
        assertNotEquals(plan, catalog(old.copy(relTypes = old.relTypes + "同盟")).plan(rename))
    }

    @Test fun invalidOrAmbiguousRequestsDoNotCreatePlans() {
        val c = catalog(doEdit(TypeEdit.Archive("密友", true)))
        for (bad in listOf(TypeEdit.Add(" "), TypeEdit.Add("密友"), TypeEdit.Add("盟友"),
            TypeEdit.Move("朋友", -1), TypeEdit.Move("密友", 1), TypeEdit.Move("朋友", 2),
            TypeEdit.Archive("密友", true), TypeEdit.Archive("不存在", false),
            TypeEdit.Rename(emptySet(), "同盟"), TypeEdit.Rename(setOf("盟友"), "密友"),
            TypeEdit.Rename(setOf("不存在"), "契约"), TypeEdit.Rename(setOf("盟友"), "盟友"),
            TypeEdit.Rename(setOf("盟友", "朋友"), "新名"), TypeEdit.Rename(setOf("盟友"), " "))) {
            assertNull(bad.toString(), c.plan(bad))
        }
        assertNull(TypeCatalog("", old, relations, views).plan(TypeEdit.Add("新名")))
    }

    @Test fun historicalStageRemainsEditableButNewUsesMustRestoreFirst() {
        val c = catalog(doEdit(TypeEdit.Archive("反目", true)))
        assertEquals("反目", c.stageName("反目", "反目"))
        assertNull(c.stageName(" 反目 ", null))
        assertNull(c.stageName("反目", "结盟"))
        assertEquals("反目成仇", c.stageName(" 反目成仇 ", null))
        assertEquals(" 旧名 ", c.stageName(" 旧名 ", " 旧名 "))
        assertEquals("反目", c.legendOrder().last())
    }
}
