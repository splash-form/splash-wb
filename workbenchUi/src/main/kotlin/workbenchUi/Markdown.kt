package org.splashform.workbenchUi

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import org.intellij.markdown.IElementType
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.ast.getTextInNode
import org.intellij.markdown.flavours.gfm.GFMElementTypes
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.flavours.gfm.GFMTokenTypes
import org.intellij.markdown.parser.MarkdownParser

/**
 * Rendering of Markdown (GitHub flavour) text: paragraphs, bullet and numbered lists (nested),
 * headings, block quotes, code blocks and rules; inline, code, emphasis, strong emphasis,
 * strike-through and links. Other constructs (e.g. tables, HTML) are shown as their text.
 */

// ---- Model ----

/** A block of a Markdown text, with its inline text styled (see [parseMarkdown]). */
sealed class MarkdownBlock {

    data class Paragraph(val text: AnnotatedString) : MarkdownBlock()

    data class Heading(val level: Int, val text: AnnotatedString) : MarkdownBlock()

    /** A list; each item is a list of blocks. [start] is the number of the first item if [ordered]. */
    data class ListBlock(val ordered: Boolean, val start: Int, val items: List<List<MarkdownBlock>>) : MarkdownBlock()

    data class Quote(val blocks: List<MarkdownBlock>) : MarkdownBlock()

    data class Code(val text: String) : MarkdownBlock()

    data object Rule : MarkdownBlock()
}

/** The colours of the inline parts of Markdown that have their own. */
data class MarkdownColours(val link: Color, val codeBackground: Color)

/** The blocks of [markdown], with inline code and links coloured as in [colours]. */
fun parseMarkdown(markdown: String, colours: MarkdownColours): List<MarkdownBlock> {
    val tree = MarkdownParser(GFMFlavourDescriptor()).buildMarkdownTreeFromString(markdown)
    return MarkdownConverter(markdown, colours).blocks(tree.children)
}

// ---- View ----

/**
 * [markdown] rendered as blocks, in [style] (the base style of its text). Links can be clicked
 * (they open in the browser); within a SelectionContainer, the text can be selected.
 */
@Composable
fun MarkdownText(markdown: String, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.bodyMedium) {
    val colours = MarkdownColours(
        link = MaterialTheme.colorScheme.primary,
        codeBackground = MaterialTheme.colorScheme.onSurface.copy(alpha = CODE_BACKGROUND_ALPHA)
    )
    val blocks = remember(markdown, colours) { parseMarkdown(markdown, colours) }
    Blocks(blocks, modifier, style)
}

@Composable
private fun Blocks(blocks: List<MarkdownBlock>, modifier: Modifier, style: TextStyle) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(BLOCK_SPACING.dp)) {
        blocks.forEach { it -> Block(it, style) }
    }
}

@Composable
private fun Block(block: MarkdownBlock, style: TextStyle) {
    when (block) {
        is MarkdownBlock.Paragraph -> Text(block.text, style = style)
        is MarkdownBlock.Heading -> Text(
            block.text,
            style = style.copy(fontWeight = FontWeight.Bold, fontSize = style.fontSize * headingScale(block.level))
        )
        is MarkdownBlock.ListBlock -> Column(verticalArrangement = Arrangement.spacedBy(LIST_ITEM_SPACING.dp)) {
            block.items.forEachIndexed { index, item ->
                Row {
                    Text(
                        if (block.ordered) "${block.start + index}." else BULLET,
                        modifier = Modifier.width(LIST_MARKER_WIDTH.dp),
                        style = style
                    )
                    Blocks(item, Modifier, style)
                }
            }
        }
        is MarkdownBlock.Quote -> Row {
            Box(Modifier.width(3.dp).padding(vertical = 2.dp).background(MaterialTheme.colorScheme.outlineVariant)) {}
            Blocks(block.blocks, Modifier.padding(start = 8.dp), style.copy(color = MaterialTheme.colorScheme.onSurfaceVariant))
        }
        is MarkdownBlock.Code -> Text(
            block.text,
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = CODE_BACKGROUND_ALPHA), RoundedCornerShape(4.dp))
                .padding(horizontal = 8.dp, vertical = 4.dp),
            fontFamily = FontFamily.Monospace,
            style = style
        )
        MarkdownBlock.Rule -> HorizontalDivider(Modifier.padding(vertical = 4.dp))
    }
}

private fun headingScale(level: Int): Float =
    when (level) {
        1 -> 1.4f
        2 -> 1.25f
        3 -> 1.1f
        else -> 1.0f
    }

private const val BULLET: String = "•"
private const val LIST_MARKER_WIDTH: Int = 18
private const val BLOCK_SPACING: Int = 6
private const val LIST_ITEM_SPACING: Int = 2
private const val CODE_BACKGROUND_ALPHA: Float = 0.08f

// ---- Conversion from the syntax tree ----

/** Converts the syntax tree of [source] (Markdown) to [MarkdownBlock]s. */
private class MarkdownConverter(source: String, colours: MarkdownColours) {

    val source: String = source

    val colours: MarkdownColours = colours

    fun blocks(nodes: List<ASTNode>): List<MarkdownBlock> = nodes.mapNotNull { it -> block(it) }

