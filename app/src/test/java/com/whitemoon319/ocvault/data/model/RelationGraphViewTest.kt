package com.whitemoon319.ocvault.data.model

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RelationGraphViewTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun oldSettingsDecodeWithoutRelationViews() {
        val settings = json.decodeFromString(
            Settings.serializer(),
            """{"ownerUid":"local","graphPos":{}}""",
        )

        assertEquals(emptyMap<String, RelationGraphView>(), settings.relationGraphViews)
    }

    @Test
    fun relationViewRoundTripsTypeFilter() {
        val source = Settings(
            relationGraphViews = mapOf(
                "project-a" to RelationGraphView(
                    typeFilter = listOf("恋人", "宿敌"),
                    graphPos = mapOf("oc-a" to listOf(0.25f, 0.75f)),
                ),
            ),
        )

        val restored = json.decodeFromString(
            Settings.serializer(),
            json.encodeToString(Settings.serializer(), source),
        )

        assertEquals(source, restored)
    }

    @Test
    fun namedViewsTakePrecedenceOverLegacySettings() {
        val settings = Settings(
            relationGraphViews = mapOf("project-a" to RelationGraphView(typeFilter = listOf("旧"))),
            relationGraphViewSets = mapOf(
                "project-a" to RelationGraphViewSet(
                    activeViewId = "named",
                    views = listOf(
                        RelationGraphNamedView(DEFAULT_RELATION_GRAPH_VIEW_ID),
                        RelationGraphNamedView("named", "新", typeFilter = listOf("新")),
                    ),
                ),
            ),
        )

        val set = settings.relationGraphViewSet("project-a")

        assertEquals("named", set.activeViewId)
        assertEquals(listOf("新"), set.views.last().typeFilter)
    }

    @Test
    fun namedViewNamesAreComparedWithoutCaseDifferences() {
        val set = RelationGraphViewSet(
            views = listOf(
                RelationGraphNamedView(DEFAULT_RELATION_GRAPH_VIEW_ID),
                RelationGraphNamedView("named", "Battle"),
            ),
        )

        assertEquals(true, set.hasName(" battle "))
        assertEquals(false, set.hasName("battle", excludingId = "named"))
    }

    @Test
    fun oldProjectViewMigratesToDefaultNamedView() {
        val settings = Settings(
            relationGraphViews = mapOf(
                "project-a" to RelationGraphView(typeFilter = listOf("宿敌")),
            ),
        )

        val set = settings.relationGraphViewSet("project-a")

        assertEquals(DEFAULT_RELATION_GRAPH_VIEW_ID, set.activeViewId)
        assertEquals(listOf("宿敌"), set.views.single().typeFilter)
    }

    @Test
    fun namedViewSetNormalizesDuplicateIdsAndInvalidActiveId() {
        val set = RelationGraphViewSet(
            activeViewId = "missing",
            views = listOf(
                RelationGraphNamedView("custom", "一"),
                RelationGraphNamedView("custom", "二"),
            ),
        ).normalized()

        assertEquals(DEFAULT_RELATION_GRAPH_VIEW_ID, set.activeViewId)
        assertEquals(listOf("一", ""), set.views.map { it.name })
    }
    @Test
    fun namedViewSetRoundTripsAndKeepsIndependentLayouts() {
        val source = Settings(
            relationGraphViewSets = mapOf(
                "project-a" to RelationGraphViewSet(
                    activeViewId = "named",
                    views = listOf(
                        RelationGraphNamedView(
                            id = DEFAULT_RELATION_GRAPH_VIEW_ID,
                            name = "",
                            typeFilter = listOf("亲属"),
                            graphPos = mapOf("oc-a" to listOf(0.1f, 0.2f)),
                        ),
                        RelationGraphNamedView(
                            id = "named",
                            name = "战局",
                            typeFilter = listOf("宿敌"),
                            worldId = "world-a",
                            atStamp = Stamp(eraId = "era-a", year = 618, month = 3, day = 8),
                            graphPos = mapOf("oc-a" to listOf(0.8f, 0.9f)),
                        ),
                    ),
                ),
            ),
        )

        val restored = json.decodeFromString(
            Settings.serializer(),
            json.encodeToString(Settings.serializer(), source),
        )

        assertEquals(source, restored)
        assertEquals(
            listOf(0.8f, 0.9f),
            restored.relationGraphViewSet("project-a").views.first { it.id == "named" }.graphPos["oc-a"],
        )
        assertEquals(
            RelationGraphView(
                typeFilter = listOf("亲属"),
                graphPos = mapOf("oc-a" to listOf(0.1f, 0.2f)),
            ),
            restored.relationGraphViewSet("project-a").views.first { it.id == DEFAULT_RELATION_GRAPH_VIEW_ID }.toLegacyView(),
        )
    }

    @Test
    fun copyNameAppendsSuffixAndNumbersOnCollision() {
        val set = RelationGraphViewSet(
            views = listOf(
                RelationGraphNamedView(DEFAULT_RELATION_GRAPH_VIEW_ID),
                RelationGraphNamedView("named", "战局"),
            ),
        )

        assertEquals("战局（副本）", set.suggestCopyName("战局", "（副本）"))

        val withCopy = set.copy(views = set.views + RelationGraphNamedView("copy", "战局（副本）"))
        assertEquals("战局（副本）2", withCopy.suggestCopyName("战局", "（副本）"))
    }

    @Test
    fun relationViewRecordRoundTrips() {
        val view = RelationView(
            id = "view-a",
            projectId = "project-a",
            name = "战局",
            typeFilter = listOf("宿敌"),
            worldId = "world-a",
            atStamp = Stamp(eraId = "era-a", year = 618, month = 3, day = 8),
            graphPos = mapOf("oc-a" to listOf(0.4f, 0.6f)),
            createdAt = 100,
            updatedAt = 200,
        )

        val restored = json.decodeFromString(
            RelationView.serializer(),
            json.encodeToString(RelationView.serializer(), view),
        )

        assertEquals(view, restored)
        assertEquals(view, restored.toNamedView().toRelationView("project-a").copy(createdAt = 100, updatedAt = 200))
    }

    @Test
    fun legacyNamedViewsExtractToRecordsAndKeepDefaultActive() {
        val settings = Settings(
            relationGraphViewSets = mapOf(
                "p1" to RelationGraphViewSet(
                    activeViewId = "named",
                    views = listOf(
                        RelationGraphNamedView(DEFAULT_RELATION_GRAPH_VIEW_ID, typeFilter = listOf("亲属")),
                        RelationGraphNamedView("named", "战局", typeFilter = listOf("宿敌"), worldId = "w1"),
                    ),
                ),
            ),
        )

        val (next, records) = settings.extractLegacyRelationViews(emptySet())

        assertEquals(1, records.size)
        assertEquals("named", records.single().id)
        assertEquals("p1", records.single().projectId)
        assertEquals(listOf("宿敌"), records.single().typeFilter)
        assertEquals("w1", records.single().worldId)
        val kept = next.relationGraphViewSets.getValue("p1")
        assertEquals("named", kept.activeViewId)
        assertEquals(listOf(DEFAULT_RELATION_GRAPH_VIEW_ID), kept.views.map { it.id })
        assertEquals(listOf("亲属"), kept.views.single().typeFilter)

        /* 再跑一遍不该再生成记录 */
        val (again, more) = next.extractLegacyRelationViews(setOf("named"))
        assertTrue(more.isEmpty())
        assertEquals(next, again)
    }

    @Test
    fun legacyViewsWithAnExistingRecordAreNotRecreated() {
        val settings = Settings(
            relationGraphViewSets = mapOf(
                "p1" to RelationGraphViewSet(
                    views = listOf(
                        RelationGraphNamedView(DEFAULT_RELATION_GRAPH_VIEW_ID),
                        RelationGraphNamedView("named", "战局"),
                    ),
                ),
            ),
        )

        val (next, records) = settings.extractLegacyRelationViews(setOf("named"))

        assertTrue(records.isEmpty())
        assertEquals(listOf(DEFAULT_RELATION_GRAPH_VIEW_ID), next.relationGraphViewSets.getValue("p1").views.map { it.id })
        assertEquals(DEFAULT_RELATION_GRAPH_VIEW_ID, next.relationGraphViewSets.getValue("p1").activeViewId)
    }

    @Test
    fun activeViewFallsBackToDefaultWhenRecordIsMissing() {
        val settings = Settings(
            relationGraphViewSets = mapOf(
                "p1" to RelationGraphViewSet(
                    activeViewId = "named",
                    views = listOf(RelationGraphNamedView(DEFAULT_RELATION_GRAPH_VIEW_ID)),
                ),
            ),
        )

        assertEquals("named", settings.activeRelationGraphViewId("p1", setOf("named")))
        assertEquals(DEFAULT_RELATION_GRAPH_VIEW_ID, settings.activeRelationGraphViewId("p1", emptySet()))
    }

    @Test
    fun defaultRelationViewFallsBackToLegacyMirror() {
        val settings = Settings(
            relationGraphViews = mapOf(
                "p1" to RelationGraphView(
                    typeFilter = listOf("宿敌"),
                    graphPos = mapOf("oc-a" to listOf(0.2f, 0.3f)),
                ),
            ),
        )

        val view = settings.defaultRelationGraphView("p1")

        assertEquals(DEFAULT_RELATION_GRAPH_VIEW_ID, view.id)
        assertEquals(listOf("宿敌"), view.typeFilter)
        assertEquals(listOf(0.2f, 0.3f), view.graphPos["oc-a"])
    }

    @Test
    fun legacyGlobalPositionsRemainAvailableForDefaultViewFallback() {
        val settings = Settings(graphPos = mapOf("oc-a" to listOf(0.4f, 0.6f)))

        assertEquals(emptyMap<String, RelationGraphView>(), settings.relationGraphViews)
        assertEquals(emptyMap<String, RelationGraphViewSet>(), settings.relationGraphViewSets)
        assertEquals(DEFAULT_RELATION_GRAPH_VIEW_ID, settings.relationGraphViewSet("project-a").activeViewId)
        assertEquals(emptyMap<String, List<Float>>(), settings.relationGraphViewSet("project-a").views.single().graphPos)
        // The screen intentionally falls back to Settings.graphPos only for the default view.
        assertEquals(listOf(0.4f, 0.6f), settings.graphPos["oc-a"])
    }
}
