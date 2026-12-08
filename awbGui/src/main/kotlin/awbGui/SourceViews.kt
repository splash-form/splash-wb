package org.splashform.awbGui

import org.splashform.workbenchUi.SubTabbedPane
import org.splashform.workbenchUi.CentredText
import org.splashform.workbenchUi.ToggleChip
import androidx.compose.foundation.layout.Column
import org.splashform.swt.SwtWriter
import org.splashform.swt.SwtRmAttributes
import org.splashform.swt.SwtGenerator
import kotlinx.serialization.json.JsonObject
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.splashform.adl2Shredder.ShreddedArchetypeWriter
import org.splashform.adlLanguage.CadlToken
import org.splashform.amm2Materializer.ArchetypeMaterializer
import org.splashform.aom2.persistence.AomForm
import org.splashform.aom2.persistence.AomFormat
import org.splashform.archetypeCompiler.CompilationState
import org.splashform.archetypeLibrary.ArchLibArchetype
import org.splashform.archetypeLibrary.ArchLibTemplate
import org.splashform.archetypeLibrary.ArchetypeLibraryInterface
import org.splashform.grammarUtils.LogLevel
import org.splashform.grammarUtils.logger.CompileStatus
import org.splashform.workbenchUi.CodeCompletions
import org.splashform.workbenchUi.CodeEditor
import org.splashform.workbenchUi.CodeEditorState
import org.splashform.workbenchUi.CodeFindHolder
import org.splashform.workbenchUi.CodeLanguage
import org.splashform.workbenchUi.StyledSpan
import org.splashform.workbenchUi.TableColumn
import org.splashform.workbenchUi.TableView
import org.splashform.workbenchUi.TabsState
import org.splashform.workbenchUi.isDarkTheme

/** The formats in which the flat form and OPT of an archetype are shown. */
enum class SerialisationFormat(val title: String) {
    ADL2("ADL2"),
    JSON("JSON")
}

// ---- Source ----

/** The source of [archetype]: its source file in the `adl2` directory of the library of [state], read only. */
@Composable
fun SourceView(state: LibraryState, archetype: ArchLibArchetype) {
    val libraryInterface = state.libraryInterface
    val text by produceState<String?>(null, archetype, libraryInterface) {
        value = withContext(Dispatchers.IO) { sourceText(libraryInterface, archetype) }
    }
    when (val source = text) {
        null -> CentredText("")
        else -> ReadOnlyText(source, SourceSyntax.ADL, archetype, findHolder = state.findHolder(archetype, ArchetypeTab.SOURCE.name))
    }
}

/** The text of the source file of [archetype] in the `adl2` directory of [libraryInterface]; or why there is none. */
fun sourceText(libraryInterface: ArchetypeLibraryInterface?, archetype: ArchLibArchetype): String {
    val file = libraryInterface?.legacySourceFile(File(archetype.sourcePath), archetype.id)
    return when {
        file != null -> file.readText()
        else -> "-- no source file of ${archetype.id.physicalId} in ${ArchetypeLibraryInterface.LEGACY_FILES_DIR}"
    }
}

/**
 * The source of the definition of [archetype] (in cADL), of its shredded form, read only; read
 * again once changed, when next shown (e.g. on going to a line of it from the TODO tool, see
 * [LibraryState.definitionGoTo]).
 */
@Composable
fun DefinitionSourceView(state: LibraryState, archetype: ArchLibArchetype) {
    val goTo = state.definitionGoTo?.takeIf { it -> it.qualifiedName == archetype.qualifiedName }
    val modified = remember(goTo, state.compileRevision) { File(archetype.sourcePath, ArchetypeMaterializer.DEFINITION_FILE).lastModified() }
    // the text, with when its file was changed when read
    // with its codes as shown (see CodeDisplay)
    val codes = state.codeDisplay
    val read by produceState<Pair<Long, String>?>(null, archetype, modified, codes) {
        value = modified to withContext(Dispatchers.IO) {
            definitionSourceText(archetype).let { it -> codes.freshRestorer()?.restoreCodes(it, archetype) ?: it }
        }
    }
    when (val source = read) {
        null -> CentredText("")
        // the line is gone to once the text read is the current one
        else -> ReadOnlyText(
            source.second, SourceSyntax.CADL, archetype,
            findHolder = state.findHolder(archetype, "${ArchetypeTab.DEFINITION.name}/${DefinitionTab.SOURCE.name}"),
            goToLine = goTo?.line?.takeIf { _ -> source.first == modified },
            onGoTo = { state.definitionGoTo = null }
        )
    }
}

