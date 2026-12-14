package com.whitemoon319.ocvault.ui.roleplay

import androidx.compose.runtime.mutableStateOf
import com.whitemoon319.ocvault.data.model.PlayVisibility
import com.whitemoon319.ocvault.data.model.Stamp
import com.whitemoon319.ocvault.data.roleplay.*
import org.junit.Assert.*
import org.junit.Test
import com.whitemoon319.ocvault.data.model.OcField
import com.whitemoon319.ocvault.data.net.FieldSuggestion
import com.whitemoon319.ocvault.ui.profile.applyStructure
import com.whitemoon319.ocvault.ui.profile.structureChoices

class RoleplayUiTest {
    @Test fun unsavedOpeningIncludesTextIdentityAndToolChanges() {
        val draft = CastingDraft(mutableStateOf(""), mutableStateOf(""), mutableStateOf(""),
            mutableStateOf(IdentityMode.Free), mutableStateOf(null), mutableStateOf(true))
        assertFalse(draft.changedFrom(null))
        for (field in listOf(draft.scene, draft.description, draft.supplement)) {
            field.value = "draft"
            assertTrue(draft.changedFrom(null))
            field.value = ""
        }
        draft.mode.value = IdentityMode.Stranger
        assertTrue(draft.changedFrom(null))
        draft.mode.value = IdentityMode.Free
        draft.tools.value = false
        assertTrue(draft.changedFrom(null))
    }

    @Test fun restrictionFiltersIncludeDatesPartnersAndHiddenItems() {
        val kind = TraitKind.Fact
        val rules = listOf(PlayVisibility(hidden = true), PlayVisibility(partnerId = "a"),
            PlayVisibility(from = Stamp(year = 1)), PlayVisibility(until = Stamp(year = 3)))
        assertTrue(rules.all { VisibilityFilter.Restricted.matches(kind, it) })
        assertEquals(1, rules.count { VisibilityFilter.Hidden.matches(kind, it) })
        assertFalse(VisibilityFilter.Restricted.matches(kind, PlayVisibility()))
        for (type in TraitKind.entries) {
            assertEquals(1, VisibilityFilter.entries.drop(3).count { it.matches(type, PlayVisibility()) })
        }
    }

    @Test fun staleVisibilityEditorCannotApplyToAnotherEntryOrNewText() {
        val first = Detail(TraitKind.World, "A", "story", "id")
        assertEquals(detailVersion(first), detailVersion(first.copy()))
        assertNotEquals(detailVersion(first), detailVersion(first.copy(text = "changed")))
        assertNotEquals(detailVersion(first), detailVersion(first.copy(sourceId = "other")))
    }

    @Test fun absentSessionNeverGrantsToolsAndAnOptOutSurvivesReload() {
        assertFalse(toolEnabled(false, true))
        assertFalse(toolEnabled(false, null))
        assertTrue(toolEnabled(true, null))
        assertFalse(toolEnabled(true, false))
    }

    @Test fun sessionEditorRequiresItsOriginalRevisionEvenAfterListChanges() {
        val session = RoleplaySession("a", "p", "oc", SliceAnchor(Stamp(year = 1)),
            com.whitemoon319.ocvault.data.model.Era(), Persona("A", null, emptyList(), ""), 1, title = "old")
        val draft = SessionEdit(session)
        assertTrue(draft.matches(session.copy()))
        assertFalse(draft.matches(null))
        assertFalse(draft.matches(session.copy(id = "b")))
        assertFalse(draft.matches(session.copy(title = "new")))
        assertFalse(draft.matches(session.copy(pinned = true)))
        assertFalse(draft.matches(session.copy(memory = SessionMemory("changed"))))
    }

    @Test fun sameNameStructureTargetsRequireExplicitIndividualSelection() {
        val first = OcField(name = "alias", value = "private")
        val second = OcField(name = "alias", value = "")
        val fields = listOf(first, second)
        val item = FieldSuggestion("alias", "public")
        val options = structureChoices(fields, listOf(item))
        assertEquals(2, options.size)
        assertFalse(options.any { it.selectedByDefault })
        assertNotEquals(options[0].key, options[1].key)
        assertEquals(listOf(first, second.copy(value = "public")), applyStructure(fields, options.takeLast(1)))
        val changed = listOf(first, second.copy(value = "changed"))
        assertEquals(changed, applyStructure(changed, options.takeLast(1)))
        assertNotEquals(options.last().key, structureChoices(changed, listOf(item)).last().key)
        assertTrue(structureChoices(listOf(second), listOf(item)).single().selectedByDefault)
        assertEquals(options.last().key, structureChoices(fields.reversed(), listOf(item)).first().key)
    }

    @Test fun refreshingCastingNeverReenablesExcludedOrDeferredDetails() {
        assertEquals(listOf(1, 3), openingOptions(false) { listOf(1, 3) })
        assertTrue(openingOptions(true) { error("stale indices or fresh defaults") }.isEmpty())
    }

    @Test fun backgroundEditorResultsSurviveOtherEntriesAndLateCallbacks() {
        data class Task(val value: String)
        val tasks = com.whitemoon319.ocvault.ui.EditorTasks<Pair<String, Int>, Task>()
        val a = "a" to 1
        val old = Task("busy")
        tasks.put(a, old)
        assertTrue(tasks.replace(a, old, Task("ready")))
        tasks.put("b" to 1, Task("busy"))
        tasks.put("a" to 2, Task("draft"))
        assertEquals("ready", tasks.states.value[a]?.value)
        assertFalse(tasks.replace(a, old, null))
        val retry = Task("busy")
        tasks.put(a, retry)
        assertFalse(tasks.replace(a, old, Task("late")))
        assertTrue(tasks.replace(a, retry, null))
        assertEquals(2, tasks.states.value.size)
    }
}
