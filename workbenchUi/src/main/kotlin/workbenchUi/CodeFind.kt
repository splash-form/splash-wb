package org.splashform.workbenchUi

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp

// ---- State ----

/**
 * The state of the find bar of a [CodeEditor] (Ctrl+F), with its replace field (Ctrl+R): what is
 * searched for ([query]), whether case matters ([matchCase]), and what replaces it
 * ([replacement]). The current match is the first at or after [anchor] (wrapping round to the
 * first), which the editor selects and scrolls to.
 */
class CodeFindState {

    var query: TextFieldValue by mutableStateOf(TextFieldValue(""))

    var replacement: TextFieldValue by mutableStateOf(TextFieldValue(""))

    var matchCase: Boolean by mutableStateOf(false)

    /** True if the replace field is shown. */
    var showReplace: Boolean by mutableStateOf(false)

    /** The offset in the text from which the current match is the first. */
    var anchor: Int by mutableStateOf(0)

    /** The number of matches replaced by the last Replace all, shown until the query changes; null if none. */
    var replacedCount: Int? by mutableStateOf(null)

    /** Incremented to ask for the query field to be focused, with its text selected. */
    var focusRequests: Int by mutableStateOf(0)

    /** Incremented to ask for the replace field to be focused (once shown). */
    var replaceFocusRequests: Int by mutableStateOf(0)

    /** Incremented to give the focus back to the query field, its text as it was (e.g. after a click on Next). */
    var refocusRequests: Int by mutableStateOf(0)

    /** The matches of [query] in [text], not overlapping, in order; none if [query] is empty. */
    fun matches(text: String): List<IntRange> {
        val q = query.text
        if (q.isEmpty())
            return emptyList()
        val result = mutableListOf<IntRange>()
        var from = text.indexOf(q, 0, ignoreCase = !matchCase)
        while (from >= 0) {
            result.add(from until from + q.length)
            from = text.indexOf(q, from + q.length, ignoreCase = !matchCase)
        }
        return result
    }

    /** The index in [matches] of the current match: the first at or after [anchor], else the first; -1 if none. */
    fun current(matches: List<IntRange>): Int = when {
        matches.isEmpty() -> -1
        else -> matches.indexOfFirst { it -> it.first >= anchor }.takeIf { it -> it >= 0 } ?: 0
    }

    /** Makes the match after (or, if [backwards], before) the current one current, wrapping round. */
    fun step(matches: List<IntRange>, backwards: Boolean) {
        if (matches.isEmpty())
            return
        val index = current(matches)
        val next = if (backwards) (index - 1 + matches.size) % matches.size else (index + 1) % matches.size
        anchor = matches[next].first
    }

    /** Sets the query to [text], all of it selected, e.g. the text selected in the editor. */
    fun setQuery(text: String) {
        query = TextFieldValue(text, TextRange(0, text.length))
        replacedCount = null
    }
}

/**
 * Where the find bar of a [CodeEditor] is kept ([state]; null when closed), if its caller keeps
 * it, e.g. so that it stays open, with its query, while the editor is not shown (another tab).
 */
class CodeFindHolder {

    var state: CodeFindState? by mutableStateOf(null)
}

// ---- Bar ----

/**
 * The find bar of a [CodeEditor] ([state]), over its text: the query, the number of matches and
 * which is current, Previous and Next (also Enter and Shift+Enter, F3 and Shift+F3), Match case,
 * and Close (also Escape, back to the text, [onClose]). If [canReplace] and asked for (Ctrl+R),
 * the replace field, with Replace (also Enter in it: the current match, then on to the next) and
 * Replace all.
 */
