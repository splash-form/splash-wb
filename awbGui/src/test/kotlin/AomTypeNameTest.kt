import kotlin.test.Test
import kotlin.test.assertEquals
import org.splashform.awbGui.aomTypeName

class AomTypeNameTest {

    @Test
    fun anAomTypeIsNamedAsInTheSpecification() {
        assertEquals("C_COMPLEX_OBJECT", aomTypeName("CComplexObject"))
        assertEquals("C_ATTRIBUTE", aomTypeName("CAttribute"))
        assertEquals("C_ARCHETYPE_ROOT", aomTypeName("CArchetypeRoot"))
    }

    @Test
    fun theWordsOfOtherAomTypesAreSeparated() {
        assertEquals("ARCHETYPE_SLOT", aomTypeName("ArchetypeSlot"))
        assertEquals("C_DV_QUANTITY", aomTypeName("CDvQuantity"))
        assertEquals("C_STRING", aomTypeName("CString"))
    }
}
