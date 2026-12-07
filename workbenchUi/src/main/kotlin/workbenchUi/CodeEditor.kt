package org.splashform.workbenchUi

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.TooltipPlacement
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.relocation.BringIntoViewResponder
import androidx.compose.foundation.relocation.bringIntoViewResponder
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import java.awt.Cursor
import kotlinx.coroutines.launch

// ---- Language ----

/** A span of text to show in [style], from [start] up to (not including) [end]. */
data class StyledSpan(val start: Int, val end: Int, val style: SpanStyle)

/** A mark against a line of a [CodeEditor] (numbered from 1): an error or warning, with its [message]. */
data class LineMark(val line: Int, val isError: Boolean, val message: String)

/** A completion offered by a [CodeEditor]: [text] to insert; [detail] (dimmed) and [icon] (if any) to show with it. */
data class CodeCompletion(val text: String, val detail: String = "", val icon: (@Composable () -> Painter?)? = null)

/**
 * Completions at a point of the text of a [CodeEditor]: [items] each replace the text from
 * [start] up to the caret; [isAutomatic] if they are to be offered without being asked for (e.g.
 * where a type is expected).
 */
data class CodeCompletions(val start: Int, val items: List<CodeCompletion>, val isAutomatic: Boolean)

/**
 * What a [CodeEditor] knows of the language of its text: how to colour it ([spans]), what can
 * be completed at a point ([completions]), what a Ctrl+click on a point leads to ([linkAt],
 * [openLink]). All are given the whole current text.
 */
interface CodeLanguage {

    /** The spans of [text] to show in a style of their own, in order, not overlapping. */
    fun spans(text: String): List<StyledSpan>

    /** The completions at [caret] in [text]; [isExplicit] if asked for (Ctrl+Space); null if none. */
    fun completions(text: String, caret: Int, isExplicit: Boolean): CodeCompletions?

    /** The span of [text] at [offset] that is a link (e.g. a type name), if any. */
    fun linkAt(text: String, offset: Int): IntRange?

    /** Follow the link at [offset] in [text] (see [linkAt]). */
    fun openLink(text: String, offset: Int)
}

// ---- State ----

/** Where the caret of a [CodeEditor] is ([caret], an offset in its text), and where it is scrolled to vertically ([scroll], in pixels). */
data class CodeEditorPosition(val caret: Int, val scroll: Int)

/**
 * The text of a [CodeEditor], with its selection and where it is scrolled to, which outlive the
 * editor shown (e.g. while another tab is shown), starting at [position]. [onTextChange] is
 * called with the new text when it is edited.
 */
class CodeEditorState(text: String, position: CodeEditorPosition = CodeEditorPosition(0, 0), onTextChange: (String) -> Unit = { _ -> }) {

    var value: TextFieldValue by mutableStateOf(TextFieldValue(text, TextRange(position.caret.coerceIn(0, text.length))))

    val verticalScroll: ScrollState = ScrollState(position.scroll)

    val horizontalScroll: ScrollState = ScrollState(0)

    private val onTextChange: (String) -> Unit = onTextChange

    val text: String
        get() = value.text

    /** Set the text and selection to [newValue], telling [onTextChange] if the text has changed. */
    fun update(newValue: TextFieldValue) {
        val changed = newValue.text != value.text
        value = newValue
        if (changed)
            onTextChange(newValue.text)
    }

    /** Where the caret is, and where the text is scrolled to. */
    val position: CodeEditorPosition
        get() = CodeEditorPosition(value.selection.end, verticalScroll.value)

    /**
     * The offset of the text to bring into view, a third of the way down, once the editor is laid
     * out (see [goToLine]); null if none.
     */
    var revealRequest: Int? by mutableStateOf(null)

    /** Put the caret at the start of [line] (1-based, within the lines of the text), and bring it into view. */
    fun goToLine(line: Int) {
        val lines = text.lines()
        val index = (line - 1).coerceIn(0, lines.lastIndex)
        val offset = lines.take(index).sumOf { it -> it.length + 1 }
        value = value.copy(selection = TextRange(offset))
        revealRequest = offset
    }

