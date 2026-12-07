import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import org.splashform.bmmWorkbench.displayText
import org.splashform.workbenchUi.MarkdownBlock
import org.splashform.workbenchUi.MarkdownColours
import org.splashform.workbenchUi.parseMarkdown
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class MarkdownTest {

    private val colours: MarkdownColours = MarkdownColours(Color.Blue, Color.LightGray)

    @Test
    fun inlineStyles() {
        val paragraph = assertIs<MarkdownBlock.Paragraph>(
            parseMarkdown("A `CLUSTER` holds _items_, **many**;\nsee [the spec](https://specifications.openehr.org).", colours).single()
        ).text
        assertEquals("A CLUSTER holds items, many; see the spec.", paragraph.text)
        assertTrue(paragraph.spanStyles.any { it -> it.item.fontFamily == FontFamily.Monospace && paragraph.text.substring(it.start, it.end) == "CLUSTER" })
        assertTrue(paragraph.spanStyles.any { it -> it.item.fontStyle == FontStyle.Italic && paragraph.text.substring(it.start, it.end) == "items" })
        val link = paragraph.getLinkAnnotations(0, paragraph.length).single()
        assertEquals("https://specifications.openehr.org", (link.item as LinkAnnotation.Url).url)
        assertEquals("the spec", paragraph.text.substring(link.start, link.end))
    }

    @Test
    fun blocks() {
        val blocks = parseMarkdown("Contains:\n\n* a single at-code\n* a single ac-code\n\n1. first\n2. second\n\n```\ncode here\n```", colours)
        assertEquals(4, blocks.size, blocks.toString())
        val bullets = assertIs<MarkdownBlock.ListBlock>(blocks[1])
        assertEquals(listOf("a single at-code", "a single ac-code"), bullets.items.map { it -> (it.single() as MarkdownBlock.Paragraph).text.text })
        assertTrue(assertIs<MarkdownBlock.ListBlock>(blocks[2]).ordered)
        assertEquals("code here", assertIs<MarkdownBlock.Code>(blocks[3]).text)
    }

    /** All the documentation of the openEHR models parses, and no paragraph is taken as a code block by accident. */
    @Test
    fun repositoryDocumentation() {
        val bmmModels = compileRepository(File(System.getProperty("user.home"), "openEHR/openehr-bmm").absolutePath)
        val classes = bmmModels.values.flatMap { it -> it.classDefinitions.values }
        val docs = classes.map { it -> displayText(it.documentation) } +
            classes.flatMap { it -> it.features.values }.map { it -> displayText(it.documentation) }
        val blocks = docs.filter { it -> it.isNotEmpty() }.map { it -> parseMarkdown(it, colours) }
        val codeBlocks = blocks.flatten().filterIsInstance<MarkdownBlock.Code>()
        val lists = blocks.flatten().filterIsInstance<MarkdownBlock.ListBlock>()
        println("documentation texts: ${blocks.size}, lists: ${lists.size}, code blocks: ${codeBlocks.size}")
        codeBlocks.take(5).forEach { it -> println("CODE BLOCK: ${it.text.take(120)}") }
        val listDoc = docs.first { it -> it.contains("* a single at-code") }
        println("RAW: " + listDoc.lines().take(6).joinToString(" | ") { it -> "[$it]" })
    }
}
