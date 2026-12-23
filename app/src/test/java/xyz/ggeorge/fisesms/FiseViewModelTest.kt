package xyz.ggeorge.fisesms

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import xyz.ggeorge.core.domain.Fise
import xyz.ggeorge.core.domain.SMS
import xyz.ggeorge.core.domain.state.FiseState
import xyz.ggeorge.fisesms.data.api.CouponReading
import xyz.ggeorge.fisesms.data.FiseRepository
import xyz.ggeorge.fisesms.data.entities.BalanceEntity
import xyz.ggeorge.fisesms.data.entities.FiseEntity
import xyz.ggeorge.fisesms.data.entities.ProcessingResultEntity
import xyz.ggeorge.fisesms.data.settings.AppSettings
import xyz.ggeorge.fisesms.framework.ui.state.CouponStatus
import xyz.ggeorge.fisesms.framework.ui.state.ScanState
import xyz.ggeorge.fisesms.framework.ui.viewmodels.FiseViewModel
import xyz.ggeorge.fisesms.interactors.abstraction.SmsSendException
import java.util.Date

@OptIn(ExperimentalCoroutinesApi::class)
class FiseViewModelTest {

    private val dao = FakeFiseDao()
    private var clock = 1_000L
    private val sms = FakeSmsManager()
    private val savedState = SavedStateHandle()

    @Before
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(
        reading: CouponReading = CouponReading("", "")
    ) = FiseViewModel(
        repository = FiseRepository(dao),
        settings = flowOf(AppSettings(alias = "tienda7", serviceNumber = "12345", simSubscriptionId = 2)),
        smsManager = sms,
        savedState = savedState,
        now = { clock },
        readCoupon = { reading }
    )

    private val coupon = Fise.ToSend("27152814", "0505255171462")
    private val FiseViewModel.coupon get() = uiState.value.coupon
    private val FiseViewModel.reply get() = (uiState.value.coupon as? CouponStatus.Answered)?.reply

    private fun FiseViewModel.fill() {
        onDniChange("27152814")
        onCodeChange("0505255171462")
    }

    private suspend fun reply(state: FiseState, body: String) =
        dao.upsertResult(ProcessingResultEntity(ProcessingResultEntity.COUPON_ID, state.name, body, timestamp = ++clock))

    @Test
    fun `no envia nada si faltan datos`() = runTest {
        val vm = viewModel()
        vm.sendCoupon()
        vm.onDniChange("2715281")
        vm.onCodeChange("0505255171462")
        vm.sendCoupon()
        runCurrent()

        assertTrue(sms.sent.isEmpty())
        assertEquals(CouponStatus.Idle, vm.coupon)
    }

    @Test
    fun `un doble toque envia un solo SMS con los ajustes del usuario`() = runTest {
        val vm = viewModel()
        vm.fill()
        vm.sendCoupon()
        vm.sendCoupon()
        runCurrent()
        vm.sendCoupon()
        runCurrent()

        assertEquals(listOf(SMS("12345", "fise tienda7 27152814 0505255171462") to 2), sms.sent)
        assertEquals(CouponStatus.Waiting(coupon), vm.coupon)
    }

    @Test
    fun `no dice que se envio hasta que el telefono lo confirma`() = runTest {
        sms.confirmation = CompletableDeferred()
        val vm = viewModel()
        vm.fill()
        vm.sendCoupon()
        runCurrent()
        assertEquals(CouponStatus.Sending(coupon), vm.coupon)

        sms.confirmation!!.completeExceptionally(SmsSendException("Sin señal"))
        runCurrent()
        assertEquals(CouponStatus.NotSent(coupon, "Sin señal"), vm.coupon)
        assertEquals("27152814", vm.dni)
    }