    /** Replace the whole text with [text] (e.g. to revert it), keeping the caret where it can be. */
    fun replaceText(text: String) {
        update(TextFieldValue(text, TextRange(minOf(value.selection.start, text.length))))
    }
}

// ---- Editor ----

/**
 * An editor of source code, in a monospaced font, with line numbers: the text is coloured by
 * [language], which also offers completions, automatically or with Ctrl+Space, chosen with the
 * arrow keys and Enter or Tab (or a click); Ctrl+click on a link follows it. [marks] are shown in
 * the line numbers (with their messages on hovering) and as a tint of their lines. Tab inserts
 * spaces, and Enter keeps the indent of the line. Ctrl+S calls [onSave]. Ctrl+F opens a find bar
 * over the text ([CodeFindBar]), with every match highlighted, and Ctrl+R the same with a replace
 * field; F3 and Shift+F3 go to the next and previous match. If [readOnly], the text can only be
 * selected, copied and searched. The find bar is kept in [findHolder], if given (else with the
 * editor, closed once it is not shown).
 */
@OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
@Composable
fun CodeEditor(
    state: CodeEditorState,
    language: CodeLanguage,
    modifier: Modifier = Modifier,
    marks: List<LineMark> = emptyList(),
    readOnly: Boolean = false,
    onSave: () -> Unit = {},
    findHolder: CodeFindHolder? = null
) {
    val textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurface)
    val text = state.text
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    var hoveredLink by remember { mutableStateOf<IntRange?>(null) }
    var completion by remember { mutableStateOf<CompletionPopupState?>(null) }
    val verticalScroll = state.verticalScroll
    val horizontalScroll = state.horizontalScroll
    val keyFlags = remember { KeyFlags() }
    val coordinates = remember { EditorCoordinates() }
    val density = LocalDensity.current
    var viewportWidth by remember { mutableStateOf(0) }
    var viewportHeight by remember { mutableStateOf(0) }
    val editorFocus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val ownFindHolder = remember { CodeFindHolder() }
    val holder = findHolder ?: ownFindHolder
    var find by holder::state
    val findState = find
    val matches = remember(text, findState, findState?.query?.text, findState?.matchCase) { findState?.matches(text) ?: emptyList() }
    val currentMatch = findState?.current(matches) ?: -1
    // on gaining focus, the text field asks for its caret to be brought into view before a click
    // has moved it (i.e. at the start of the text), which would scroll back to the top; the
    // caret where it is when the view scrolls is brought into view instead
    val caretResponder = remember { CaretBringIntoViewResponder() }
    caretResponder.caretRect = { layout?.let { it -> runCatching { it.getCursorRect(state.value.selection.end) }.getOrNull() } }

    val linkStyle = SpanStyle(textDecoration = TextDecoration.Underline, color = MaterialTheme.colorScheme.primary)
    val spans = remember(text, language) { language.spans(text) }
    val matchStyle = SpanStyle(background = MaterialTheme.colorScheme.secondaryContainer)
    val currentMatchStyle = SpanStyle(background = MaterialTheme.colorScheme.primary.copy(alpha = CURRENT_MATCH_ALPHA))
    val transformation = remember(spans, hoveredLink, linkStyle, matches, currentMatch, matchStyle, currentMatchStyle) {
        HighlightTransformation(spans, hoveredLink, linkStyle, MatchHighlights(matches, currentMatch, matchStyle, currentMatchStyle))
    }
    val errorTint = MaterialTheme.colorScheme.error.copy(alpha = LINE_TINT_ALPHA)
    val warningTint = MaterialTheme.colorScheme.tertiary.copy(alpha = LINE_TINT_ALPHA)

    // completions follow the text while shown
    fun refreshCompletion(newValue: TextFieldValue, isExplicit: Boolean, wasTyped: Boolean) {
        val caret = newValue.selection.start
        val current = completion
        completion = when {
            !newValue.selection.collapsed -> null
            current == null && !isExplicit && !wasTyped -> null
            else -> language.completions(newValue.text, caret, isExplicit || current != null)
                ?.takeIf { it -> it.items.isNotEmpty() && (isExplicit || current != null || it.isAutomatic) }
                ?.let { it -> CompletionPopupState(it, current?.highlighted?.coerceAtMost(it.items.lastIndex) ?: 0) }
        }
    }

    fun accept(item: CodeCompletion) {
        val popup = completion ?: return
        val caret = state.value.selection.start
        val newText = state.text.replaceRange(popup.completions.start, caret, item.text)
        completion = null
        state.update(TextFieldValue(newText, TextRange(popup.completions.start + item.text.length)))
    }

    fun insert(insertion: String) {
        val value = state.value
        val newText = value.text.replaceRange(value.selection.min, value.selection.max, insertion)
        state.update(TextFieldValue(newText, TextRange(value.selection.min + insertion.length)))
    }

    // ---- Find and replace ----

    // opens the find bar (with the replace field if [replace]), the query the text selected if on one line
    fun openFind(replace: Boolean) {
        val state0 = find ?: CodeFindState().also { it -> find = it }
        val selection = state.value.selection
        val selected = state.text.substring(selection.min, selection.max)
        if (selected.isNotEmpty() && '\n' !in selected)
            state0.setQuery(selected)
        state0.anchor = selection.min
        if (replace)
            state0.showReplace = true
        state0.focusRequests++
    }

    fun closeFind() {
        find = null
        editorFocus.requestFocus()
    }

    // brings the text from [range] into view, if not in view, a third of the way down
    fun reveal(range: IntRange) {
        val textLayout = layout ?: return
        val rect = runCatching { textLayout.getCursorRect(range.first) }.getOrNull() ?: return
        scope.launch {
            if (rect.top < verticalScroll.value || rect.bottom > verticalScroll.value + viewportHeight)
                verticalScroll.scrollTo((rect.top - viewportHeight / 3f).toInt().coerceAtLeast(0))
            if (rect.left < horizontalScroll.value || rect.left > horizontalScroll.value + viewportWidth - REVEAL_MARGIN)
                horizontalScroll.scrollTo((rect.left - viewportWidth / 3f).toInt().coerceAtLeast(0))
        }
    }

    // replaces the current match, the next then current
    fun replaceCurrent() {
        val findState0 = find ?: return
        val match = matches.getOrNull(currentMatch) ?: return
        val replacement = findState0.replacement.text
        state.update(TextFieldValue(state.text.replaceRange(match.first, match.last + 1, replacement), TextRange(match.first + replacement.length)))
        findState0.anchor = match.first + replacement.length
    }

    // replaces all the matches, in one edit of the text
    fun replaceAll() {
        val findState0 = find ?: return
        if (matches.isEmpty())
            return
        val replacement = findState0.replacement.text
        val current = state.text
        val newText = buildString {
            var last = 0
            matches.forEach { it ->
                append(current, last, it.first)
                append(replacement)
                last = it.last + 1
            }
            append(current, last, current.length)
        }
        state.update(TextFieldValue(newText, TextRange(minOf(state.value.selection.min, newText.length))))
        findState0.replacedCount = matches.size
    }

    // the current match is selected and brought into view when it changes by searching (not by editing the text)
    val latestMatches by rememberUpdatedState(matches)
    LaunchedEffect(findState, findState?.query?.text, findState?.matchCase, findState?.anchor) {
        val findState0 = findState ?: return@LaunchedEffect
        val match = latestMatches.getOrNull(findState0.current(latestMatches)) ?: return@LaunchedEffect
        state.update(state.value.copy(selection = TextRange(match.first, match.last + 1)))
        reveal(match)
    }

    // the line gone to (see [CodeEditorState.goToLine]) is brought into view once laid out
    LaunchedEffect(state.revealRequest, layout) {
        val offset = state.revealRequest ?: return@LaunchedEffect
        if (layout == null)
            return@LaunchedEffect
        state.revealRequest = null
        val textLayout = layout ?: return@LaunchedEffect
        val rect = runCatching { textLayout.getCursorRect(offset) }.getOrNull() ?: return@LaunchedEffect
        verticalScroll.scrollTo((rect.top - viewportHeight / 3f).toInt().coerceAtLeast(0))
        horizontalScroll.scrollTo(0)
    }

    // a key pressed is handled on KeyDown; the character it types (if any) is then dropped
    fun onKeyDown(event: KeyEvent): Boolean {
        val popup = completion
        return when {
            event.isCtrlPressed && event.key == Key.S -> {
                onSave()
                true
            }
            event.isCtrlPressed && event.key == Key.F -> {
                openFind(replace = false)
                true
            }
            event.isCtrlPressed && event.key == Key.R -> {
                openFind(replace = !readOnly)
                true
            }
            event.key == Key.F3 && find != null -> {
                find?.step(matches, backwards = event.isShiftPressed)
                true
            }
            event.key == Key.Escape && popup == null && find != null -> {
                closeFind()
                true
            }
            readOnly -> false
            event.isCtrlPressed && event.key == Key.Spacebar -> {
                refreshCompletion(state.value, isExplicit = true, wasTyped = false)
                true
            }
            popup != null && event.key == Key.DirectionDown -> {
                completion = popup.copy(highlighted = minOf(popup.highlighted + 1, popup.completions.items.lastIndex))
                true
            }
            popup != null && event.key == Key.DirectionUp -> {
                completion = popup.copy(highlighted = maxOf(popup.highlighted - 1, 0))
                true
            }
            popup != null && (event.key == Key.Enter || event.key == Key.NumPadEnter || event.key == Key.Tab) -> {
                popup.completions.items.getOrNull(popup.highlighted)?.let { it -> accept(it) }
                true
            }
            popup != null && event.key == Key.Escape -> {
                completion = null
                true
            }
            event.key == Key.Tab && !event.isShiftPressed -> {
                insert(INDENT)
                true
            }
            event.key == Key.Enter || event.key == Key.NumPadEnter -> {
                insert("\n" + indentOfLineAt(state.text, state.value.selection.min))
                true
            }
            else -> false
        }
    }

    fun onKey(event: KeyEvent): Boolean =
        when (event.type) {
            KeyEventType.KeyDown -> onKeyDown(event).also { it -> keyFlags.dropTyped = it }
            KeyEventType.KeyUp -> false
            // the character typed by the last key pressed; never Escape's (which may follow the
            // focus here from the find bar, closed by it)
            else -> (keyFlags.dropTyped || event.utf16CodePoint == ESCAPE_CHAR).also { _ -> keyFlags.dropTyped = false }
        }

    Column(modifier) {
        findState?.let { it ->
            CodeFindBar(it, matches, canReplace = !readOnly, onReplace = { replaceCurrent() }, onReplaceAll = { replaceAll() }, onClose = { closeFind() })
        }
        Box(Modifier.weight(1f).fillMaxWidth().onGloballyPositioned { it -> coordinates.editor = it }.onSizeChanged { it -> viewportHeight = it.height }) {
            Row(Modifier.fillMaxSize().padding(end = 12.dp).verticalScroll(verticalScroll)) {
                LineNumbers(text, marks, textStyle)
                // (not BoxWithConstraints, whose late composition can make the editor jump to the top while typing)
                Box(Modifier.weight(1f).onSizeChanged { it -> viewportWidth = it.width }) {
                    Box(Modifier.horizontalScroll(horizontalScroll)) {
                        BasicTextField(
                            value = state.value,
                            onValueChange = { newValue ->
                                val wasTyped = newValue.text.length == state.text.length + 1 && newValue.selection.collapsed &&
                                    newValue.text.getOrNull(newValue.selection.start - 1)?.let { it -> it.isLetterOrDigit() || it == '_' } == true
                                state.update(newValue)
                                refreshCompletion(newValue, isExplicit = false, wasTyped = wasTyped)
                            },
                            readOnly = readOnly,
                            textStyle = textStyle,
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            visualTransformation = transformation,
                            onTextLayout = { it -> layout = it },
                            modifier = Modifier
                                .bringIntoViewResponder(caretResponder)
                                .focusRequester(editorFocus)
                                // as wide as the view at least, so that a click anywhere right of the text reaches it
                                .widthIn(min = with(density) { viewportWidth.toDp() })
                                .onGloballyPositioned { it -> coordinates.text = it }
                                .onPreviewKeyEvent { it -> onKey(it) }
                                .drawBehind {
                                    val textLayout = layout ?: return@drawBehind
                                    marks.forEach { mark ->
                                        val line = mark.line - 1
                                        if (line in 0 until textLayout.lineCount) {
                                            val top = textLayout.getLineTop(line)
                                            drawRect(if (mark.isError) errorTint else warningTint, Offset(0f, top), Size(size.width, textLayout.getLineBottom(line) - top))
                                        }
                                    }
                                }
                                // Ctrl+click follows a link, instead of moving the caret
                                .onPointerEvent(PointerEventType.Press, PointerEventPass.Initial) { event ->
                                    val change = event.changes.firstOrNull()
                                    val offset = layout?.let { it -> change?.let { ch -> it.getOffsetForPosition(ch.position) } }
                                    if (change != null && offset != null && event.keyboardModifiers.isCtrlPressed && event.buttons.isPrimaryPressed &&
                                        language.linkAt(state.text, offset) != null) {
                                        change.consume()
                                        hoveredLink = null
                                        language.openLink(state.text, offset)
                                    }
                                }
                                .onPointerEvent(PointerEventType.Move) { event ->
                                    val change = event.changes.firstOrNull()
                                    val offset = layout?.let { it -> change?.let { ch -> it.getOffsetForPosition(ch.position) } }
                                    hoveredLink = when {
                                        offset == null || !event.keyboardModifiers.isCtrlPressed -> null
                                        else -> language.linkAt(state.text, offset)
                                    }
                                }
                                .onPointerEvent(PointerEventType.Exit) { _ -> hoveredLink = null }
                                .pointerHoverIcon(if (hoveredLink != null) PointerIcon.Hand else PointerIcon(Cursor(Cursor.TEXT_CURSOR)))
                        )
                    }
                }
            }
            VerticalScrollbar(rememberScrollbarAdapter(verticalScroll), Modifier.align(Alignment.CenterEnd))
            // the popup is outside the scrolled content (where it would make the editor scroll back
            // to the top when shown while typing), under the caret
            val popup = completion
            val popupOffset = popup?.let { _ -> caretOffset(coordinates, layout, state.value.selection.start, verticalScroll.value + horizontalScroll.value) }
            if (popup != null && popupOffset != null)
                CompletionPopup(popup, popupOffset, onChoose = { it -> accept(it) }, onDismiss = { completion = null })
        }
    }
}

