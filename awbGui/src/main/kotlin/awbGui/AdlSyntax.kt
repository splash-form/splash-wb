package org.splashform.awbGui

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextDecoration
import org.splashform.adlLanguage.Cadl2Tokenizer
import org.splashform.adlLanguage.CadlToken
import org.splashform.adlLanguage.CadlTokenCategory
import org.splashform.workbenchUi.CodeCompletions
import org.splashform.workbenchUi.CodeLanguage
import org.splashform.workbenchUi.StyledSpan
import org.splashform.workbenchUi.codePalette

/**
 * The syntax of a text shown: ADL (of which the definition sections are coloured, see
 * [Cadl2Tokenizer.adlTokens]), cADL (e.g. a `definition.cdl` file), or plain (not coloured).
 */
enum class SourceSyntax {
    ADL,
    CADL,
    PLAIN;

    /** The tokens of [text] in this syntax (none if plain). */
    fun tokens(text: String): List<CadlToken> =
        when (this) {
            ADL -> Cadl2Tokenizer.adlTokens(text)
            CADL -> Cadl2Tokenizer.tokens(text)
            PLAIN -> emptyList()
        }
}

/**
 * A text of fixed [tokens] (e.g. found off the UI thread, see [SourceSyntax.tokens]), coloured
 * in [styles]; read only, with no completions or links.
 */
class TokenColouredText(tokens: List<CadlToken>, styles: Map<CadlTokenCategory, SpanStyle>) : CodeLanguage {

    private val spans: List<StyledSpan> = tokens.mapNotNull { it -> styles[it.category]?.let { style -> StyledSpan(it.start, it.end, style) } }

    override fun spans(text: String): List<StyledSpan> = spans.filter { it -> it.end <= text.length }

    override fun completions(text: String, caret: Int, isExplicit: Boolean): CodeCompletions? = null

    override fun linkAt(text: String, offset: Int): IntRange? = null

    override fun openLink(text: String, offset: Int) {}
}

/**
 * The style of each category of cADL token, in the light or [dark] theme, in the colours of BMML
 * in the BMML IntelliJ plugin ([codePalette]): RM types as class names, attributes (RM
 * properties) as feature names, and operators (functions, really) as those; codes as
 * annotations; literals in magenta; keywords not bold, as in the plugin; punctuation is not
 * coloured.
 */
fun cadlStyles(dark: Boolean): Map<CadlTokenCategory, SpanStyle> {
    val palette = codePalette(dark)
    return mapOf(
        CadlTokenCategory.KEYWORD to SpanStyle(color = palette.keyword),
        CadlTokenCategory.RM_TYPE to SpanStyle(color = palette.type),
        CadlTokenCategory.ATTRIBUTE to SpanStyle(color = palette.declaration),
        CadlTokenCategory.NODE_ID to SpanStyle(color = palette.code),
        CadlTokenCategory.TERM_CODE to SpanStyle(color = palette.code, fontStyle = FontStyle.Italic),
        CadlTokenCategory.ARCHETYPE_ID to SpanStyle(color = palette.type, fontStyle = FontStyle.Italic),
        CadlTokenCategory.STRING to SpanStyle(color = palette.string),
        CadlTokenCategory.REGEX to SpanStyle(color = palette.string, fontStyle = FontStyle.Italic),
        CadlTokenCategory.NUMBER to SpanStyle(color = palette.number),
        CadlTokenCategory.COMMENT to SpanStyle(color = palette.comment),
        CadlTokenCategory.OPERATOR to SpanStyle(color = palette.operator),
        CadlTokenCategory.BAD_CHARACTER to SpanStyle(color = palette.bad, textDecoration = TextDecoration.Underline)
    )
}
