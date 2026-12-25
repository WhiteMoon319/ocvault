package com.whitemoon319.ocvault.ui.relation

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import com.whitemoon319.ocvault.data.model.Relation
import com.whitemoon319.ocvault.data.model.RelationDirection
import com.whitemoon319.ocvault.data.model.RelationTypeStyle
import com.whitemoon319.ocvault.data.model.defaultRelationColorToken
import com.whitemoon319.ocvault.data.model.defaultRelationLineStyle

/**
 * 关系类型样式 → 颜色。
 *
 * 这里不用 MaterialTheme 的 primary/secondary/tertiary —— 本项目的主题色只有
 * 苔绿、赭石、红三个色相，secondary / secondaryContainer 在浅色主题下是近中性灰
 * （`LightOnSurfaceVariant` / `LightSurfaceVariant`），拿来当分类色会「琥珀 = 灰」、
 * 「青 = 灰」、线几乎看不见。分类色必须是可分辨的色相，所以给每个令牌一对固定的
 * 浅 / 深取值（和角色主色 PRESET_COLORS 同一套做法），用 LocalDarkTheme 切换。
 */
private val LightTokens = mapOf(
    "pink" to Color(0xFFC2607F),
    "amber" to Color(0xFFB7791F),
    "red" to Color(0xFFCC3B33),
    "violet" to Color(0xFF7C5BB0),
    "teal" to Color(0xFF2E8B84),
    "blue" to Color(0xFF4A7FB5),
    "gray" to Color(0xFF8A857E),
)

private val DarkTokens = mapOf(
    "pink" to Color(0xFFE79AB1),
    "amber" to Color(0xFFE0B25C),
    "red" to Color(0xFFFF6B60),
    "violet" to Color(0xFFB79CEA),
    "teal" to Color(0xFF5FC7BC),
    "blue" to Color(0xFF7FB2E5),
    "gray" to Color(0xFFA19B95),
)

/** 令牌 → 颜色。未知令牌回退中性灰（不崩、不误配）。 */
internal fun relationTokenColor(token: String, isDark: Boolean): Color {
    val table = if (isDark) DarkTokens else LightTokens
    return table[token] ?: table.getValue("gray")
}

/** 按样式表取颜色：有首选类型就取其样式，没有就回退中性灰。 */
internal fun relationTypeColor(
    types: List<String>,
    isDark: Boolean,
    styles: Map<String, RelationTypeStyle> = emptyMap(),
): Color {
    val first = types.firstOrNull { it.isNotBlank() } ?: return relationTokenColor("gray", isDark)
    val token = styles[first]?.colorToken?.takeIf { it.isNotBlank() } ?: defaultRelationColorToken(first)
    return relationTokenColor(token, isDark)
}

/** 线型 → PathEffect（实线返回 null）。 */
internal fun relationLineEffect(lineStyle: String): PathEffect? = when (lineStyle) {
    "dashed" -> PathEffect.dashPathEffect(floatArrayOf(14f, 9f), 0f)
    "dotted" -> PathEffect.dashPathEffect(floatArrayOf(2.5f, 7f), 0f)
    else -> null
}

/** 图例 / 画布共用：取某个类型的最终线型。 */
internal fun relationLineStyleOf(type: String, styles: Map<String, RelationTypeStyle>): String =
    styles[type]?.lineStyle?.takeIf { it.isNotBlank() } ?: defaultRelationLineStyle(type)

/** Project order for both legends; recover any labels absent from the style map. */
internal fun legendTypes(relations: List<Relation>, order: Collection<String>): List<Pair<String, RelationDirection>> {
    val used = linkedMapOf<String, RelationDirection>()
    for (r in relations) for (name in r.typeList) {
        if (name.isNotBlank()) used.putIfAbsent(name, r.direction)
    }
    return (order + used.keys).distinct().mapNotNull { name -> used[name]?.let { name to it } }
}
