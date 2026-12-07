import org.splashform.bmmModel.metaModel.model.BmmModel
import org.splashform.bmmWorkbench.bmmTodoRows
import org.splashform.bmmWorkbench.todoSourceLine
import org.splashform.workbenchUi.TodoMark
import org.splashform.workbenchUi.todoMarks
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The TODOs and FIXMEs of the documentation of the classes ([bmmTodoRows]), in a copy of the
 * `openehr-bmm` repository (a sibling checkout under `~/openEHR`) in which `DV_TEXT` and its
 * `value` have some, found again once the source is changed and compiled again.
 */
class TodoTest {

    private lateinit var copy: File

    private lateinit var dvText: File

    @BeforeTest
    fun copyRepository() {
        copy = Files.createTempDirectory("bmmwb-todo").toFile()
        val openehr = File(System.getProperty("user.home"), "openEHR/openehr-bmm")
        File(openehr, "bmm").copyRecursively(File(copy, "bmm"))
        File(openehr, "_repo.json").copyTo(File(copy, "_repo.json"))
        dvText = File(copy, "bmm/representation/org.openehr/data_types/text/DV_TEXT.bmml")
        dvText.writeText(
            dvText.readText()
                .replace("| A `DV_TEXT` can be coded by adding mappings to it.\n", "| A `DV_TEXT` can be coded by adding mappings to it.\n|\n| TODO: say how.\n")
                .replace("    | service.\n    |\n    prop value", "    | service.\n    |\n    | FIXME the length limit.\n    |\n    prop value")
        )
    }

    @AfterTest
    fun deleteCopy() {
        copy.deleteRecursively()
    }

    @Test
    fun marksOfComments() {
        assertEquals(listOf(TodoMark("TODO", "a", 3), TodoMark("FIXME", "b", 4)), todoMarks("x\nTODO: a\nFIXME - b\ntodo c", 2))
    }

    @Test
    fun todosOfClassesFoundAgainOnceChanged() {
        assertEquals(
            listOf("DV_TEXT: TODO say how.", "DV_TEXT.value: FIXME the length limit."),
            rows(compileRepository(copy.absolutePath))
        )
        val text = dvText.readText()
        val dvTextClass = compileRepository(copy.absolutePath).values.firstNotNullOf { it -> it.classDefinitions["DV_TEXT"] }
        val value = dvTextClass.features["value"]!!
        assertEquals("    | FIXME the length limit.", text.lines()[todoSourceLine(text, value.sourceLine, TodoMark("FIXME", "the length limit.", 0)) - 1])

        dvText.writeText(text.replace("| TODO: say how.\n", "").replace("FIXME the length limit.", "FIXME no length limit."))
        assertEquals(listOf("DV_TEXT.value: FIXME no length limit."), rows(compileRepository(copy.absolutePath)))
    }

    /** The rows of the TODOs of DV_TEXT (the repository copied has others), as `location: tag text`. */
    private fun rows(bmmModels: Map<String, BmmModel>): List<String> =
        bmmTodoRows(bmmModels.values.flatMap { it -> it.classDefinitions.values })
            .filter { it -> it.location.startsWith("DV_TEXT") && !it.location.startsWith("DV_TEXT_") }
            .map { it -> "${it.location}: ${it.mark.tag} ${it.mark.text}" }
}
