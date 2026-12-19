package com.whitemoon319.ocvault.data.model

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class RelationDirectionTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun oldPayloadDefaultsToDirected() {
        val relation = json.decodeFromString(
            Relation.serializer(),
            """{"id":"r","projectId":"p","fromId":"a","toId":"b","type":"朋友"}""",
        )

        assertEquals(RelationDirection.Directed, relation.direction)
    }

    @Test
    fun directionRoundTrips() {
        val source = Relation(
            id = "r",
            projectId = "p",
            fromId = "a",
            toId = "b",
            direction = RelationDirection.Mutual,
        )

        val restored = json.decodeFromString(
            Relation.serializer(),
            json.encodeToString(Relation.serializer(), source),
        )

        assertEquals(RelationDirection.Mutual, restored.direction)
    }
}
