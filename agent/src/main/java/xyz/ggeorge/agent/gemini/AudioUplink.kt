package xyz.ggeorge.agent.gemini

/**
 * Decide cómo sube la voz según lo que la red aguante. En base64, el audio a 16 kHz pide unos 340 kbps
 * de subida, justo el límite del 3G. Cuando se acumula, pasa a 8 kHz y a mensajes más grandes: la
 * mitad de datos, con calidad de llamada telefónica. Ya no vuelve atrás en esa sesión, para que el
 * modelo no oiga cambiar la voz varias veces.
 */
internal class AudioUplink {

    class Packet(val pcm: ByteArray, val sampleRate: Int)

    @Volatile
    var isSlow = false
        private set

    /** Voz del usuario que no llegó a enviarse. */
    @Volatile
    var lostMs = 0L
        private set

    /** A 8 kHz se juntan dos bloques: así pesan menos las cabeceras de cada mensaje. */
    private var held: ByteArray? = null

    /** La última muestra del bloque anterior, para que el filtro no haga un clic en cada unión. */
    private var previous = 0

    /** @param queuedBytes lo que aún no ha salido por la red. Null si no hay nada que enviar todavía. */
    fun next(pcm: ByteArray, queuedBytes: Long): Packet? {
        if (queuedBytes > SLOW_BYTES) isSlow = true
        if (!isSlow) return Packet(pcm, FULL_RATE)

        val half = halve(pcm)
        val first = held
        if (first == null) {
            held = half
            return null
        }
        held = null
        // Perder un trozo se come un dígito: solo se descarta si la espera ya sería inservible.
        if (queuedBytes > MAX_QUEUED_BYTES) {
            lostMs += (first.size + half.size) / 2 / (FULL_RATE / 2 / 1_000)
            return null
        }
        return Packet(first + half, FULL_RATE / 2)
    }

    /** Una de cada dos muestras, suavizadas con sus vecinas para no añadir silbidos. */
    private fun halve(pcm: ByteArray): ByteArray {
        val samples = pcm.size / 2
        fun sample(index: Int) = (pcm[index * 2 + 1].toInt() shl 8) or (pcm[index * 2].toInt() and 0xFF)
        val out = ByteArray(samples / 2 * 2)
        for (i in 0 until samples / 2) {
            val before = if (i == 0) previous else sample(i * 2 - 1)
            val value = (before + 2 * sample(i * 2) + sample(i * 2 + 1)) / 4
            out[i * 2] = value.toByte()
            out[i * 2 + 1] = (value shr 8).toByte()
        }
        if (samples > 0) previous = sample(samples - 1)
        return out
    }

    companion object {
        const val FULL_RATE = GeminiMessages.INPUT_SAMPLE_RATE

        /** Unos 0,2 s de voz a 16 kHz esperando salir: la red ya no da abasto. */
        const val SLOW_BYTES = 8_000L

        /** Unos 2 s a 8 kHz. */
        const val MAX_QUEUED_BYTES = 48_000L
    }
}
