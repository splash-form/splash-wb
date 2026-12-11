package org.splashform.workbenchUi

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.FrameWindowScope
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState
import java.awt.Window
import kotlinx.coroutines.delay

/**
 * The place of a window ([x], [y], null if where the platform puts new windows) and the size of
 * its content, inside its frame ([width], [height]), e.g. as kept in a config file, so that the
 * window can be opened again the same next time.
 */
data class WindowPlacement(val x: Int?, val y: Int?, val width: Int, val height: Int)

/**
 * A window placed and sized as a [WindowPlacement] given, if any (else where the platform puts
 * new windows, of the default size given): its [windowState], and its platform window once shown
 * ([awtWindow]). The size of a window includes its frame, which on some platforms (e.g. Linux)
 * is only known once the window manager has framed the window; so the content size, not the
 * window size, is kept (see [placement]), and the window sized from it once its frame is known
 * (see [fitContent]). [PlacedWindowEffects] does all this for the window shown.
 */
open class PlacedWindow(placement: WindowPlacement?, defaultSize: DpSize) {

    val windowState: WindowState = WindowState(
        position = placement?.let { it -> if (it.x != null && it.y != null) WindowPosition(it.x.dp, it.y.dp) else null } ?: WindowPosition.PlatformDefault,
        size = placement?.let { it -> DpSize(it.width.dp, it.height.dp) } ?: defaultSize
    )

    /** The size to give the content of the window once shown, if any. */
    val initialContentSize: DpSize? = placement?.let { it -> DpSize(it.width.dp, it.height.dp) }

    /** The window of the platform, once shown. */
    var awtWindow: Window? = null

    /** Incremented to ask the window to come to the front. */
    var frontRequests: Int by mutableIntStateOf(0)
        private set

    fun toFront() {
        frontRequests++
    }

    /**
     * Size the content of the window to [initialContentSize], if any, once shown, waiting a while
     * for the window manager to frame the window (see [awaitFrame]); then [onFramed].
     */
    suspend fun fitContent() {
        val window = awaitFrame() ?: return
        initialContentSize?.let { size ->
            val insets = window.insets
            windowState.size = DpSize(size.width + (insets.left + insets.right).dp, size.height + (insets.top + insets.bottom).dp)
        }
        onFramed()
    }

    /** Done once the window is shown and framed, and its content sized (e.g. to fit it to its content); nothing by default. */
    protected open fun onFramed() {}

    /**
     * The window of the platform once shown and framed by the window manager (its insets known),
     * waiting a while for it; null if not shown.
     */
    protected suspend fun awaitFrame(): Window? {
        val window = awtWindow ?: return null
        var waited = 0
        while (!(window.isShowing && window.insets.top > 0) && waited < FRAME_WAIT_MS) {
            delay(FRAME_POLL_MS)
            waited += FRAME_POLL_MS.toInt()
        }
        return window
    }

    /** The place of the window and the size of its content now. */
    fun placement(): WindowPlacement {
        val position = windowState.position as? WindowPosition.Absolute
        val window = awtWindow
        val insets = window?.insets
        return WindowPlacement(
            position?.x?.value?.toInt(),
            position?.y?.value?.toInt(),
            if (window != null && insets != null) window.width - insets.left - insets.right else windowState.size.width.value.toInt(),
            if (window != null && insets != null) window.height - insets.top - insets.bottom else windowState.size.height.value.toInt()
        )
    }

    companion object {
        private const val FRAME_WAIT_MS: Int = 2000
        private const val FRAME_POLL_MS: Long = 50
    }
}

/**
 * The effects of [placed] on the window shown: keep its [PlacedWindow.awtWindow], fit its content
 * once shown, and bring it to the front when asked.
 */
@Composable
fun FrameWindowScope.PlacedWindowEffects(placed: PlacedWindow) {
    DisposableEffect(window) {
        placed.awtWindow = window
        onDispose { placed.awtWindow = null }
    }
    LaunchedEffect(window) { placed.fitContent() }
    LaunchedEffect(placed.frontRequests) {
        if (placed.frontRequests > 0)
            window.toFront()
    }
}
