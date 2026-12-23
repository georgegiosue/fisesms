package xyz.ggeorge.fisesms.framework.ui.navigation.screens.process

import xyz.ggeorge.core.domain.Fise
import xyz.ggeorge.core.domain.exceptions.FiseError
import xyz.ggeorge.core.domain.state.ProcessState
import java.text.SimpleDateFormat
import java.util.Locale

enum class OutcomeKind { WAITING, SUCCESS, WARNING, ERROR }

/**
 * Lo que se le cuenta al usuario sobre el último envío. Lo usan personas mayores: primero va lo que
 * importa (si ingresó dinero y cuánto) y después los datos para comprobarlo.
 */
data class TransactionOutcome(
    val kind: OutcomeKind,
    val title: String,
    val message: String,
    val amount: String? = null,
    val details: List<Pair<String, String>> = emptyList(),
    /** Texto del botón que cierra el resultado. */
    val closeLabel: String = "Volver",
    /** El SMS no llegó a salir, así que se puede repetir el mismo envío. */
    val canRetry: Boolean = false
)

/** Devuelve null mientras no haya nada que contar. */
fun transactionOutcome(
    state: ProcessState,
    result: Fise?,
    sent: Fise.ToSend?,
    error: FiseError
): TransactionOutcome? = when (state) {
    ProcessState.INITIAL -> null

    ProcessState.SENDING_COUPON -> TransactionOutcome(
        kind = OutcomeKind.WAITING,
        title = "Enviando el vale…",
        message = "Espera un momento.",
        details = couponDetails(sent)
    )

    ProcessState.PROCESSING_COUPON -> TransactionOutcome(
        kind = OutcomeKind.WAITING,
        title = "Esperando a FISE…",
        message = "El mensaje ya salió. Te avisaremos apenas respondan.",
        details = couponDetails(sent)
    )

    ProcessState.COUPON_RECEIVED -> when (result) {
        is Fise.Processed -> TransactionOutcome(
            kind = OutcomeKind.SUCCESS,
            title = "¡Vale procesado!",
            message = if (result.amount != null) "Ingresó a tu cuenta" else "El dinero ingresó a tu cuenta",
            amount = result.amount?.let { "+ ${result.amountLabel}" },
            details = couponDetails(Fise.ToSend(result.dni, result.code)),
            closeLabel = "Listo"
        )

        is Fise.PreviouslyProcessed -> TransactionOutcome(
            kind = OutcomeKind.WARNING,
            title = "Este vale ya se usó",
            message = "No ingresó dinero esta vez.",
            details = listOfNotNull(
                result.date?.let {
                    "Se usó el" to SimpleDateFormat("d MMM yyyy", Locale("es", "PE")).format(it)
                }
            ) + couponDetails(sent)
        )

        is Fise.Wrong -> TransactionOutcome(
            kind = OutcomeKind.ERROR,
            title = "DNI o vale incorrecto",
            message = "No ingresó dinero. Compara estos números con el vale.",
            details = couponDetails(sent),
            closeLabel = "Corregir datos"
        )

        is Fise.SyntaxError -> TransactionOutcome(
            kind = OutcomeKind.WARNING,
            title = "FISE respondió",
            message = result.msg
        )

        is Fise.ToSend, null -> null
    }

    ProcessState.ERROR_PROCESSING_COUPON -> TransactionOutcome(
        kind = OutcomeKind.ERROR,
        title = "No se envió el vale",
        message = error.message,
        details = couponDetails(sent),
        canRetry = true
    )

    ProcessState.NO_RESPONSE -> TransactionOutcome(
        kind = OutcomeKind.WARNING,
        title = "FISE aún no responde",
        message = "El mensaje sí salió. No lo reenvíes todavía: te avisaremos cuando respondan.",
        details = couponDetails(sent),
        closeLabel = "Entendido"
    )
}

private fun couponDetails(coupon: Fise.ToSend?): List<Pair<String, String>> =
    if (coupon == null) emptyList()
    else listOf("DNI" to coupon.dni, "Vale" to Fise.ToSend.formatCode(coupon.code))
