package xyz.ggeorge.agent

/** Lo que ocurre en una conversación. Puede llevar datos personales: no se registra en los logs. */
sealed interface VoiceEvent {

    /** La sesión acepta audio. */
    data object Ready : VoiceEvent

    /** Un trozo de la voz del agente, con el formato de salida de [VoiceAgent.audioFormat]. */
    class Audio(val pcm: ByteArray) : VoiceEvent

    /** Fragmento de lo que dijo el usuario. Es orientativo: el número válido llega por [ToolCall]. */
    data class UserText(val text: String) : VoiceEvent

    /** Fragmento de lo que dice el agente. */
    data class AgentText(val text: String) : VoiceEvent

    /** El usuario habló encima: hay que callar al agente y descartar el audio que quede. */
    data object Interrupted : VoiceEvent

    /** Los argumentos llegan como texto, sea cual sea el tipo que use el proveedor. */
    data class ToolCall(val id: String, val name: String, val args: Map<String, String>) : VoiceEvent

    /** Esas llamadas ya no esperan respuesta. Lo que hayan guardado sigue siendo válido. */
    data class ToolCancelled(val ids: List<String>) : VoiceEvent

    /** Ya llegó todo lo que iba a decir, aunque todavía se esté oyendo. No todos lo avisan. */
    data object GenerationComplete : VoiceEvent

    data object TurnComplete : VoiceEvent

    /** La sesión terminó sin que la app lo pidiera. No llega nada más. [code] es el del servidor. */
    data class Closed(val reason: VoiceCloseReason, val code: Int? = null) : VoiceEvent
}

enum class VoiceCloseReason { NO_NETWORK, INVALID_CREDENTIAL, QUOTA_EXCEEDED, SESSION_EXPIRED, OTHER }
