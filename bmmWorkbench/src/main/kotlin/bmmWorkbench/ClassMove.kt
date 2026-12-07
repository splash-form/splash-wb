package org.splashform.bmmWorkbench

import org.splashform.bmmModel.definitions.BmmDefinitions
import org.splashform.bmmModel.metaModel.metaClass.BmmClass
import org.splashform.bmmModel.metaModel.model.BmmPackageContainer
import org.splashform.bmmRepository.BmmRepository
import org.splashform.splash.SplashComponentType
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.TimeUnit

/**
 * The move of a class to another package of its repository: a refactoring of its sources. The
 * package of a class is the directory of its file (`bmm/<component>/<issuer>/<package…>/<CLASS>.bmml`),
 * so the move is that of its file; a model includes the components imported by the files of its
 * classes (`import <issuer>:<component>;`), so the move may need imports added: to the file moved,
 * for the components of the classes it refers to, and to the files of its clients, for its new
 * component. The model is compiled again afterwards: it is not changed in memory.
 */

// ---- Components ----

/** A component of a repository, as imported: `import <issuer>:<component>;`. */
data class ComponentRef(val issuer: String, val component: String) {

    /** The import statement of this component. */
    val importStatement: String
        get() = "import $issuer:$component;"

    /** True if this component can be imported: not that of a domain (e.g. `domain-healthcare`). */
    val isImportable: Boolean
        get() = SplashComponentType.isModelComponent(component)

    override fun toString(): String = "$issuer:$component"
}

/**
 * The component of [file] (a source file or a package directory) under [bmmSrcDir] (the `bmm`
 * directory of a repository), from its path `<component>/<issuer>/…`; null if not under it.
 */
fun componentOf(bmmSrcDir: File, file: File): ComponentRef? =
    pathSegments(bmmSrcDir, file)?.takeIf { it -> it.size >= 2 }?.let { it -> ComponentRef(it[1], it[0]) }

/** The segments of the path of [file] relative to [bmmSrcDir]; null if not under it. */
private fun pathSegments(bmmSrcDir: File, file: File): List<String>? =
    file.canonicalFile.relativeToOrNull(bmmSrcDir.canonicalFile)
        ?.invariantSeparatorsPath
        ?.takeIf { it -> it.isNotEmpty() && !it.startsWith("..") }
        ?.split('/')

/** The components imported in the BMML source [text]. */
fun importedComponents(text: String): Set<ComponentRef> =
    text.lines().mapNotNull { it -> IMPORT_REGEX.find(it) }.map { it -> ComponentRef(it.groupValues[1], it.groupValues[2]) }.toSet()

/**
 * The BMML source [text] with import statements for [components] added: after its last import, if
 * it has any; else after its header comment (`+---` … `+---`), if it has one; else at its start.
 */
fun withImports(text: String, components: List<ComponentRef>): String {
    if (components.isEmpty())
        return text
    val eol = if ("\r\n" in text) "\r\n" else "\n"
    val lines = text.split(eol).toMutableList()
    val statements = components.map { it -> it.importStatement }
    val lastImport = lines.indexOfLast { it -> IMPORT_REGEX.find(it) != null }
    val headerEnd = when {
        lines.firstOrNull()?.startsWith(HEADER_RULE) == true ->
            (1 until lines.size).firstOrNull { it -> lines[it].startsWith(HEADER_RULE) }
        else -> null
    }
    when {
        lastImport >= 0 -> lines.addAll(lastImport + 1, statements)
        headerEnd != null -> lines.addAll(headerEnd + 1, listOf("") + statements)
        else -> lines.addAll(0, statements + "")
    }
    return lines.joinToString(eol)
}

// ---- Targets ----

/**
 * The packages of [repository] a class can be moved to: the directories under
 * `bmm/<component>/<issuer>`, at any depth, sorted by path.
 */
fun moveTargets(repository: BmmRepository): List<File> {
    val bmmSrcDir = repository.absBmmSrcDir
    return bmmSrcDir.walkTopDown()
        .filter { it -> it.isDirectory && (pathSegments(bmmSrcDir, it)?.size ?: 0) >= MIN_PACKAGE_DEPTH }
        .sortedBy { it -> it.relativeTo(bmmSrcDir).invariantSeparatorsPath }
        .toList()
}

