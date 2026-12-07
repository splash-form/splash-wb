package org.splashform.appUtils

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.window.FrameWindowScope
import androidx.compose.ui.window.Window
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import org.splashform.workbenchUi.PlacedWindow
import org.splashform.workbenchUi.PlacedWindowEffects
import org.splashform.workbenchUi.WindowPlacement

/**
 * A main window of an application, showing a resource (e.g. an archetype library, a reference
 * model) named [resource]; placed and sized as [placement] if not null (see [PlacedWindow]), else
 * where the platform puts new windows, of [defaultSize]. Its [config] is kept in the config of
 * the application when it ends, so that it is opened again next time.
 */
abstract class AppWindow(placement: WindowPlacement?, defaultSize: DpSize) : PlacedWindow(placement, defaultSize) {

    /** The name of the resource shown (or to be, once shown); null if none. */
    abstract val resource: String?

    /** The config of this window: the resource shown, and its placement; null if none shown. */
    fun config(): WindowConfig? = resource?.let { it -> WindowConfig(it, placement()) }
}

/** The title of a window of [appTitle] showing [resource], if any. */
fun windowTitle(appTitle: String, resource: String?): String = resource?.let { it -> "$appTitle - $it" } ?: appTitle

/**
 * The frame of the main window [window]: titled [title], with the application's [icon], placed
 * as the window says (see [PlacedWindowEffects]); [onCloseRequest] when the user closes it,
 * [onFocus] whenever it is focused (e.g. to read the config again if changed meanwhile), and
 * [onShown] once shown (e.g. to open its initial resource). Its [menuBar], and its [content] in
 * the theme of the windows.
 */
@Composable
fun AppWindowFrame(
    window: AppWindow,
    title: String,
    icon: Painter,
    onCloseRequest: () -> Unit,
    onFocus: () -> Unit,
    onShown: suspend () -> Unit,
    menuBar: @Composable FrameWindowScope.() -> Unit,
    content: @Composable FrameWindowScope.() -> Unit
) {
    Window(onCloseRequest = onCloseRequest, title = title, icon = icon, state = window.windowState) {
        PlacedWindowEffects(window)
        OnWindowFocus(onFocus)
        LaunchedEffect(Unit) { onShown() }
        menuBar()
        WorkbenchTheme {
            content()
        }
    }
}

/** Do [action] whenever the window is focused (e.g. read the config file again, if changed meanwhile). */
@Composable
fun FrameWindowScope.OnWindowFocus(action: () -> Unit) {
    DisposableEffect(window) {
        val listener = object : WindowAdapter() {
            override fun windowGainedFocus(e: WindowEvent?) {
                action()
            }
        }
        window.addWindowFocusListener(listener)
        onDispose { window.removeWindowFocusListener(listener) }
    }
}
