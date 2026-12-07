package org.splashform.bmmWorkbench

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.splashform.bmmLanguage.BmmlCompletion
import org.splashform.bmmLanguage.BmmlCompletionContext
import org.splashform.bmmLanguage.BmmlCompletionKind
import org.splashform.bmmLanguage.BmmlToken
import org.splashform.bmmLanguage.BmmlTokenCategory
import org.splashform.bmmLanguage.BmmlTokenizer
import org.splashform.bmmModel.metaModel.feature.BmmFeature
import org.splashform.bmmModel.metaModel.metaClass.BmmClass
import org.splashform.bmmUi.BmmIcons
import org.splashform.grammarUtils.LogLevel
import org.splashform.workbenchUi.CodeCompletion
import org.splashform.workbenchUi.CodeCompletions
import org.splashform.workbenchUi.CodeEditor
import org.splashform.workbenchUi.CodeEditorPosition
import org.splashform.workbenchUi.CodeEditorState
import org.splashform.workbenchUi.CodeLanguage
import org.splashform.workbenchUi.LineMark
import org.splashform.workbenchUi.StyledSpan
import org.splashform.workbenchUi.codePalette
import org.splashform.workbenchUi.isDarkTheme
import java.io.File

// ---- Source files ----

/**
 * What can be done with the BMML source files shown: their edits not yet saved are kept by
 * path, so that they outlive the editor they were made in (e.g. if its tab is closed, or the
 * repository reloaded), as is where each editor was when saved; saving one writes it, and
 * recompiles the repository.
 */
interface SourceActions {

    /** The text of the file [path] as edited, if not saved; null if not edited. */
    fun unsavedSource(path: String): String?

    /** Keep [text] as the edited text of the file [path]; null if as saved. */
    fun setUnsavedSource(path: String, text: String?)

    /** Write [text] to the file [path], then recompile the repository; [position] is where its editor was. */
    fun saveSource(path: String, text: String, position: CodeEditorPosition)

    /** Where the editor of the file [path] was when last saved; null if not saved. */
    fun savedPosition(path: String): CodeEditorPosition?

    /** The line of a file to go to in its editor, once it is shown (see [goToDone]); null if none. */
    val goTo: SourceGoTo?
        get() = null

    /** The [goTo] has been done. */
    fun goToDone() {}
}

/** The [line] (1-based) of the file [path] to go to in its editor. */
data class SourceGoTo(val path: String, val line: Int)

/**
 * The state of the editor of the BMML source file [path], whose saved text is [savedText]: its
 * text starts as edited before, if not saved (see [SourceActions.unsavedSource]), and where the
 * editor was when last saved, if it was (see [SourceActions.savedPosition]).
 */
class SourceEditorState(path: String, savedText: String, sources: SourceActions) {

    val path: String = path

    val savedText: String = savedText

    private val sources: SourceActions = sources

    val editor: CodeEditorState = CodeEditorState(
        sources.unsavedSource(path) ?: savedText,
        sources.savedPosition(path) ?: CodeEditorPosition(0, 0)
    ) { text ->
        sources.setUnsavedSource(path, text.takeIf { it -> it != savedText })
    }

    val isModified: Boolean
        get() = sources.unsavedSource(path) != null

    fun save() {
        sources.saveSource(path, editor.text, editor.position)
    }

    fun revert() {
        editor.replaceText(savedText)
    }

    /** The line of this file to go to (see [SourceActions.goTo]); null if none. */
    val goTo: SourceGoTo?
        get() = sources.goTo?.takeIf { it -> File(it.path).path == File(path).path }

    fun goToDone() {
        sources.goToDone()
    }
}

// ---- View ----

/**
 * The editor of the BMML source of [bmmClass] ([state]): a bar with the path of the file, and
 * Save and Revert once edited; the text, coloured, with the compiler's [statuses] marked against
 * their lines, completion of names (see [BmmlCompletion]), and Ctrl+click on a type to open its
 * class (see [ClassActions.open]).
 */
@Composable
fun SourceEditor(bmmClass: BmmClass, state: SourceEditorState, statuses: List<ClassStatus>, actions: ClassActions) {
    val dark = isDarkTheme()
    val language = remember(bmmClass, dark) { BmmlCodeLanguage(bmmClass, actions, bmmlStyles(dark)) }
    val marks = remember(statuses) {
        statuses.filter { it -> it.status.sourceLine > 0 }.map { it -> LineMark(it.status.sourceLine, it.level == LogLevel.ERROR, "[${it.level.name}] ${it.status.message} ${it.modelsText}") }
    }
    val goTo = state.goTo
    LaunchedEffect(goTo) {
        if (goTo != null) {
            state.editor.goToLine(goTo.line)
            state.goToDone()
        }
    }
    Column(Modifier.fillMaxSize()) {
        SourceBar(state)
        HorizontalDivider()
        CodeEditor(
            state.editor,
            language,
            Modifier.fillMaxSize().padding(8.dp),
            marks = marks,
            onSave = { if (state.isModified) state.save() }
        )
    }
}

