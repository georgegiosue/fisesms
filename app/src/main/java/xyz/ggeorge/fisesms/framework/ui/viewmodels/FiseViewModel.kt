package xyz.ggeorge.fisesms.framework.ui.viewmodels

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectIndexed
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import xyz.ggeorge.core.domain.Fise
import xyz.ggeorge.core.domain.SMS
import xyz.ggeorge.core.domain.exceptions.FiseError
import xyz.ggeorge.core.domain.state.BalanceState
import xyz.ggeorge.core.domain.state.FiseState
import xyz.ggeorge.core.domain.state.ProcessState
import xyz.ggeorge.fisesms.data.api.CouponReading
import xyz.ggeorge.fisesms.data.api.readCouponFromImage
import xyz.ggeorge.fisesms.data.dao.FiseDao
import xyz.ggeorge.fisesms.data.entities.ProcessingResultEntity
import xyz.ggeorge.fisesms.data.settings.AppSettings
import xyz.ggeorge.fisesms.framework.ui.state.CouponsState
import xyz.ggeorge.fisesms.framework.ui.state.ScanState
import xyz.ggeorge.fisesms.interactors.abstraction.ISMSManager
import xyz.ggeorge.fisesms.interactors.abstraction.SmsSendException
import xyz.ggeorge.fisesms.interactors.implementation.FiseStateResolver
import java.io.File

data class Balance(val label: String, val updatedAt: Long)