/** The text of the definition of [archetype] (its `definition.cdl` file); or why there is none. */
fun definitionSourceText(archetype: ArchLibArchetype): String {
    val file = File(archetype.sourcePath, ArchetypeMaterializer.DEFINITION_FILE)
    return when {
        file.isFile -> file.readText()
        else -> "-- no definition file ${file.path}"
    }
}

// ---- ADL 1.4 codes ----

/** A code of an archetype converted from ADL 1.4: its ADL 2 [code], and the ADL 1.4 code it had. */
data class Adl14CodeRow(val code: String, val adl14Code: String)

/**
 * The ADL 1.4 codes of [archetype], if converted from ADL 1.4: each of its codes with the ADL 1.4
 * code it had (from the code map of its shredded form).
 */
@Composable
fun Adl14CodesView(archetype: ArchLibArchetype) {
    val rows by produceState<Result<List<Adl14CodeRow>?>?>(null, archetype) {
        value = withContext(Dispatchers.IO) { runCatching { adl14CodeRows(archetype) } }
    }
    when (val result = rows) {
        null -> CentredText("")
        else -> result.fold(
            onSuccess = { it ->
                when (it) {
                    null -> CentredText("Not converted from ADL 1.4: no ADL 1.4 codes")
                    else -> TableView(
                        it,
                        listOf(
                            TableColumn("ADL 2 code", 0.5f, monospace = true) { row -> row.code },
                            TableColumn("ADL 1.4 code", 0.5f, monospace = true) { row -> row.adl14Code }
                        ),
                        Modifier.fillMaxSize()
                    )
                }
            },
            onFailure = { it -> CentredText("Cannot read the ADL 1.4 codes: $it") }
        )
    }
}

/**
 * The rows of the ADL 1.4 code map of [archetype] (by its ADL 2 codes, in order); null if it has
 * none (not converted from ADL 1.4).
 */
fun adl14CodeRows(archetype: ArchLibArchetype): List<Adl14CodeRow>? {
    val file = File(archetype.sourcePath, ShreddedArchetypeWriter.ADL14_CODES_FILE_PATH).takeIf { it -> it.isFile } ?: return null
    return Json.parseToJsonElement(file.readText()).jsonObject
        .map { (code, adl14Code) -> Adl14CodeRow(code, adl14Code.jsonPrimitive.content) }
        .sortedWith { a, b -> compareCodes(a.code, b.code) }
}

// ---- Flat form and OPT ----

/** The flat form of [archetype], in the format of the sub-tab selected of [tabs], in the language of [state]. */
@Composable
fun FlatView(state: LibraryState, archetype: ArchLibArchetype, tabs: TabsState) {
    SubTabbedPane(tabs) { format ->
        when {
            !archetype.isValid -> CentredText(notValidText(archetype, "flat form"))
            else -> {
                val language = shownLanguage(state, archetype)
                // the codes as shown (see CodeDisplay)
                val codes = state.codeDisplay
                GeneratedText(state, archetype, syntaxOf(format), "${ArchetypeTab.FLAT.name}/$format", format, language, codes) {
                    when (format) {
                        SerialisationFormat.JSON.name -> prettyJson(codes.json(archetype.serialiseDto(AomForm.FLAT, AomFormat.JSON), archetype))
                        else -> codes.adl(archetype.serialiseFlatAdl2(language), archetype)
                    }
                }
            }
        }
    }
}

/** The id of the sub-tab of the OPT showing it as a tree (see [OptView]). */
const val OPT_TREE_TAB: String = "TREE"

/** The ids of the sub-tabs of the OPT showing its SPLASH web template, flat and structured (see [SwtView]). */
const val OPT_SWT_FLAT_TAB: String = "SWT_FLAT"
const val OPT_SWT_STRUCTURED_TAB: String = "SWT_STRUCTURED"

/**
 * The operational template of [archetype], if a template, as in the sub-tab selected of [tabs]:
 * as a tree (as the definition, with the choices of [view]), or in a format, in the language of
 * [state].
 */
