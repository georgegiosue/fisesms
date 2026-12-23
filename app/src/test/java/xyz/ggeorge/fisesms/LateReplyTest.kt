package xyz.ggeorge.fisesms

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.ggeorge.core.domain.Fise
import xyz.ggeorge.fisesms.data.CouponReply
import xyz.ggeorge.fisesms.data.FiseRepository

/** "Errado" y "ya usado" no dicen de qué vale hablan: con dos en espera no se puede adivinar. */
class LateReplyTest {

    private val dao = FakeFiseDao()
    private var clock = 1_000_000L
    private val repository = FiseRepository(dao) { clock }

    private val a = Fise.ToSend("11111111", "0505250000001")
    private val b = Fise.ToSend("22222222", "0505250000002")
    private val c = Fise.ToSend("33333333", "0505250000003")

    private suspend fun send(vararg coupons: Fise.ToSend) = coupons.forEach {
        clock += 1_000
        repository.startWaitingFor(it)
    }

    private suspend fun receive(body: String): CouponReply? {
        clock += 1_000
        return repository.saveReply(body).coupon
    }

    private suspend fun processed(coupon: Fise.ToSend) =
        receive("DNI: ${coupon.dni}\nCUPON: ${coupon.code}\nIMPORTE: S/. 20")

    private suspend fun last() = repository.lastCouponReply.first()
    private suspend fun awaiting() = repository.awaitingCoupons.first().map { it.coupon }

    @Test
    fun `con dos vales en espera no se atribuye a ninguno`() = runTest {
        send(a, b)
        listOf(receive(WRONG), last()).forEach {
            assertEquals(listOf(a, b), it?.doubt)
            assertNull(it?.sent)
        }
        assertEquals(listOf(a, b), awaiting())
    }

    @Test
    fun `si despues se confirma uno, el rechazado era el otro`() = runTest {
        for ((confirmed, rejected) in listOf(a to b, b to a)) {
            send(a, b)
            receive(WRONG)
            processed(confirmed)
            val reply = last()!!
            assertEquals(confirmed.code, (reply.fise as Fise.Processed).code)
            assertEquals(listOf(rejected), reply.rejected)
            assertTrue(awaiting().isEmpty())
        }
    }

    @Test
    fun `dos rechazos para dos vales no dejan dudas`() = runTest {
        send(a, b)
        receive(WRONG)
        receive(USED)
        assertEquals(listOf(a, b), last()?.rejected)
        assertTrue(last()!!.doubt.isEmpty())
        assertTrue(awaiting().isEmpty())

        send(c)
        receive(WRONG)
        assertEquals(c, last()?.sent)
    }

    @Test
    fun `un rechazo anterior no salpica a un vale enviado despues`() = runTest {
        send(a, b)
        receive(WRONG)
        send(c)
        // Con A confirmado, el rechazo solo pudo ser de B, y C sigue en espera.
        assertEquals(listOf(b), processed(a)?.rejected)
        assertNull(last())
        assertEquals(listOf(c), awaiting())
        receive(WRONG)
        assertEquals(c, last()?.sent)
    }

    @Test
    fun `confirmado el segundo, un rechazo tardio es del primero`() = runTest {
        send(a, b)
        processed(b)
        assertEquals(listOf(a), awaiting())
        receive(WRONG)
        assertEquals(a, last()?.sent)
    }

    @Test
    fun `un vale enviado dos veces espera dos respuestas y no hay duda de cual es`() = runTest {
        send(a, a)
        receive(WRONG)
        assertEquals(a, last()?.sent)
        assertEquals(listOf(a), awaiting())

        // La segunda respuesta puede llegar mientras se espera otro vale.
        send(b)
        receive(USED)
        assertEquals(listOf(a, b), last()?.doubt)
    }

    @Test
    fun `pasado el plazo ya no se duda del vale que nunca tuvo respuesta`() = runTest {
        send(a)
        clock += FiseRepository.LATE_REPLY_WINDOW_MS
        send(b)
        receive(WRONG)
        assertEquals(b, last()?.sent)
    }

    @Test
    fun `un vale que no salio no crea dudas`() = runTest {
        send(a, b)
        repository.stopWaiting(b)
        receive(WRONG)
        assertEquals(a, last()?.sent)
    }

    @Test
    fun `un aviso desconocido no cuenta como respuesta de ningun vale`() = runTest {
        send(a, b)
        assertNull(receive("El servicio estara en mantenimiento")?.sent)
        assertEquals(listOf(a, b), awaiting())
    }

    private companion object {
        const val WRONG = "DOC.BENEF. O VALE ERRADO"
        const val USED = "VALE PROCESADO: 2024/10/25 22:45:04 000010123456781"
    }
}
