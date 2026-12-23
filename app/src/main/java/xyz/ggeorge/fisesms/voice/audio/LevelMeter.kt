package xyz.ggeorge.fisesms.voice.audio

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

    private fun follow(target: Float): Float {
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
