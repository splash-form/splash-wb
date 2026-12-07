package org.splashform.awbGui

import org.splashform.adl14Coding.Adl14CodeRestorer
import org.splashform.archetypeLibrary.ArchLibArchetype
import org.splashform.archetypeLibrary.ArchetypeLibrary

/**
 * How the codes of the artefacts of [library] are shown: as they are, in ADL 2 coding (`id5`,
 * `at39`), or, if [isAdl14], in ADL 1.4 coding (`at0004`, `at0039`): the ADL 1.4 codes recorded
 * when an ADL 1.4-coded artefact was shredded, else their computed forms (see
 * [Adl14CodeRestorer.computeUnrecorded]). Codes are looked up for an artefact, or (e.g. in an
 * OPT, below the root of an included archetype) by archetype id or reference. For use on one
 * thread; [freshRestorer] gives another, e.g. for a background job.
 */
class CodeDisplay(library: ArchetypeLibrary?, isAdl14: Boolean) {

    val library: ArchetypeLibrary? = library

    val isAdl14: Boolean = isAdl14

    private val restorer: Adl14CodeRestorer? = freshRestorer()

    /** A new restorer for ADL 1.4 coding (null in ADL 2 coding), with caches of its own. */
    fun freshRestorer(): Adl14CodeRestorer? = if (isAdl14 && library != null) Adl14CodeRestorer(library, computeUnrecorded = true) else null

    /** [code], of [archetype], as shown. */
    fun code(code: String, archetype: ArchLibArchetype): String = restorer?.adl14Code(code, archetype) ?: code

    /** [code], of the archetype with id (or reference) [archetypeRef], as shown. */
    fun code(code: String, archetypeRef: String): String = restorer?.adl14Code(code, archetypeRef) ?: code

    /** [text] (a path, cADL, a constraint), of [archetype], with its codes as shown. */
    fun text(text: String, archetype: ArchLibArchetype): String = restorer?.restoreCodes(text, archetype) ?: text

    /** [text], of the archetype with id (or reference) [archetypeRef], with its codes as shown. */
    fun text(text: String, archetypeRef: String): String = restorer?.restoreCodes(text, archetypeRef) ?: text

    /** [adl], [archetype] serialised in ADL 2, with its codes as shown (using a fresh restorer, so on any thread). */
    fun adl(adl: String, archetype: ArchLibArchetype): String = freshRestorer()?.restoreAdl(adl, archetype) ?: adl

    /** [json], [archetype] serialised in JSON, with its codes as shown (using a fresh restorer, so on any thread). */
    fun json(json: ByteArray, archetype: ArchLibArchetype): ByteArray = freshRestorer()?.restoreJson(json, archetype) ?: json
}