@Composable
fun OptView(state: LibraryState, archetype: ArchLibArchetype, tabs: TabsState, view: DefinitionViewState) {
    when {
        archetype !is ArchLibTemplate -> CentredText("Only templates have an operational template")
        archetype.compilationState != CompilationState.VALIDATED -> CentredText(notValidText(archetype, "operational template"))
        else -> SubTabbedPane(tabs) { format ->
            val language = shownLanguage(state, archetype)
            if (format == OPT_TREE_TAB) {
                val refModel = runCatching { archetype.refModel }.getOrNull()
                GeneratedContent(generatedValue(state, archetype, OPT_TREE_TAB) { archetype.opt }) { opt ->
                    when (language) {
                        null -> CentredText("No language")
                        else -> DefinitionTree(state, archetype, opt, opt, refModel, language, view)
                    }
                }
                return@SubTabbedPane
            }
            if (format == OPT_SWT_FLAT_TAB || format == OPT_SWT_STRUCTURED_TAB) {
                SwtView(state, archetype, format == OPT_SWT_FLAT_TAB)
                return@SubTabbedPane
            }
            val codes = state.codeDisplay
            GeneratedText(state, archetype, syntaxOf(format), "${ArchetypeTab.OPT.name}/$format", format, language, codes) {
                when (format) {
                    SerialisationFormat.JSON.name -> prettyJson(codes.json(archetype.serialiseDto(AomForm.OPT, AomFormat.JSON), archetype))
                    else -> codes.adl(archetype.serialiseOptAdl2(language), archetype)
                }
            }
        }
    }
}

/**
 * The SPLASH web template of the template [archetype], [isFlat] or structured, in the language
 * of [state] (else `en`), with its codes as shown (see [CodeDisplay]), with the RM attributes not
 * constrained of the choice kept in the config ([OutputSettings.swtRmAttributes]).
 */
@Composable
private fun SwtView(state: LibraryState, archetype: ArchLibTemplate, isFlat: Boolean) {
    val choice = state.app.config.outputs.swtRmAttributes
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text("RM attributes:", style = MaterialTheme.typography.labelMedium)
            SwtRmAttributes.entries.forEach { it ->
                ToggleChip(it.title, it == choice) { state.app.saveOutputs(state.app.config.outputs.copy(swtRmAttributes = it)) }
            }
        }
        val codes = state.codeDisplay
        val language = state.language
        val tab = if (isFlat) OPT_SWT_FLAT_TAB else OPT_SWT_STRUCTURED_TAB
        GeneratedText(state, archetype, SourceSyntax.PLAIN, "${ArchetypeTab.OPT.name}/$tab", tab, language, codes, choice) {
            // a restorer of its own, off the UI thread
            val restorer = codes.freshRestorer()
            val root = SwtGenerator(archetype.opt, archetype.refModel, language, choice, codeShown = { code, archetypeRef ->
                restorer?.adl14Code(code, archetypeRef) ?: code
            }).generate()
            SWT_JSON.encodeToString(JsonObject.serializer(), if (isFlat) SwtWriter.flat(root) else SwtWriter.structured(root))
        }
    }
}

private val SWT_JSON: Json = Json { prettyPrint = true }

/** The syntax of the text of the sub-tab [format] (see [SerialisationFormat]). */
private fun syntaxOf(format: String): SourceSyntax =
    when (format) {
        SerialisationFormat.ADL2.name -> SourceSyntax.ADL
        else -> SourceSyntax.PLAIN
    }

private fun notValidText(archetype: ArchLibArchetype, what: String): String =
    when {
        archetype.compileAttempted -> "No $what: ${archetype.compilationState.displayName.lowercase()} (see Validity)"
        else -> "No $what yet: not compiled"
    }

/**
 * The text made by [generate] (e.g. a serialisation of [archetype]), in [syntax], generated as by
 * [generatedValue], afresh when [archetype], its compile state, or [keys] change; read only.
 */
@Composable
private fun GeneratedText(state: LibraryState, archetype: ArchLibArchetype, syntax: SourceSyntax, tab: String, vararg keys: Any?, generate: () -> String) {
    GeneratedContent(generatedValue(state, archetype, *keys, generate = generate)) { it ->
        ReadOnlyText(it, syntax, archetype, *keys, findHolder = state.findHolder(archetype, tab))
    }
}

/**
 * The value made by [generate] from [archetype] (e.g. a serialisation, or tables of its paths),
 * generated with the compiler (once no other window uses it, since it may build the flat form),
 * off the UI thread, afresh when [archetype], its compile state, or [keys] change; null while
 * it is being generated.
 */
@Composable
fun <T> generatedValue(state: LibraryState, archetype: ArchLibArchetype, vararg keys: Any?, generate: () -> T): Result<T>? {
    val compilationState = archetype.compilationState
    val value by produceState<Result<T>?>(null, archetype, compilationState, *keys) {
        value = null
        value = state.app.useCompiler { withContext(Dispatchers.IO) { runCatching(generate) } }
    }
    return value
}

