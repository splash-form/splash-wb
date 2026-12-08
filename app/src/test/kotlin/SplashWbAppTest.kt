import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.splashform.wb.SplashWbApp
import org.splashform.wb.SplashWbConfig
import org.splashform.workbenchUi.WindowPlacement

/** Checks the windows of the application, of all kinds, and its ending ([SplashWbApp]), on configs of their own. */
class SplashWbAppTest {

    private val dir: File = createTempDirectory("splash-wb").toFile()

    private var exits: Int = 0

    private fun app(): SplashWbApp =
        SplashWbApp(SplashWbConfig(File(dir, "splash-wb.cfg.json")), CoroutineScope(Dispatchers.Default), onExit = { exits++ })

    @Test
    fun homeIsShownWhenThereAreNoWindowsAndTheLastWindowEndsTheApplication() {
        val app = app()
        app.openInitialWindows()
        assertTrue(app.isHomeOpen)
        assertEquals(1, app.windowCount)
        // a window of each kind, counted with Home
        app.models.openNewWindow()
        app.libraries.openNewWindow()
        assertEquals(3, app.windowCount)
        // Home closed, others open: the application goes on
        app.closeHome()
        assertFalse(app.isHomeOpen)
        assertEquals(0, exits)
        app.models.closeWindow(app.models.windows.first())
        assertEquals(1, app.windowCount)
        assertEquals(0, exits)
        // the last window: the application ends
        app.libraries.closeWindow(app.libraries.windows.first())
        assertEquals(1, exits)
    }

    @Test
    fun homeIsKeptOpenWithItsPlacementOverSessions() {
        val first = app()
        first.openInitialWindows()
        first.models.openNewWindow()
        first.requestExit()
        assertEquals(1, exits)
        val config = SplashWbConfig(File(dir, "splash-wb.cfg.json"))
        assertTrue(config.isHomeOpen)
        assertTrue(config.homePlacement != null)

        config.homePlacement = WindowPlacement(10, 20, 700, 500)
        config.isHomeOpen = false
        config.save()
        // Home was closed, but there are no other windows: it is shown
        val second = app()
        second.openInitialWindows()
        assertTrue(second.isHomeOpen)
    }
}
