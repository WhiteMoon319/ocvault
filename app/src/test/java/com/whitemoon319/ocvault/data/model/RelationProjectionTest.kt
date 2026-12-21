package com.whitemoon319.ocvault.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RelationProjectionTest {
    private fun rel(from: String, to: String, id: String = "$from-$to") = Relation(id = id, fromId = from, toId = to)

    @Test
    fun densityFollowsNeighbourhoodLimits() {
        assertEquals(RelationGraphDensity.Full, relationGraphDensity(40, 100))
        assertEquals(RelationGraphDensity.Compact, relationGraphDensity(41, 100))
        assertEquals(RelationGraphDensity.Compact, relationGraphDensity(40, 101))
        assertEquals(RelationGraphDensity.Compact, relationGraphDensity(100, 300))
        assertEquals(RelationGraphDensity.List, relationGraphDensity(101, 10))
        assertEquals(RelationGraphDensity.List, relationGraphDensity(10, 301))
    }

    @Test
    fun neighborhoodStopsAtRequestedHops() {
        val relations = listOf(rel("a", "b"), rel("b", "c"), rel("c", "d"))

        assertEquals(setOf("a", "b", "c"), relationNeighborhood(relations, "b", 1))
        assertEquals(setOf("a", "b", "c", "d"), relationNeighborhood(relations, "b", 2))
        assertEquals(setOf("a", "b"), relationNeighborhood(relations, "a", 1))
    }

    @Test
    fun neighborhoodUsesUndirectedConnectivityAndIgnoresSelfLoops() {
        val relations = listOf(
            rel("a", "b", "r1"),
            rel("b", "a", "r2"),
            rel("c", "c", "loop"),
        )

        assertEquals(setOf("a", "b"), relationNeighborhood(relations, "a", 1))
        assertEquals(setOf("a", "b"), relationNeighborhood(relations, "a", 2))
        assertEquals(emptySet<String>(), relationNeighborhood(relations, " "))
        assertEquals(setOf("c"), relationNeighborhood(relations, "c", 1))
    }

    @Test
    fun edgesBetweenSameEndpointsGroupRegardlessOfDirection() {
        val groups = groupRelationEdges(
            listOf(
                rel("a", "b", "r1"),
                rel("b", "a", "r2"),
                rel("b", "a", "r0"),
                rel("b", "c", "r3"),
            ),
        )

        assertEquals(2, groups.size)
        val ab = groups.first { it.key == ("a" to "b") }
        assertEquals(listOf("r0", "r1", "r2"), ab.relations.map { it.id })
        assertEquals(0, ab.hiddenCount)
        assertTrue(groupRelationEdges(listOf(rel("a", "a", "loop"))).isEmpty())
    }

    @Test
    fun moreThanThreeParallelEdgesAreCountedAsHidden() {
        val rels = listOf("r1", "r2", "r3", "r4", "r5").map { rel("a", "b", it) }
        val group = groupRelationEdges(rels).single()
        assertEquals(2, group.hiddenCount)
    }

    @Test
    fun parallelEdgeOffsetsSpreadSymmetrically() {
        assertEquals(0f, parallelEdgeOffset(0, 1), 0.0001f)
        assertEquals(-0.5f, parallelEdgeOffset(0, 2), 0.0001f)
        assertEquals(0.5f, parallelEdgeOffset(1, 2), 0.0001f)
        assertEquals(-1f, parallelEdgeOffset(0, 3), 0.0001f)
        assertEquals(1f, parallelEdgeOffset(2, 3), 0.0001f)
        /* 超过三条时按可见的三条排，不会越拉越远 */
        assertEquals(1f, parallelEdgeOffset(2, 6), 0.0001f)
    }

    @Test
    fun neighborhoodDepthIsClampedToTwo() {
        val relations = listOf(rel("a", "b"), rel("b", "c"), rel("c", "d"), rel("d", "e"))

        assertEquals(
            relationNeighborhood(relations, "a", 2),
            relationNeighborhood(relations, "a", 5),
        )
        assertEquals(setOf("a", "b", "c"), relationNeighborhood(relations, "a", 5))
    }
}
