import org.splashform.bmmCompiler.BmmEnv
import org.splashform.bmmRepository.BmmRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.splashform.bmmModel.metaModel.metaClass.BmmClass
import org.splashform.bmmModel.metaModel.model.BmmPackage
import org.splashform.bmmWorkbench.WorkbenchApp
import org.splashform.bmmWorkbench.WorkbenchConfig
import org.splashform.bmmWorkbench.WorkbenchState
import org.splashform.workbenchUi.IconBadge
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * The repositories of the workbench ([WorkbenchApp], and the [WorkbenchState] of its windows):
 * one per reference model of the config, compiled only once shown, and shown again as left when
 * chosen again; each shown by one window at most.
 */
class WorkbenchStateTest {

    private lateinit var directory: File

    private lateinit var openehr: File

    private lateinit var copy: File

    private lateinit var config: WorkbenchConfig

    private lateinit var app: WorkbenchApp

    private lateinit var state: WorkbenchState

    @BeforeTest
    fun createState() {
        directory = Files.createTempDirectory("bmmwb-state").toFile()
        openehr = File(System.getProperty("user.home"), "openEHR/openehr-bmm").absoluteFile
        copy = File(directory, "openehr-copy")
        File(openehr, "bmm").copyRecursively(File(copy, "bmm"))
        File(openehr, "_repo.json").copyTo(File(copy, "_repo.json"))
        prepareMoveTest(copy)
        config = WorkbenchConfig(File(directory, "splash-wb.cfg.json"))
        config.useReferenceModel(copy.path)
        config.useReferenceModel(openehr.path)
        assertTrue(config.save() == null)
        app = WorkbenchApp(config, CoroutineScope(Dispatchers.Default), onExit = {})
        state = app.openWindow(null).state
    }

    @AfterTest
    fun deleteDirectory() {
        directory.deleteRecursively()
    }

    private fun registered(directory: File): BmmRepository =
        assertNotNull(BmmEnv.bmmRepositories.values.firstOrNull { it -> it.absSrcRepoDir.absoluteFile == directory }, "no repository for $directory")

    @Test
    fun eachRepositoryIsRegisteredAtStartButNotCompiled() {
        assertTrue(registered(copy).items.isEmpty())
        assertTrue(File(registered(openehr).absSrcRepoDir.path) == openehr)
    }

    @Test
    fun aRepositoryChosenAgainIsNotCompiledAgain() = runBlocking {
        state.loadRepository(openehr.path)
        val openehrRepository = registered(openehr)
        assertSame(openehrRepository, state.repository)
        assertTrue(openehrRepository.items.isNotEmpty())
        assertTrue(registered(copy).items.isEmpty(), "the other repository was compiled too")

        val composition = state.classes.first { it -> it.name == "COMPOSITION" }
        state.open(composition)
        val models = openehrRepository.items.values.map { it -> it.model }

        state.loadRepository(copy.path)
        assertSame(registered(copy), state.repository)
        assertTrue(registered(copy).items.isNotEmpty())
        assertTrue(state.tabs.tabs.isEmpty())
        assertEquals(copy.path, state.config.currentReferenceModelPath)

        state.loadRepository(openehr.path)
        assertSame(openehrRepository, state.repository)
        // the same models: not compiled again
        assertEquals(models.size, openehrRepository.items.size)
        openehrRepository.items.values.map { it -> it.model }.zip(models).forEach { (now, before) -> assertSame(before, now) }
        assertSame(composition, state.classes.first { it -> it.name == "COMPOSITION" })
        // the tab left open is open again
        assertEquals(listOf(composition.classPath), state.tabs.tabs.map { it -> it.id })
    }

    @Test
    fun reloadingCompilesTheRepositoryShownAgain() = runBlocking {
        state.loadRepository(openehr.path)
        val before = state.classes.first { it -> it.name == "COMPOSITION" }
        state.reloadRepository()
        val after = state.classes.first { it -> it.name == "COMPOSITION" }
        assertTrue(before !== after, "not compiled again")
        assertEquals(before.classPath, after.classPath)
    }

    @Test
    fun aRepositoryShownInAnotherWindowIsBroughtToTheFrontNotLoaded() = runBlocking {
        state.loadRepository(openehr.path)
        val other = app.openWindow(null)
        other.state.loadRepository(openehr.path)
        assertEquals(null, other.state.repository)
        assertEquals(1, app.windows.first().frontRequests)

        // another repository can be shown in it
        other.state.loadRepository(copy.path)
        assertSame(registered(copy), other.state.repository)
        assertSame(registered(openehr), state.repository)
    }

