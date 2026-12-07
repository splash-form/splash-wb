package org.splashform.workbenchUi

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

// ---- Finding TODOs ----

/** A `TODO` or `FIXME` ([tag]) in a comment, with the [text] after it, on [line] (1-based) of its text, if known (0 if not). */
data class TodoMark(val tag: String, val text: String, val line: Int)

/** The tags of [TodoMark]s. */
val TODO_TAGS: List<String> = listOf("TODO", "FIXME")

private val TODO_PATTERN: Regex = Regex("""\b(TODO|FIXME)\b[\s:.\-]*(.*)""")

/**
 * The `TODO`s and `FIXME`s in [comment] (e.g. documentation), one per line of it that has one, with
 * the text after the tag on that line; their [TodoMark.line]s are those in [comment] plus
 * [firstLine] - 1 (0 if [firstLine] is 0, i.e. not known).
 */
fun todoMarks(comment: String, firstLine: Int = 0): List<TodoMark> =
    comment.lines().mapIndexedNotNull { index, line ->
        TODO_PATTERN.find(line)?.let { it ->
            TodoMark(it.groupValues[1], it.groupValues[2].trim(), if (firstLine > 0) firstLine + index else 0)
        }
    }

// ---- Table ----

/**
 * A row of a [TodoTable]: its [mark], and [location], the name of where it is (e.g.
 * `Class.feature`), of [target], what a click on it opens.
 */
data class TodoRow<T>(val mark: TodoMark, val location: String, val target: T)

/**
 * The table of [rows] of `TODO`s and `FIXME`s, after a line saying how many there are: the tag,
 * the location, a link calling [onOpen] with its row, and the text. [emptyText] is shown if there
 * are none.
 */
@Composable
fun <T> TodoTable(rows: List<TodoRow<T>>, onOpen: (TodoRow<T>) -> Unit, emptyText: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().padding(8.dp)) {
        val counts = TODO_TAGS.joinToString(", ") { tag -> "${rows.count { it -> it.mark.tag == tag }} $tag" }
        Text(
            if (rows.isEmpty()) emptyText else counts,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
            style = MaterialTheme.typography.bodyMedium
        )
        TableView(
            rows,
            listOf(
                TableColumn("Tag", 0.08f, monospace = true) { it -> it.mark.tag },
                TableColumn("Location", 0.32f, monospace = true, onClick = onOpen) { it -> it.location },
                TableColumn("Text", 0.60f) { it -> it.mark.text }
            ),
            Modifier.fillMaxSize()
        )
    }
}
