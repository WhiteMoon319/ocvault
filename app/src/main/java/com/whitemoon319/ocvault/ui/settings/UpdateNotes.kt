package com.whitemoon319.ocvault.ui.settings

import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.em
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.design.Text
import com.whitemoon319.ocvault.ui.text.tr
import org.commonmark.node.*
import org.commonmark.node.Text as Literal
import org.commonmark.parser.Parser
import java.net.URI

@Composable
internal fun UpdateNotes(source: String) {
    val colors = MaterialTheme.colorScheme
    val handler = LocalUriHandler.current
    var unavailable by remember(source) { mutableStateOf<String?>(null) }
    val notes = remember(source, colors, handler) {
        renderNotes(source, colors.primary, colors.surfaceVariant) { url ->
            unavailable = if (runCatching { handler.openUri(url) }.isFailure) url else null
        }
    }
    androidx.compose.material3.Text(notes, Modifier.testTag("update-notes"), style = MaterialTheme.typography.bodyMedium)
    unavailable?.let { url ->
        Text(tr(R.string.up_no_browser), color = colors.error)
        SelectionContainer { Text(url) }
    }
}

private val markdown by lazy { Parser.builder().build() }

// Keep the original release manifest intact. Render only text, never load remote images or execute HTML.
internal fun renderNotes(source: String, accent: Color, surface: Color, open: (String) -> Unit): AnnotatedString {
    val code = SpanStyle(fontFamily = FontFamily.Monospace, background = surface)
    val out = AnnotatedString.Builder()
    fun visit(node: Node, depth: Int) {
        require(depth < 64)
        val start = out.length
        when (node) {
            is Literal -> out.append(node.literal)
            is SoftLineBreak, is HardLineBreak -> out.append("\n")
            is ThematicBreak -> out.append("──────")
            is Code -> out.append(node.literal)
            is FencedCodeBlock -> out.append(node.literal.trimEnd('\n'))
            is IndentedCodeBlock -> out.append(node.literal.trimEnd('\n'))
            is HtmlBlock -> out.append(node.literal)
            is HtmlInline -> out.append(node.literal)
            is BlockQuote -> out.append("│  ")
        }
        var number = (node as? OrderedList)?.markerStartNumber ?: 1
        var child = node.firstChild
        var printed = false
        while (child != null) {
            if (child !is LinkReferenceDefinition) {
                if (printed && child is Block) out.append(if (node is ListBlock || node is ListItem) "\n" else "\n\n")
                if (child is ListItem) out.append(if (node is OrderedList) "${number++}. " else "•  ")
                visit(child, depth + 1)
                printed = true
            }
            child = child.next
        }
        val end = out.length
        if (end == start) return
        val style = when (node) {
            is Heading -> SpanStyle(fontWeight = FontWeight.Bold, fontSize = when (node.level) {
                1 -> 1.4.em
                2 -> 1.25.em
                else -> 1.1.em
            })
            is StrongEmphasis -> SpanStyle(fontWeight = FontWeight.Bold)
            is Emphasis -> SpanStyle(fontStyle = FontStyle.Italic)
            is BlockQuote -> SpanStyle(color = accent)
            is Code, is FencedCodeBlock, is IndentedCodeBlock -> code
            is Link -> {
                val url = node.destination
                val uri = runCatching { URI(url) }.getOrNull() ?: return
                if (!uri.scheme.equals("https", true) || uri.host == null || uri.userInfo != null) return
                out.addLink(LinkAnnotation.Url(url, linkInteractionListener = { open(url) }), start, end)
                SpanStyle(color = accent, textDecoration = TextDecoration.Underline)
            }
            else -> return
        }
        out.addStyle(style, start, end)
    }
    return try {
        visit(markdown.parse(source), 0)
        if (out.length == 0) AnnotatedString(source) else out.toAnnotatedString()
    } catch (_: RuntimeException) {
        AnnotatedString(source)
    }
}
