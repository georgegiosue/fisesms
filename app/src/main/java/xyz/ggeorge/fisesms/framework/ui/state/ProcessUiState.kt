package xyz.ggeorge.fisesms.framework.ui.state

import xyz.ggeorge.core.domain.Fise
import xyz.ggeorge.fisesms.data.Balance
import java.util.Date

/** Todo lo que muestra Procesar, salvo el texto del formulario. */
data class ProcessUiState(
    val coupon: CouponStatus = CouponStatus.Idle,
    /** El resultado ocupa toda la pantalla hasta que el usuario lo cierra, o sola si ingresó dinero. */
    val isResultOpen: Boolean = false,
    /** El usuario aún no ha visto este resultado; solo entonces se celebra con confeti. */
    val isResultNew: Boolean = false,
    val balance: BalanceUiState = BalanceUiState(),
    val scan: ScanState = ScanState.Idle
)

/** En qué va el último vale. Cada caso lleva solo los datos que existen en ese momento. */
sealed interface CouponStatus {
    data object Idle : CouponStatus

    /** El SMS se entregó a Android, que todavía no confirma que haya salido. */
    data class Sending(val coupon: Fise.ToSend) : CouponStatus

    /** El SMS salió del teléfono y se espera la respuesta de FISE. */
    data class Waiting(val coupon: Fise.ToSend) : CouponStatus

    /** El SMS salió, pero FISE no respondió a tiempo. La respuesta aún puede llegar. */
    data class NoResponse(val coupon: Fise.ToSend) : CouponStatus

    data class NotSent(val coupon: Fise.ToSend, val reason: String) : CouponStatus

    /** [sent] es null si la respuesta es de una sesión anterior de la app. */
    data class Answered(
        val reply: Fise,
        val sent: Fise.ToSend?,
        val receivedAt: Date? = null,
        /** La respuesta es de uno de estos vales, y FISE no dice de cuál. */
        val doubt: List<Fise.ToSend> = emptyList(),
        /** Vales que FISE rechazó, aunque el resultado sea de otro. */
        val rejected: List<Fise.ToSend> = emptyList()
    ) : CouponStatus

    /** Ya está en el historial de este teléfono: no se gasta otro SMS. */
    data class AlreadyRedeemed(val coupon: Fise.ToSend, val redeemed: Fise.Processed) : CouponStatus

    val isInFlight: Boolean
        get() = this is Sending || this is Waiting
}

/** Último saldo conocido; se conserva mientras se consulta otra vez o si la consulta falla. */
data class BalanceUiState(
    val last: Balance? = null,
    /** Todavía no se ha leído el último saldo guardado. */
    val isLoading: Boolean = true,
    val isChecking: Boolean = false,
    val error: String? = null
)
