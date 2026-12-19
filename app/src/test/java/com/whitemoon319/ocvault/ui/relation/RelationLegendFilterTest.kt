package com.whitemoon319.ocvault.ui.relation

import org.junit.Assert.assertEquals
import org.junit.Test

class RelationLegendFilterTest {
    @Test
    fun clickingTypeAddsItToTheMultiFilter() {
        assertEquals(setOf("恋人"), toggleRelationTypeFilter(emptySet(), "恋人"))
    }

    @Test
    fun clickingSelectedTypeRemovesIt() {
        assertEquals(
            setOf("亲属"),
            toggleRelationTypeFilter(setOf("恋人", "亲属"), "恋人"),
        )
    }
}
