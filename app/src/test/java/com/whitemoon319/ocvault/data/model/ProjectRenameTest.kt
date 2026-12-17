package com.whitemoon319.ocvault.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProjectRenameTest {
    @Test fun renameOnlyChangesNameOnLatestProject() {
        val opened = Project(name = "南疆", summary = "小序", colorArgb = Project.COLORS[1])
        val latest = opened.copy(
            volumes = listOf(Volume("卷一")),
            works = listOf(StoryWork(title = "归途", outline = "新大纲", ocIds = listOf("oc"))),
        )
        assertEquals(latest.copy(name = "南疆纪事"), latest.renamed(opened.name, "  南疆纪事　"))
    }

    @Test fun rejectsBlankUnchangedAndStaleNames() {
        val project = Project(name = "南疆")
        assertNull(project.renamed("南疆", " 　"))
        assertNull(project.renamed("南疆", " 南疆 "))
        assertNull(project.renamed("旧名", "新名"))
    }
}
