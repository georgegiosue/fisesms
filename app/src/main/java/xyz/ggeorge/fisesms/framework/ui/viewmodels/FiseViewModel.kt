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
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectIndexed
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import xyz.ggeorge.core.domain.Fise
import xyz.ggeorge.core.domain.SMS
import xyz.ggeorge.fisesms.data.CouponReply
import xyz.ggeorge.fisesms.data.FiseRepository
import xyz.ggeorge.fisesms.data.api.CouponReading
import xyz.ggeorge.fisesms.data.api.readCouponFromImage
import xyz.ggeorge.fisesms.data.settings.AppSettings
import xyz.ggeorge.fisesms.framework.ui.state.BalanceUiState
import xyz.ggeorge.fisesms.framework.ui.state.CouponStatus
import xyz.ggeorge.fisesms.framework.ui.state.ProcessUiState
import xyz.ggeorge.fisesms.framework.ui.state.ScanState
import xyz.ggeorge.fisesms.interactors.abstraction.ISMSManager
import xyz.ggeorge.fisesms.interactors.abstraction.SmsSendException
import java.io.File
import java.util.Date

class FiseViewModel(
    private val repository: FiseRepository,
    private val settings: Flow<AppSettings>,
    private val smsManager: ISMSManager,
    private val savedState: SavedStateHandle,
    private val now: () -> Long = System::currentTimeMillis,
    @Suppress("DEPRECATION")
    private val readCoupon: suspend (File) -> CouponReading = ::readCouponFromImage,
) : ViewModel() {

    companion object {
        const val REPLY_TIMEOUT_MS = 120_000L
        private const val DNI_KEY = "dni"
        private const val CODE_KEY = "code"
        private const val PENDING_DNI_KEY = "pending_dni"
        private const val PENDING_CODE_KEY = "pending_code"
        private const val PENDING_SINCE_KEY = "pending_since"
    }

    private val logger = Timber.tag("FiseViewModel")

    // Formulario. Vive aquí para no perderse al girar la pantalla o cambiar de pestaña.
    var dni by mutableStateOf(savedState[DNI_KEY] ?: "")
        private set
    var code by mutableStateOf(savedState[CODE_KEY] ?: "")
        private set

    private val _uiState = MutableStateFlow(ProcessUiState())
    val uiState: StateFlow<ProcessUiState> = _uiState.asStateFlow()

    /** Vale enviado que aún no tiene respuesta; sobrevive a que Android cierre la app. */
    private var pending: Fise.ToSend? = null

    private var couponReplyTimeout: Job? = null
    private var balanceReplyTimeout: Job? = null

    init {
        restorePending()
        observeCouponReply()
        observeBalance()
    }

    /** Si Android cerró la app durante la espera, se retoma: así nadie reenvía el vale por error. */
    private fun restorePending() {
        val coupon = Fise.ToSend(
            dni = savedState[PENDING_DNI_KEY] ?: return,
            code = savedState[PENDING_CODE_KEY] ?: return
        )
        val elapsed = now() - (savedState.get<Long>(PENDING_SINCE_KEY) ?: return)
        pending = coupon
        _uiState.update { it.copy(coupon = CouponStatus.Waiting(coupon), isResultOpen = true) }
        startReplyTimeout(coupon, (REPLY_TIMEOUT_MS - elapsed).coerceIn(0, REPLY_TIMEOUT_MS))
    }

    private fun observeCouponReply() {
        val wasPending = pending != null
        viewModelScope.launch {
            repository.lastCouponReply.collectIndexed { index, reply ->
                if (reply == null) return@collectIndexed
                // La primera emisión es lo que ya estaba guardado: no se abre sola, salvo que sea
                // la respuesta que se estaba esperando.
                onCouponReply(reply, open = index > 0 || wasPending)
            }
        }
    }

    private fun onCouponReply(answer: CouponReply, open: Boolean) {
        val reply = answer.fise
        couponReplyTimeout?.cancel()
        _uiState.update {
            it.copy(
                coupon = CouponStatus.Answered(
                    reply = reply,
                    // Con dudas no se supone que sea el último vale enviado.
                    sent = answer.sent ?: pending.takeIf { answer.doubt.isEmpty() && answer.rejected.isEmpty() },
                    receivedAt = Date(answer.receivedAt),
                    doubt = answer.doubt,
                    rejected = answer.rejected
                ),
                isResultOpen = it.isResultOpen || open,
                isResultNew = open
            )
        }
        setPending(null)

        // Un vale ya canjeado no debe quedar listo para reenviarse por error.
        if (reply is Fise.Processed && reply.dni == dni && reply.code == code) clearForm()
    }

    private fun clearForm() = fillForm("", "")

    private fun observeBalance() {
        viewModelScope.launch {
            repository.lastBalance.collectIndexed { index, balance ->
                if (index == 0) {
                    // Lo que ya estaba guardado: se muestra, pero no responde a ninguna consulta.
                    _uiState.update { it.copy(balance = it.balance.copy(last = balance, isLoading = false)) }
                } else {
                    balanceReplyTimeout?.cancel()
                    _uiState.update { it.copy(balance = BalanceUiState(last = balance, isLoading = false)) }
                }
            }
        }
    }

    /** [isNew] si se abre desde el aviso de una respuesta que el usuario aún no ha visto. */
    fun openResult(isNew: Boolean = false) =
        _uiState.update { it.copy(isResultOpen = true, isResultNew = isNew) }

    fun closeResult() = _uiState.update { it.copy(isResultOpen = false, isResultNew = false) }

    fun onDniChange(value: String) {
        dni = Fise.ToSend.sanitizeDni(value)
        savedState[DNI_KEY] = dni
    }

    fun onCodeChange(value: String) {
        code = Fise.ToSend.sanitizeCode(value)
        savedState[CODE_KEY] = code
    }

    fun fillForm(dni: String, code: String) {
        onDniChange(dni)
        onCodeChange(code)
    }

    fun sendCoupon() {
        val coupon = Fise.ToSend(dni, code)
        if (!coupon.isComplete || _uiState.value.coupon.isInFlight) return

        // Se cambia antes de lanzar la corrutina para que un doble toque no envíe dos SMS.
        val sending = CouponStatus.Sending(coupon)
        _uiState.update { it.copy(coupon = sending, isResultOpen = true) }
        couponReplyTimeout?.cancel()

        viewModelScope.launch {
            try {
                val redeemed = repository.findProcessed(coupon.code)
                if (redeemed != null) {
                    _uiState.update { it.copy(coupon = CouponStatus.AlreadyRedeemed(coupon, redeemed)) }
                    clearForm()
                    return@launch
                }

                setPending(coupon)
                repository.startWaitingFor(coupon)
                sendToService(coupon::payload)

                // La respuesta puede llegar antes que la confirmación del envío.
                if (_uiState.value.coupon != sending) return@launch
                _uiState.update { it.copy(coupon = CouponStatus.Waiting(coupon)) }
                startReplyTimeout(coupon, REPLY_TIMEOUT_MS)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val reason = userMessage(e)
                if (_uiState.value.coupon != sending) return@launch
                setPending(null)
                repository.stopWaiting(coupon)
                _uiState.update {
                    it.copy(coupon = CouponStatus.NotSent(coupon, reason), isResultOpen = true)
                }
            }
        }
    }

    private fun startReplyTimeout(coupon: Fise.ToSend, millis: Long) {
        couponReplyTimeout = viewModelScope.launch {
            delay(millis)
            _uiState.update {
                it.copy(coupon = CouponStatus.NoResponse(coupon), isResultOpen = true)
            }
        }
    }

    private fun setPending(coupon: Fise.ToSend?) {
        pending = coupon
        savedState[PENDING_DNI_KEY] = coupon?.dni
        savedState[PENDING_CODE_KEY] = coupon?.code
        savedState[PENDING_SINCE_KEY] = coupon?.let { now() }
    }

    fun checkBalance() {
        if (_uiState.value.balance.isChecking) return
        _uiState.update { it.copy(balance = it.balance.copy(isChecking = true, error = null)) }
        balanceReplyTimeout?.cancel()

        viewModelScope.launch {
            try {
                sendToService(Fise::balancePayload)

                if (!_uiState.value.balance.isChecking) return@launch
                balanceReplyTimeout = viewModelScope.launch {
                    delay(REPLY_TIMEOUT_MS)
                    onBalanceError("FISE no respondió. Intenta de nuevo en unos minutos.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = userMessage(e)
                if (_uiState.value.balance.isChecking) onBalanceError(message)
            }
        }
    }

    private fun onBalanceError(message: String) = _uiState.update {
        it.copy(balance = it.balance.copy(isChecking = false, error = message))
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
        if (_uiState.value.scan == ScanState.Reading) return
        if (imagePath == null) {
            setScan(ScanState.Failed("No se pudo tomar la foto. Intenta de nuevo."))
            return
        }
        setScan(ScanState.Reading)

        viewModelScope.launch {
            val image = File(imagePath)
            val outcome = try {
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
            setScan(outcome)
        }
    }

    private fun setScan(scan: ScanState) = _uiState.update { it.copy(scan = scan) }
}
