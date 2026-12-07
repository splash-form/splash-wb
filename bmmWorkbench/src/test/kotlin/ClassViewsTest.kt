import org.splashform.bmmModel.metaModel.feature.BmmRoutine
import org.splashform.bmmModel.metaModel.metaClass.BmmClass
import org.splashform.bmmModel.metaModel.metaClass.BmmEnumeration
import org.splashform.bmmModel.metaModel.metaClass.BmmEnumerationInteger
import org.splashform.bmmModel.metaModel.metaClass.BmmEnumerationString
import org.splashform.bmmModel.metaModel.model.BmmModel
import org.splashform.bmmUi.ClosureClass
import org.splashform.bmmUi.ClosureTreeSource
import org.splashform.bmmWorkbench.AncestorsTreeSource
import org.splashform.bmmWorkbench.ClassSource
import org.splashform.bmmWorkbench.classSource
import org.splashform.bmmWorkbench.flatInvariantRows
import org.splashform.bmmWorkbench.ownInvariantRows
import org.splashform.bmmWorkbench.enumerationValueRows
import org.splashform.bmmWorkbench.DescendantsTreeSource
import org.splashform.bmmWorkbench.allClasses
import org.splashform.bmmWorkbench.classNamed
import org.splashform.bmmWorkbench.matchingClasses
import org.splashform.bmmWorkbench.featureName
import org.splashform.bmmWorkbench.featureMultiplicity
import org.splashform.bmmWorkbench.featureType
import org.splashform.bmmWorkbench.featureNameParts
import org.splashform.bmmWorkbench.featureTypeParts
import org.splashform.bmmWorkbench.typeClasses
import org.splashform.bmmWorkbench.typeParts
import org.splashform.bmmWorkbench.flatFeatureRows
import org.splashform.bmmWorkbench.flatPropertyRows
import org.splashform.workbenchUi.TreeItem
import org.splashform.workbenchUi.TreeSource
import java.io.File
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The views of classes of the `openehr-bmm` repository (a sibling checkout under `~/openEHR`). */
class ClassViewsTest {

    private lateinit var bmmModels: Map<String, BmmModel>

    @BeforeTest
    fun load() {
        bmmModels = compileRepository(File(System.getProperty("user.home"), "openEHR/openehr-bmm").absolutePath)
    }

    private fun healthcareClass(name: String): BmmClass =
        bmmModels.values.single { it -> it.modelId.endsWith("healthcare") }.classDefinition(name)

    @Test
    fun classSearch() {
        val classes = allClasses(bmmModels.values)
        assertEquals(classes.size, classes.distinctBy { it -> it.classPath }.size)
        val matches = matchingClasses(classes, "comp")
        assertEquals("COMPOSITION", matches.first().name)
        assertTrue(matches.all { it -> it.name.contains("COMP", ignoreCase = true) })
        assertTrue(matches.any { it -> !it.name.startsWith("COMP") }, "contains matches after prefix matches")
        assertEquals(matches.indexOfLast { it -> it.name.startsWith("COMP") } + 1, matches.indexOfFirst { it -> !it.name.startsWith("COMP") })
        assertEquals("OBSERVATION", classNamed(classes, " observation ")?.name)
        assertEquals(null, classNamed(classes, "OBSERVATIO"))
        assertTrue(matchingClasses(classes, "  ").isEmpty())
    }

    @Test
    fun featureNamesAndTypes() {
        val rows = flatFeatureRows(healthcareClass("COMPOSITION")).associateBy { it -> it.feature.name }
        val content = rows.getValue("content").feature
        assertEquals("content", featureName(content))
        assertEquals("0..*", featureMultiplicity(content))
        assertTrue(!featureType(content).contains("["), featureType(content))
        val name = rows.getValue("name").feature
        assertEquals("DV_TEXT", featureType(name))
        assertEquals("1", featureMultiplicity(name))
    }