    @Test
    fun windowsLoadingAtOnceTakeTurnsWithTheCompiler() = runBlocking {
        val other = app.openWindow(null)
        listOf(async { state.loadRepository(openehr.path) }, async { other.state.loadRepository(copy.path) }).awaitAll()
        assertTrue(registered(openehr).items.isNotEmpty())
        assertTrue(registered(copy).items.isNotEmpty())
        assertTrue(!app.isBusy)
    }

    @Test
    fun classesAndPackagesOfTheTreeCanBeOpenedInTheFileSystem() = runBlocking {
        state.loadRepository(copy.path)
        val model = state.repository!!.bmmModels.values.first { it -> it.classDefinitions.containsKey("DV_TEXT") }
        val dvText = model.classDefinitions["DV_TEXT"]!!
        assertEquals(listOf("Select", "Retarget", "Open in file system", "Move to package..."), state.treeContextMenu(dvText).map { it -> it.label })
        val text = dvText.bmmPackage
        assertEquals(File(copy, "bmm/representation/org.openehr/data_types/text"), File(text.sourceDescriptor.filePath).canonicalFile)
        assertEquals(listOf("Open in file system"), state.treeContextMenu(text).map { it -> it.label })
        assertTrue(state.treeContextMenu(model).isEmpty())
    }

    @Test
    fun theWindowsOpenAreOpenedAgainNextTime() = runBlocking {
        state.loadRepository(openehr.path)
        app.openWindow(null).state.loadRepository(copy.path)
        // a window showing nothing is not kept
        app.openWindow(null)
        app.saveWindows()

        val again = WorkbenchApp(WorkbenchConfig(config.file), CoroutineScope(Dispatchers.Default), onExit = {})
        again.openInitialWindows(null)
        assertEquals(listOf(openehr.path, copy.path), again.windows.map { it -> it.initialPath })

        // a repository given (e.g. on the command line) is not shown if windows are opened again
        File(directory, "other").let { it -> File(copy, "bmm").copyRecursively(File(it, "bmm")); File(copy, "_repo.json").copyTo(File(it, "_repo.json")) }
        val given = WorkbenchApp(WorkbenchConfig(config.file), CoroutineScope(Dispatchers.Default), onExit = {})
        given.openInitialWindows(File(directory, "other").path)
        assertEquals(listOf(openehr.path, copy.path), given.windows.map { it -> it.initialPath })

        // only if there are none
        config.windows = emptyList()
        config.save()
        val none = WorkbenchApp(WorkbenchConfig(config.file), CoroutineScope(Dispatchers.Default), onExit = {})
        none.openInitialWindows(File(directory, "x/../other").path)
        assertEquals(listOf(File(directory, "other").canonicalPath), none.windows.map { it -> it.initialPath })
    }

    /**
     * PARTY_REF moved (by [WorkbenchState.moveClass]) from representation to foundation: its
     * client in representation (see [prepareMoveTest]) needs an import of foundation, asked of the user;
     * the repository is compiled again either way, its tab open on the class moved.
     */
    @Test
    fun aClassIsMovedToAnotherPackageWithItsClientsUpdated() = runBlocking {
        val (moved, demographic) = movePartyRef(updateClients = true)
        assertEquals(File(demographic, "PARTY_REF.bmml").canonicalPath, File(moved.sourceDescriptor.filePath).canonicalPath)
        assertTrue(state.tabs.tabs.any { it -> it.id == moved.classPath })
        assertNull(state.classBadges[moved.classPath])
        val client = state.classes.first { it -> it.name == MOVE_TEST_CLIENT }
        assertNull(state.classBadges[client.classPath])
    }

    @Test
    fun aClassIsMovedToAnotherPackageWithoutItsClientsUpdated() = runBlocking {
        movePartyRef(updateClients = false)
        assertTrue(state.status.contains("client files not updated"), state.status)
        // the client is in error, where the class is not found
        val client = state.classes.first { it -> it.name == MOVE_TEST_CLIENT }
        assertEquals(IconBadge.ERROR, state.classBadges[client.classPath])
    }

