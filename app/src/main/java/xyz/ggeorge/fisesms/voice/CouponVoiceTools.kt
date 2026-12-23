package xyz.ggeorge.fisesms.voice

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import xyz.ggeorge.core.domain.Fise
import xyz.ggeorge.core.util.formatSoles
import xyz.ggeorge.fisesms.data.FiseRepository
import xyz.ggeorge.fisesms.framework.ui.lib.friendlyDate

/** Lo entendido hasta ahora. Cada número está vacío o completo, nunca a medias. */
data class CouponDraft(
    val dni: String = "",
    val code: String = "",
    /** Se está mostrando el vale para que el usuario lo compare y toque "Enviar". */
    val isConfirming: Boolean = false
) {
    val coupon: Fise.ToSend get() = Fise.ToSend(dni, code)
}

/**
 * Lo que el modelo puede hacer con un vale. El borrador vive aquí y no en la conversación, así que
 * sobrevive a un corte de red. Hay una instancia por vale.
 *
 * Ninguna herramienta envía un SMS, y esta clase no tiene con qué hacerlo: eso solo ocurre cuando el
 * usuario toca "Enviar".
 */
class CouponVoiceTools(
    private val repository: FiseRepository,
    private val now: () -> Long = System::currentTimeMillis
) {
    private val _draft = MutableStateFlow(CouponDraft())
    val draft: StateFlow<CouponDraft> = _draft.asStateFlow()

    /** Las llamadas van de una en una: así un número no cambia mientras se prepara la confirmación. */
    private val mutex = Mutex()

    val tools: List<VoiceTool> = listOf(
        VoiceTool(
            name = SET_DNI,
            description = "Guarda el DNI del beneficiario. Úsala también para corregirlo.",
            parameters = listOf(numberParameter("DNI", Fise.ToSend.DNI_LENGTH))
        ),
        VoiceTool(
            name = SET_CODE,
            description = "Guarda el número del vale. Úsala también para corregirlo.",
            parameters = listOf(numberParameter("vale", Fise.ToSend.CODE_LENGTH))
        ),
        VoiceTool(
            name = REQUEST_CONFIRMATION,
            description = "Muestra el vale en la pantalla para que el usuario compare los números y " +
                    "toque Enviar. Necesita el DNI y el vale ya guardados. No envía nada."
        ),
        VoiceTool(
            name = READ_BALANCE,
            description = "Lee el último saldo que la app conoce y su fecha. No consulta uno nuevo."
        )
    )

    /** Repetir una llamada deja todo como estaba y contesta lo mismo. */
    suspend fun execute(name: String, args: Map<String, String>): VoiceToolResult = mutex.withLock {
        when (name) {
            SET_DNI -> setNumber(
                args, "El DNI", Fise.ToSend.DNI_LENGTH, ::readDni, CouponDraft::dni
            ) { copy(dni = it, isConfirming = false) }

            SET_CODE -> setNumber(
                args, "El vale", Fise.ToSend.CODE_LENGTH, Fise.ToSend::formatCode, CouponDraft::code
            ) { copy(code = it, isConfirming = false) }

            REQUEST_CONFIRMATION -> requestConfirmation()
            READ_BALANCE -> readLastBalance()
            else -> failure("No existe la herramienta $name.")
        }
    }

    /** El usuario quiere corregir algo: se retira la confirmación y se conservan los números. */
    fun dismissConfirmation() = _draft.update { it.copy(isConfirming = false) }

    private fun setNumber(
        args: Map<String, String>,
        label: String,
        length: Int,
        read: (String) -> String,
        current: (CouponDraft) -> String,
        change: CouponDraft.(String) -> CouponDraft
    ): VoiceToolResult {
        // Se mide antes de recortar: con Fise.ToSend.sanitizeDni, 9 dígitos pasarían por un DNI.
        val number = args[NUMBER].orEmpty().replace(SEPARATORS, "")
        val saved = current(_draft.value)

        if (number.length != length || number.any { it !in '0'..'9' }) {
            // El usuario estaba cambiando un dato: lo que se ve en la confirmación ya no es fiable.
            dismissConfirmation()
            val digits = number.count { it in '0'..'9' }
            return failure(
                "$label debe tener exactamente $length dígitos y llegaron $digits. " +
                        "Pide el número completo otra vez.",
                "digitos_recibidos" to digits.toString(),
                *savedNumber(saved, read)
            )
        }
        if (number != saved) _draft.update { it.change(number) }
        return success(*savedNumber(number, read))
    }

    private fun savedNumber(number: String, read: (String) -> String): Array<Pair<String, String>> =
        if (number.isEmpty()) emptyArray()
        else arrayOf("guardado" to number, "como_leerlo" to read(number))

    private suspend fun requestConfirmation(): VoiceToolResult {
        val current = _draft.value
        val missing = listOfNotNull(
            "el DNI".takeIf { current.dni.isEmpty() },
            "el número del vale".takeIf { current.code.isEmpty() }
        )
        if (missing.isNotEmpty()) return failure("Falta ${missing.joinToString(" y ")}.")

        repository.findProcessed(current.code)?.let { redeemed ->
            dismissConfirmation()
            return failure(
                "Este vale ya se canjeó desde este teléfono. No hace falta enviarlo otra vez.",
                "ya_canjeado" to "sí",
                *listOfNotNull(
                    redeemed.processedAt?.let { "fecha" to friendlyDate(it.time, now()) },
                    redeemed.amount?.let { "monto" to formatSoles(it) }
                ).toTypedArray()
            )
        }

        _draft.update { it.copy(isConfirming = true) }
        return success(
            "mensaje" to "El vale está en la pantalla y todavía no se envió. El usuario debe comparar " +
                    "los números y tocar Enviar.",
            "dni" to readDni(current.dni),
            "vale" to Fise.ToSend.formatCode(current.code)
        )
    }

    private suspend fun readLastBalance(): VoiceToolResult {
        val balance = repository.lastBalance.first()
            ?: return failure("Todavía no se ha consultado ningún saldo. Se consulta desde la pantalla.")
        return success("saldo" to balance.label, "fecha" to friendlyDate(balance.updatedAt, now()))
    }

    private fun success(vararg data: Pair<String, String>) = VoiceToolResult(true, mapOf(*data))

    private fun failure(message: String, vararg data: Pair<String, String>) =
        VoiceToolResult(false, mapOf("error" to message, *data))

    companion object {
        const val SET_DNI = "fijar_dni"
        const val SET_CODE = "fijar_vale"
        const val REQUEST_CONFIRMATION = "solicitar_confirmacion"
        const val READ_BALANCE = "leer_ultimo_saldo"
        const val NUMBER = "numero"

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
