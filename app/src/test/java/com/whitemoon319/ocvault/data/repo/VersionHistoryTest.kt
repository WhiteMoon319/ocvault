package com.whitemoon319.ocvault.data.repo

import com.whitemoon319.ocvault.data.db.ItemEntity
import com.whitemoon319.ocvault.data.db.ItemVersionEntity
import com.whitemoon319.ocvault.data.sync.PayloadDelta
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VersionHistoryTest {
    private val before = """{"name":"before"}"""
    private val after = """{"name":"after"}"""
    private val anchor = ItemVersionEntity(
        "local", "id", 1, anchor = true, template = before,
        data = PayloadDelta.encodeAnchor(PayloadDelta.flat(before)),
    )
    private val patch = ItemVersionEntity(
        "local", "id", 2,
        data = PayloadDelta.encodePatch(PayloadDelta.diff(PayloadDelta.flat(before), PayloadDelta.flat(after))),
    )

    @Test fun reconstructsRequestedVersion() {
        val chain = listOf(anchor, patch)
        assertEquals(before, replay(chain, 1)?.second)
        assertEquals(after, replay(chain, 2)?.second)
        assertNull(replay(chain, 3))
    }

    @Test fun rejectsMissingOrBrokenRows() {
        assertNull(replay(listOf(patch), 2))
        assertNull(replay(listOf(anchor, patch.copy(seq = 3)), 3))
        for (bad in listOf("invalid", "{}", """{"set":{},"del":[1]}""")) {
            assertNull(replay(listOf(anchor, patch.copy(data = bad)), 2))
        }
        assertNull(replay(listOf(anchor.copy(template = after)), 1))
    }

    @Test fun laterAnchorIsIndependent() {
        val chain = listOf(patch.copy(data = "bad"), anchor.copy(seq = 3))
        assertEquals(before, replay(chain, 3)?.second)
    }

    @Test fun rejectsDeletedOrModifiedRecordAfterPreview() {
        val item = ItemEntity("local", "id", "oc", payload = before)
        assertEquals(true, item.canRestoreFromPreview(before))
        assertEquals(false, item.copy(deleted = true).canRestoreFromPreview(before))
        assertEquals(false, item.copy(payload = after).canRestoreFromPreview(before))
    }
}
