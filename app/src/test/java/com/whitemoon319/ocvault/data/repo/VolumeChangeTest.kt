package com.whitemoon319.ocvault.data.repo

import com.whitemoon319.ocvault.data.model.Project
import com.whitemoon319.ocvault.data.model.Volume
import org.junit.Assert.assertEquals
import org.junit.Test

class VolumeChangeTest {
    @Test fun renameRemoveAndMergePreserveOtherVolumes() {
        val p = Project(volumes = listOf(Volume("a"), Volume("b")))
        assertEquals(listOf("c", "b"), p.changeVolume("a", "c").volumes.map { it.name })
        assertEquals(p.volumes.drop(1), p.changeVolume("a", "").volumes)
        assertEquals(p.volumes.drop(1), p.changeVolume("a", "b").volumes)
    }
}
