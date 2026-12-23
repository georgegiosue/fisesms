package xyz.ggeorge.agent.audio

import kotlin.math.log10
import kotlin.math.sqrt

/** Convierte PCM de 16 bits en un volumen de 0 a 1 que sube rápido y baja despacio, como el oído. */
class LevelMeter {

    var level = 0f
        private set

    fun update(pcm: ByteArray, offset: Int = 0, length: Int = pcm.size): Float =
        follow(loudness(pcm, offset, length))

    fun silence(): Float = follow(0f)

    fun reset(): Float {
        level = 0f
        return level
    }

    internal fun follow(target: Float): Float {
        level += (target - level) * if (target > level) ATTACK else RELEASE
        if (level < 0.005f) level = 0f
        return level
    }

    companion object {
        private const val ATTACK = 0.5f
        private const val RELEASE = 0.15f

        /** Por debajo es ruido de fondo; por encima de [LOUD_DB] ya es hablar fuerte. */
        private const val QUIET_DB = -50f
        private const val LOUD_DB = -12f

        fun loudness(pcm: ByteArray, offset: Int = 0, length: Int = pcm.size): Float {
            val samples = length / 2
            if (samples == 0) return 0f
            var sum = 0.0
            for (i in 0 until samples) {
                val at = offset + i * 2
                val sample = (pcm[at + 1].toInt() shl 8) or (pcm[at].toInt() and 0xFF)
                sum += sample.toDouble() * sample
            }
            val rms = sqrt(sum / samples) / Short.MAX_VALUE
            if (rms <= 0.0) return 0f
            val db = 20 * log10(rms).toFloat()
            return ((db - QUIET_DB) / (LOUD_DB - QUIET_DB)).coerceIn(0f, 1f)
        }
    }
}

/**
 * Volumen de quien habla por el micrófono. Se mide sobre el ruido del lugar, que va aprendiendo: así
 * una voz baja se nota igual, y una calle ruidosa no parece alguien hablando.
 */
class SpeechMeter {
    private val meter = LevelMeter()
    private var noise = 0.25f

    fun update(pcm: ByteArray, length: Int = pcm.size): Float {
        val loudness = LevelMeter.loudness(pcm, length = length)
        // Baja enseguida en cada pausa y sube muy despacio, para no confundir la voz con ruido.
        noise += (loudness - noise) * if (loudness < noise) 0.3f else 0.004f
        return meter.follow(((loudness - noise - MARGIN) / SPAN).coerceIn(0f, 1f))
    }

    private companion object {
        const val MARGIN = 0.06f

        /** Unos 11 dB por encima del ruido ya es el máximo. */
        const val SPAN = 0.3f
    }
}
