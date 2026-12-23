package xyz.ggeorge.fisesms

import org.junit.Assert.assertEquals
import org.junit.Test
import xyz.ggeorge.core.domain.Fise
import xyz.ggeorge.fisesms.framework.ui.navigation.screens.transactions.groupByMonth
import java.util.Calendar

class CouponHistoryTest {

    private fun at(year: Int, month: Int, day: Int): Long =
        Calendar.getInstance().apply { clear(); set(year, month - 1, day, 12, 0) }.timeInMillis

    private fun coupon(code: String, millis: Long?, amount: Double? = 20.0) =
        Fise.Processed("12345678", code, amount, millis?.let { (it / 1000).toString() })

    @Test
    fun `agrupa por mes y dia y suma lo que ingreso`() {
        val months = groupByMonth(
            listOf(
                coupon("1", at(2026, 12, 23)),
                coupon("2", at(2026, 12, 23), amount = 25.0),
                coupon("3", at(2026, 12, 22)),
                coupon("4", at(2026, 11, 30), amount = null),
                coupon("5", null)
            ),
            now = at(2026, 12, 23)
        )

        assertEquals(listOf("Diciembre 2026", "Noviembre 2026", "Sin fecha"), months.map { it.label })
        assertEquals(listOf(3, 1, 1), months.map { it.count })
        assertEquals(65.0, months[0].total, 0.0)
        assertEquals(0.0, months[1].total, 0.0)
        assertEquals(listOf("Hoy", "Ayer"), months[0].days.map { it.label })
        assertEquals(listOf("1", "2"), months[0].days[0].coupons.map { it.code })
    }
}