/** The path of the package directory [dir] of [repository], as shown: relative to its `bmm` directory. */
fun targetLabel(repository: BmmRepository, dir: File): String =
    dir.relativeTo(repository.absBmmSrcDir).invariantSeparatorsPath

// ---- Plan ----

/** An import of [component] to add to the source [file] of a client of a class moved. */
data class ClientImportEdit(val file: File, val component: ComponentRef)

/**
 * The move of [bmmClass] from its file [source] to [target]: the [addedImports] of the file, and
 * the [clientEdits], the imports to add to the files of its clients; [warnings], what the move
 * cannot fix (e.g. a class referred to in a component that cannot be imported).
 */
class ClassMovePlan(
    val bmmClass: BmmClass,
    val source: File,
    val target: File,
    val addedImports: List<ComponentRef>,
    val clientEdits: List<ClientImportEdit>,
    val warnings: List<String>
) {
    /** The client files to change, each once, sorted. */
    val clientFiles: List<File>
        get() = clientEdits.map { it -> it.file }.distinct().sortedBy { it -> it.path }

    /**
     * Do the move: write the file at [target], with the [addedImports] (with `git mv` if the file
     * is in a git repository, so that its history follows it), and if [updateClients], add the
     * imports of the [clientEdits]. The problems met (e.g. a file that cannot be written), if any.
     */
    fun apply(updateClients: Boolean): List<String> {
        val problems = mutableListOf<String>()
        try {
            val text = withImports(source.readText(), addedImports)
            moveFile(source, target)
            target.writeText(text)
        } catch (e: IOException) {
            return listOf("Cannot move ${source.path} to ${target.path}: ${e.message ?: e}")
        }
        if (updateClients)
            clientEdits.groupBy { it -> it.file }.forEach { (file, edits) ->
                try {
                    file.writeText(withImports(file.readText(), edits.map { it -> it.component }.distinct()))
                } catch (e: IOException) {
                    problems.add("Cannot add imports to ${file.path}: ${e.message ?: e}")
                }
            }
        return problems
    }
}

/** The result of [planClassMove]: a plan, or why the class cannot be moved. */
sealed interface ClassMoveCheck {
    class Possible(val plan: ClassMovePlan) : ClassMoveCheck
    class Refused(val reason: String) : ClassMoveCheck
}

/**
 * Plan the move of [bmmClass] (as compiled in [repository]) to the package directory [targetDir].
 * Refused if: [targetDir] is not a package of [repository], or is that of the class already; it
 * has a file of the name of the class; a model including it has a class of that name already;
 * or the class is moved into a component that cannot be imported (a domain) while classes
 * outside it refer to it.
 */
