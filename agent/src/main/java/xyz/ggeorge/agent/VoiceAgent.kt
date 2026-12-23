package xyz.ggeorge.agent

import kotlinx.coroutines.flow.Flow

/**
 * Un proveedor de conversación por voz. Es lo único que hay que implementar para cambiarlo por otro:
 * la pantalla, el audio, las herramientas y la lógica del vale solo conocen este paquete.
 */
interface VoiceAgent {

    val provider: VoiceProvider

    val audioFormat: VoiceAudioFormat

    /** Prepara una conversación. No conecta hasta que se recogen los [VoiceSession.events]. */
    fun openSession(config: VoiceSessionConfig): VoiceSession
}

/**
 * Quién presta el servicio. Lo cuenta cada proveedor para que la pantalla no suponga nada de ninguno.
 *
 * @param id para guardar la elección del usuario: no debe cambiar.
 * @param credentialUrl dónde se consigue la clave.
 */
data class VoiceProvider(val id: String, val name: String, val credentialUrl: String)

interface VoiceSession {

    /**
     * Recogerlos abre la conexión, una sola vez por sesión, y cancelar la recogida la cierra. No
     * lanza excepciones: cualquier fallo, también al pedir la credencial, llega como
     * [VoiceEvent.Closed], que siempre es el último. Tras [close] el flujo termina sin ese evento.
     */
    val events: Flow<VoiceEvent>

    /** Cómo va subiendo la voz, para el informe. */
    val uplink: VoiceUplink get() = VoiceUplink()

    /**
     * Envía audio del micrófono con el formato de entrada de [VoiceAgent.audioFormat]. No espera: si
     * aún no llegó [VoiceEvent.Ready], el bloque se descarta. Con la red lenta se puede bajar la
     * calidad, y solo se descarta antes que acumular segundos de retraso.
     */
    fun sendAudio(pcm: ByteArray)

    /**
     * Le cuenta algo al modelo sin que lo diga el usuario. No hace nada si la sesión no está lista.
     *
     * @param isUrgent corta lo que el modelo esté diciendo; si no, puede esperar a que termine.
     */
    fun sendText(text: String, isUrgent: Boolean = false)

    /** Responde a [call]. No hace nada si la sesión ya se cerró. */
    fun respondToTool(call: VoiceEvent.ToolCall, result: VoiceToolResult)

    /** Se puede llamar más de una vez. */
    fun close()
}

data class VoiceSessionConfig(
    val instructions: String,
    val tools: List<VoiceTool>,
    /** Etiqueta BCP 47. */
    val language: String = "es-PE"
)

/** El audio es siempre PCM de 16 bits little-endian y un canal; la frecuencia depende del proveedor. */
data class VoiceAudioFormat(val inputSampleRate: Int, val outputSampleRate: Int)
