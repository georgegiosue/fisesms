package xyz.ggeorge.agent.audio

/**
 * Decide cuándo empezar a sonar. Con buena red, al momento. Si la voz se quedó sin audio a mitad de
 * frase, junta un poco antes de seguir: una pausa se entiende mejor que las palabras a trozos.
 */
internal class PlaybackGate(private val onCut: () -> Unit = {}) {

    private var targetMs = 0L
    private var dryAt: Long? = null
    private var waitingSince: Long? = null
    private var smoothStarts = 0

    /** No queda nada por oír: o terminó de hablar, o la red no llegó a tiempo. Se sabrá después. */
    fun onDry(now: Long) {
        if (dryAt == null) dryAt = now
    }

    /** Se descartó el audio a propósito: lo siguiente no llega tarde. */
    fun reset() {
        dryAt = null
        waitingSince = null
    }

    /** Hay audio recibido que aún no ha sonado: [queuedMs]. */
    fun canPlay(queuedMs: Long, now: Long): Boolean {
        val since = waitingSince ?: now.also {
            waitingSince = it
            adapt(it)
        }
        // Una respuesta corta puede no llegar nunca al objetivo: tampoco se espera más que eso.
        if (queuedMs < targetMs && now - since < targetMs) return false
        reset()
        return true
    }

    private fun adapt(now: Long) {
        val wasCut = dryAt?.let { now - it < SAME_SPEECH_MS } == true
        if (wasCut) {
            onCut()
            targetMs = (targetMs * 2).coerceIn(FIRST_WAIT_MS, MAX_WAIT_MS)
            smoothStarts = 0
        } else if (++smoothStarts >= SMOOTH_STARTS) {
            targetMs = if (targetMs <= FIRST_WAIT_MS) 0 else targetMs / 2
            smoothStarts = 0
        }
    }

    private companion object {
        const val FIRST_WAIT_MS = 300L
        const val MAX_WAIT_MS = 800L

        /** Entre dos frases distintas casi siempre pasa más tiempo. */
        const val SAME_SPEECH_MS = 1_200L
        const val SMOOTH_STARTS = 3
    }
}
