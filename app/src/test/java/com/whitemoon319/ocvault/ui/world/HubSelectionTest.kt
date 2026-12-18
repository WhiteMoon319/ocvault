package com.whitemoon319.ocvault.ui.world

import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.roleplay.WorldSnapshot
import org.junit.Assert.*
import org.junit.Test

class HubSelectionTest {
    private val root = WorldEntry("root", "p", title = "大昭")
    private val city = root.copy(id = "city", parentId = root.id, title = "京城")
    private val office = city.copy(id = "office", parentId = city.id, title = "京兆府")
    private val peer = root.copy(id = "other", title = "异界")
    private val worlds = listOf(root, city, office, peer)
    private val actor = Oc("actor", "p", name = "林将军")
    private val event = TimelineEvent("event", Stamp(year = 1), "迁都")
    private val article = Article("doc", "p", "史书", "记事")
    private fun index(entries: List<WorldEntry> = worlds, notes: List<WorldNote> = emptyList()) =
        WorldIndex(root, entries, listOf(actor), listOf(article), Timeline("p", events = listOf(event)), notes)

    @Test fun entrySelectionSurvivesUnrelatedTabsAndCreatesLocalRecords() {
        val tree = WorldTree(worlds)
        for (entry in listOf(city, office)) {
            assertEquals(root.id, tree.rootById[entry.id])
            val selection = HubSelection(index(), entry.id)
            assertEquals(entry.id, selection.focus(Pane.Links))
            assertNull(selection.focus(Pane.People))
            assertNull(selection.focus(Pane.Overview))
            assertEquals(entry.id, selection.focus(Pane.Entries))
            assertEquals(entry.id, selection.focus(Pane.History))
            assertEquals(entry.id, selection.focus(Pane.Notes))
            assertEquals(entry.id, selection.newNote(NoteKind.Fact)?.ownerId)
            assertEquals(entry.id, selection.focus(Pane.Links))
            val draft = requireNotNull(selection.newNote(NoteKind.Link))
            assertEquals(root.id, draft.rootId)
            assertEquals(entry.id, draft.ownerId)
            assertEquals(TargetKind.World, draft.target)
            assertNull(draft.targetId)
        }
    }

    @Test fun relationshipIsVisibleAtBothEndsAndCannotPointToItselfOrAnotherWorld() {
        val draft = requireNotNull(HubSelection(index(), office.id).newNote(NoteKind.Link))
        val link = draft.copy(label = "管辖", targetId = city.id)
        val updated = index(notes = listOf(link))
        assertNull(updated.issue(link))
        assertEquals(WorldIssue.Missing, updated.issue(link.copy(targetId = office.id)))
        assertEquals(WorldIssue.Missing, updated.issue(link.copy(targetId = peer.id)))
        val snapshot = WorldSnapshot(updated, null)
        assertEquals(listOf(link), snapshot.adjacent[city.id])
        assertEquals(listOf(link), snapshot.adjacent[office.id])
        assertNull(snapshot.adjacent[root.id])
    }

    @Test fun staleSelectionNeverCreatesAtRootUntilCleared() {
        for (entries in listOf(worlds - office, worlds - city + city.copy(parentId = peer.id))) {
            val current = index(entries)
            val stale = HubSelection(current, office.id)
            assertNull(stale.owner)
            assertNull(stale.newNote(NoteKind.Link))
            assertNull(stale.newNote(NoteKind.Fact))
            assertEquals(root.id, HubSelection(current, null).newNote(NoteKind.Link)?.ownerId)
        }
    }

    @Test fun backlinksPreselectTheTargetWithoutFilteringTheEntryList() {
        for ((id, type) in listOf(actor.id to TargetKind.Oc, article.id to TargetKind.Article, event.id to TargetKind.Event)) {
            val selection = HubSelection(index(), id)
            assertNull(selection.focus(Pane.Entries))
            assertEquals(id, selection.focus(Pane.Links))
            val link = requireNotNull(selection.newNote(NoteKind.Link))
            assertEquals(type, link.target)
            assertEquals(id, link.targetId)
            assertEquals(root.id, link.ownerId)
            assertNull(selection.newNote(NoteKind.Fact)?.targetId)
        }
    }
}