    @Test
    fun `limpia el formulario solo cuando el vale se proceso`() = runTest {
        val vm = viewModel()
        vm.fill()
        vm.sendCoupon()
        runCurrent()
        reply(FiseState.WRONG, "DOC.BENEF. O VALE ERRADO")
        runCurrent()
        assertTrue(vm.reply is Fise.Wrong)
        assertTrue(vm.uiState.value.isResultOpen)
        assertEquals("27152814", vm.dni)

        vm.sendCoupon()
        runCurrent()
        reply(FiseState.PROCESSED, "DNI: 27152814\nCUPON: 0505255171462\nIMPORTE: S/. 20")
        runCurrent()
        assertTrue(vm.reply is Fise.Processed)
        assertEquals("", vm.dni)
        assertEquals("", vm.code)
    }

    @Test
    fun `avisa si FISE no responde y acepta la respuesta tardia`() = runTest {
        val vm = viewModel()
        vm.fill()
        vm.sendCoupon()
        runCurrent()
        vm.closeResult()
        advanceTimeBy(FiseViewModel.REPLY_TIMEOUT_MS + 1)
        assertTrue(vm.uiState.value.isResultOpen)
        assertEquals(CouponStatus.NoResponse(coupon), vm.coupon)

        reply(FiseState.WRONG, "DOC.BENEF. O VALE ERRADO")
        runCurrent()
        assertEquals(
            CouponStatus.Answered(Fise.Wrong("DOC.BENEF. O VALE ERRADO"), coupon, Date(clock)),
            vm.coupon
        )
    }

    @Test
    fun `la respuesta tardia de un vale no cierra la espera del siguiente`() = runTest {
        val repository = FiseRepository(dao)
        val vm = viewModel()
        vm.fill()
        vm.sendCoupon()
        runCurrent()
        advanceTimeBy(FiseViewModel.REPLY_TIMEOUT_MS + 1)
        assertEquals(CouponStatus.NoResponse(coupon), vm.coupon)

        val next = Fise.ToSend("12345678", "0505250000002")
        vm.onDniChange(next.dni)
        vm.onCodeChange(next.code)
        vm.sendCoupon()
        runCurrent()
        repository.saveReply("DNI: 27152814\nCUPON: 0505255171462\nIMPORTE: S/. 20")
        runCurrent()
        assertEquals(CouponStatus.Waiting(next), vm.coupon)

        repository.saveReply("DNI: 12345678\nCUPON: 0505250000002\nIMPORTE: S/. 20")
        runCurrent()
        assertEquals(next.code, (vm.reply as Fise.Processed).code)
    }

    @Test
    fun `un rechazo con dos vales en espera no se atribuye al ultimo`() = runTest {
        val repository = FiseRepository(dao)
        val vm = viewModel()
        vm.fill()
        vm.sendCoupon()
        runCurrent()
        advanceTimeBy(FiseViewModel.REPLY_TIMEOUT_MS + 1)
        val next = Fise.ToSend("12345678", "0505250000002")
        vm.fillForm(next.dni, next.code)
        vm.sendCoupon()
        runCurrent()

        repository.saveReply("DOC.BENEF. O VALE ERRADO")
        runCurrent()
        val answer = vm.coupon as CouponStatus.Answered
        assertEquals(null, answer.sent)
        assertEquals(listOf(coupon, next), answer.doubt)

        repository.saveReply("DNI: 12345678\nCUPON: 0505250000002\nIMPORTE: S/. 20")
        runCurrent()
        assertEquals(listOf(coupon), (vm.coupon as CouponStatus.Answered).rejected)
        assertEquals("", vm.code)
    }

    @Test
    fun `una respuesta de saldo no resuelve el vale pendiente`() = runTest {
        reply(FiseState.WRONG, "DOC.BENEF. O VALE ERRADO")
        val vm = viewModel()
        runCurrent()
        vm.fill()
        vm.sendCoupon()
        vm.checkBalance()
        runCurrent()

        dao.insertBalance(BalanceEntity(200.51))
        runCurrent()

        assertEquals("S/ 200.51", vm.uiState.value.balance.last?.label)
        assertFalse(vm.uiState.value.balance.isChecking)
        assertEquals(CouponStatus.Waiting(coupon), vm.coupon)
    }

