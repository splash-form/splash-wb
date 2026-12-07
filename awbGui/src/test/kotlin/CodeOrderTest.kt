import org.splashform.awbGui.compareCodes
import kotlin.test.Test
import kotlin.test.assertEquals

/** The order of the codes of a terminology, as shown. */
class CodeOrderTest {

    @Test
    fun codesAreOrderedByLeaderThenNumerically() {
        val codes = listOf("at1", "id10", "/data/items", "ac2", "id2", "id10.1", "id1.0.3", "id1", "at0.5")
        assertEquals(
            listOf("id1", "id1.0.3", "id2", "id10", "id10.1", "at0.5", "at1", "ac2", "/data/items"),
            codes.sortedWith { a, b -> compareCodes(a, b) }
        )
    }
}
