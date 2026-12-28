package com.whitemoon319.ocvault.ui.folio

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The 24-unit ink drawings from the book design. */
internal enum class Glyph(val path: String) {
    Leaf("M3 2h12l5 5v15H3ZM14 2v6h6M6 11h9M6 14h11M6 17h7"),
    Profile("M3 21c1-4 3-6 6-7l4 5 3-5q4 2 5 7H3ZM8 8a4 4 0 1 0 8 0 4 4 0 1 0-8 0M10 4V2h4v2M7 7h10M13 18l-2 3"),
    World("M2 18q2-4 5-6l2 2 5-9 8 13H2M8 18l2-3m2-6 2 2 2-2M5 5a2 2 0 1 0 .01 0"),
    Rel("M12 7a5 5 0 0 0-9 3 5 5 0 0 0 9 3m0 4a5 5 0 0 0 9-3 5 5 0 0 0-9-3M8 5Q7 3 10 3q2 0 2 4 0-4 2-4 3 0 2 2M12 7v10m-2 4 2-4 2 4"),
    Time("M12 21c-4 0-8-4-8-9a8 8 0 1 1 16 0 9 9 0 0 1-8 9ZM12 1v5m9 6h-3M3 12h3m6 6v4m-4-7 4-3 3-5"),
    Write("M4 3h16v18H4zm13 0v18M7 6h6v6H7zm12 1h2m-2 5h2m-2 5h2"),
    Ai("M3 5h18v12h-9l-5 4v-4H3ZM7 9h10M7 13h7"),
    Go("m9 5 7 7-7 7"),
    Next("M3 12h18m-7-7 7 7-7 7"),
    Back("m14 5-7 7 7 7"),
    Down("m5 9 7 7 7-7"),
    Up("m6 15 6-6 6 6"),
    Search("M18 10a7.5 7.5 0 1 1-15 0 7.5 7.5 0 0 1 15 0ZM16 16l5 5"),
    Settings("M3 7h4m4 0h10M3 17h11m4 0h3M9 4l3 3-3 3-3-3ZM16 14l3 3-3 3-3-3Z"),
    Add("M5 12h14M12 5v14"),
    Branch("M6 4v12q0-5 6-5t6-5M4 4a2 2 0 1 1 4 0 2 2 0 1 1-4 0ZM16 4a2 2 0 1 1 4 0 2 2 0 1 1-4 0ZM4 19a2 2 0 1 1 4 0 2 2 0 1 1-4 0Z"),
    Map("M2 6l7-3 6 3 7-3v15l-7 3-6-3-7 3V6Zm7-3v15m6-12v15"),
    Eyes("M2 12q10-15 20 0-10 15-20 0ZM15 12a3 3 0 1 1-6 0 3 3 0 0 1 6 0Z"),
    Ink("M6 15 18 3l3 3L9 18l-6 2 2-6Zm9-9 3 3M13 20h8"),
    Close("M5 5l14 14M19 5 5 19"),
    Tools("M4 12h.3M12 12h.3M20 12h.3")
}

@Composable
internal fun Mark(glyph: Glyph, size: Dp = 21.dp, color: Color = MaterialTheme.colorScheme.onBackground) {
    val path = remember(glyph) { androidx.core.graphics.PathParser.createPathFromPathData(glyph.path).asComposePath() }
    Canvas(Modifier.size(size)) {
        scale(this.size.width / 24f, pivot = Offset.Zero) {
            drawPath(path, color, style = Stroke(if (glyph == Glyph.Tools) 3f else 1.45f,
                cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}