    @Test
    fun `muestra el ultimo saldo al entrar y lo conserva mientras consulta otro`() = runTest {
        dao.insertBalance(BalanceEntity(200.51))
        val vm = viewModel()
        assertTrue(vm.uiState.value.balance.isLoading)
        runCurrent()
        assertFalse(vm.uiState.value.balance.isLoading)

        vm.checkBalance()
        runCurrent()
        assertTrue(vm.uiState.value.balance.isChecking)
        assertEquals("S/ 200.51", vm.uiState.value.balance.last?.label)
    }

    @Test
    fun `un vale que ya se canjeo aqui no gasta otro SMS`() = runTest {
        dao.upsert(FiseEntity(coupon.code, coupon.dni, 20.0))
        val vm = viewModel()
        vm.fill()
        vm.sendCoupon()
        runCurrent()

        assertTrue(sms.sent.isEmpty())
        assertTrue(vm.coupon is CouponStatus.AlreadyRedeemed)
        assertTrue(vm.uiState.value.isResultOpen)
        assertEquals("", vm.code)

        // No queda como pendiente: al volver a abrir la app no se espera ninguna respuesta.
        val restored = viewModel()
        runCurrent()
        assertEquals(CouponStatus.Idle, restored.coupon)
    }

    @Test
    fun `solo celebra un resultado que el usuario no ha visto`() = runTest {
        val vm = viewModel()
        vm.fill()
        vm.sendCoupon()
        runCurrent()
        reply(FiseState.PROCESSED, "DNI: 27152814\nCUPON: 0505255171462\nIMPORTE: S/. 20")
        runCurrent()
        assertTrue(vm.uiState.value.isResultNew)

        vm.closeResult()
        vm.openResult()
        assertFalse(vm.uiState.value.isResultNew)
    }

    @Test
    fun `conserva formulario y ultimo resultado al recrear la pantalla`() = runTest {
        viewModel().fill()
        reply(FiseState.WRONG, "DOC.BENEF. O VALE ERRADO")

        val recreated = viewModel()
        runCurrent()
        assertFalse(recreated.uiState.value.isResultOpen) // Un resultado viejo no se abre solo.
        assertEquals("0505255171462", recreated.code)
        assertTrue(recreated.reply is Fise.Wrong)
    }

    @Test
    fun `retoma la espera si Android cierra la app`() = runTest {
        val first = viewModel()
        first.fill()
        first.sendCoupon()
        runCurrent()

        clock += 100_000
        val restored = viewModel()
        runCurrent()
        assertEquals(CouponStatus.Waiting(coupon), restored.coupon)
        restored.sendCoupon()
        runCurrent()
        assertEquals(1, sms.sent.size)

        // Solo espera lo que faltaba, no otros dos minutos.
        advanceTimeBy(20_001)
        assertEquals(CouponStatus.NoResponse(coupon), restored.coupon)
    }

    @Test
    fun `muestra la respuesta que llego con la app cerrada`() = runTest {
        val first = viewModel()
        first.fill()
        first.sendCoupon()
        runCurrent()
        first.viewModelScope.cancel()
        reply(FiseState.WRONG, "DOC.BENEF. O VALE ERRADO")

        val restored = viewModel()
        runCurrent()
        assertTrue(restored.reply is Fise.Wrong)
        assertTrue(restored.uiState.value.isResultOpen)
    }

    @Test
    @Suppress("DEPRECATION")
    fun `una captura fallida se informa sin cerrar la app`() = runTest {
        val vm = viewModel()
        vm.scanCoupon(null)
        assertTrue(vm.uiState.value.scan is ScanState.Failed)
    }
}