    @Test
    fun featurePartsNameClasses() {
        val classes = listOf("COMPOSITION", "CLUSTER", "DV_INTERVAL", "LOCATABLE", "OBSERVATION", "List").map { it -> healthcareClass(it) }
        val features = classes.flatMap { it -> flatFeatureRows(it) }.map { it -> it.feature }
        // the parts make up the same text as the plain forms
        features.forEach { it ->
            assertEquals(featureName(it), featureNameParts(it).joinToString("") { part -> part.text })
            assertEquals(featureType(it), featureTypeParts(it).joinToString("") { part -> part.text })
        }
        val rows = flatFeatureRows(healthcareClass("COMPOSITION")).associateBy { it -> it.feature.name }
        val content = featureTypeParts(rows.getValue("content").feature)
        assertTrue(content.any { it -> it.bmmClass?.name == "List" } && content.any { it -> it.bmmClass?.name == "CONTENT_ITEM" }, content.toString())
        assertTrue(content.filter { it -> it.bmmClass == null }.all { it -> it.text.none { ch -> ch.isLetter() } }, content.toString())
        // the types of parameters of routines are linked, not their names
        val routine = features.first { it -> it is BmmRoutine && it.parameters.isNotEmpty() } as BmmRoutine
        val parameter = routine.parameters.values.first()
        val parts = featureNameParts(routine)
        assertTrue(parts.none { it -> it.bmmClass != null && it.text == parameter.name })
        assertTrue(parts.single { it -> it.text == parameter.name }.isArgumentName, parts.toString())
        assertEquals(typeClasses(parameter.bmmType).first(), parts.first { it -> it.bmmClass != null }.bmmClass, parts.toString())

        // the classes of the argument types of lambdas are named too, e.g. for_all (test: (V) -> Boolean)
        val forAll = flatFeatureRows(healthcareClass("List")).first { it -> it.feature.name == "for_all" }.feature
        val forAllParts = featureNameParts(forAll)
        assertTrue(forAllParts.any { it -> it.text == "Boolean" && it.bmmClass?.name == "Boolean" }, forAllParts.toString())
    }

    @Test
    fun flatFeaturesComeFromAncestors() {
        val composition = healthcareClass("COMPOSITION")
        val rows = flatFeatureRows(composition)
        val byName = rows.associate { it -> it.feature.name to it.fromClass.name }
        assertEquals("COMPOSITION", byName["content"])
        assertEquals("LOCATABLE", byName["archetype_node_id"])
        assertTrue(rows.size > composition.features.size)

        val properties = flatPropertyRows(composition)
        assertTrue(properties.isNotEmpty() && properties.size <= rows.size)
        assertEquals("LOCATABLE", properties.single { it -> it.feature.name == "name" }.fromClass.name)
    }

    @Test
    fun closureTree() {
        val source = ClosureTreeSource(healthcareClass("CLUSTER"))
        val root = source.roots().single()
        assertEquals("CLUSTER", root.label)

        // a property's child is its type, standing for the class of its effective type
        val items = source.children(root).single { it -> it.label == "items" }
        val itemsType = source.children(items).single()
        assertEquals("List<ITEM>", itemsType.label)
        assertEquals("ITEM", (itemsType.payload as ClosureClass).bmmClass?.name)
        assertTrue(itemsType.hasChildren)

        // a class already on the branch is a leaf: CLUSTER.items -> ITEM.parent -> PATHABLE.parent -> PATHABLE
        val repeat = findItem(source, root) { it -> (it.payload as? ClosureClass)?.isRepeat == true }
        println("first repeat in the closure of CLUSTER: ${repeat?.id}")
        assertTrue(repeat != null && !repeat.hasChildren)
        val repeated = (repeat.payload as ClosureClass).bmmClass
        assertTrue(repeat.payload.let { it as ClosureClass }.branch.any { it -> it.classPath == repeated?.classPath })

        // branches stop at MAX_CLOSURE_DEPTH properties: a class there is a leaf, even with properties
        val deepest = findItem(source, root) { it ->
            val node = it.payload as? ClosureClass
            node != null && node.depth == ClosureTreeSource.MAX_CLOSURE_DEPTH && !node.isRepeat &&
                node.bmmClass?.asFlatProperties()?.features?.isNotEmpty() == true
        }
        println("a deepest node of the closure of CLUSTER: ${deepest?.id}")
        assertTrue(deepest != null && !deepest.hasChildren)
        assertEquals(ClosureTreeSource.MAX_CLOSURE_DEPTH, deepest.id.split("/").count { it -> it.isNotEmpty() && !it.startsWith(":") })
    }

    /** The first item below [item] (depth first) satisfying [matches]. */
    private fun findItem(source: TreeSource, item: TreeItem, matches: (TreeItem) -> Boolean): TreeItem? =
        source.children(item).firstNotNullOfOrNull { it -> if (matches(it)) it else findItem(source, it, matches) }

