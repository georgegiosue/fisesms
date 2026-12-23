package xyz.ggeorge.fisesms

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.ggeorge.core.domain.Fise
import xyz.ggeorge.core.domain.state.FiseState
import xyz.ggeorge.fisesms.data.FiseRepository
import xyz.ggeorge.fisesms.data.entities.ProcessingResultEntity

class FiseRepositoryTest {

    private val dao = FakeFiseDao()
    private val repository = FiseRepository(dao)

    @Test
    fun `un vale procesado queda en el historial y como ultima respuesta`() = runTest {
        val state = repository.saveReply(
            "El cupon se proceso correctamente.\nDNI: 27152814\nCUPON: 0505255171462\nIMPORTE: S/. 20"
        )
        assertEquals(FiseState.PROCESSED, state.state)
        assertEquals(listOf("0505255171462"), repository.processedCoupons.first().map { it.code })
        assertTrue(repository.lastCouponReply.first()?.fise is Fise.Processed)
    }

    @Test
    fun `un vale rechazado no entra en el historial`() = runTest {
        repository.saveReply("DOC.BENEF. O VALE ERRADO")
        repository.saveReply("VALE PROCESADO: 2024/10/25 22:45:04 000010123456781")
        assertTrue(repository.processedCoupons.first().isEmpty())
        assertTrue(repository.lastCouponReply.first()?.fise is Fise.PreviouslyProcessed)
    }

    @Test
    fun `el saldo no toca la respuesta del vale`() = runTest {
        repository.saveReply("DOC.BENEF. O VALE ERRADO")
        repository.saveReply("El saldo de su cuenta ah01 es: Saldo disponible: S/. 150.00 Saldo contable: S/. 200.51")
        assertEquals("S/ 200.51", repository.lastBalance.first()?.label)
        assertTrue(repository.lastCouponReply.first()?.fise is Fise.Wrong)
    }

    @Test
    fun `una respuesta que no se puede leer se muestra como texto`() = runTest {
        dao.upsertResult(
            ProcessingResultEntity(ProcessingResultEntity.COUPON_ID, FiseState.PROCESSED.name, "formato nuevo")
        )
        assertEquals("formato nuevo", (repository.lastCouponReply.first()?.fise as Fise.SyntaxError).msg)
    }

    @Test
    fun `cada consulta de saldo se suma al historial`() = runTest {
        listOf("200.51", "1,250.00", "1,250.00").forEach {
            repository.saveReply("El saldo de su cuenta ah01 es: Saldo disponible: S/. 1 Saldo contable: S/. $it")
        }
        assertEquals(listOf(200.51, 1250.0, 1250.0), repository.balanceHistory.first().map { it.amount })
        assertEquals("S/ 1,250.00", repository.lastBalance.first()?.label)
    }

    @Test
    fun `la respuesta recuerda que vale se envio aunque el SMS no lo diga`() = runTest {
        val coupon = Fise.ToSend("12345678", "0505250000001")
        repository.startWaitingFor(coupon)
        assertNull(repository.lastCouponReply.first())
        repository.saveReply("DOC.BENEF. O VALE ERRADO")
        assertEquals(coupon, repository.lastCouponReply.first()?.sent)

        // Una respuesta posterior ya no es de ese vale.
        repository.saveReply("VALE PROCESADO: 2024/10/25 22:45:04 000010123456781")
        assertNull(repository.lastCouponReply.first()?.sent)
    }

    @Test
    fun `un vale que no salio no se asocia a otra respuesta`() = runTest {
        val coupon = Fise.ToSend("12345678", "0505250000001")
        repository.startWaitingFor(coupon)
        repository.stopWaiting(coupon)
        repository.saveReply("DOC.BENEF. O VALE ERRADO")
        assertNull(repository.lastCouponReply.first()?.sent)
    }

    @Test
    fun `recuerda los vales canjeados desde este telefono`() = runTest {
        repository.saveReply("DNI: 12345678\nCUPON: 0505250000001\nIMPORTE: S/. 20")
        assertEquals("12345678", repository.findProcessed("0505250000001")?.dni)
        assertNull(repository.findProcessed("0505250000002"))
    }

    @Test
    fun `un canje tardio va al historial sin ocupar el sitio del vale en espera`() = runTest {
        val waiting = Fise.ToSend("12345678", "0505250000002")
        repository.startWaitingFor(Fise.ToSend("12345678", "0505250000001"))
        repository.startWaitingFor(waiting)

        val state = repository.saveReply("DNI: 12345678\nCUPON: 0505250000001\nIMPORTE: S/. 20")
        assertEquals(FiseState.PROCESSED, state.state)
        assertEquals("12345678", repository.findProcessed("0505250000001")?.dni)
        assertNull(repository.lastCouponReply.first())

        // La espera sigue en pie: la siguiente respuesta sí es del segundo vale.
        repository.saveReply("DOC.BENEF. O VALE ERRADO")
        assertEquals(waiting, repository.lastCouponReply.first()?.sent)
    }
}
