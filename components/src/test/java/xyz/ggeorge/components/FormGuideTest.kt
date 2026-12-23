package xyz.ggeorge.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FormGuideTest {

    private val guide = FormGuide()

    @Test
    fun `solo escribe desde el primer digito que cambia`() {
        assertEquals(0, guide.prepare(GuideField.DNI, "", "27152814").shown)
        val fix = guide.prepare(GuideField.DNI, "27152814", "27152816")
        assertEquals(7, fix.shown)
        assertEquals(8, fix.to)
    }

    @Test
    fun `al terminar se ve entero, salvo que ya se este escribiendo otro`() {
        val first = guide.prepare(GuideField.DNI, "", "27152814")
        val second = guide.prepare(GuideField.DNI, "27152814", "11111111")
        guide.finish(first)
        assertNotNull(guide.writing(GuideField.DNI))
        guide.finish(second)
        assertNull(guide.writing(GuideField.DNI))
    }

    @Test
    fun `sigue los digitos sin salirse del campo`() {
        val places = DigitPlaces(left = 100f, right = 125f, centerY = 50f, carets = listOf(0f, 10f, 20f, 30f))
        assertEquals(Offset(100f, 50f), places.at(0f))
        assertEquals(Offset(115f, 50f), places.at(1.5f))
        assertEquals(Offset(125f, 50f), places.at(3f))
    }

    @Test
    fun `lo que falta por escribir ocupa su sitio pero no se ve`() {
        fun filter(shown: Int) =
            RevealTransformation(CouponCodeTransformation, shown).filter(AnnotatedString("0505255171462")).text
        val partial = filter(4)
        assertEquals("05-05-25-517146-2", partial.text)
        val hidden = partial.spanStyles.single()
        assertEquals(Color.Transparent, hidden.item.color)
        assertEquals("05-05", partial.text.take(hidden.start).trimEnd('-'))
        assertEquals(partial.length, hidden.end)
        assertTrue(filter(13).spanStyles.isEmpty())
    }
}
