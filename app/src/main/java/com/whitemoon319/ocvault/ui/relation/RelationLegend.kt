package com.whitemoon319.ocvault.ui.relation

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.Relation
import com.whitemoon319.ocvault.data.model.RelationDirection
import com.whitemoon319.ocvault.data.model.RelationTypeStyle
import com.whitemoon319.ocvault.ui.design.Card
import com.whitemoon319.ocvault.ui.design.Icon
import com.whitemoon319.ocvault.ui.design.Text
import com.whitemoon319.ocvault.ui.graph.GraphEdgeDirection
import com.whitemoon319.ocvault.ui.graph.drawGraphEdge
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.Spacing

internal fun toggleRelationTypeFilter(selected: Set<String>, type: String): Set<String> =
    if (type in selected) selected - type else selected + type

/**
 * Compact, opt-in legend for the graph. The graph remains the primary content
 * on a phone, while the legend keeps the colour and direction vocabulary
 * discoverable when the author needs it.
 */
@Composable
internal fun RelationLegend(
    relations: List<Relation>,
    selectedTypes: Set<String> = emptySet(),
    onToggleType: (String) -> Unit = {},
    /** 类型 → 样式（颜色令牌 / 线型），缺省用内置默认 */
    typeStyles: Map<String, RelationTypeStyle> = emptyMap(),
    modifier: Modifier = Modifier,
) {
    val typeDirections = remember(relations) {
        buildMap<String, RelationDirection> {
            relations.forEach { relation ->
                relation.typeList.forEach { type ->
                    if (type.isNotBlank()) putIfAbsent(type, relation.direction)
                }
            }
        }.toList()
    }
    if (typeDirections.isEmpty()) return

    val isDark = com.whitemoon319.ocvault.ui.theme.LocalDarkTheme.current
    var expanded by remember { mutableStateOf(false) }
    Card(modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.tight)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    tr(R.string.rel_legend),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    tr(R.string.rel_legend_count, typeDirections.size),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(Spacing.xs))
                Icon(
                    if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
            if (expanded) {
                Spacer(Modifier.height(Spacing.tight))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    typeDirections.forEach { (type, direction) ->
                        LegendTypeRow(
                            type = type,
                            direction = direction,
                            selected = type in selectedTypes,
                            color = relationTokenColor(
                                typeStyles[type]?.colorToken ?: com.whitemoon319.ocvault.data.model.defaultRelationColorToken(type),
                                isDark,
                            ),
                            lineStyle = relationLineStyleOf(type, typeStyles),
                            onClick = { onToggleType(type) },
                        )
                    }
                }
                Spacer(Modifier.height(Spacing.xs))
                Text(
                    tr(R.string.rel_legend_direction),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                    modifier = Modifier.padding(top = Spacing.xs),
                ) {
                    LegendDirection(GraphEdgeDirection.Forward, tr(R.string.rel_direction_directed))
                    LegendDirection(GraphEdgeDirection.Mutual, tr(R.string.rel_direction_mutual))
                    LegendDirection(GraphEdgeDirection.None, tr(R.string.rel_direction_undirected))
                }
            }
        }
    }
}

@Composable
private fun LegendTypeRow(
    type: String,
    direction: RelationDirection,
    selected: Boolean,
    color: Color,
    lineStyle: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LegendLine(
            direction = direction.toGraphDirection(),
            color = color,
            pathEffect = relationLineEffect(lineStyle),
        )
        Spacer(Modifier.width(Spacing.sm))
        Text(
            type,
            style = MaterialTheme.typography.bodySmall,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Icon(
                Icons.Outlined.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun LegendDirection(direction: GraphEdgeDirection, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        LegendLine(direction, MaterialTheme.colorScheme.onSurfaceVariant)
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun LegendLine(
    direction: GraphEdgeDirection,
    color: Color,
    pathEffect: androidx.compose.ui.graphics.PathEffect? = null,
) {
    Canvas(Modifier.width(42.dp).height(18.dp)) {
        drawGraphEdge(
            start = Offset(3f, size.height / 2f),
            end = Offset(size.width - 3f, size.height / 2f),
            direction = direction,
            color = color,
            strokeWidth = 2f,
            arrowLength = 6f,
            arrowWidth = 3f,
            pathEffect = pathEffect,
        )
    }
}

private fun RelationDirection.toGraphDirection(): GraphEdgeDirection = when (this) {
    RelationDirection.Directed -> GraphEdgeDirection.Forward
    RelationDirection.Mutual -> GraphEdgeDirection.Mutual
    RelationDirection.Undirected -> GraphEdgeDirection.None
}
