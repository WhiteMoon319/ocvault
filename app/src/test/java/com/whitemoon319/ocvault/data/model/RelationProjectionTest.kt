package com.whitemoon319.ocvault.data.model

import org.junit.Assert.assertEquals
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
    fun neighborhoodDepthIsClampedToTwo() {
        val relations = listOf(rel("a", "b"), rel("b", "c"), rel("c", "d"), rel("d", "e"))

        assertEquals(
            relationNeighborhood(relations, "a", 2),
            relationNeighborhood(relations, "a", 5),
        )
        assertEquals(setOf("a", "b", "c"), relationNeighborhood(relations, "a", 5))
    }
}
