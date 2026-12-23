package xyz.ggeorge.fisesms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.ggeorge.core.domain.Fise
import xyz.ggeorge.core.domain.exceptions.FiseError
import xyz.ggeorge.core.domain.state.ProcessState
import xyz.ggeorge.fisesms.framework.ui.navigation.screens.process.OutcomeKind
import xyz.ggeorge.fisesms.framework.ui.navigation.screens.process.transactionOutcome

class TransactionOutcomeTest {

    private val sent = Fise.ToSend("12345678", "0505250000001")

    private fun outcome(state: ProcessState, result: Fise? = null) =
        transactionOutcome(state, result, sent, FiseError("Sin señal"))

    @Test
    fun `un vale procesado muestra cuanto dinero ingreso`() {
        val outcome = outcome(
            ProcessState.COUPON_RECEIVED,
            Fise.Processed("12345678", "0505250000001", 20.0)
        )!!
        assertEquals(OutcomeKind.SUCCESS, outcome.kind)
        assertEquals("+ S/ 20.00", outcome.amount)
        assertEquals(listOf("DNI" to "12345678", "Vale" to "05-05-25-000000-1"), outcome.details)
    }

    @Test
    fun `solo un vale procesado muestra un monto`() {
        val others = listOf(
            outcome(ProcessState.COUPON_RECEIVED, Fise.Wrong("")),
            outcome(ProcessState.COUPON_RECEIVED, Fise.PreviouslyProcessed(null, "1")),
            outcome(ProcessState.COUPON_RECEIVED, Fise.SyntaxError("texto")),
            outcome(ProcessState.NO_RESPONSE)
        )
        others.forEach {
            assertNull(it!!.amount)
            assertTrue(it.kind != OutcomeKind.SUCCESS)
        }
    }

    @Test
    fun `solo se ofrece reintentar si el SMS no salio`() {
        assertTrue(outcome(ProcessState.ERROR_PROCESSING_COUPON)!!.canRetry)
        assertFalse(outcome(ProcessState.NO_RESPONSE)!!.canRetry)
        assertNull(outcome(ProcessState.INITIAL))
    }
}
