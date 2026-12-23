package xyz.ggeorge.fisesms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.ggeorge.core.domain.FiseAgent
import org.junit.Assert.assertNull
import xyz.ggeorge.core.domain.Fise
import xyz.ggeorge.core.domain.SMS
import xyz.ggeorge.core.domain.state.FiseState
import xyz.ggeorge.core.util.FiseStateResolver

class FiseMessagesTest {

    private val processed =
        "El cupon se proceso correctamente.\nDNI: 27152814\nCUPON: 0505255171462\nIMPORTE: S/. 20"
    private val balance =
        "El saldo de su cuenta ah01 es:\nSaldo disponible: S/. 150.00\nSaldo contable: S/. 200.51"

    @Test
    fun `clasifica cada plantilla de respuesta`() {
        assertEquals(FiseState.PROCESSED, FiseStateResolver.determine(processed))
        assertEquals(
            FiseState.PREVIOUSLY_PROCESSED,
            FiseStateResolver.determine("VALE PROCESADO: 2024/10/25 22:45:04 000010123456781")
        )
        assertEquals(FiseState.WRONG, FiseStateResolver.determine("DOC.BENEF. O VALE ERRADO"))
        assertEquals(FiseState.CHECK_BALANCE, FiseStateResolver.determine(balance))
    }

    @Test
    fun `un aviso que empieza con El no es un vale procesado`() {
        assertEquals(
            FiseState.SYNTAX_ERROR,
            FiseStateResolver.determine("El servicio no se encuentra disponible")
        )
        assertEquals(FiseState.SYNTAX_ERROR, FiseStateResolver.determine(null))
    }

    @Test
    fun `lee el saldo contable y no el disponible`() {
        assertEquals(200.51, FiseStateResolver.balanceAmount(balance)!!, 0.0)
    }

    @Test
    fun `extrae los datos del vale procesado`() {
        val fise = Fise.fromSMS(processed, FiseState.PROCESSED) as Fise.Processed
        assertEquals("27152814", fise.dni)
        assertEquals("0505255171462", fise.code)
        assertEquals("S/ 20.00", fise.amountLabel)
    }

    @Test
    fun `los SMS usan el alias configurado`() {
        assertEquals(
            "fise tienda7 27152814 0505255171462",
            Fise.ToSend("27152814", "0505255171462").payload("tienda7")
        )
        assertEquals("Saldo tienda7", Fise.balancePayload("tienda7"))
    }

    @Test
    fun `acepta un vale pegado con guiones`() {
        assertEquals("0504231234561", Fise.ToSend.sanitizeCode("05-04-23-123456-1"))
        assertEquals("27152814", Fise.ToSend.sanitizeDni(" 2715 2814 "))
    }

    @Test
    fun `acepta respuestas del numero configurado y de los oficiales`() {
        assertTrue(SMS("+55555", "").isFromService("12345"))
        assertTrue(SMS("12345", "").isFromService("12345"))
        assertFalse(SMS("99999", "").isFromService("12345"))
    }

    @Test
    fun `el RUC de una persona contiene su DNI`() {
        val agent = FiseAgent.from("000010123456781")!!
        assertEquals("10123456781", agent.ruc)
        assertEquals("DNI 12345678", agent.label)
        assertTrue(agent.isSameAs(FiseAgent.from("12345678")!!))
        assertTrue(agent.isSameAs(FiseAgent.from("10123456781")!!))
        assertFalse(agent.isSameAs(FiseAgent.from("87654321")!!))

        assertEquals("RUC 20123456789", FiseAgent.from("000020123456789")!!.label)
        assertEquals("01234567", FiseAgent.from("01234567")!!.dni) // Hay DNI que empiezan por cero.
        assertNull(FiseAgent.from(""))
        assertNull(FiseAgent.from("123456789"))
    }
}
