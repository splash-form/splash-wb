package org.splashform.workbenchUi

import androidx.compose.ui.graphics.Color

/**
 * The colours of the kinds of token of the languages shown in a [CodeEditor] (e.g. BMML, cADL),
 * the same for all of them, so that they look alike, and like the BMML IntelliJ plugin: the
 * colours of the IntelliJ keys its highlighter uses, in IntelliJ's (2025) default Light and Dark
 * schemes ([LIGHT], [DARK], see [codePalette]), except for its own colour of literals (magenta),
 * and of types (class names), for which those schemes have no colour of their own: a blue a little
 * darker than that of feature names. In [DARK], the blues (types, feature names, operators) and
 * comments are lighter than IntelliJ's, for legibility.
 */
class CodePalette(
    keyword: Color,
    type: Color,
    declaration: Color,
    string: Color,
    number: Color,
    code: Color,
    comment: Color,
    notice: Color,
    operator: Color,
    bad: Color
) {
    val keyword: Color = keyword

    /** Types (e.g. class names). */
    val type: Color = type

    /** Names of features (e.g. RM properties): IntelliJ's colour of function declarations. */
    val declaration: Color = declaration

    val string: Color = string

    /** Numbers and other literal values (but strings): the plugin's magenta, as strings. */
    val number: Color = number

    /** Codes (e.g. the node ids and term codes of archetypes): IntelliJ's colour of annotations. */
    val code: Color = code

    val comment: Color = comment

    /** Header blocks (e.g. at the top of a file). */
    val notice: Color = notice

    /** Operators (functions, really): the colour of feature names, as in the plugin. */
    val operator: Color = operator

    /** Text not recognised. */
    val bad: Color = bad

    companion object {
        // before the palettes, which use it
        /** The colour of the literal values (strings, numbers) of the BMML plugin, in both themes. */
        private val LITERAL: Color = Color(0xFFCC00CC)

        val LIGHT: CodePalette = CodePalette(
            keyword = Color(0xFF0033B3),
            type = Color(0xFF0B4F8A),
            declaration = Color(0xFF00627A),
            string = LITERAL,
            number = LITERAL,
            code = Color(0xFF9E880D),
            comment = Color(0xFF8C8C8C),
            notice = Color(0xFF8C8C8C),
            operator = Color(0xFF00627A),
            bad = Color(0xFFF50000)
        )

        val DARK: CodePalette = CodePalette(
            keyword = Color(0xFFCF8E6D),
            type = Color(0xFF6AAAEE),
            declaration = Color(0xFF8CC4FA),
            string = LITERAL,
            number = LITERAL,
            code = Color(0xFFB3AE60),
            comment = Color(0xFF9EA2A9),
            notice = Color(0xFF7A7E85),
            operator = Color(0xFF8CC4FA),
            bad = Color(0xFFF75464)
        )
    }
}

/** The [CodePalette] of the [dark] or light theme. */
fun codePalette(dark: Boolean): CodePalette = if (dark) CodePalette.DARK else CodePalette.LIGHT
