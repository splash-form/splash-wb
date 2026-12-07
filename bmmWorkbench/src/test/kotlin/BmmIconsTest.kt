import org.splashform.bmmModel.metaModel.model.BmmModel
import org.splashform.bmmUi.BmmIcons
import org.splashform.bmmWorkbench.allClasses
import java.io.File
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The icons of the classes and features of the `openehr-bmm` repository (a sibling checkout under `~/openEHR`). */
class BmmIconsTest {

    private lateinit var bmmModels: Map<String, BmmModel>

    @BeforeTest
    fun load() {
        bmmModels = compileRepository(File(System.getProperty("user.home"), "openEHR/openehr-bmm").absolutePath)
    }

    private val classes
        get() = allClasses(bmmModels.values)

    private fun classNamed(name: String) = classes.first { it -> it.name == name }

    @Test
    fun everyClassAndFeatureHasAnIcon() {
        val missing = (classes + classes.flatMap { it -> it.features.values })
            .filter { it -> BmmIcons.iconName(it) == null }
            .map { it -> it.toString() }
        assertTrue(missing.isEmpty(), "no icon for $missing")
        bmmModels.values.forEach { it -> assertEquals("BmmModel", BmmIcons.iconName(it)) }
    }

    @Test
    fun iconsFallBackToAncestorMetaTypes() {
        assertEquals("BmmClass", BmmIcons.iconName(classNamed("OBSERVATION")))
        assertEquals("BmmClass-abstract", BmmIcons.iconName(classNamed("LOCATABLE")))
        assertEquals("BmmClass-builtin", BmmIcons.iconName(classNamed("String")))
        assertEquals("BmmGenericClass-abstract", BmmIcons.iconName(classNamed("EVENT")))
        assertEquals("BmmGenericClass-builtin", BmmIcons.iconName(classNamed("List")))
        assertEquals("BmmEnumeration", BmmIcons.iconName(classNamed("TASK_STATUS")))

        val composition = classNamed("COMPOSITION").features
        assertEquals("BmmProperty-single_mandatory", BmmIcons.iconName(composition.getValue("category")))
        assertEquals("BmmProperty-single_optional", BmmIcons.iconName(composition.getValue("context")))
        assertEquals("BmmProperty-multiple_optional", BmmIcons.iconName(composition.getValue("content")))
        assertEquals("BmmFunction", BmmIcons.iconName(composition.getValue("is_persistent")))
    }
}
