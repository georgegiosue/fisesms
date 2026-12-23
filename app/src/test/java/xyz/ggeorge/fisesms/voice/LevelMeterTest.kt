package xyz.ggeorge.fisesms.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.ggeorge.fisesms.voice.audio.LevelMeter

class LevelMeterTest {

    /** Onda cuadrada: su volumen medio es su amplitud. */
    private fun tone(amplitude: Int, samples: Int = 480) = ByteArray(samples * 2) { i ->
        val sample = if ((i / 2) % 2 == 0) amplitude else -amplitude
        (if (i % 2 == 0) sample else sample shr 8).toByte()
    }

    @Test
    fun `el volumen va de 0 a 1`() {
        assertEquals(0f, LevelMeter.loudness(ByteArray(960)), 0f)
        assertEquals(0f, LevelMeter.loudness(ByteArray(0)), 0f)
        assertEquals(0f, LevelMeter.loudness(tone(30)), 0f) // Ruido de fondo.
        assertTrue(LevelMeter.loudness(tone(1_500)) in 0.4f..0.8f)
        assertEquals(1f, LevelMeter.loudness(tone(30_000)), 0f)
    }

    @Test
    fun `sube rapido, baja despacio y termina en silencio`() {
        val meter = LevelMeter()
        repeat(3) { meter.update(tone(30_000)) }
        val peak = meter.level
        assertTrue(peak > 0.8f)
        meter.silence()
        assertTrue(meter.level > peak * 0.8f)
        repeat(60) { meter.silence() }
        assertEquals(0f, meter.level, 0f)
    }
}