class FiseViewModel(
    private val fiseDao: FiseDao,
    private val settings: Flow<AppSettings>,
    private val smsManager: ISMSManager,
    private val savedState: SavedStateHandle,
    @Suppress("DEPRECATION")
    private val readCoupon: suspend (File) -> CouponReading = ::readCouponFromImage,
) : ViewModel() {

    companion object {
        const val REPLY_TIMEOUT_MS = 120_000L
        private const val DNI_KEY = "dni"
        private const val CODE_KEY = "code"
    }

    private val logger = Timber.tag("FiseViewModel")

    // Formulario. Vive aquí para no perderse al girar la pantalla o cambiar de pestaña.
    var dni by mutableStateOf(savedState[DNI_KEY] ?: "")
        private set
    var code by mutableStateOf(savedState[CODE_KEY] ?: "")
        private set

    private val _processState = MutableStateFlow(ProcessState.INITIAL)
    val processState: StateFlow<ProcessState> = _processState.asStateFlow()

    /** Última respuesta de FISE sobre un vale. */
    private val _result = MutableStateFlow<Fise?>(null)
    val result: StateFlow<Fise?> = _result.asStateFlow()

    private val _lastFiseSent = MutableStateFlow<Fise.ToSend?>(null)
    val lastFiseSent: StateFlow<Fise.ToSend?> = _lastFiseSent.asStateFlow()

    private val _fiseError = MutableStateFlow(FiseError(""))
    val fiseError: StateFlow<FiseError> = _fiseError.asStateFlow()

    /** El resultado ocupa toda la pantalla hasta que el usuario lo cierra. */
    private val _isResultOpen = MutableStateFlow(false)
    val isResultOpen: StateFlow<Boolean> = _isResultOpen.asStateFlow()

    private val _balance = MutableStateFlow<Balance?>(null)
    val balance: StateFlow<Balance?> = _balance.asStateFlow()

    private val _balanceState = MutableStateFlow(BalanceState.INITIAL)
    val balanceState: StateFlow<BalanceState> = _balanceState.asStateFlow()

    private val _balanceError = MutableStateFlow(FiseError(""))
    val balanceError: StateFlow<FiseError> = _balanceError.asStateFlow()

    private val _scanState = MutableStateFlow<ScanState>(ScanState.Idle)
    val scanState: StateFlow<ScanState> = _scanState.asStateFlow()

    val state: StateFlow<CouponsState> = fiseDao.getAllOrderedByProcessedTimestampDesc()
        .map { CouponsState(coupons = it, isLoading = false) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CouponsState())

    private var couponReplyTimeout: Job? = null
    private var balanceReplyTimeout: Job? = null

    init {
        observeCouponResult()
        observeBalance()
    }

    // Room vuelve a emitir ante cualquier cambio en la tabla; distinctUntilChanged evita que una
    // respuesta de saldo se tome como una respuesta nueva del vale, y viceversa.
    private fun observeCouponResult() {
        viewModelScope.launch {
            fiseDao.observeResult(ProcessingResultEntity.COUPON_ID)
                .distinctUntilChanged()
                .collectIndexed { index, reply ->
                    if (reply == null) return@collectIndexed
                    onCouponReply(reply)
                    // La primera emisión es lo que ya estaba guardado: no se abre sola.
                    if (index > 0) openResult()
                }
        }
    }

    private fun observeBalance() {
        viewModelScope.launch {
            fiseDao.observeResult(ProcessingResultEntity.BALANCE_ID)
                .distinctUntilChanged()
                .filterNotNull()
                .collect { reply ->
                    balanceReplyTimeout?.cancel()
                    _balance.value = Balance(
                        label = FiseStateResolver.balanceLabel(reply.smsBody) ?: reply.smsBody,
                        updatedAt = reply.timestamp
                    )
                    _balanceState.value = BalanceState.BALANCE_CHECKED
                }
        }
    }

    private fun onCouponReply(reply: ProcessingResultEntity) {
        // Versiones anteriores guardaban también el saldo en esta fila.
        if (reply.state == FiseState.CHECK_BALANCE.name) return

        val result = try {
            Fise.fromSMS(reply.smsBody, FiseState.valueOf(reply.state))
        } catch (e: Exception) {
            logger.e(e, "Respuesta guardada con formato inesperado")
            Fise.SyntaxError(reply.smsBody)
        }

        couponReplyTimeout?.cancel()
        _result.value = result
        _processState.value = ProcessState.COUPON_RECEIVED

        // Un vale ya canjeado no debe quedar listo para reenviarse por error.
        if (result is Fise.Processed && result.dni == dni && result.code == code) {
            onDniChange("")
            onCodeChange("")
        }
    }

    fun openResult() {
        _isResultOpen.value = true
    }

    fun closeResult() {
        _isResultOpen.value = false
    }

    fun onDniChange(value: String) {
        dni = Fise.ToSend.sanitizeDni(value)
        savedState[DNI_KEY] = dni
    }

    fun onCodeChange(value: String) {
        code = Fise.ToSend.sanitizeCode(value)
        savedState[CODE_KEY] = code
    }

    fun sendCoupon() {
        val coupon = Fise.ToSend(dni, code)
        if (!coupon.isComplete || _processState.value.isInFlight) return

        // Se cambia antes de lanzar la corrutina para que un doble toque no envíe dos SMS.
        _processState.value = ProcessState.SENDING_COUPON
        _lastFiseSent.value = coupon
        openResult()
        couponReplyTimeout?.cancel()

        viewModelScope.launch {
            try {
                fiseDao.clearResult(ProcessingResultEntity.COUPON_ID)
                sendToService { alias -> coupon.payload(alias) }

                // La respuesta puede llegar antes que la confirmación del envío.
                if (_processState.value != ProcessState.SENDING_COUPON) return@launch

                _processState.value = ProcessState.PROCESSING_COUPON
                couponReplyTimeout = viewModelScope.launch {
                    delay(REPLY_TIMEOUT_MS)
                    _processState.value = ProcessState.NO_RESPONSE
                    openResult()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (_processState.value != ProcessState.SENDING_COUPON) return@launch
                _fiseError.value = FiseError(userMessage(e))
                _processState.value = ProcessState.ERROR_PROCESSING_COUPON
                openResult()
            }
        }
    }

    fun checkBalance() {
        if (_balanceState.value == BalanceState.CHECKING_BALANCE) return
        _balanceState.value = BalanceState.CHECKING_BALANCE
        balanceReplyTimeout?.cancel()

        viewModelScope.launch {
            try {
                sendToService(Fise::balancePayload)

                if (_balanceState.value != BalanceState.CHECKING_BALANCE) return@launch
                balanceReplyTimeout = viewModelScope.launch {
                    delay(REPLY_TIMEOUT_MS)
                    onBalanceError("FISE no respondió. Intenta de nuevo en unos minutos.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (_balanceState.value == BalanceState.CHECKING_BALANCE) onBalanceError(userMessage(e))
            }
        }
    }

    private fun onBalanceError(message: String) {
        _balanceError.value = FiseError(message)
        _balanceState.value = BalanceState.ERROR_CHECKING_BALANCE
    }

    private suspend fun sendToService(body: (alias: String) -> String) {
        val current = settings.first()
        smsManager.send(
            SMS(current.serviceNumber, body(current.alias)),
            current.simSubscriptionId
        )
    }

    private fun userMessage(e: Exception): String {
        logger.e(e, "Error enviando SMS")
        return (e as? SmsSendException)?.message ?: "No se pudo enviar el SMS. Intenta de nuevo."
    }

    /** Rellena el formulario con lo que se lea de la foto; [imagePath] es null si la captura falló. */
    @Deprecated("El modelo que lee los vales ya no se mantiene.")
    fun scanCoupon(imagePath: String?) {
        if (_scanState.value == ScanState.Reading) return
        if (imagePath == null) {
            _scanState.value = ScanState.Failed("No se pudo tomar la foto. Intenta de nuevo.")
            return
        }
        _scanState.value = ScanState.Reading

        viewModelScope.launch {
            val image = File(imagePath)
            _scanState.value = try {
                val reading = readCoupon(image)
                val readDni = Fise.ToSend.sanitizeDni(reading.dni)
                val readCode = Fise.ToSend.sanitizeCode(reading.code)

                if (readDni.isEmpty() && readCode.isEmpty()) {
                    ScanState.Failed("No se reconoció ningún dato. Acerca el vale y evita los reflejos.")
                } else {
                    onDniChange(readDni)
                    onCodeChange(readCode)
                    ScanState.Done
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.e(e, "Error leyendo la foto del vale")
                ScanState.Failed("No se pudo leer la foto. Revisa tu conexión o escribe los datos.")
            } finally {
                // La foto contiene datos personales: no debe quedarse en la caché.
                withContext(Dispatchers.IO) { image.delete() }
            }
        }
    }
}
