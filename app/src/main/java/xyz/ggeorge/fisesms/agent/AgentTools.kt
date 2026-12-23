package xyz.ggeorge.fisesms.agent

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import xyz.ggeorge.core.domain.Fise
import xyz.ggeorge.core.domain.FiseAgent
import xyz.ggeorge.core.util.formatSoles
import xyz.ggeorge.fisesms.data.FiseRepository
import xyz.ggeorge.fisesms.data.settings.AppSettings
import xyz.ggeorge.fisesms.framework.ui.lib.friendlyDate
import xyz.ggeorge.fisesms.framework.ui.lib.isSameDay
import xyz.ggeorge.agent.VoiceTool
import xyz.ggeorge.agent.VoiceToolParameter
import xyz.ggeorge.agent.VoiceToolResult

/**
 * Todo lo que el modelo puede hacer en la app. Él decide cuándo; aquí solo se comprueban hechos: que
 * los números estén completos, que el vale no se haya canjeado ya y que nada se envíe dos veces.
 *
 * Los números son los del formulario de la app, que el usuario ve y puede corregir a mano: el modelo
 * los cambia con [AgentRequest.FillForm] y se entera de los cambios por [onFormChange].
 *
 * @param saveSetting recibe el valor ya comprobado.
 * @param sims SIM disponibles: número de ranura (1, 2) e identificador; null si falta el permiso.
 * @param request pide a la pantalla que haga algo; no debe bloquear.
 */