/** The path of the file, and, if edited, Save and Revert; else hints of what can be done. */
@Composable
private fun SourceBar(state: SourceEditorState) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            state.path,
            modifier = Modifier.weight(1f, fill = false),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall
        )
        Spacer(Modifier.weight(0.01f))
        when {
            state.isModified -> {
                Text("Modified", modifier = Modifier.padding(horizontal = 6.dp), color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.bodySmall)
                BarLink("Revert") { state.revert() }
                BarLink("Save (Ctrl+S)") { state.save() }
            }
            else -> Text(
                "Ctrl+Space: complete   Ctrl+click: open type   Ctrl+F: find   Ctrl+R: replace",
                modifier = Modifier.padding(start = 12.dp),
                maxLines = 1,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun BarLink(text: String, onClick: () -> Unit) {
    Text(
        text,
        modifier = Modifier.clickable(onClick = onClick).padding(horizontal = 6.dp),
        color = MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.bodySmall
    )
}

/** The message shown instead of the source of a class that has none, saying why. */
@Composable
fun NoSourceView(reason: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(reason, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
    }
}

// ---- Language ----

/**
 * BMML, as edited in the source of [bmmClass]: coloured in [styles] by category of token (see
 * [BmmlTokenizer]); types completed from the classes visible in the models of [bmmClass], and
 * features from its flat features; a type name visible from it is a link to its class, opened
 * through [actions].
 */
class BmmlCodeLanguage(bmmClass: BmmClass, actions: ClassActions, styles: Map<BmmlTokenCategory, SpanStyle>) : CodeLanguage {

    private val actions: ClassActions = actions

    private val styles: Map<BmmlTokenCategory, SpanStyle> = styles

    private val visibleClasses: Map<String, BmmClass> by lazy { visibleClasses(bmmClass).associateBy { it -> it.name } }

    private val features: List<BmmFeature> by lazy { flatFeatureRows(bmmClass).map { it -> it.feature } }

    // the tokens of the text last seen, which is asked for again and again (colouring, links, completion)
    private var lastText: String? = null

    private var lastTokens: List<BmmlToken> = emptyList()

    private fun tokens(text: String): List<BmmlToken> {
        if (text != lastText) {
            lastTokens = BmmlTokenizer.tokens(text)
            lastText = text
        }
        return lastTokens
    }

    override fun spans(text: String): List<StyledSpan> =
        tokens(text).mapNotNull { token -> styles[token.category]?.let { it -> StyledSpan(token.start, token.end, it) } }

    override fun completions(text: String, caret: Int, isExplicit: Boolean): CodeCompletions? {
        val site = BmmlCompletion.site(text, caret, tokens(text))
        val featuresByName = features.associateBy { it -> it.name }
        val items = BmmlCompletion.items(site, visibleClasses.keys.sortedWith(String.CASE_INSENSITIVE_ORDER), featuresByName.keys.sorted())
        return when {
            site.context == BmmlCompletionContext.NONE || items.isEmpty() -> null
            else -> CodeCompletions(
                site.start,
                items.map { item ->
                    when (item.kind) {
                        BmmlCompletionKind.TYPE -> visibleClasses[item.text]?.let { cls ->
                            CodeCompletion(item.text, cls.packagePath) { BmmIcons.painter(cls) }
                        } ?: CodeCompletion(item.text)
                        BmmlCompletionKind.FEATURE -> featuresByName[item.text]?.let { feature ->
                            CodeCompletion(item.text, featureType(feature)) { BmmIcons.painter(feature) }
                        } ?: CodeCompletion(item.text)
                        BmmlCompletionKind.KEYWORD -> CodeCompletion(item.text, KEYWORD_DETAIL)
                    }
                },
                isAutomatic = site.context == BmmlCompletionContext.TYPE
            )
        }
    }

    override fun linkAt(text: String, offset: Int): IntRange? =
        linkToken(text, offset)?.range

    override fun openLink(text: String, offset: Int) {
        linkToken(text, offset)?.let { token -> visibleClasses[text.substring(token.start, token.end)]?.let { it -> actions.open(it) } }
    }

    /** The token at [offset] in [text] naming a visible class, if any. */
    private fun linkToken(text: String, offset: Int): BmmlToken? =
        tokens(text).firstOrNull { it -> offset in it.range }
            ?.takeIf { it -> it.category == BmmlTokenCategory.TYPE && text.substring(it.start, it.end) in visibleClasses }

    private companion object {
        const val KEYWORD_DETAIL: String = "keyword"
    }
}

/**
 * The style of each category of BMML token, in the light or [dark] theme: the colours are those
 * of IntelliJ's default Light and Darcula schemes for the corresponding kinds of token, as
 * used by the BMML plugin.
 */
fun bmmlStyles(dark: Boolean): Map<BmmlTokenCategory, SpanStyle> {
    val palette = codePalette(dark)
    val type = SpanStyle(color = palette.type)
    return mapOf(
        BmmlTokenCategory.KEYWORD to SpanStyle(color = palette.keyword, fontWeight = FontWeight.Bold),
        BmmlTokenCategory.TYPE to type,
        BmmlTokenCategory.CLASS_NAME_DECL to type.copy(fontWeight = FontWeight.Bold),
        BmmlTokenCategory.FEATURE_NAME_DECL to SpanStyle(color = palette.declaration, fontWeight = FontWeight.Bold),
        BmmlTokenCategory.STRING to SpanStyle(color = palette.string),
        BmmlTokenCategory.NUMBER to SpanStyle(color = palette.number),
        BmmlTokenCategory.FEATURE_GROUP_NAME to SpanStyle(color = palette.string, fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic),
        // not italic, which would make the bars of block comments look like slashes
        BmmlTokenCategory.COMMENT to SpanStyle(color = palette.comment),
        BmmlTokenCategory.NOTICE to SpanStyle(color = palette.notice),
        BmmlTokenCategory.OPERATOR to SpanStyle(color = palette.operator),
        BmmlTokenCategory.BAD_CHARACTER to SpanStyle(color = palette.bad, textDecoration = TextDecoration.Underline)
    )
}
