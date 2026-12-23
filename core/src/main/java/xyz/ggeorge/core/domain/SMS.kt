package xyz.ggeorge.core.domain

data class SMS(val phone: String, val body: String) {
    private fun normalize(number: String) = number.trim().removePrefix("+")

    /** Indica si el mensaje viene del servicio FISE o del número configurado por el usuario. */
    fun isFromService(configuredNumber: String): Boolean =
        (Fise.SERVICE_PHONE_NUMBERS + configuredNumber)
            .any { normalize(it) == normalize(phone) }
}
