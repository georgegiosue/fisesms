package xyz.ggeorge.core.util

import xyz.ggeorge.core.domain.state.FiseState

object FiseStateResolver {

    /**
     * Clasifica la respuesta comparándola con la plantilla completa, no con su primera palabra:
     * así un aviso como "El servicio no está disponible" no se confunde con un vale procesado.
     */
    fun determine(body: String?): FiseState {
        val text = body.orEmpty()
        return when {
            FiseRegex.Companion.BALANCE.pattern.containsMatchIn(text) -> FiseState.CHECK_BALANCE
            FiseRegex.Companion.PROCESSED.pattern.containsMatchIn(text) -> FiseState.PROCESSED
            FiseRegex.Companion.PREVIOUSLY_PROCESSED.pattern.containsMatchIn(text) ->
                FiseState.PREVIOUSLY_PROCESSED

            FiseRegex.Companion.WRONG.pattern.containsMatchIn(text) -> FiseState.WRONG
            else -> FiseState.SYNTAX_ERROR
        }
    }

    /** Saldo contable en soles, o null si el mensaje no lo trae. */
    fun balanceAmount(body: String): Double? =
        FiseRegex.Companion.BALANCE.pattern.find(body)
            ?.let { it.groupValues[1].replace(",", "").toDoubleOrNull() }
}