fun planClassMove(repository: BmmRepository, bmmClass: BmmClass, targetDir: File): ClassMoveCheck {
    val bmmSrcDir = repository.absBmmSrcDir
    val source = File(bmmClass.sourceDescriptor.filePath).canonicalFile
    val dir = targetDir.canonicalFile
    val fileName = "${bmmClass.name}.${BmmDefinitions.BMM4_MODEL_FILE_EXTENSION}"
    val target = File(dir, fileName)
    val targetComponent = componentOf(bmmSrcDir, dir)
    val label = targetLabel(repository, dir)
    val clash = dir.listFiles()?.firstOrNull { it -> it.name.equals(fileName, ignoreCase = true) }
    val refusal = when {
        !source.isFile -> "${bmmClass.name} has no source file"
        !dir.isDirectory || targetComponent == null || (pathSegments(bmmSrcDir, dir)?.size ?: 0) < MIN_PACKAGE_DEPTH ->
            "$label is not a package of ${repository.key}"
        source.parentFile == dir -> "${bmmClass.name} is in $label already"
        clash != null -> "$label has a file ${clash.name} already"
        else -> null
    }
    if (refusal != null)
        return ClassMoveCheck.Refused(refusal)
    targetComponent!!

    val models = repository.items.values.map { it -> it.model }
    // the models including the target package, with another class of the same name
    models.filter { it -> hasPackageAt(it, dir) }.forEach { model ->
        model.classDefinitions.values.firstOrNull { it -> it.name == bmmClass.name && File(it.sourceDescriptor.filePath).canonicalFile != source }?.let { other ->
            return ClassMoveCheck.Refused("${model.modelId} includes $label, and has a class ${bmmClass.name} already (${other.sourceDescriptor.filePath})")
        }
    }

    // the instances of the class in the models having it
    val instances = models.mapNotNull { model ->
        model.classDefinitions.values.firstOrNull { it -> it.classPath == bmmClass.classPath }?.let { it -> model to it }
    }
    val warnings = mutableListOf<String>()

    // the components of the classes it refers to, that the file does not import
    val sourceText = source.readText()
    val imported = importedComponents(sourceText)
    val supplierComponents = instances.flatMap { (model, instance) ->
        model.declaredSupplierNames(instance).mapNotNull { name -> model.classDefinitions[name] }
    }.distinctBy { it -> it.name }.mapNotNull { supplier ->
        componentOf(bmmSrcDir, File(supplier.sourceDescriptor.filePath))?.let { it -> supplier to it }
    }
    val addedImports = supplierComponents
        .filter { (supplier, component) ->
            when {
                component == targetComponent || component in imported -> false
                !component.isImportable -> {
                    warnings.add("${bmmClass.name} refers to ${supplier.name}, of $component, which cannot be imported")
                    false
                }
                else -> true
            }
        }
        .map { it -> it.second }
        .distinct()
        .sortedBy { it -> it.toString() }

    // the files of its clients (classes with features of its type, and its descendants), but
    // its own, in other components, that do not import the target one
    val clientFiles = instances.flatMap { (model, instance) ->
        model.clients(instance.name).map { it -> it.client } + instance.immediateDescendants
    }.map { it -> File(it.sourceDescriptor.filePath).canonicalFile }
        .filter { it -> it.isFile && it != source }
        .distinct()
        .filter { it -> componentOf(bmmSrcDir, it) != targetComponent }
    if (!targetComponent.isImportable && clientFiles.isNotEmpty())
        return ClassMoveCheck.Refused(
            "$targetComponent cannot be imported, and classes outside it refer to ${bmmClass.name}: " +
                clientFiles.joinToString(", ") { it -> it.nameWithoutExtension }
        )
    val clientEdits = clientFiles
        .filter { it -> targetComponent !in importedComponents(it.readText()) }
        .map { it -> ClientImportEdit(it, targetComponent) }
        .sortedBy { it -> it.file.path }

    return ClassMoveCheck.Possible(ClassMovePlan(bmmClass, source, target, addedImports, clientEdits, warnings))
}

/** True if [container] has (at any depth) a package of the directory [dir]. */
private fun hasPackageAt(container: BmmPackageContainer, dir: File): Boolean =
    container.packages.values.any { it -> File(it.sourceDescriptor.filePath).canonicalFile == dir || hasPackageAt(it, dir) }

// ---- Files ----

/**
 * Move [source] to [target]: with `git mv` if [source] is tracked by git; else in the file
 * system.
 */
private fun moveFile(source: File, target: File) {
    val dir = source.parentFile
    val moved = git(dir, "ls-files", "--error-unmatch", source.name) && git(dir, "mv", source.path, target.path)
    if (!moved)
        Files.move(source.toPath(), target.toPath())
}

/** Run git with [args] in [dir]; true if it succeeded (false if git cannot be run). */
private fun git(dir: File, vararg args: String): Boolean =
    try {
        val process = ProcessBuilder(listOf("git") + args).directory(dir).redirectErrorStream(true).start()
        process.inputStream.readBytes()
        process.waitFor(GIT_TIMEOUT_SECONDS, TimeUnit.SECONDS) && process.exitValue() == 0
    } catch (e: IOException) {
        false
    }

private val IMPORT_REGEX: Regex = Regex("""^\s*import\s+([A-Za-z0-9_.\-]+)\s*:\s*([A-Za-z0-9_\-]+)\s*;""")
private const val HEADER_RULE: String = "+-"
/** The depth of the directory of a package under `bmm`: `<component>/<issuer>/<package>`. */
private const val MIN_PACKAGE_DEPTH: Int = 3
private const val GIT_TIMEOUT_SECONDS: Long = 30
