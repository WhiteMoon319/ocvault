package com.whitemoon319.ocvault.ui.relation

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import com.whitemoon319.ocvault.data.model.RelationTypeStyle
import com.whitemoon319.ocvault.data.model.defaultRelationColorToken
import com.whitemoon319.ocvault.data.model.defaultRelationLineStyle

/**
 * 关系类型样式 → 主题色。
 *
 * 颜色用主题角色而不是写死 ARGB：浅色 / 深色 / 纯黑三套主题下都能读。
 * 令牌名见 `RELATION_COLOR_TOKENS`（pink / amber / red / violet / teal / blue / gray）。
 */
internal fun relationTokenColor(token: String, scheme: ColorScheme): Color = when (token) {
    "pink" -> scheme.tertiary
    "amber" -> scheme.secondary
    "red" -> scheme.error
    "violet" -> scheme.primary
    "teal" -> scheme.secondaryContainer
    "blue" -> scheme.primaryContainer
    else -> scheme.outline
}

/** 旧接口：按类型名套内置默认令牌（兼容未改样式的调用方）。 */
internal fun relationTypeColor(types: List<String>, scheme: ColorScheme): Color {
    val first = types.firstOrNull { it.isNotBlank() } ?: return scheme.outline
    return relationTokenColor(defaultRelationColorToken(first), scheme)
}

/** 按样式表取颜色：有首选类型就取其样式，没有就回退中性灰。 */
internal fun relationTypeColor(types: List<String>, scheme: ColorScheme, styles: Map<String, RelationTypeStyle>): Color {
    val first = types.firstOrNull { it.isNotBlank() } ?: return scheme.outline
    val token = styles[first]?.colorToken?.takeIf { it.isNotBlank() } ?: defaultRelationColorToken(first)
    return relationTokenColor(token, scheme)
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

/** 线型的中文/英文资源名留给 UI；这里只给一个稳定的标识。 */
internal val StrokeCapForRelations: StrokeCap = StrokeCap.Round