/**
 * The numbers of the lines of [text], those with [marks] in the colour of the mark, whose
 * messages are shown on hovering over the number.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)
@Composable
private fun LineNumbers(text: String, marks: List<LineMark>, textStyle: TextStyle) {
    val lineCount = text.count { it -> it == '\n' } + 1
    val marksByLine = remember(marks) { marks.groupBy { it -> it.line } }
    val plain = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
    val error = MaterialTheme.colorScheme.error
    val warning = MaterialTheme.colorScheme.tertiary
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    var hoveredLine by remember { mutableStateOf(0) }

    // the line (from 1) under the pointer; 0 if not known
    fun lineAt(event: PointerEvent): Int {
        val position = event.changes.firstOrNull()?.position
        return layout?.let { it -> position?.let { pos -> it.getLineForVerticalPosition(pos.y) + 1 } } ?: 0
    }

    val numbers = remember(lineCount, marksByLine, plain, error, warning) {
        buildAnnotatedString {
            (1..lineCount).forEach { line ->
                val lineMarks = marksByLine[line]
                val colour = when {
                    lineMarks == null -> plain
                    lineMarks.any { it -> it.isError } -> error
                    else -> warning
                }
                if (line > 1)
                    append("\n")
                pushStyle(SpanStyle(color = colour))
                append(if (lineMarks != null) "$MARK_SYMBOL $line" else "$line")
                pop()
            }
        }
    }

    TooltipArea(
        tooltip = {
            marksByLine[hoveredLine]?.let { lineMarks ->
                Surface(
                    Modifier.widthIn(max = TOOLTIP_MAX_WIDTH.dp),
                    shape = RoundedCornerShape(4.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shadowElevation = 4.dp
                ) {
                    Text(lineMarks.joinToString("\n") { it -> it.message }, Modifier.padding(8.dp), style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        delayMillis = MARK_TOOLTIP_DELAY_MILLIS,
        tooltipPlacement = TooltipPlacement.CursorPoint(offset = DpOffset(0.dp, 16.dp))
    ) {
        Text(
            numbers,
            modifier = Modifier
                .padding(end = 12.dp)
                .onPointerEvent(PointerEventType.Enter) { event -> hoveredLine = lineAt(event) }
                .onPointerEvent(PointerEventType.Move) { event -> hoveredLine = lineAt(event) },
            textAlign = TextAlign.End,
            softWrap = false,
            style = textStyle,
            onTextLayout = { it -> layout = it }
        )
    }
}

// ---- Completion ----

private data class CompletionPopupState(val completions: CodeCompletions, val highlighted: Int)

@Composable
private fun CompletionPopup(state: CompletionPopupState, offset: IntOffset, onChoose: (CodeCompletion) -> Unit, onDismiss: () -> Unit) {
    val listState = rememberLazyListState()
    LaunchedEffect(state.highlighted) {
        if (listState.layoutInfo.visibleItemsInfo.none { it -> it.index == state.highlighted && it.offset >= 0 })
            listState.scrollToItem(state.highlighted)
    }
    Popup(
        offset = offset,
        onDismissRequest = onDismiss,
        // not focusable, so that the editor keeps the keyboard
        properties = PopupProperties(focusable = false)
    ) {
        Surface(
            Modifier.widthIn(min = POPUP_MIN_WIDTH.dp, max = POPUP_MAX_WIDTH.dp).heightIn(max = POPUP_MAX_HEIGHT.dp),
            shape = RoundedCornerShape(4.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shadowElevation = 6.dp,
            tonalElevation = 3.dp
        ) {
            LazyColumn(state = listState) {
                itemsIndexed(state.completions.items) { index, item ->
                    val isHighlighted = index == state.highlighted
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(if (isHighlighted) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                            .clickable { onChoose(item) }
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        item.icon?.invoke()?.let { it -> IconImage(it, Modifier.padding(end = 6.dp)) }
                        Text(
                            item.text,
                            color = if (isHighlighted) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        if (item.detail.isNotEmpty())
                            Text(
                                item.detail,
                                modifier = Modifier.padding(start = 12.dp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall
                            )
                    }
                }
            }
        }
    }
}

// ---- Parts ----

/**
 * Responder to requests of the text field to bring part of it into view (its caret or
 * selection, or itself when focused), which brings the [caretRect] into view instead, as it is
 * when the view scrolls (the requests may be made before the caret is moved, e.g. by a click).
 */
