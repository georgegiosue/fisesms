package xyz.ggeorge.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AxisTicksTest {

    @Test
    fun `usa valores redondos que abarcan los datos`() {
        assertEquals(listOf(0.0, 100.0, 200.0, 300.0), axisTicks(60.0, 200.51))
    }

    @Test
    fun `siempre hay al menos dos valores y pocos`() {
        listOf(200.0 to 200.0, 0.0 to 0.0, -30.0 to 12.5, 199.99 to 200.01, 5.0 to 98_765.0).forEach { (min, max) ->
            val ticks = axisTicks(min, max)
            assertTrue("$ticks", ticks.size in 2..5 && ticks.first() <= min && ticks.last() >= max)
        }
    }
}
