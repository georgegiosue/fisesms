package xyz.ggeorge.core.domain

import xyz.ggeorge.core.domain.state.FiseState
import xyz.ggeorge.core.util.FiseRegex
import xyz.ggeorge.core.util.formatSoles
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed class Fise(var state: FiseState) {

    companion object {
        /** Números desde los que FISE responde, además del que se configure en Ajustes. */
        val SERVICE_PHONE_NUMBERS = listOf("55555", "58996")
        const val DEFAULT_SERVICE_NUMBER = "55555"
        const val DEFAULT_ALIAS = "ah01"

        /** Texto del SMS para consultar el saldo del agente. */
        fun balancePayload(alias: String): String = "Saldo $alias"

        /**
         * Extrae los datos del SMS según su estado.
         * Lanza IllegalArgumentException si el patrón no coincide.
         */
        fun fromSMS(body: String?, state: FiseState): Fise =
            when (state) {
                FiseState.PROCESSED -> extractProcessed(body)
                FiseState.PREVIOUSLY_PROCESSED -> extractPreviouslyProcessed(body)
                FiseState.WRONG -> Wrong(body.orEmpty())
                FiseState.SYNTAX_ERROR -> SyntaxError(body.orEmpty())
                else -> throw IllegalArgumentException("Estado no soportado: $state")
            }

        private fun extractProcessed(body: String?): Processed {
            val match = FiseRegex.Companion.PROCESSED.pattern.find(body.orEmpty())
                ?: throw IllegalArgumentException("El SMS no coincide con la plantilla PROCESSED")
            val (dni, coupon, amountStr) = match.destructured
            return Processed(
                dni = dni,
                code = coupon,
                amount = amountStr.toDouble()
            )
        }

        private fun extractPreviouslyProcessed(body: String?): PreviouslyProcessed {

            val dateFormat = SimpleDateFormat("yyyy/MM/dd HH:mm:ss", Locale.getDefault())

            val match = FiseRegex.Companion.PREVIOUSLY_PROCESSED.pattern.find(body.orEmpty())
                ?: throw IllegalArgumentException("El SMS no coincide con la plantilla PREVIOUSLY_PROCESSED")
            val (dateStr, agentDocument) = match.destructured
            val date = dateFormat.parse(dateStr)
                ?: throw IllegalArgumentException("Error al parsear la fecha: $dateStr")
            return PreviouslyProcessed(
                date = date,
                agent = FiseAgent.from(agentDocument)
            )
        }
    }

    data class ToSend(
        val dni: String,
        val code: String,
    ) : Fise(FiseState.TO_SEND) {

        val isComplete: Boolean
            get() = dni.length == DNI_LENGTH && code.length == CODE_LENGTH

        fun payload(alias: String): String = "fise $alias $dni $code"

        companion object {
            const val DNI_LENGTH = 8
            const val CODE_LENGTH = 13

            /** Posiciones del vale que llevan un guion delante cuando está impreso. */
            val CODE_BREAKS = listOf(2, 4, 6, 12)

            /** "0504231234561" -> "05-04-23-123456-1", como aparece en el vale. */
            fun formatCode(digits: String): String = buildString {
                digits.forEachIndexed { index, char ->
                    if (index in CODE_BREAKS) append('-')
                    append(char)
                }
            }

            /** Deja solo dígitos: permite pegar "05-04-23-123456-1" o un DNI con espacios. */
            fun sanitizeDni(input: String): String = digits(input, DNI_LENGTH)
            fun sanitizeCode(input: String): String = digits(input, CODE_LENGTH)

            private fun digits(input: String, max: Int) =
                input.filter { it in '0'..'9' }.take(max)
        }
    }

    data class Processed(
        var dni: String,
        var code: String,
        var amount: Double?,
        val processedTimestamp: String? = null
    ) : Fise(FiseState.PROCESSED) {
        val processedAt: Date?
            get() = processedTimestamp?.toLongOrNull()?.let { Date(it * 1000) }

        val amountLabel: String
            get() = amount?.let(::formatSoles) ?: "Monto no disponible"
    }

    data class PreviouslyProcessed(
        var date: Date?,
        /** Quien lo canjeó; null si el SMS no trae un DNI ni un RUC reconocible. */
        val agent: FiseAgent?
    ) : Fise(FiseState.PREVIOUSLY_PROCESSED)

    data class Wrong(
        var msg: String
    ) : Fise(FiseState.WRONG)

    data class SyntaxError(
        var msg: String
    ) : Fise(FiseState.SYNTAX_ERROR)
}
