package com.whitemoon319.ocvault.data.model

import org.junit.Assert.*
import org.junit.Test

class WorldTreeTest {
    private fun node(id: String, parent: String? = null) =
        WorldEntry(id, "p", parentId = parent, title = id, updatedAt = 0)

    @Test fun deepTreeDoesNotNeedRecursion() {
        val nodes = List(5000) { node(it.toString(), if (it == 0) null else (it - 1).toString()) }
        val tree = WorldTree(nodes)
        assertEquals(1, tree.rows(emptySet()).size)
        assertEquals(2, tree.rows(tree.roots).size)
        assertEquals(4999, tree.rows().last().depth)
        assertEquals(5000, tree.descendants(tree.roots).size)
        assertFalse(tree.canMove("0", "4999"))
        assertTrue(tree.rows(exclude = "0").isEmpty())
    }

    @Test fun orphansAndCyclesCanBeRepairedButNeverBecomeParentCandidates() {
        val tree = WorldTree(listOf(node("a", "b"), node("b", "a"), node("c", "b"),
            node("d", "gone"), node("root"), node("child", "root")))
        assertEquals(listOf("a", "b", "c", "d"), tree.unplaced.map { it.id })
        assertEquals(listOf("root", "child"), tree.rows().map { it.entry.id })
        assertEquals(setOf("a", "b", "c"), tree.descendants(listOf("a")))
        assertTrue(tree.canMove("b", null))
        assertTrue(tree.canMove("d", "root"))
        assertFalse(tree.canMove("root", "a"))
        assertFalse(tree.canMove("child", "child"))
        assertFalse(tree.canMove("child", "missing"))
    }

    @Test fun crossProjectMoveAndDeletionOutsideSubtreeAreExcluded() {
        val tree = WorldTree(listOf(node("a"), node("b"), node("c", "b"), node("z").copy(projectId = "other")))
        assertFalse(tree.canMove("b", "z"))
        assertTrue(tree.canMove("c", "a"))
        assertEquals(setOf("b", "c"), tree.descendants(listOf("b")))
    }
}