@Composable
internal fun CodeFindBar(
    state: CodeFindState,
    matches: List<IntRange>,
    canReplace: Boolean,
    onReplace: () -> Unit,
    onReplaceAll: () -> Unit,
    onClose: () -> Unit
) {
    val queryFocus = remember { FocusRequester() }
    val replaceFocus = remember { FocusRequester() }
    val current = state.current(matches)

    LaunchedEffect(state.focusRequests) {
        state.query = state.query.copy(selection = TextRange(0, state.query.text.length))
        queryFocus.requestFocus()
    }

    // a click on a link of the bar takes the focus from the fields, which is given back
    LaunchedEffect(state.refocusRequests) {
        if (state.refocusRequests > 0)
            queryFocus.requestFocus()
    }

    fun thenRefocus(action: () -> Unit): () -> Unit = { ->
        action()
        state.refocusRequests++
    }

    fun thenRefocusReplace(action: () -> Unit): () -> Unit = { ->
        action()
        state.replaceFocusRequests++
    }

    // the keys of both fields (Escape is the bar's); Enter is that of the field ([onEnter])
    fun onKey(event: KeyEvent, onEnter: (KeyEvent) -> Unit): Boolean = when {
        event.type != KeyEventType.KeyDown -> false
        event.key == Key.Enter || event.key == Key.NumPadEnter -> {
            onEnter(event)
            true
        }
        event.key == Key.F3 -> {
            state.step(matches, backwards = event.isShiftPressed)
            true
        }
        event.isCtrlPressed && event.key == Key.F -> {
            state.focusRequests++
            true
        }
        event.isCtrlPressed && event.key == Key.R && canReplace -> {
            state.showReplace = true
            state.replaceFocusRequests++
            true
        }
        else -> false
    }

    // Escape closes the bar wherever the focus is in it
    Column(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .onPreviewKeyEvent { event ->
                (event.type == KeyEventType.KeyDown && event.key == Key.Escape).also { it -> if (it) onClose() }
            }
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FindField(
                state.query,
                onValueChange = { it ->
                    if (it.text != state.query.text)
                        state.replacedCount = null
                    state.query = it
                },
                placeholder = "Find",
                focusRequester = queryFocus,
                onKey = { it -> onKey(it) { event -> state.step(matches, backwards = event.isShiftPressed) } }
            )
            Text(
                when {
                    state.replacedCount != null -> "${state.replacedCount} replaced"
                    state.query.text.isEmpty() -> ""
                    matches.isEmpty() -> "No matches"
                    else -> "${current + 1} of ${matches.size}"
                },
                modifier = Modifier.width(COUNT_WIDTH.dp).padding(horizontal = 8.dp),
                maxLines = 1,
                color = if (state.query.text.isNotEmpty() && matches.isEmpty() && state.replacedCount == null) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
            FindLink("Previous", enabled = matches.isNotEmpty(), onClick = thenRefocus { state.step(matches, backwards = true) })
            FindLink("Next", enabled = matches.isNotEmpty(), onClick = thenRefocus { state.step(matches, backwards = false) })
            FindToggle("Match case", state.matchCase, onClick = thenRefocus { state.matchCase = !state.matchCase })
            if (canReplace && !state.showReplace)
                FindLink("Replace…", onClick = thenRefocusReplace { state.showReplace = true })
            Spacer(Modifier.weight(1f))
            FindLink("Close") { onClose() }
        }
        if (canReplace && state.showReplace) {
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                FindField(
                    state.replacement,
                    onValueChange = { it -> state.replacement = it },
                    placeholder = "Replace with",
                    focusRequester = replaceFocus,
                    onKey = { it -> onKey(it) { _ -> onReplace() } }
                )
                // once the field is shown
                LaunchedEffect(state.replaceFocusRequests) {
                    if (state.replaceFocusRequests > 0)
                        replaceFocus.requestFocus()
                }
                Spacer(Modifier.width(COUNT_WIDTH.dp))
                FindLink("Replace", enabled = matches.isNotEmpty(), onClick = thenRefocusReplace { onReplace() })
                FindLink("Replace all", enabled = matches.isNotEmpty(), onClick = thenRefocusReplace { onReplaceAll() })
            }
        }
    }
}

@Composable
private fun FindField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    placeholder: String,
    focusRequester: FocusRequester,
    onKey: (KeyEvent) -> Boolean
) {
    Box(
        Modifier
            .width(FIELD_WIDTH.dp)
            .height(FIELD_HEIGHT.dp)
            .background(MaterialTheme.colorScheme.surface, FIELD_SHAPE)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, FIELD_SHAPE)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        if (value.text.isEmpty())
            Text(placeholder, maxLines = 1, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f), style = MaterialTheme.typography.bodyMedium)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            modifier = Modifier.fillMaxWidth().focusRequester(focusRequester).onPreviewKeyEvent { it -> onKey(it) }
        )
    }
}

@Composable
private fun FindLink(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Text(
        text,
        modifier = (if (enabled) Modifier.clickable(onClick = onClick) else Modifier).padding(horizontal = 6.dp),
        color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
        style = MaterialTheme.typography.bodySmall
    )
}

@Composable
private fun FindToggle(text: String, isOn: Boolean, onClick: () -> Unit) {
    Text(
        text,
        modifier = Modifier
            .padding(horizontal = 4.dp)
            .background(if (isOn) MaterialTheme.colorScheme.primaryContainer else Color.Transparent, TOGGLE_SHAPE)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        color = if (isOn) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodySmall
    )
}

private val FIELD_SHAPE: RoundedCornerShape = RoundedCornerShape(4.dp)
private val TOGGLE_SHAPE: RoundedCornerShape = RoundedCornerShape(4.dp)
private const val FIELD_WIDTH: Int = 260
private const val FIELD_HEIGHT: Int = 26
private const val COUNT_WIDTH: Int = 100
