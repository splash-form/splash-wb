import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.splashform.awbGui.LibraryTreeSearch

class TreeSearchTest {

    private fun matches(text: String, searched: String): Boolean =
        LibraryTreeSearch.pattern(text)?.containsMatchIn(searched) ?: false

    @Test
    fun aTextMatchesAnywhereIgnoringCase() {
        assertTrue(matches("blood", "openEHR-EHR-OBSERVATION.blood_pressure.v1.0.0"))
        assertTrue(matches("BLOOD_P", "openEHR-EHR-OBSERVATION.blood_pressure.v1.0.0"))
        assertFalse(matches("pulse", "openEHR-EHR-OBSERVATION.blood_pressure.v1.0.0"))
    }

    @Test
    fun aRegularExpressionMatches() {
        assertTrue(matches(".*observation.*pressure.*", "openEHR-EHR-OBSERVATION.blood_pressure.v1.0.0"))
        assertTrue(matches("OBSERVATION\\..*\\.v1", "openEHR-EHR-OBSERVATION.blood_pressure.v1.0.0"))
        assertFalse(matches("^blood", "openEHR-EHR-OBSERVATION.blood_pressure.v1.0.0"))
    }

    @Test
    fun anInvalidRegularExpressionIsTakenLiterally() {
        assertTrue(matches("pressure(", "a pressure( b"))
        assertFalse(matches("pressure(", "pressure"))
    }

    @Test
    fun aBlankTextMatchesNothing() {
        assertNull(LibraryTreeSearch.pattern("  "))
        assertEquals(false, matches("", "anything"))
    }
}
