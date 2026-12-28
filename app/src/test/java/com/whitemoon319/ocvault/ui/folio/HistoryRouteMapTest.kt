package com.whitemoon319.ocvault.ui.folio

import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.time.*
import org.junit.Assert.*
import org.junit.Test

class HistoryRouteMapTest {
    private val root = ProjectLines.initial("routes")
    private val events = (1..5).map { TimelineEvent("e$it", Stamp(year=it.toLong()), "Event $it") }
    private val main = Timeline(root.projectId, events=events)
    private val read = MainlineRead.Ready(main,null,emptyList(),emptySet())
    private fun ProjectLines.fork(event: TimelineEvent, name: String, before: Boolean = false) =
        branch(requireNotNull(freezeParent(read,event,before)),event.title,name)

    @Test fun parallelHistoriesAreRootsEvenThoughTheyShareTheMainEraTable() {
        val single=main.copy(events=events.take(1))
        val book=root.parallel(single,"test").parallel(single,"1").at(root.selected)
        val rows=book.routeRows(single)
        assertEquals(listOf(1,0,0),rows.map { it.count })
        assertTrue(rows.all { it.parent==null && it.depth==0 })
        assertTrue(rows.drop(1).all { it.ownCount==0 && it.line.independent })
        assertEquals(rows,book.at(book.lines.last().id).routeRows(single))
    }

    @Test fun nestedForkAndResetPointAtTheirActualParentHistory() {
        val independent=root.parallel(main,"Island")
        val seed=independent.edit(independent.active.withEvent(null,events[0]))
        val event=seed.active.added.single()
        val parent=seed.fork(event,"Canal")
        val child=parent.fork(event,"Harbor")
        val run=child.rewind(main,event,event,true,emptyMap(),true,"Exit")
        val rows=run.routeRows(main)
        assertEquals(listOf(null,null,1,2,3),rows.map { it.parent })
        assertEquals(listOf(5,1,0,0,0),rows.map { it.ownCount })
        assertEquals(2,rows.last().line.round!!.number)
        assertTrue(rows.drop(1).zipWithNext().all { (parent,child) -> parent.start<child.junction && child.junction<1f })
    }

    @Test fun siblingsUseDistinctPositionsAndClippedCounts() {
        val early=root.fork(events[2],"early",before=true)
        val late=early.at(root.selected).fork(events[2],"late")
        val clipped=late.clip(main,setOf(events.first().id),emptyList())
        val rows=clipped.routeRows(main)
        assertEquals(0,rows[1].parent)
        assertEquals(0,rows[2].parent)
        assertTrue(rows[1].junction > rows[2].junction)
        assertEquals(2,rows[1].count)
        assertEquals(0,rows[1].ownCount)
    }

    @Test fun largeBooksKeepSelectionAndItsParentWithoutDrawingEveryRun() {
        var book=root
        repeat(14) { book=book.fork(events[0],"branch $it") }
        val rows=book.routeRows(main)
        assertTrue(rows.size<=5)
        assertEquals(book.active,rows.last().line)
        assertEquals(book.active.base!!.cut.history,rows[rows.last().parent!!].line.history)
        val archived=book.archiveLine(book.selected,true)
        assertFalse(archived.routeRows(main).any { it.line.id==book.selected })
    }
}