/** The [content] showing the value of [result] (see [generatedValue]); else that it is being generated, or why it could not be. */
@Composable
fun <T> GeneratedContent(result: Result<T>?, content: @Composable (T) -> Unit) {
    when (result) {
        null -> CentredText("Generating...")
        else -> result.fold(
            onSuccess = { it -> content(it) },
            onFailure = { it -> CentredText("Cannot generate it: $it") }
        )
    }
}

/**
 * [text] in a read-only editor, kept (e.g. its scroll position) while [keys] do not change,
 * coloured as [syntax] once its tokens are found (off the UI thread, since an OPT may be large).
 * If [goToLine] is set, the caret goes to that line, brought into view, then [onGoTo] is called.
 */
@Composable
private fun ReadOnlyText(text: String, syntax: SourceSyntax, vararg keys: Any?, findHolder: CodeFindHolder? = null, goToLine: Int? = null,
                         onGoTo: () -> Unit = {}) {
    val editorState = remember(text, *keys) { CodeEditorState(text) }
    LaunchedEffect(editorState, goToLine) {
        if (goToLine != null) {
            editorState.goToLine(goToLine)
            onGoTo()
        }
    }
    val tokens by produceState<List<CadlToken>>(emptyList(), text, syntax) {
        value = withContext(Dispatchers.Default) { syntax.tokens(text) }
    }
    val dark = isDarkTheme()
    val language = remember(tokens, dark) {
        when {
            tokens.isEmpty() -> PlainText
            else -> TokenColouredText(tokens, cadlStyles(dark))
        }
    }
    CodeEditor(editorState, language, Modifier.fillMaxSize(), readOnly = true, findHolder = findHolder)
}

/** [bytes] of JSON, indented. */
fun prettyJson(bytes: ByteArray): String {
    val text = bytes.toString(Charsets.UTF_8)
    return runCatching { prettyJson.encodeToString(JsonElement.serializer(), prettyJson.parseToJsonElement(text)) }.getOrDefault(text)
}

@OptIn(ExperimentalSerializationApi::class)
private val prettyJson: Json = Json {
    prettyPrint = true
    prettyPrintIndent = "  "
}

/** Text shown as it is, not coloured, with no completions or links. */
private object PlainText : CodeLanguage {
    override fun spans(text: String): List<StyledSpan> = emptyList()
    override fun completions(text: String, caret: Int, isExplicit: Boolean): CodeCompletions? = null
    override fun linkAt(text: String, offset: Int): IntRange? = null
    override fun openLink(text: String, offset: Int) {}
}

// ---- Validity ----

/** The errors and warnings of the compile of [archetype], as of [revision]. */
@Composable
fun ValidityView(archetype: ArchLibArchetype, revision: Int) {
    val statuses = remember(archetype, revision) { compileStatuses(archetype) }
    Column(Modifier.fillMaxSize().padding(8.dp)) {
        Text(
            when {
                !archetype.compileAttempted -> "Not compiled yet"
                else -> "${archetype.compilationState.displayName}: ${statuses.count { it -> it.level == LogLevel.ERROR }} errors, ${statuses.count { it -> it.level == LogLevel.WARN }} warnings"
            },
            Modifier.padding(bottom = 8.dp),
            fontWeight = FontWeight.SemiBold
        )
        if (statuses.isNotEmpty())
            TableView(
                statuses,
                listOf(
                    TableColumn("Level", 0.08f) { it -> it.level.name.lowercase() },
                    TableColumn("Path", 0.30f, monospace = true) { it -> it.sourceArtefactPath },
                    TableColumn("Line", 0.06f) { it -> if (it.sourceLine > 0) it.sourceLine.toString() else "" },
                    TableColumn("Message", 0.56f) { it -> it.message }
                ),
                Modifier.fillMaxSize()
            )
    }
}

/**
 * The errors and warnings of [archetype] (errors first); none if they cannot be read now (being
 * changed by its compile under way).
 */
internal fun compileStatuses(archetype: ArchLibArchetype): List<CompileStatus> =
    runCatching { archetype.errors.statuses.values.flatMap { it -> it.toList() } }
        .getOrDefault(emptyList())
        .filter { it -> it.level != LogLevel.OFF }
        .sortedBy { it -> it.level.ordinal }
