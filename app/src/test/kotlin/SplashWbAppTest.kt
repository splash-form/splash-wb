import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.splashform.terminology.TerminologyEnv
import org.splashform.grammarUtils.config.SplashConfig
import org.splashform.terminologyUi.KnowledgeKind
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
        assertTrue(app.home.isOpen)
        assertEquals(1, app.windowCount)
        // a window of each kind, counted with Home
        app.models.openNewWindow()
        app.libraries.openNewWindow()
        assertEquals(3, app.windowCount)
        // Home closed, others open: the application goes on
        app.close(app.home)
        assertFalse(app.home.isOpen)
        assertEquals(0, exits)
        app.models.closeWindow(app.models.windows.first())
        assertEquals(1, app.windowCount)
        assertEquals(0, exits)
        // the last window: the application ends
        app.libraries.closeWindow(app.libraries.windows.first())
        assertEquals(1, exits)
    }

    @Test
    fun theKnowledgeResourcesWindowAndTheLanguageAreKept() {
        val first = app()
        first.openInitialWindows()
        first.showKnowledge(KnowledgeKind.UNITS)
        assertTrue(first.knowledge.isOpen)
        assertEquals(KnowledgeKind.UNITS, first.knowledge.window.kind)
        assertEquals(2, first.windowCount)
        // not a resource of the terminologies: no link
        assertEquals(null, first.knowledgeLink("no_issuer", "no_set"))
        // a value set of the terminologies (if there is a terminology repository): shown in the window, selected in the tree
        if (TerminologyEnv.availableAccess != null) {
            val link = assertNotNull(first.knowledgeLink("openehr", "setting"))
            link()
            assertEquals(KnowledgeKind.TERMINOLOGY, first.knowledge.window.kind)
            assertEquals("value_set/openehr/setting", first.knowledge.window.knowledge.selectedId)
            assertEquals(listOf("value_set/openehr/setting"), first.knowledge.window.tabs.tabs.map { it -> it.id.substringAfter("knowledge/") })
        }
        first.changeLanguage("sv")
        first.close(first.home)
        first.requestExit()
        val second = app()
        second.openInitialWindows()
        assertTrue(second.knowledge.isOpen)
        // Home shown on startup whether closed or not (see homeIsShownOnStartupUnlessNotToBeShownAgain)
        assertTrue(second.home.isOpen)
        assertEquals("sv", second.language)
    }

    @Test
    fun theKnowledgeRepositoryIsKeptWhenSaved() {
        File(dir, "splash-wb.cfg.json").writeText("""{ "knowledge": { "repository": "/k/knowledge" } }""")
        val app = app()
        app.openInitialWindows()
        app.showKnowledge(KnowledgeKind.UNITS)
        app.requestExit()
        val knowledge = SplashConfig.rootOf(File(dir, "splash-wb.cfg.json"))[SplashConfig.KNOWLEDGE]!!.jsonObject
        // the repository first, as written, then the window
        assertEquals(listOf(SplashConfig.Knowledge.REPOSITORY, SplashConfig.WINDOWS), knowledge.keys.toList())
        assertEquals("/k/knowledge", knowledge[SplashConfig.Knowledge.REPOSITORY]!!.jsonPrimitive.content)
    }

    @Test
    fun homeIsShownOnStartupUnlessNotToBeShownAgain() {
        val first = app()
        first.openInitialWindows()
        first.models.openNewWindow()
        // closed at exit: shown again next time all the same
        first.close(first.home)
        first.requestExit()
        val config = SplashWbConfig(File(dir, "splash-wb.cfg.json"))
        assertTrue(config.home.showOnStartup)
        assertTrue(config.home.placement != null)

        val second = app()
        second.openInitialWindows()
        assertTrue(second.home.isOpen)
        // "Don't show again": saved at once
        second.changeShowHomeOnStartup(false)
        assertFalse(SplashWbConfig(File(dir, "splash-wb.cfg.json")).home.showOnStartup)
        second.models.openNewWindow()
        second.requestExit()

        val third = app()
        third.openInitialWindows()
        // no other windows (the Model window showed nothing): Home all the same
        assertTrue(third.home.isOpen)
        third.models.openNewWindow()
        third.close(third.home)
        assertFalse(third.home.isOpen)
    }
}
