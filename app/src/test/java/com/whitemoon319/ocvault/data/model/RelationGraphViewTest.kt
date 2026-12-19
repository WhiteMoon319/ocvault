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
                "project-a" to RelationGraphView(typeFilter = listOf("恋人", "宿敌")),
            ),
        )

        val restored = json.decodeFromString(
            Settings.serializer(),
            json.encodeToString(Settings.serializer(), source),
        )

        assertEquals(source, restored)
    }
}
