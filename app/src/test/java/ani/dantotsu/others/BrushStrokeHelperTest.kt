package ani.dantotsu.others

import ani.dantotsu.settings.saving.PrefName
import org.junit.Assert.assertEquals
import org.junit.Test

class BrushStrokeHelperTest {

    @Test
    fun `indigo accent constant matches Cream Ink design specification`() {
        assertEquals(0xFF5B3DF5.toInt(), BrushStrokeHelper.INDIGO_ACCENT)
    }

    @Test
    fun `cream ink theme is the default theme preference`() {
        assertEquals("OCEAN", PrefName.Theme.data.default)
    }
}
