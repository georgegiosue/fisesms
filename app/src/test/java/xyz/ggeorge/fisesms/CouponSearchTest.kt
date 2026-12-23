package xyz.ggeorge.fisesms

import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.ggeorge.core.domain.Fise
import xyz.ggeorge.fisesms.data.CouponSearch

class CouponSearchTest {

    private fun at(year: Int, month: Int, day: Int): Long =
        Calendar.getInstance().apply { clear(); set(year, month - 1, day, 12, 0) }.timeInMillis

    private fun coupon(dni: String, code: String, millis: Long?) =
        Fise.Processed(dni, code, 20.0, millis?.let { (it / 1000).toString() })

    private val now = at(2027, 1, 1)
    private val a = coupon("10000001", "0505250000017", now)
    private val b = coupon("10000002", "0505250000025", at(2026, 12, 31))
    private val c = coupon("10000001", "0505250000033", at(2026, 12, 23))
    private val d = coupon("10000003", "0909250000041", at(2025, 9, 23))
    private val undated = coupon("10000004", "0505250000058", null)

    private fun assertFinds(query: String, vararg expected: Fise.Processed) = assertEquals(
        query, expected.map { it.code }, CouponSearch(query, now).find(listOf(a, b, c, d, undated)).map { it.code }
    )

    @Test
    fun `sin nada escrito salen todos`() {
        assertTrue(CouponSearch("  ").isEmpty)
        assertFinds("", a, b, c, d, undated)
    }

    @Test
    fun `por DNI o vale, enteros, en grupos o una parte`() {
        assertFinds("10000001", a, c)
        assertFinds("10 00 00 04", undated)
        assertFinds("05-05-25-000002-5", b)
        assertFinds("DNI 10000003", d)
        assertFinds("0033", c)
        assertFinds("99999")
    }

    @Test
    fun `por fecha, escrita de cualquier forma`() {
        assertFinds("hoy", a)
        // El día anterior puede ser de otro año.
        assertFinds("Ayer", b)
        assertFinds("23/12", c)
        assertFinds("23/12/26", c)
        assertFinds("23/12/2025")
        assertFinds("23/", c, d)
        assertFinds("23 de diciembre", c)
        assertFinds("DICIEMBRE 2026", b, c)
        assertFinds("septiembre", d)
        assertFinds("setiembre", d)
        assertFinds("miércoles", c)
        assertFinds("dic", b, c)
    }

    @Test
    fun `lo que se junta se cumple todo`() {
        assertFinds("10000001 diciembre", c)
        assertFinds("10000002 23/12")
    }

    @Test
    fun `lo que no entiende no se hace pasar por una busqueda sin resultados`() {
        assertEquals(listOf("semana", "pasada"), CouponSearch("la semana pasada").unknown)
        assertEquals(listOf("45/12"), CouponSearch("45/12").unknown)
        assertEquals(listOf("12/13"), CouponSearch("12/13").unknown)
        assertFinds("diciembre perdido")
    }
}