@OptIn(ExperimentalFoundationApi::class)
private class CaretBringIntoViewResponder : BringIntoViewResponder {

    var caretRect: () -> Rect? = { null }

    override fun calculateRectForParent(localRect: Rect): Rect = caretRect() ?: localRect

    // nothing to scroll here: the parents do it
    override suspend fun bringChildIntoView(localRect: () -> Rect?) {}
}

/** Where the editor and its text are laid out, to place the completion popup. */
private class EditorCoordinates {
    var editor: LayoutCoordinates? = null
    var text: LayoutCoordinates? = null
}

/**
 * The offset in the editor of the point under the caret at [caret] in the text laid out as
 * [layout]; null if not known. [scroll] is only read so as to place it again on scrolling.
 */
@Suppress("UNUSED_PARAMETER")
private fun caretOffset(coordinates: EditorCoordinates, layout: TextLayoutResult?, caret: Int, scroll: Int): IntOffset? {
    val editor = coordinates.editor?.takeIf { it -> it.isAttached } ?: return null
    val text = coordinates.text?.takeIf { it -> it.isAttached } ?: return null
    val caretRect = layout?.let { it -> runCatching { it.getCursorRect(caret) }.getOrNull() } ?: return null
    val position = editor.localPositionOf(text, Offset(caretRect.left, caretRect.bottom))
    return IntOffset(position.x.toInt(), position.y.toInt() + POPUP_GAP)
}