    /**
     * PARTY_REF dragged in the tree of the models (by [WorkbenchState.treeDragAndDrop]): onto a
     * package or a class of a package it can be moved to, but not its own, nor a model; dropped,
     * it is moved as by [WorkbenchState.moveClass].
     */
    @Test
    fun aClassIsDraggedOntoAPackage() = runBlocking {
        state.loadRepository(copy.path)
        val tree = assertNotNull(state.treeState)
        val dragAndDrop = state.treeDragAndDrop
        val partyRef = tree.findPath { it -> (it.payload as? BmmClass)?.name == "PARTY_REF" }!!.last()
        val home = File((partyRef.payload as BmmClass).sourceDescriptor.filePath).canonicalFile.parentFile
        val demographicDir = File(copy, "bmm/foundation/org.openehr/demographic").canonicalFile
        fun packageAt(dir: File) = tree.findPath { it -> (it.payload as? BmmPackage)?.let { pkg -> File(pkg.sourceDescriptor.filePath).canonicalFile == dir } == true }!!.last()
        val ownPackage = packageAt(home)
        val demographic = packageAt(demographicDir)
        val party = tree.findPath { it -> (it.payload as? BmmClass)?.name == "PARTY" }!!.last()
        val model = tree.roots.first()

        assertTrue(dragAndDrop.canDrag(partyRef))
        assertFalse(dragAndDrop.canDrag(demographic))
        assertFalse(dragAndDrop.canDrag(model))

        assertEquals("PARTY_REF is in representation/org.openehr/identification already", dragAndDrop.dropRefusal(partyRef, ownPackage))
        assertNotNull(dragAndDrop.dropRefusal(partyRef, model))
        assertNull(dragAndDrop.dropRefusal(partyRef, demographic))
        assertEquals("Move PARTY_REF to foundation/org.openehr/demographic", dragAndDrop.dropLabel(partyRef, demographic))
        // onto a class: to its package
        assertNull(dragAndDrop.dropRefusal(partyRef, party))
        assertEquals("Move PARTY_REF to foundation/org.openehr/demographic", dragAndDrop.dropLabel(partyRef, party))

        dragAndDrop.drop(partyRef, party)
        val confirmation = assertNotNull(state.confirmation)
        assertTrue("$MOVE_TEST_CLIENT.bmml" in confirmation.message)
        state.answerConfirmation(true)
        withTimeout(MOVE_TIMEOUT_MS) { while (!state.status.startsWith("Moved")) delay(100) }
        val moved = state.classes.first { it -> it.name == "PARTY_REF" }
        assertEquals(File(demographicDir, "PARTY_REF.bmml").canonicalPath, File(moved.sourceDescriptor.filePath).canonicalPath)
    }

    /** Ask to move PARTY_REF to foundation/demographic: the class, and the package; the question of its clients asked. */
    private suspend fun askMovePartyRef(): Pair<BmmClass, File> {
        state.loadRepository(copy.path)
        val partyRef = state.classes.first { it -> it.name == "PARTY_REF" }
        state.select(partyRef)
        state.startMove(partyRef)
        assertSame(partyRef, state.movingClass)
        val demographic = state.moveTargets().first { (_, label) -> label == "foundation/org.openehr/demographic" }.first
        state.moveClass(partyRef, demographic)
        assertNull(state.movingClass)
        val confirmation = assertNotNull(state.confirmation)
        println(confirmation.message)
        assertTrue(confirmation.message.startsWith("These client files need imports updated. Proceed?"))
        assertTrue("$MOVE_TEST_CLIENT.bmml" in confirmation.message)
        assertEquals("Don't update", confirmation.alternativeLabel)
        return partyRef to demographic
    }

    /**
     * Move PARTY_REF to foundation/demographic, the client files updated if [updateClients] (else
     * the alternative chosen); the class moved, and the package.
     */
    private suspend fun movePartyRef(updateClients: Boolean): Pair<BmmClass, File> {
        val (partyRef, demographic) = askMovePartyRef()
        when {
            updateClients -> state.answerConfirmation(true)
            else -> state.answerAlternative()
        }
        withTimeout(MOVE_TIMEOUT_MS) { while (!state.status.startsWith("Moved")) delay(100) }
        println(state.status)
        val moved = state.classes.first { it -> it.name == "PARTY_REF" }
        assertFalse(state.tabs.tabs.any { it -> it.id == partyRef.classPath })
        return moved to demographic
    }

    /** The move cancelled once the client files to update are shown: nothing changed, nor compiled again. */
    @Test
    fun aClassMoveIsCancelled() = runBlocking {
        val (partyRef, demographic) = askMovePartyRef()
        val source = File(partyRef.sourceDescriptor.filePath)
        val client = File(copy, "bmm/representation/org.openehr/identification/$MOVE_TEST_CLIENT.bmml")
        val clientText = client.readText()
        val classes = state.classes
        state.answerConfirmation(false)
        assertNull(state.confirmation)
        delay(500)
        assertTrue(source.isFile)
        assertFalse(File(demographic, "PARTY_REF.bmml").exists())
        assertEquals(clientText, client.readText())
        assertSame(classes, state.classes)
        assertFalse(state.isLoading)
        assertFalse(state.status.startsWith("Moved"), state.status)
    }
}

private const val MOVE_TIMEOUT_MS: Long = 120_000
