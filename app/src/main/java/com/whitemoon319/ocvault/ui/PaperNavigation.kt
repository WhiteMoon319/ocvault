package com.whitemoon319.ocvault.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.platform.LocalDensity
import com.whitemoon319.ocvault.ui.components.bottomLabel
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.ui.folio.Mark
import com.whitemoon319.ocvault.ui.folio.symbols
import com.whitemoon319.ocvault.ui.design.Text
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.LocalReduceMotion

@Composable
internal fun PaperNavigation(active: String, rail: Boolean, select: (String) -> Unit) {
    val palette = MaterialTheme.colorScheme
    val index = TABS.indexOfFirst { it.route == active }.coerceAtLeast(0)
    val duration = if (LocalReduceMotion.current) 0 else 180

    @Composable
    fun entry(tab: Tab, modifier: Modifier, widthPx: Float = 0f) {
        val selected = tab.route == active
        val ink = if (selected) palette.primary else palette.onSurfaceVariant
        Column(
            modifier.testTag("section-${tab.route}")
                .selectable(selected, role = Role.Tab) { select(tab.route) }
                .padding(vertical = 9.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
        ) {
            Mark(symbols[TABS.indexOf(tab)], 22.dp, ink)
            val full = tr(tab.labelRes)
            val style = MaterialTheme.typography.labelMedium
            val label = bottomLabel(tab.labelRes, full, widthPx, style)
            Text(label, if (full == label) Modifier else Modifier.clearAndSetSemantics { contentDescription = full },
                color = ink, style = style,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
    if (rail) {
        Column(Modifier.width(80.dp).fillMaxHeight().background(palette.background)
            .systemBarsPadding().verticalScroll(rememberScrollState()).selectableGroup()) {
            TABS.forEach { tab ->
                Box(contentAlignment = Alignment.CenterStart) {
                    entry(tab, Modifier.fillMaxWidth().heightIn(min = 66.dp))
                    if (tab.route == active) Spacer(Modifier.size(3.dp, 32.dp).background(palette.primary))
                }
            }
        }
    } else {
        BoxWithConstraints(Modifier.fillMaxWidth().background(palette.background).navigationBarsPadding()) {
            val span = maxWidth / TABS.size
            val mark by animateDpAsState(span * index + (span - 32.dp) / 2, tween(duration), label = "bookmark")
            Spacer(Modifier.fillMaxWidth().height(1.dp).background(palette.outlineVariant))
            Spacer(Modifier.offset(x = mark).size(32.dp, 3.dp).background(palette.primary))
            val widthPx = with(LocalDensity.current) { span.toPx() }
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).selectableGroup()) {
                TABS.forEach { entry(it, Modifier.weight(1f).heightIn(min = 66.dp).fillMaxHeight(), widthPx) }
            }
        }
    }
}