    @Test
    fun classSourceIsTheBmmlFile() {
        val source = classSource(healthcareClass("CLUSTER"))
        assertTrue(source is ClassSource.Text, "no source: $source")
        assertTrue(source.path.endsWith("CLUSTER.bmml"))
        assertTrue(source.text.contains("CLUSTER"))

        val builtin = bmmModels.values.flatMap { it -> it.classDefinitions.values }.first { it -> it.isBuiltin }
        val builtinSource = classSource(builtin)
        assertTrue(builtinSource is ClassSource.Text, "${builtin.name} has no source: $builtinSource")
        assertTrue(builtinSource.text.contains(builtin.name))
    }

    @Test
    fun enumerationValues() {
        val enumerations = bmmModels.values.flatMap { it -> it.classDefinitions.values }.filterIsInstance<BmmEnumeration>()
        val integerEnum = enumerations.first { it -> it is BmmEnumerationInteger }
        val stringEnum = enumerations.first { it -> it is BmmEnumerationString }
        listOf(integerEnum, stringEnum).forEach { it -> println("${it.name}: ${enumerationValueRows(it)}") }

        val integerRows = enumerationValueRows(integerEnum)
        assertEquals(integerEnum.values.map { it -> it.name }, integerRows.map { it -> it.name })
        assertTrue(integerRows.all { it -> it.type == "Integer" && it.value.toIntOrNull() != null })
        assertTrue(enumerationValueRows(stringEnum).all { it -> it.type == "String" })
        assertTrue(enumerationValueRows(stringEnum).all { it -> it.displayValue == "\"${it.value}\"" })
        val documented = enumerations.flatMap { it -> enumerationValueRows(it) }.filter { it -> it.description.isNotEmpty() }
        println("documented enumeration values: ${documented.size}, e.g. ${documented.firstOrNull()}")
        assertTrue(documented.isNotEmpty())
    }

    @Test
    fun invariants() {
        val interval = healthcareClass("DV_INTERVAL")
        val own = ownInvariantRows(interval)
        println("DV_INTERVAL invariants: ${own.map { it -> "${it.invariant.name}: ${it.expressionText}" }}")
        val limits = own.single { it -> it.invariant.name == "limits_consistent" }
        assertEquals("(¬upper_unbounded ∧ ¬lower_unbounded) ⇒ (lower.is_strictly_comparable_to(upper) ∧ lower <= upper)", limits.expressionText)

        val observation = healthcareClass("OBSERVATION")
        val flat = flatInvariantRows(observation)
        println("OBSERVATION flat invariants: ${flat.map { it -> "${it.fromClass.name}.${it.invariant.name}" }}")
        assertTrue(flat.size > ownInvariantRows(observation).size, "no inherited invariants")
        assertTrue(flat.any { it -> it.fromClass.name == "LOCATABLE" })
        assertEquals(flat.size, flat.map { it -> it.invariant.name }.toSet().size)
        assertTrue(flat.all { it -> it.expressionText.isNotEmpty() })
    }

    @Test
    fun inheritanceTrees() {
        val observation = healthcareClass("OBSERVATION")
        val ancestors = allItems(AncestorsTreeSource(observation)).map { it -> it.label }
        println("OBSERVATION ancestors: $ancestors")
        assertTrue("LOCATABLE" in ancestors && "ENTRY" in ancestors)

        // each ancestor below the root has the type through which it is inherited
        val source = AncestorsTreeSource(observation)
        allItems(source).forEach { it ->
            when (it.payload) {
                observation -> assertEquals(null, source.type(it))
                else -> assertEquals(it.label, source.type(it)?.let { type -> typeParts(type).joinToString("") { part -> part.text } })
            }
        }

        val descendants = allItems(DescendantsTreeSource(healthcareClass("ENTRY"))).map { it -> it.label }
        assertTrue("OBSERVATION" in descendants && "CARE_ENTRY" in descendants)
    }

    private fun allItems(source: TreeSource): List<TreeItem> {
        val result = mutableListOf<TreeItem>()
        fun visit(item: TreeItem) {
            result.add(item)
            source.children(item).forEach { it -> visit(it) }
        }
        source.roots().forEach { it -> visit(it) }
        return result
    }
}
