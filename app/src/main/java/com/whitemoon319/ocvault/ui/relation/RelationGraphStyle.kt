package com.whitemoon319.ocvault.ui.relation

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color

/**
 * Theme-aware defaults for relation categories.
 *
 * The mapping intentionally uses theme roles instead of raw ARGB values. It
 * keeps light and dark mode readable until persisted, user-editable palettes
 * are introduced in the relation type model.
 */
internal fun relationTypeColor(types: List<String>, scheme: ColorScheme): Color {
    val text = types.joinToString("、")
    return when {
        text.containsAny("恋人", "暗恋", "挚友") -> scheme.tertiary
        text.containsAny("亲属", "师徒") -> scheme.secondary
        text.containsAny("宿敌", "仇人", "对手", "敌对") -> scheme.error
        text.containsAny("利用", "服从", "统治") -> scheme.primary
        text.containsAny("守护", "同伴", "朋友") -> scheme.secondary
        else -> scheme.outline
    }
}

private fun String.containsAny(vararg values: String): Boolean = values.any { contains(it) }
