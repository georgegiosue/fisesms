package xyz.ggeorge.fisesms

import java.util.Date
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.ggeorge.components.VoucherMark
import xyz.ggeorge.core.domain.Fise
import xyz.ggeorge.core.domain.FiseAgent
import xyz.ggeorge.fisesms.framework.ui.navigation.screens.process.Fact
import xyz.ggeorge.fisesms.framework.ui.navigation.screens.process.OutcomeKind
import xyz.ggeorge.fisesms.framework.ui.navigation.screens.process.transactionOutcome
import xyz.ggeorge.fisesms.framework.ui.state.CouponStatus

class TransactionOutcomeTest {

    private val sent = Fise.ToSend("12345678", "0505250000001")

    private fun outcome(status: CouponStatus, me: FiseAgent? = null) = transactionOutcome(status, me)
    private fun answered(reply: Fise) = outcome(CouponStatus.Answered(reply, sent))

    @Test
    fun `un vale procesado muestra cuanto dinero ingreso`() {
        val outcome = answered(Fise.Processed("12345678", "0505250000001", 20.0))!!
        assertEquals(OutcomeKind.SUCCESS, outcome.kind)
        assertEquals(20.0, outcome.amount!!, 0.0)
        assertEquals(sent, outcome.coupon)
    }

    @Test
    fun `solo un vale procesado muestra un monto`() {
        val others = listOf(
            answered(Fise.Wrong("")),
            answered(Fise.PreviouslyProcessed(null, null)),
            answered(Fise.SyntaxError("texto")),
            outcome(CouponStatus.NoResponse(sent)),
            outcome(CouponStatus.AlreadyRedeemed(sent, Fise.Processed(sent.dni, sent.code, 20.0)))
        )
        others.forEach {
            assertNull(it!!.amount)
            assertTrue(it.kind != OutcomeKind.SUCCESS)
        }
    }

    @Test
    fun `solo un vale canjeado lleva escrita la fecha`() {
        val date = Date(0)
        val processed = Fise.Processed(sent.dni, sent.code, 20.0)
        assertEquals(date, outcome(CouponStatus.Answered(processed, sent, date))!!.redeemedAt)
        assertEquals(date, answered(Fise.PreviouslyProcessed(date, null))!!.redeemedAt)

        assertNull(outcome(CouponStatus.Answered(Fise.Wrong(""), sent, date))!!.redeemedAt)
        assertNull(outcome(CouponStatus.NoResponse(sent))!!.redeemedAt)
    }

    @Test
    fun `la etiqueta del vale dice como quedo`() {
        val processed = Fise.Processed(sent.dni, sent.code, 20.0)
        assertEquals(VoucherMark.REDEEMED, answered(processed)!!.mark)
        assertEquals(VoucherMark.USED, answered(Fise.PreviouslyProcessed(Date(0), null))!!.mark)
        assertEquals(VoucherMark.WRONG, answered(Fise.Wrong(""))!!.mark)
        assertEquals(VoucherMark.NO_REPLY, outcome(CouponStatus.NoResponse(sent))!!.mark)
        assertEquals(VoucherMark.NOT_SENT, outcome(CouponStatus.NotSent(sent, "Sin señal"))!!.mark)
        assertNull(outcome(CouponStatus.Waiting(sent))!!.mark)
    }

    @Test
    fun `un vale usado dice si lo canjeo el propio usuario`() {
        val reply = CouponStatus.Answered(
            Fise.PreviouslyProcessed(null, FiseAgent.from("000010123456781")), sent
        )
        val unknown = outcome(reply)!!
        assertEquals(Fact("Lo canjeó", "DNI 12345678"), unknown.facts.first())
        assertEquals("12345678", unknown.unknownAgent?.dni)

        val mine = outcome(reply, me = FiseAgent.from("12345678"))!!
        assertEquals("Tú ya canjeaste este vale", mine.title)
        assertNull(mine.unknownAgent)

        assertEquals("Lo canjeó otro agente", outcome(reply, me = FiseAgent.from("87654321"))!!.title)
    }

    @Test
    fun `solo se ofrece reintentar si el SMS no salio`() {
        assertTrue(outcome(CouponStatus.NotSent(sent, "Sin señal"))!!.canRetry)
        assertFalse(outcome(CouponStatus.NoResponse(sent))!!.canRetry)
        assertNull(outcome(CouponStatus.Idle))
    }
}
