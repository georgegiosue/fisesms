package xyz.ggeorge.core.domain

/**
 * Agente que canjeó un vale. FISE lo identifica con su RUC relleno con ceros: "000010123456781".
 * El RUC de una persona es "10" + DNI + dígito verificador, así que de ahí sale también su DNI.
 * Siempre se conoce al menos uno de los dos.
 */
data class FiseAgent(val ruc: String?, val dni: String?) {

    /** El dato más completo que se conoce; [from] lo vuelve a leer. */
    val document: String get() = ruc ?: dni.orEmpty()

    /** "DNI 12345678" o, si es una empresa, "RUC 20123456789". */
    val label: String get() = if (dni != null) "DNI $dni" else "RUC $ruc"

    fun isSameAs(other: FiseAgent): Boolean =
        (dni != null && dni == other.dni) || (ruc != null && ruc == other.ruc)

    companion object {
        const val DNI_LENGTH = 8
        const val RUC_LENGTH = 11
        private const val PERSON_PREFIX = "10"

        /** Acepta un DNI o un RUC, con o sin ceros de relleno. Null si no es ninguno de los dos. */
        fun from(document: String): FiseAgent? {
            val number = document.filter { it in '0'..'9' }.trimStart('0')
            return when {
                number.length == RUC_LENGTH -> FiseAgent(
                    ruc = number,
                    dni = if (number.startsWith(PERSON_PREFIX)) number.substring(2, 2 + DNI_LENGTH) else null
                )
                // Hay DNI que empiezan por cero.
                number.length in 1..DNI_LENGTH -> FiseAgent(ruc = null, dni = number.padStart(DNI_LENGTH, '0'))
                else -> null
            }
        }
    }
}
