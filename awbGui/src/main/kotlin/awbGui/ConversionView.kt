package org.splashform.awbGui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.splashform.adl14Converter.Adl14ArtefactConversion
import org.splashform.adl14Converter.Adl14ArtefactMessage
import org.splashform.adl14Converter.Adl14ConversionMessageFile
import org.splashform.archetypeLibrary.ArchLibArchetype
import org.splashform.archetypeLibrary.ArchLibTemplate
import org.splashform.archetypeLibrary.ArchLibTemplateOverlay
import org.splashform.workbenchUi.TableColumn
import org.splashform.workbenchUi.TableView
import java.io.File

/**
 * The conversion of [archetype] from its original source (an ADL 1.4 archetype, or an OET
 * template), in the last conversion of the repository of its library (see
 * [Adl14ConversionMessageFile]); null if it was not converted.
 */
fun artefactConversion(archetype: ArchLibArchetype): Adl14ArtefactConversion? {
    val repoDir = runCatching { File(archetype.library.libraryAccess.rootPath).absoluteFile }.getOrNull() ?: return null
    return when (archetype) {
        is ArchLibTemplateOverlay -> Adl14ConversionMessageFile.conversionOf(repoDir, archetype.id.physicalId, archetype.template.id.physicalId)
        else -> Adl14ConversionMessageFile.conversionOf(repoDir, archetype.id.physicalId)
    }
}

// ---- Severity ----

/** The most severe level of the messages of an artefact (of its compilation, or its conversion). */
enum class Severity {
    NONE,
    WARNING,
    ERROR
}

/** The severity of the messages of the compilation of [archetype] (see the Validity tab). */
fun validitySeverity(archetype: ArchLibArchetype): Severity {
    val errors = runCatching { archetype.errors }.getOrNull() ?: return Severity.NONE
    return when {
        errors.errorCount > 0 -> Severity.ERROR
        errors.warningCount > 0 -> Severity.WARNING
        else -> Severity.NONE
    }
}

/** The severity of the messages of the conversion of [archetype] from its original source (see the Conversion tab); of a template, those of its overlays too. */
fun conversionSeverity(archetype: ArchLibArchetype): Severity {
    val messages = artefactConversion(archetype)?.messages ?: return Severity.NONE
    return when {
        messages.any { it -> it.isError } -> Severity.ERROR
        messages.isNotEmpty() -> Severity.WARNING
        else -> Severity.NONE
    }
}

/** The more severe of the severities of the compilation and the conversion of [archetype]. */
fun artefactSeverity(archetype: ArchLibArchetype): Severity = maxOf(validitySeverity(archetype), conversionSeverity(archetype))


/**
 * The conversion of [archetype] from its original source: the source, when it was converted,
 * and the errors and warnings of the conversion (errors first); of a template, those of its
 * overlays too, each with the artefact it is about.
 */
@Composable
fun ConversionView(archetype: ArchLibArchetype) {
    val conversion = artefactConversion(archetype)
    Column(Modifier.fillMaxSize().padding(8.dp)) {
        when (conversion) {
            null -> Text("Not converted from an original source")
            else -> {
                val messages = conversion.messages.sortedBy { it -> if (it.isError) 0 else 1 }
                Text("Converted from ${conversion.source}" + (if (conversion.time.isNotEmpty()) " at ${conversion.time}" else ""),
                    Modifier.padding(bottom = 4.dp))
                Text("${messages.count { it -> it.isError }} errors, ${messages.count { it -> !it.isError }} warnings",
                    Modifier.padding(bottom = 8.dp), fontWeight = FontWeight.SemiBold)
                if (messages.isNotEmpty())
                    TableView(
                        messages,
                        listOfNotNull(
                            TableColumn("Level", 0.08f) { it -> if (it.isError) "error" else "warning" },
                            TableColumn<Adl14ArtefactMessage>("Artefact", 0.30f, monospace = true) { it -> it.artefactId }.takeIf { _ -> archetype is ArchLibTemplate },
                            TableColumn("Message", if (archetype is ArchLibTemplate) 0.62f else 0.92f) { it -> it.text }
                        ),
                        Modifier.fillMaxSize()
                    )
            }
        }
    }
}
