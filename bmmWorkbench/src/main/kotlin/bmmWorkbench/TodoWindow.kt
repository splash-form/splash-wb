package org.splashform.bmmWorkbench

import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.rememberWindowState
import org.splashform.bmmModel.metaModel.feature.BmmFeature
import org.splashform.bmmModel.metaModel.metaClass.BmmClass
import org.splashform.workbenchUi.TodoMark
import org.splashform.workbenchUi.TodoRow
import org.splashform.workbenchUi.TodoTable
import org.splashform.workbenchUi.todoMarks

// ---- TODOs of the classes ----

/** Where a `TODO` or `FIXME` is: the documentation of [bmmClass], or of its [feature] if not null. */
data class BmmTodoTarget(val bmmClass: BmmClass, val feature: BmmFeature?)

/**
 * The `TODO`s and `FIXME`s of the documentation of [classes] (each class once, by class path, in
 * order of name) and of their own features (in their order in the source), located as `Class` or
 * `Class.feature`.
 */
fun bmmTodoRows(classes: List<BmmClass>): List<TodoRow<BmmTodoTarget>> =
    classes.distinctBy { it -> it.classPath }.sortedBy { it -> it.name }.flatMap { cl ->
        todoMarks(cl.documentation).map { it -> TodoRow(it, cl.name, BmmTodoTarget(cl, null)) } +
            cl.features.values.sortedBy { it -> it.sourceLine }.flatMap { feature ->
                todoMarks(feature.documentation).map { it -> TodoRow(it, "${cl.name}.${feature.name}", BmmTodoTarget(cl, feature)) }
            }
    }

/**
 * The line (1-based) of [mark] in the source [text] of a class: the nearest line above the
 * declaration on [declarationLine] (that of the class or feature documented) with the tag and
 * text of [mark]; else the declaration line.
 */
fun todoSourceLine(text: String, declarationLine: Int, mark: TodoMark): Int {
    val lines = text.lines()
    val last = (declarationLine - 1).coerceIn(0, lines.lastIndex)
    val index = (last downTo 0).firstOrNull { i -> mark.tag in lines[i] && mark.text in lines[i] }
    return (index ?: last) + 1
}

// ---- Window ----

/**
 * The window of the `TODO`s and `FIXME`s of the classes of the window [state], while
 * [WorkbenchState.isTodoOpen], on top of the other windows; shown afresh as the classes are
 * compiled again (e.g. once a source edited is saved, or on File > Reload). A click on a location
 * opens the source of its class at its line.
 */
@Composable
fun TodoWindow(state: WorkbenchState, icon: Painter) {
    if (!state.isTodoOpen)
        return
    Window(
        onCloseRequest = { state.isTodoOpen = false },
        title = "TODO/FIXME - ${state.referenceModelTag ?: state.repositoryPath ?: ""}",
        icon = icon,
        state = rememberWindowState(width = 1000.dp, height = 600.dp),
        // above the window of the library (or repository), brought to the front on a click on a location
        alwaysOnTop = true
    ) {
        LaunchedEffect(state.todoFrontRequests) { window.toFront() }
        val classes = state.classes
        val rows = remember(classes) { bmmTodoRows(classes) }
        WorkbenchTheme {
            Surface(Modifier.fillMaxSize()) {
                TodoTable(rows, { it -> state.openTodo(it) }, "No TODO or FIXME in the documentation of the classes")
            }
        }
    }
}
