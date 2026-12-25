package com.whitemoon319.ocvault.ui.relation

import com.whitemoon319.ocvault.data.model.*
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

    @Test fun projectOrderAppliesToVisibleStagesWithoutChangingPrimaryColorOrDroppingUnknownLabels() {
        val a = Relation("a", "p", direction = RelationDirection.Mutual,
            phases = listOf(RelationPhase(name = "反目", since = Stamp(year = 630))))
        val b = Relation("b", "p").withTypes(listOf("孤名", "师徒"))
        val axis = Timeline("p")
        val index = BondIndex(axis)
        val at = requireNotNull(index.history(a).at(requireNotNull(index.key(Stamp(year = 631)))))
        val order = listOf("朋友", "师徒", "反目")
        val styles = Settings().relationTypeStyleMap("p", order)
        assertEquals(listOf("师徒", "反目", "孤名"), legendTypes(listOf(at, b), styles.keys).map { it.first })
        assertEquals(RelationDirection.Mutual, legendTypes(listOf(at, b), styles.keys)[1].second)
        assertEquals("孤名", b.typeList.first())
        assertEquals(listOf("朋友", "师徒", "孤名"), legendTypes(listOf(a, b), styles.keys).map { it.first })
    }
}
