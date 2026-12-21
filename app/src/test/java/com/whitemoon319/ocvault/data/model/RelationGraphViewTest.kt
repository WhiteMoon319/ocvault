package com.whitemoon319.ocvault.data.model

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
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
