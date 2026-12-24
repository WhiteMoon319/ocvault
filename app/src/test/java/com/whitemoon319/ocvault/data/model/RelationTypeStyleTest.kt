package com.whitemoon319.ocvault.data.model

import org.junit.Assert.assertEquals
import org.junit.Test

class RelationTypeStyleTest {
    @Test
    fun builtInCategoriesMapToDefaultColorTokens() {
        assertEquals("pink", defaultRelationColorToken("恋人"))
        assertEquals("amber", defaultRelationColorToken("亲属"))
        assertEquals("red", defaultRelationColorToken("宿敌"))
        assertEquals("violet", defaultRelationColorToken("利用"))
        assertEquals("teal", defaultRelationColorToken("守护"))
        assertEquals("blue", defaultRelationColorToken("同阵营"))
        assertEquals("gray", defaultRelationColorToken("自定义"))
    }

    @Test
    fun builtInLineStyles() {
        assertEquals("dashed", defaultRelationLineStyle("利用"))
        assertEquals("dotted", defaultRelationLineStyle("同组织"))
        assertEquals("solid", defaultRelationLineStyle("恋人"))
    }

    @Test
    fun overrideTakesPrecedenceAndFallsBackToDefaults() {
        val settings = Settings(
            relationTypeStyles = mapOf(
                "p1" to mapOf("朋友" to RelationTypeStyle(colorToken = "violet", lineStyle = "dotted")),
            ),
        )

        val styled = settings.relationTypeStyle("p1", "朋友")
        assertEquals("violet", styled.colorToken)
        assertEquals("dotted", styled.lineStyle)

        // 另一个企划没有覆盖，走内置默认
        val other = settings.relationTypeStyle("p2", "朋友")
        assertEquals("teal", other.colorToken)
        assertEquals("solid", other.lineStyle)
    }

    @Test
    fun unknownTokenValuesAreIgnored() {
        val settings = Settings(
            relationTypeStyles = mapOf(
                "p1" to mapOf("朋友" to RelationTypeStyle(colorToken = "rainbow", lineStyle = "zigzag")),
            ),
        )

        val style = settings.relationTypeStyle("p1", "朋友")
        assertEquals(defaultRelationColorToken("朋友"), style.colorToken)
        assertEquals(defaultRelationLineStyle("朋友"), style.lineStyle)
    }

    @Test
    fun styleMapCoversOnlyRequestedTypes() {
        val settings = Settings()
        val map = settings.relationTypeStyleMap("p1", listOf("恋人", " ", "宿敌"))

        assertEquals(setOf("恋人", "宿敌"), map.keys)
        assertEquals("pink", map.getValue("恋人").colorToken)
    }
}