    private fun block(node: ASTNode): MarkdownBlock? =
        when (val type = node.type) {
            MarkdownElementTypes.PARAGRAPH -> MarkdownBlock.Paragraph(inline(node.children))
            MarkdownElementTypes.UNORDERED_LIST, MarkdownElementTypes.ORDERED_LIST -> listBlock(node, type == MarkdownElementTypes.ORDERED_LIST)
            MarkdownElementTypes.BLOCK_QUOTE -> MarkdownBlock.Quote(blocks(node.children))
            MarkdownElementTypes.CODE_FENCE -> MarkdownBlock.Code(codeText(node, MarkdownTokenTypes.CODE_FENCE_CONTENT))
            MarkdownElementTypes.CODE_BLOCK -> MarkdownBlock.Code(codeText(node, MarkdownTokenTypes.CODE_LINE))
            MarkdownTokenTypes.HORIZONTAL_RULE -> MarkdownBlock.Rule
            in HEADINGS -> MarkdownBlock.Heading(
                HEADINGS.indexOf(type) % ATX_LEVELS + 1,
                inline(node.children.filter { it -> it.type in HEADING_CONTENTS }.flatMap { it -> it.children.ifEmpty { listOf(it) } }.trimWhiteSpace())
            )
            // blank lines, list markers, quote markers
            MarkdownTokenTypes.EOL, MarkdownTokenTypes.WHITE_SPACE, MarkdownTokenTypes.LIST_BULLET,
            MarkdownTokenTypes.LIST_NUMBER, MarkdownTokenTypes.BLOCK_QUOTE -> null
            // anything else (e.g. a table, HTML): its text
            else -> text(node).trim().takeIf { it -> it.isNotEmpty() }?.let { it -> MarkdownBlock.Paragraph(AnnotatedString(it)) }
        }

    private fun listBlock(node: ASTNode, ordered: Boolean): MarkdownBlock {
        val items = node.children.filter { it -> it.type == MarkdownElementTypes.LIST_ITEM }
        val start = items.firstOrNull()
            ?.children?.firstOrNull { it -> it.type == MarkdownTokenTypes.LIST_NUMBER }
            ?.let { it -> text(it).trim().trimEnd('.', ')').toIntOrNull() } ?: 1
        return MarkdownBlock.ListBlock(ordered, start, items.map { it -> blocks(it.children) })
    }

    private fun codeText(node: ASTNode, contentType: IElementType): String =
        node.children
            .filter { it -> it.type == contentType || it.type == MarkdownTokenTypes.EOL }
            .joinToString("") { it -> text(it) }
            .trim('\n')

    // ---- Inline ----

    private fun inline(nodes: List<ASTNode>): AnnotatedString =
        buildAnnotatedString { nodes.forEach { it -> appendInline(it) } }

    private fun AnnotatedString.Builder.appendInline(node: ASTNode) {
        when (node.type) {
            MarkdownElementTypes.CODE_SPAN -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = colours.codeBackground)) {
                append(text(node).trim('`').removeSurrounding(" "))
            }
            MarkdownElementTypes.EMPH -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                node.children.drop(1).dropLast(1).forEach { it -> appendInline(it) }
            }
            MarkdownElementTypes.STRONG -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                node.children.drop(2).dropLast(2).forEach { it -> appendInline(it) }
            }
            GFMElementTypes.STRIKETHROUGH -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                node.children.drop(2).dropLast(2).forEach { it -> appendInline(it) }
            }
            MarkdownElementTypes.INLINE_LINK -> {
                val label = node.children.firstOrNull { it -> it.type == MarkdownElementTypes.LINK_TEXT }
                    ?.children?.drop(1)?.dropLast(1).orEmpty()
                val destination = node.children.firstOrNull { it -> it.type == MarkdownElementTypes.LINK_DESTINATION }?.let { it -> text(it) }
                when (destination) {
                    null -> label.forEach { it -> appendInline(it) }
                    else -> withLink(link(destination)) { label.forEach { it -> appendInline(it) } }
                }
            }
            MarkdownElementTypes.AUTOLINK -> text(node).removeSurrounding("<", ">").let { url ->
                withLink(link(url)) { append(url) }
            }
            GFMTokenTypes.GFM_AUTOLINK -> text(node).let { url -> withLink(link(url)) { append(url) } }
            MarkdownTokenTypes.EOL -> append(' ')
            MarkdownTokenTypes.HARD_LINE_BREAK -> append('\n')
            else -> when {
                node.children.isEmpty() -> append(text(node))
                else -> node.children.forEach { it -> appendInline(it) }
            }
        }
    }

    private fun link(url: String): LinkAnnotation =
        LinkAnnotation.Url(url, TextLinkStyles(SpanStyle(color = colours.link, textDecoration = TextDecoration.Underline)))

    private fun text(node: ASTNode): String = node.getTextInNode(source).toString()

    private fun List<ASTNode>.trimWhiteSpace(): List<ASTNode> =
        dropWhile { it -> it.type == MarkdownTokenTypes.WHITE_SPACE }.dropLastWhile { it -> it.type == MarkdownTokenTypes.WHITE_SPACE }

    companion object {
        private const val ATX_LEVELS: Int = 6

        /** ATX headings of levels 1 to 6, then setext headings of levels 1 and 2. */
        private val HEADINGS: List<IElementType> = listOf(
            MarkdownElementTypes.ATX_1, MarkdownElementTypes.ATX_2, MarkdownElementTypes.ATX_3,
            MarkdownElementTypes.ATX_4, MarkdownElementTypes.ATX_5, MarkdownElementTypes.ATX_6,
            MarkdownElementTypes.SETEXT_1, MarkdownElementTypes.SETEXT_2
        )

        private val HEADING_CONTENTS: Set<IElementType> = setOf(MarkdownTokenTypes.ATX_CONTENT, MarkdownTokenTypes.SETEXT_CONTENT)
    }
}
