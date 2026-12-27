package com.whitemoon319.ocvault.ui.text

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.whitemoon319.ocvault.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LiteraryMapTest {
    @Test fun everyStringUsesItsOwnLiteraryVariantOrFallsBack() {
        val fields = R.string::class.java.fields.filter { it.type == Int::class.javaPrimitiveType }
        val ids = fields.associate { it.name to it.getInt(null) }
        assertTrue(ids.containsKey("rev_try_lit"))
        for ((key, id) in ids) {
            assertEquals(key, ids["${key}_lit"] ?: 0, LiteraryMap.litOf(id))
        }
    }
}
