import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.splashform.bmmUi.RmIcons

class RmIconsTest {

    @Test
    fun aClassHasItsIconElseThatOfAnAncestor() {
        assertEquals(listOf("item_tree", "item_structure", "data_structure"), RmIcons.candidateNames(listOf("ITEM_TREE", "ITEM_STRUCTURE", "DATA_STRUCTURE"), null, null))
    }

    @Test
    fun aGenericTypeHasTheIconOfItsParameterFirst() {
        assertEquals(listOf("dv_interval-dv_quantity", "dv_interval", "data_value"), RmIcons.candidateNames(listOf("DV_INTERVAL", "DATA_VALUE"), "DV_QUANTITY", null))
    }

    @Test
    fun aVariantIsTriedForEachClassThenAloneThenWithout() {
        assertEquals(listOf("cluster-slot", "item-slot", "slot", "cluster", "item"), RmIcons.candidateNames(listOf("CLUSTER", "ITEM"), null, "slot"))
    }

    @Test
    fun theGenericParameterOfATypeIsFound() {
        assertEquals("DV_QUANTITY", RmIcons.genericParameter("DV_INTERVAL<DV_QUANTITY>"))
        assertEquals("K", RmIcons.genericParameter("Hash<K, V>"))
        assertNull(RmIcons.genericParameter("DV_TEXT"))
        assertNull(RmIcons.genericParameter(null))
    }
}