/** Whether the character typed by the key last pressed is to be dropped, the key having been handled. */
private class KeyFlags {
    var dropTyped: Boolean = false
}

/** The matches of the find bar, shown in [style], the [current] one (an index in [matches]) in [currentStyle]. */
private data class MatchHighlights(val matches: List<IntRange>, val current: Int, val style: SpanStyle, val currentStyle: SpanStyle)

/**
 * Shows the text in the styles of [spans], with the [link] hovered over (if any) in [linkStyle],
 * and the [matches] of the find bar.
 */
private class HighlightTransformation(spans: List<StyledSpan>, link: IntRange?, linkStyle: SpanStyle, matches: MatchHighlights) : VisualTransformation {

    private val spans: List<StyledSpan> = spans

    private val link: IntRange? = link

    private val linkStyle: SpanStyle = linkStyle

    private val matches: MatchHighlights = matches

    override fun filter(text: AnnotatedString): TransformedText {
        val length = text.length
        val styled = buildAnnotatedString {
            append(text.text)
            spans.forEach { it ->
                if (it.start < it.end && it.end <= length)
                    addStyle(it.style, it.start, it.end)
            }
            link?.let { it ->
                if (it.last < length)
                    addStyle(linkStyle, it.first, it.last + 1)
            }
            matches.matches.forEachIndexed { index, it ->
                if (it.last < length)
                    addStyle(if (index == matches.current) matches.currentStyle else matches.style, it.first, it.last + 1)
            }
        }
        return TransformedText(styled, OffsetMapping.Identity)
    }
}

/** The white space at the start of the line of [text] that [offset] is on, up to [offset]. */
private fun indentOfLineAt(text: String, offset: Int): String {
    val lineStart = text.lastIndexOf('\n', offset - 1) + 1
    return text.substring(lineStart, offset).takeWhile { it -> it == ' ' || it == '\t' }
}

private const val INDENT: String = "    "
private const val CURRENT_MATCH_ALPHA: Float = 0.35f
private const val ESCAPE_CHAR: Int = 27
private const val REVEAL_MARGIN: Int = 40
private const val POPUP_GAP: Int = 2
private const val MARK_SYMBOL: String = "●"
private const val LINE_TINT_ALPHA: Float = 0.12f
private const val POPUP_MIN_WIDTH: Int = 200
private const val POPUP_MAX_WIDTH: Int = 480
private const val POPUP_MAX_HEIGHT: Int = 300
private const val TOOLTIP_MAX_WIDTH: Int = 600
private const val MARK_TOOLTIP_DELAY_MILLIS: Int = 600
