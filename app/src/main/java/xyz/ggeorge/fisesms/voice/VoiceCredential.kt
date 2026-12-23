package xyz.ggeorge.fisesms.voice

/** Con qué se identifica la app ante el proveedor. El texto nunca sale en [toString]. */
sealed class VoiceCredential {

    abstract val value: String

    /** Clave directa, que viaja dentro del APK. Solo para pruebas. */
    class ApiKey(override val value: String) : VoiceCredential()

    /** Token de corta duración entregado por un backend. */
    class TemporaryToken(override val value: String) : VoiceCredential()

    final override fun toString() = "${javaClass.simpleName}(oculta)"
}

/** Se consulta al abrir cada sesión: un token temporal puede haber vencido desde la anterior. */
fun interface VoiceCredentialProvider {
    suspend fun credential(): VoiceCredential
}
