package xyz.ggeorge.components

import androidx.compose.ui.text.AnnotatedString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CouponCodeTransformationTest {

    private fun format(digits: String) = CouponCodeTransformation.filter(AnnotatedString(digits))

    @Test
    fun `agrega los guiones del vale impreso`() {
        assertEquals("05-04-23-123456-1", format("0504231234561").text.text)
        assertEquals("05", format("05").text.text)
        assertEquals("05-0", format("050").text.text)
    }

    @Test
    fun `el cursor es valido en cualquier posicion y longitud`() {
        val code = "0504231234561"
        for (length in 0..code.length) {
            val result = format(code.take(length))
            val mapping = result.offsetMapping
            for (offset in 0..length) {
                val shown = mapping.originalToTransformed(offset)
                assertTrue(shown in 0..result.text.length)
                assertEquals(offset, mapping.transformedToOriginal(shown))
            }
            for (shown in 0..result.text.length) {
                assertTrue(mapping.transformedToOriginal(shown) in 0..length)
            }
        }
    }
}
