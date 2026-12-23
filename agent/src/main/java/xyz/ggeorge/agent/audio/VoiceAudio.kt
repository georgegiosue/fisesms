package xyz.ggeorge.agent.audio

import kotlinx.coroutines.flow.StateFlow
import xyz.ggeorge.agent.VoiceAudioFormat

/** Micrófono y altavoz de una conversación. */
interface VoiceAudio {

    /** Volumen de quien habla por el micrófono, de 0 a 1, suavizado y sin el ruido de fondo. */
    val micLevel: StateFlow<Float>

    /** Volumen de la voz del agente en el momento en que se oye, de 0 a 1 y suavizado. */
    val voiceLevel: StateFlow<Float>

    /** Se está oyendo al agente. Dura más que la llegada del audio, que viene adelantado. */
    val isPlaying: StateFlow<Boolean>

    /** Veces que la voz se cortó a mitad de frase por no llegar a tiempo. Nunca vuelve a cero. */
    val playbackCuts: Int get() = 0

    /**
     * Abre el micrófono y el altavoz hasta que se cancele, y al terminar deja el audio del teléfono
     * como estaba. Retorna solo si otra app se queda con el audio, por ejemplo una llamada.
     *
     * @param onCapture recibe bloques de 30 ms fuera del hilo principal; no debe bloquear.
     * @throws VoiceAudioException si no se puede usar el micrófono o el altavoz.
     */
    suspend fun run(format: VoiceAudioFormat, onCapture: (ByteArray) -> Unit)

    /** Añade audio a lo que queda por oír. No espera. */
    fun play(pcm: ByteArray)

    /** Calla al instante y descarta lo que quede por oír. */
    fun stopPlayback()
}

class VoiceAudioException(message: String, cause: Throwable? = null) : Exception(message, cause)
