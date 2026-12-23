package xyz.ggeorge.fisesms

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import xyz.ggeorge.core.domain.Fise
import xyz.ggeorge.core.domain.SMS
import xyz.ggeorge.core.domain.state.BalanceState
import xyz.ggeorge.core.domain.state.FiseState
import xyz.ggeorge.core.domain.state.ProcessState
import xyz.ggeorge.fisesms.data.api.CouponReading
import xyz.ggeorge.fisesms.data.dao.FiseDao
import xyz.ggeorge.fisesms.data.entities.FiseEntity
import xyz.ggeorge.fisesms.data.entities.ProcessingResultEntity
import xyz.ggeorge.fisesms.data.settings.AppSettings
import xyz.ggeorge.fisesms.framework.ui.state.ScanState
import xyz.ggeorge.fisesms.framework.ui.viewmodels.FiseViewModel
import xyz.ggeorge.fisesms.interactors.abstraction.ISMSManager
import xyz.ggeorge.fisesms.interactors.abstraction.SmsSendException

@OptIn(ExperimentalCoroutinesApi::class)
class FiseViewModelTest {

    private val dao = FakeDao()
    private val sms = FakeSmsManager()
    private val savedState = SavedStateHandle()

    @Before
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(
        reading: CouponReading = CouponReading("", "")
    ) = FiseViewModel(
        fiseDao = dao,
        settings = flowOf(AppSettings(alias = "tienda7", serviceNumber = "12345", simSubscriptionId = 2)),
        smsManager = sms,
        savedState = savedState,
        readCoupon = { reading }
    )

    private fun FiseViewModel.fill() {
        onDniChange("27152814")
        onCodeChange("0505255171462")
    }

    private suspend fun reply(state: FiseState, body: String, id: Long = ProcessingResultEntity.COUPON_ID) =
        dao.upsertResult(ProcessingResultEntity(id, state.name, body, timestamp = ++dao.clock))

    @Test
    fun `no envia nada si faltan datos`() = runTest {
        val vm = viewModel()
        vm.sendCoupon()
        vm.onDniChange("2715281")
        vm.onCodeChange("0505255171462")
        vm.sendCoupon()
        runCurrent()

        assertTrue(sms.sent.isEmpty())
        assertEquals(ProcessState.INITIAL, vm.processState.value)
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
        assertEquals(ProcessState.PROCESSING_COUPON, vm.processState.value)
    }

    @Test
    fun `no dice que se envio hasta que el telefono lo confirma`() = runTest {
        sms.confirmation = CompletableDeferred()
        val vm = viewModel()
        vm.fill()
        vm.sendCoupon()
        runCurrent()
        assertEquals(ProcessState.SENDING_COUPON, vm.processState.value)

        sms.confirmation!!.completeExceptionally(SmsSendException("Sin señal"))
        runCurrent()
        assertEquals(ProcessState.ERROR_PROCESSING_COUPON, vm.processState.value)
        assertEquals("Sin señal", vm.fiseError.value.message)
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
        assertTrue(vm.result.value is Fise.Wrong)
        assertEquals("27152814", vm.dni)

        vm.sendCoupon()
        runCurrent()
        reply(FiseState.PROCESSED, "DNI: 27152814\nCUPON: 0505255171462\nIMPORTE: S/. 20")
        runCurrent()
        assertTrue(vm.result.value is Fise.Processed)
        assertEquals("", vm.dni)
        assertEquals("", vm.code)
    }

    @Test
    fun `avisa si FISE no responde y acepta la respuesta tardia`() = runTest {
        val vm = viewModel()
        vm.fill()
        vm.sendCoupon()
        runCurrent()
        advanceTimeBy(FiseViewModel.REPLY_TIMEOUT_MS + 1)
        assertEquals(ProcessState.NO_RESPONSE, vm.processState.value)

        reply(FiseState.WRONG, "DOC.BENEF. O VALE ERRADO")
        runCurrent()
        assertEquals(ProcessState.COUPON_RECEIVED, vm.processState.value)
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

        reply(FiseState.CHECK_BALANCE, "Saldo contable: S/. 200.51", ProcessingResultEntity.BALANCE_ID)
        runCurrent()

        assertEquals("S/ 200.51", vm.balance.value?.label)
        assertEquals(BalanceState.BALANCE_CHECKED, vm.balanceState.value)
        assertEquals(ProcessState.PROCESSING_COUPON, vm.processState.value)
    }

    @Test
    fun `conserva formulario y ultimo resultado al recrear la pantalla`() = runTest {
        viewModel().fill()
        reply(FiseState.WRONG, "DOC.BENEF. O VALE ERRADO")

        val recreated = viewModel()
        runCurrent()
        assertEquals("0505255171462", recreated.code)
        assertTrue(recreated.result.value is Fise.Wrong)
    }

    @Test
    fun `una captura fallida se informa sin cerrar la app`() = runTest {
        val vm = viewModel()
        vm.scanCoupon(null)
        assertTrue(vm.scanState.value is ScanState.Failed)
    }

    private class FakeSmsManager : ISMSManager {
        val sent = mutableListOf<Pair<SMS, Int>>()
        var confirmation: CompletableDeferred<Unit>? = null

        override suspend fun send(sms: SMS, subscriptionId: Int) {
            sent += sms to subscriptionId
            confirmation?.await()
        }
    }

    private class FakeDao : FiseDao {
        var clock = 0L
        private val results = MutableStateFlow(emptyMap<Long, ProcessingResultEntity>())

        override fun observeResult(id: Long): Flow<ProcessingResultEntity?> = results.map { it[id] }
        override suspend fun upsertResult(result: ProcessingResultEntity) {
            results.value += result.id to result
        }

        override suspend fun clearResult(id: Long) {
            results.value -= id
        }

        override fun getAllOrderedByProcessedTimestampAsc() = flowOf(emptyList<FiseEntity>())
        override fun getAllOrderedByProcessedTimestampDesc() = flowOf(emptyList<FiseEntity>())
        override fun findByCode(code: String) = error("sin uso")
        override fun findByDNI(dni: String) = error("sin uso")
        override suspend fun upsert(fise: FiseEntity) = Unit
        override suspend fun insertAll(vararg fises: FiseEntity) = Unit
        override fun delete(fise: FiseEntity) = Unit
    }
}
