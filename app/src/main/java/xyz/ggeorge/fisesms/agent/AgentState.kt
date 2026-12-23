package xyz.ggeorge.fisesms.agent

import xyz.ggeorge.core.domain.Fise

/**
 * Lo que el agente tiene entre manos. Los números son los del formulario de la app, y aquí están
 * vacíos o completos, nunca a medias.
 */
data class AgentState(
    val dni: String = "",
    val code: String = "",
    /** Hay un vale enviado, aquí o a mano, y aún no se sabe el resultado. */
    val isAwaitingReply: Boolean = false,
    val isAwaitingBalance: Boolean = false
) {
    val coupon: Fise.ToSend get() = Fise.ToSend(dni, code)
    val isWaiting: Boolean get() = isAwaitingReply || isAwaitingBalance

    /** Con lo que hay en el formulario. Un número a medias no cuenta. */
    fun withForm(dni: String, code: String) = copy(
        dni = dni.takeIf { it.length == Fise.ToSend.DNI_LENGTH }.orEmpty(),
        code = code.takeIf { it.length == Fise.ToSend.CODE_LENGTH }.orEmpty()
    )
}

/** Lo que el agente le pide a la app. Lo ejecuta la pantalla con el mismo código que sus botones. */
sealed interface AgentRequest {
    data class FillForm(val dni: String, val code: String) : AgentRequest
    data class SendCoupon(val coupon: Fise.ToSend) : AgentRequest
    data object CheckBalance : AgentRequest
    data class OpenScreen(val screen: AppScreen) : AgentRequest

    /** Escribe [text] en el buscador del historial, a la vista del usuario. */
    data class SearchHistory(val text: String) : AgentRequest
    data object End : AgentRequest
}

enum class AppScreen(val key: String) { PROCESS("procesar"), HISTORY("historial"), SETTINGS("ajustes") }

/** Ajustes que el agente puede cambiar. */
enum class AgentSetting(val key: String) {
    ALIAS("alias"),
    SERVICE_NUMBER("numero_de_servicio"),
    MY_DOCUMENT("mi_dni_o_ruc"),
    BALANCE_AFTER_REDEEM("saldo_tras_canje"),
    SIM("sim")
}
