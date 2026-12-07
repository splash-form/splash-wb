import org.splashform.bmmCompiler.BmmEnv
import org.splashform.bmmRepository.BmmRepository
import org.splashform.bmmModel.metaModel.model.BmmModel
import java.io.File

/**
 * Compile the BMM repository at [path] in a [BmmRepository] added to the [BmmEnv] (as the
 * workbench does, so that the views finding a class's repository there find it); its models,
 * keyed by model id.
 */
fun compileRepository(path: String): Map<String, BmmModel> {
    val repository = BmmRepository(File(path).name, path)
    BmmEnv.addRepository(repository)
    repository.bmmCompiler.loadRepository()
    return repository.bmmModels
}

/**
 * Prepare [copy] (a copy of the `openehr-bmm` repository) for the tests moving PARTY_REF, whatever
 * the state of the repository copied (e.g. once a class has been moved in it to try the
 * workbench): PARTY_REF in its package, representation/identification; and a client of it in
 * representation, [MOVE_TEST_CLIENT], that does not import foundation.
 */
fun prepareMoveTest(copy: File) {
    val home = File(copy, "bmm/representation/org.openehr/identification/PARTY_REF.bmml")
    if (!home.isFile)
        File(copy, "bmm").walkTopDown().firstOrNull { it -> it.name == "PARTY_REF.bmml" }?.renameTo(home)
    File(copy, "bmm/representation/org.openehr/identification/$MOVE_TEST_CLIENT.bmml").writeText(
        "import org.openehr:representation;\n\nclass $MOVE_TEST_CLIENT\n\nfeature_group (\"access\")\n\n    prop party_ref : PARTY_REF ;\n\nend\n"
    )
}

/** The name of the client of PARTY_REF added by [prepareMoveTest]. */
const val MOVE_TEST_CLIENT: String = "MOVE_TEST_CLIENT"
