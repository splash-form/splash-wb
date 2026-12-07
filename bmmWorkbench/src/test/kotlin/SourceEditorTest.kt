import org.splashform.bmmModel.metaModel.metaClass.BmmClass
import org.splashform.bmmWorkbench.BmmlCodeLanguage
import org.splashform.bmmWorkbench.ClassActions
import org.splashform.bmmWorkbench.SourceActions
import org.splashform.bmmWorkbench.SourceEditorState
import org.splashform.bmmWorkbench.visibleClasses
import org.splashform.workbenchUi.CodeEditorPosition
import java.io.File
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The BMML language of the source editor ([BmmlCodeLanguage]), on COMPOSITION of the
 * `openehr-bmm` repository (a sibling checkout under `~/openEHR`), and the state of the editor
 * ([SourceEditorState]).
 */
class SourceEditorTest {

    private lateinit var composition: BmmClass

    @BeforeTest
    fun loadRepository() {
        val bmmModels = compileRepository(File(System.getProperty("user.home"), "openEHR/openehr-bmm").absolutePath)
        composition = bmmModels.values.mapNotNull { it -> it.classDefinitions["COMPOSITION"] }.first()
    }

    @Test
    fun visibleClassesIncludeImported() {
        val names = visibleClasses(composition).map { it -> it.name }
        assertTrue(names.containsAll(listOf("COMPOSITION", "LOCATABLE", "DV_TEXT", "String")))
    }

    @Test
    fun typeCompletions() {
        val language = BmmlCodeLanguage(composition, RecordingActions(), emptyMap())
        val text = "class COMPOSITION\n    is_a LOCATABLE\n\nfeature_group (\"access\")\n\n    prop x : DV_TE"
        val completions = assertNotNull(language.completions(text, text.length, isExplicit = false))
        assertTrue(completions.isAutomatic)
        assertEquals(text.length - "DV_TE".length, completions.start)
        assertTrue(completions.items.any { it -> it.text == "DV_TEXT" })
    }

    @Test
    fun featureCompletionsOnlyWhenAsked() {
        val language = BmmlCodeLanguage(composition, RecordingActions(), emptyMap())
        val text = "class COMPOSITION\n    func f : Boolean\n        do\n            Result := is_"
        val completions = assertNotNull(language.completions(text, text.length, isExplicit = true))
        assertTrue(!completions.isAutomatic)
        assertTrue(completions.items.any { it -> it.text == "is_persistent" }, completions.items.toString())
    }

    @Test
    fun typeNamesAreLinks() {
        val actions = RecordingActions()
        val language = BmmlCodeLanguage(composition, actions, emptyMap())
        val text = "class COMPOSITION\n    is_a LOCATABLE\n"
        val offset = text.indexOf("LOCATABLE") + 2
        assertEquals(text.indexOf("LOCATABLE") until text.indexOf("LOCATABLE") + "LOCATABLE".length, language.linkAt(text, offset))
        assertNull(language.linkAt(text, text.indexOf("is_a")))
        language.openLink(text, offset)
        assertEquals(listOf("LOCATABLE"), actions.opened.map { it -> it.name })
    }

    @Test
    fun editsAreKeptUntilSaved() {
        val sources = MemorySources()
        val state = SourceEditorState("A.bmml", "class A\nend\n", sources)
        assertTrue(!state.isModified)

        state.editor.replaceText("class B\nend\n")
        assertTrue(state.isModified)
        // a new editor of the same file starts from the edits
        assertEquals("class B\nend\n", SourceEditorState("A.bmml", "class A\nend\n", sources).editor.text)

        state.revert()
        assertTrue(!state.isModified)
        assertNull(sources.unsavedSource("A.bmml"))
    }

    // ---- Fakes ----

    private class RecordingActions : ClassActions {
        val opened: MutableList<BmmClass> = mutableListOf()
        override fun open(bmmClass: BmmClass) { opened.add(bmmClass) }
        override fun select(bmmClass: BmmClass) {}
        override fun retarget(bmmClass: BmmClass) {}
    }

    private class MemorySources : SourceActions {
        private val unsaved: MutableMap<String, String> = mutableMapOf()
        override fun unsavedSource(path: String): String? = unsaved[path]
        override fun setUnsavedSource(path: String, text: String?) {
            when (text) {
                null -> unsaved.remove(path)
                else -> unsaved[path] = text
            }
        }
        override fun saveSource(path: String, text: String, position: CodeEditorPosition) {}
        override fun savedPosition(path: String): CodeEditorPosition? = null
    }
}
