package xyz.ggeorge.fisesms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import xyz.ggeorge.core.domain.state.FiseState
import xyz.ggeorge.fisesms.data.settings.AppSettings

class AppSettingsTest {

    @Test
    fun `no pide el saldo tras un canje si no se activo`() {
        assertFalse(AppSettings().shouldCheckBalanceAfter(FiseState.PROCESSED))
    }

    @Test
    fun `activado, solo pide el saldo si el vale se proceso`() {
        val settings = AppSettings(checkBalanceAfterRedeem = true)
        // Que el propio saldo no dispare otra consulta evita un bucle de SMS.
        assertEquals(listOf(FiseState.PROCESSED), FiseState.entries.filter(settings::shouldCheckBalanceAfter))
    }
}
