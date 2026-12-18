package com.whitemoon319.ocvault.data.repo

import com.whitemoon319.ocvault.data.model.Project
import com.whitemoon319.ocvault.data.model.Volume
import com.whitemoon319.ocvault.data.model.Article
import com.whitemoon319.ocvault.data.model.StoryWork
import com.whitemoon319.ocvault.data.model.directory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VolumeChangeTest {
    @Test fun renameRemoveAndMergePreserveOtherVolumes() {
        val p = Project(volumes = listOf(Volume("a"), Volume("b")))
        assertEquals(listOf("c", "b"), p.changeVolume("a", "c").volumes.map { it.name })
        assertEquals(p.volumes.drop(1), p.changeVolume("a", "").volumes)
        assertEquals(p.volumes.drop(1), p.changeVolume("a", "b").volumes)
    }

    private val first = Article("a", "p", workId = "w", book = "上", order = 0, updatedAt = 10)
    private val second = first.copy(id = "b", order = 1)
    private val third = first.copy(id = "c", order = 2)
    private val other = first.copy(id = "d", workId = "other")
    private val all = listOf(first, second, third, other)

    @Test fun filteredReorderKeepsHiddenSlotsAndOtherBooks() {
        val changes = checkedReorder(all, listOf(first, third), listOf("c", "a"))
        assertEquals(listOf(third.copy(order = 0), first.copy(order = 2)), changes)
    }

    @Test fun rejectReorderAfterConcurrentMoveEditOrDeletion() {
        val visible = listOf(first, second)
        for (latest in listOf(all - first, all - first + first.copy(book = "下"),
            all - first + first.copy(order = 4), all - first + first.copy(updatedAt = 20))) {
            assertNull(checkedReorder(latest, visible, listOf("b", "a")))
        }
        assertNull(checkedReorder(all, visible, listOf("a", "a")))
        assertNull(checkedReorder(all, visible, listOf("d", "a")))
        assertNull(checkedReorder(all, listOf(first, other), listOf("d", "a")))
    }

    @Test fun removingVolumeAppendsAfterExistingLooseChaptersWithoutInterleaving() {
        val loose = first.copy(id = "loose", order = 5, book = "")
        val records = listOf(second, loose, first, third.copy(book = "下"))
        assertEquals(listOf(first.copy(book = "", order = 6), second.copy(book = "", order = 7)),
            volumeChanges(records, "上", ""))
        assertEquals(listOf(second.copy(book = "序"), first.copy(book = "序")), volumeChanges(records, "上", "序"))
    }

    @Test fun legacyVolumeNamesHaveOneStableListKey() {
        val volumes = listOf(Volume(" 上 ", "简介"), Volume("上"), Volume(""), Volume("  "))
        val project = Project("p", works = listOf(StoryWork("w", "书", volumes = volumes)))
        assertEquals(listOf(Volume("上", "简介"), Volume("下")),
            project.directory("w", all + third.copy(book = " 下 ")))
    }
}