class AgentTools(
    private val repository: FiseRepository,
    private val settings: Flow<AppSettings>,
    private val saveSetting: suspend (AgentSetting, String) -> Unit,
    private val sims: () -> Map<Int, Int>?,
    private val request: (AgentRequest) -> Unit,
    initial: AgentState = AgentState(),
    private val now: () -> Long = System::currentTimeMillis
) {
    private val _state = MutableStateFlow(initial)
    val state: StateFlow<AgentState> = _state.asStateFlow()

    /** Las llamadas van de una en una: así un número no cambia mientras se comprueba el vale. */
    private val mutex = Mutex()

    val tools: List<VoiceTool> = listOf(
        VoiceTool(
            SET_DNI, "Guarda el DNI del beneficiario. Úsala también para corregirlo.",
            listOf(numberParameter("DNI", Fise.ToSend.DNI_LENGTH))
        ),
        VoiceTool(
            SET_CODE, "Guarda el número del vale. Úsala también para corregirlo.",
            listOf(numberParameter("vale", Fise.ToSend.CODE_LENGTH))
        ),
        VoiceTool(
            SEND_COUPON,
            "Envía a FISE por SMS el DNI y el vale guardados. No se puede deshacer. No necesita " +
                    "confirmación si los números están claros. La app avisará del resultado."
        ),
        VoiceTool(
            CHECK_BALANCE,
            "Consulta a FISE el saldo actual. Cuesta un SMS. La app avisará cuando llegue."
        ),
        VoiceTool(READ_BALANCE, "Lee el último saldo que la app conoce y su fecha, sin gastar un SMS."),
        VoiceTool(
            READ_HISTORY,
            "Abre el historial y lee los vales canjeados desde este teléfono: total de hoy y los últimos."
        ),
        VoiceTool(
            FIND_COUPON, "Dice si un vale ya se canjeó desde este teléfono, y cuándo.",
            listOf(numberParameter("vale", Fise.ToSend.CODE_LENGTH))
        ),
        VoiceTool(READ_SETTINGS, "Abre los ajustes de la app y los lee."),
        VoiceTool(
            CHANGE_SETTING, "Cambia un ajuste de la app.",
            listOf(
                VoiceToolParameter(SETTING, "Uno de: ${AgentSetting.entries.joinToString { it.key }}."),
                VoiceToolParameter(
                    VALUE,
                    "alias: letras y números, hasta $MAX_ALIAS. numero_de_servicio: solo dígitos. " +
                            "mi_dni_o_ruc: 8 u 11 dígitos. saldo_tras_canje: sí o no. " +
                            "sim: 1, 2 o predeterminada."
                )
            )
        ),
        VoiceTool(
            OPEN_SCREEN, "Abre una pantalla de la app.",
            listOf(VoiceToolParameter(SCREEN, "Una de: ${AppScreen.entries.joinToString { it.key }}."))
        ),
        VoiceTool(END, "Sale del modo agente. Úsala cuando el usuario se despida o no necesite más.")
    )

    /** Repetir una llamada deja todo como estaba: una interrupción puede cancelarla o duplicarla. */
    suspend fun execute(name: String, args: Map<String, String>): VoiceToolResult = mutex.withLock {
        when (name) {
            SET_DNI -> setNumber(
                args, "El DNI", Fise.ToSend.DNI_LENGTH, ::readDni, AgentState::dni
            ) { copy(dni = it) }

            SET_CODE -> setNumber(
                args, "El vale", Fise.ToSend.CODE_LENGTH, Fise.ToSend::formatCode, AgentState::code
            ) { copy(code = it) }

            SEND_COUPON -> sendCoupon()
            CHECK_BALANCE -> checkBalance()
            READ_BALANCE -> readLastBalance()
            READ_HISTORY -> readHistory()
            FIND_COUPON -> findCoupon(args)
            READ_SETTINGS -> readSettings()
            CHANGE_SETTING -> changeSetting(args)
            OPEN_SCREEN -> openScreen(args)
            END -> {
                request(AgentRequest.End)
                success("mensaje" to "Saliendo del modo agente.")
            }

            else -> failure("No existe la herramienta $name.")
        }
    }

    /** Llegó el resultado del vale. [keepNumbers] si hay que corregirlos o volver a enviarlos. */
    fun onCouponResolved(keepNumbers: Boolean) {
        _state.update { it.copy(isAwaitingReply = false) }
        // Si quedara el código anterior, bastaría cambiar el DNI para enviar una mezcla de dos vales.
        if (!keepNumbers) fill("", "")
    }

    fun onBalanceResolved() = _state.update { it.copy(isAwaitingBalance = false) }

    /** El formulario cambió, quizá porque el usuario escribió en él. */
    fun onFormChange(dni: String, code: String) = _state.update { it.withForm(dni, code) }

    private fun fill(dni: String, code: String) {
        _state.update { it.copy(dni = dni, code = code) }
        request(AgentRequest.FillForm(dni, code))
    }

    private fun show(screen: AppScreen) = request(AgentRequest.OpenScreen(screen))

    private fun setNumber(
        args: Map<String, String>,
        label: String,
        length: Int,
        read: (String) -> String,
        current: (AgentState) -> String,
        change: AgentState.(String) -> AgentState
    ): VoiceToolResult {
        if (_state.value.isAwaitingReply) return awaitingReply()

        val saved = current(_state.value)
        val number = args.number()
        invalidNumber(number, label, length)?.let { error ->
            return failure(error, "digitos_recibidos" to digits(number), *savedNumber(saved, read))
        }
        val changed = _state.value.change(number)
        fill(changed.dni, changed.code)
        return success(*savedNumber(number, read), "falta" to (changed.missing() ?: "nada"))
    }

    /** Se mide antes de recortar: con Fise.ToSend.sanitizeDni, 9 dígitos pasarían por un DNI. */
    private fun invalidNumber(number: String, label: String, length: Int): String? =
        if (number.length == length && number.all { it in '0'..'9' }) null
        else "$label debe tener exactamente $length dígitos y llegaron ${digits(number)}. " +
                "Pide el número completo otra vez."

    private fun digits(number: String) = number.count { it in '0'..'9' }.toString()

    private fun Map<String, String>.number() = get(NUMBER).orEmpty().replace(SEPARATORS, "")

    private fun savedNumber(number: String, read: (String) -> String): Array<Pair<String, String>> =
        if (number.isEmpty()) emptyArray()
        else arrayOf("guardado" to number, "como_leerlo" to read(number))

    private suspend fun sendCoupon(): VoiceToolResult {
        if (_state.value.isAwaitingReply) return awaitingReply()
        obstacle()?.let { return it }
        _state.update { it.copy(isAwaitingReply = true) }
        request(AgentRequest.SendCoupon(_state.value.coupon))
        return awaitingReply()
    }

    private fun awaitingReply() = success(
        "mensaje" to "El vale se está enviando. Todavía no se sabe si FISE lo acepta; la app avisará. " +
                "Hasta entonces no se puede empezar otro."
    )

    /** Por qué no se puede enviar todavía, o null si todo está listo. */
    private suspend fun obstacle(): VoiceToolResult? {
        val current = _state.value
        current.missing()?.let { return failure("Falta $it.") }
        val redeemed = repository.findProcessed(current.code) ?: return null
        return failure(
            "Este vale ya se canjeó desde este teléfono. No hace falta enviarlo otra vez.",
            "ya_canjeado" to "sí", *redeemed.facts()
        )
    }

    private fun AgentState.missing(): String? = listOfNotNull(
        "el DNI".takeIf { dni.isEmpty() },
        "el número del vale".takeIf { code.isEmpty() }
    ).joinToString(" y ").ifEmpty { null }

    private fun Fise.Processed.facts(): Array<Pair<String, String>> = listOfNotNull(
        processedAt?.let { "fecha" to friendlyDate(it.time, now()) },
        amount?.let { "monto" to formatSoles(it) }
    ).toTypedArray()

    private fun checkBalance(): VoiceToolResult {
        if (!_state.value.isAwaitingBalance) {
            _state.update { it.copy(isAwaitingBalance = true) }
            request(AgentRequest.CheckBalance)
        }
        return success("mensaje" to "Consultando el saldo por SMS. La app avisará cuando llegue.")
    }

    private suspend fun readLastBalance(): VoiceToolResult {
        val balance = repository.lastBalance.first()
            ?: return failure("Todavía no se conoce ningún saldo. Se puede pedir con $CHECK_BALANCE.")
        show(AppScreen.PROCESS)
        return success("saldo" to balance.label, "fecha" to friendlyDate(balance.updatedAt, now()))
    }

    private suspend fun readHistory(): VoiceToolResult {
        val coupons = repository.processedCoupons.first()
        val today = coupons.filter { coupon -> coupon.processedAt?.let { isSameDay(it.time, now()) } == true }
        show(AppScreen.HISTORY)
        // Sin DNI: el modelo no lo necesita para resumir.
        return success(
            "canjeados_hoy" to today.size.toString(),
            "total_hoy" to formatSoles(today.sumOf { it.amount ?: 0.0 }),
            "canjeados_en_total" to coupons.size.toString(),
            "ultimos" to coupons.take(RECENT_COUPONS).joinToString("; ") { coupon ->
                (listOf(Fise.ToSend.formatCode(coupon.code)) + coupon.facts().map { it.second }).joinToString(", ")
            }
        )
    }

    private suspend fun findCoupon(args: Map<String, String>): VoiceToolResult {
        val code = args.number()
        invalidNumber(code, "El vale", Fise.ToSend.CODE_LENGTH)?.let {
            return failure(it, "digitos_recibidos" to digits(code))
        }
        val redeemed = repository.findProcessed(code)
            ?: return success("ya_canjeado" to "no consta en este teléfono")
        return success("ya_canjeado" to "sí", *redeemed.facts())
    }

    private suspend fun readSettings(): VoiceToolResult {
        val current = settings.first()
        show(AppScreen.SETTINGS)
        val sim = when {
            current.simSubscriptionId == AppSettings.DEFAULT_SIM -> DEFAULT_SIM
            else -> sims()?.entries?.find { it.value == current.simSubscriptionId }?.key?.toString() ?: "elegida"
        }
        return success(
            AgentSetting.ALIAS.key to current.alias,
            AgentSetting.SERVICE_NUMBER.key to current.serviceNumber,
            AgentSetting.MY_DOCUMENT.key to (current.agent?.label ?: "sin indicar"),
            AgentSetting.BALANCE_AFTER_REDEEM.key to if (current.checkBalanceAfterRedeem) "sí" else "no",
            AgentSetting.SIM.key to sim
        )
    }

    /** Las mismas reglas que la pantalla de Ajustes. */
    private suspend fun changeSetting(args: Map<String, String>): VoiceToolResult {
        val setting = AgentSetting.entries.find { it.key == args[SETTING]?.trim()?.lowercase() }
            ?: return failure("Ese ajuste no existe. Hay: ${AgentSetting.entries.joinToString { it.key }}.")
        val text = args[VALUE].orEmpty().trim()
        val compact = text.replace(SEPARATORS, "")
        val isNumber = compact.isNotEmpty() && compact.all { it in '0'..'9' }

        val value = when (setting) {
            AgentSetting.ALIAS -> compact.takeIf { alias ->
                alias.length in 1..MAX_ALIAS && alias.all { it.isLetterOrDigit() }
            } ?: return failure("El alias lleva solo letras y números, hasta $MAX_ALIAS.")

            AgentSetting.SERVICE_NUMBER -> compact.takeIf { isNumber && it.length <= MAX_PHONE }
                ?: return failure("El número de servicio lleva solo dígitos.")

            AgentSetting.MY_DOCUMENT -> compact.takeIf {
                isNumber && (it.length == FiseAgent.DNI_LENGTH || it.length == FiseAgent.RUC_LENGTH)
            } ?: return failure("Debe tener 8 dígitos si es DNI u 11 si es RUC. Llegaron ${digits(compact)}.")

            AgentSetting.BALANCE_AFTER_REDEEM -> when (text.lowercase()) {
                "sí", "si", "true" -> "true"
                "no", "false" -> "false"
                else -> return failure("Debe ser sí o no.")
            }

            AgentSetting.SIM -> if (text.lowercase() == DEFAULT_SIM) AppSettings.DEFAULT_SIM.toString() else {
                val available = sims() ?: return failure(
                    "Falta el permiso de teléfono. Abre la pantalla ${AppScreen.SETTINGS.key} para elegir la SIM."
                )
                available[compact.toIntOrNull()]?.toString()
                    ?: return failure("Esa SIM no está. Hay: ${available.keys.joinToString().ifEmpty { "ninguna" }}.")
            }
        }
        saveSetting(setting, value)
        show(AppScreen.SETTINGS)
        return success("cambiado" to setting.key, "valor" to if (setting == AgentSetting.SIM) text else value)
    }

    private fun openScreen(args: Map<String, String>): VoiceToolResult {
        val screen = AppScreen.entries.find { it.key == args[SCREEN]?.trim()?.lowercase() }
            ?: return failure("Esa pantalla no existe. Hay: ${AppScreen.entries.joinToString { it.key }}.")
        show(screen)
        return success("mensaje" to "Abriendo ${screen.key}.")
    }

    private fun success(vararg data: Pair<String, String>) = VoiceToolResult(true, mapOf(*data))

    private fun failure(message: String, vararg data: Pair<String, String>) =
        VoiceToolResult(false, mapOf("error" to message, *data))

    companion object {
        const val SET_DNI = "fijar_dni"
        const val SET_CODE = "fijar_vale"
        const val SEND_COUPON = "enviar_vale"
        const val CHECK_BALANCE = "consultar_saldo"
        const val READ_BALANCE = "leer_ultimo_saldo"
        const val READ_HISTORY = "leer_historial"
        const val FIND_COUPON = "buscar_vale"
        const val READ_SETTINGS = "leer_ajustes"
        const val CHANGE_SETTING = "cambiar_ajuste"
        const val OPEN_SCREEN = "abrir_pantalla"
        const val END = "terminar"

        const val NUMBER = "numero"
        const val SETTING = "ajuste"
        const val VALUE = "valor"
        const val SCREEN = "pantalla"

        private const val DEFAULT_SIM = "predeterminada"
        private const val MAX_ALIAS = 10
        private const val MAX_PHONE = 15
        private const val RECENT_COUPONS = 5

        /** Espacios y cualquier tipo de guion. */
        private val SEPARATORS = Regex("[\\s\\p{Z}\\p{Pd}]")

        private fun numberParameter(what: String, length: Int) = VoiceToolParameter(
            NUMBER,
            "Número de $what completo y ya corregido: exactamente $length dígitos, con sus ceros " +
                    "iniciales. Nunca solo la parte que cambia."
        )

        /** "27152814" -> "27 15 28 14" */
        private fun readDni(dni: String) = dni.chunked(2).joinToString(" ")
    }
}
