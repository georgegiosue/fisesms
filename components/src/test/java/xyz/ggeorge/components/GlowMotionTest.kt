package xyz.ggeorge.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GlowMotionTest {

    private val motion = GlowMotion()

    private fun run(millis: Int, state: VoiceGlowState, volume: Float = 0f) =
        repeat(millis / 10) { motion.advance(0.01f, state, volume) }

    @Test
    fun `aparece desde abajo, sin reaccionar todavia al volumen`() {
        run(200, VoiceGlowState.CONNECTING, volume = 1f)
        assertTrue(motion.isVisible)
        assertTrue(motion.reveal in 0.2f..0.3f)
        assertEquals(0f, motion.level, 0f)
        // Abajo ya hay luz y arriba todavía no.
        assertTrue(motion.arrival(delay = 0f) > 0.5f)
        assertEquals(0f, motion.arrival(delay = 0.5f), 0f)
        run(700, VoiceGlowState.CONNECTING)
        assertEquals(1f, motion.reveal, 0f)
        assertEquals(1f, motion.arrival(delay = 0.5f), 0f)
    }

    @Test
    fun `vuelve a escuchar en unos 150 ms al interrumpir`() {
        run(1000, VoiceGlowState.SPEAKING, volume = 1f)
        val speaking = motion.opacity
        run(150, VoiceGlowState.LISTENING)
        assertTrue(motion.level < 0.06f)
        assertTrue(motion.opacity < speaking * 0.75f)
    }

    @Test
    fun `la voz del usuario lo enciende`() {
        run(1000, VoiceGlowState.LISTENING)
        val silence = motion.opacity
        run(300, VoiceGlowState.LISTENING, volume = 1f)
        assertTrue(motion.opacity > silence * 1.5f)
    }

    @Test
    fun `se desvanece en unos 300 ms y no queda nada`() {
        run(1000, VoiceGlowState.LISTENING, volume = 0.5f)
        run(200, VoiceGlowState.OFF)
        assertTrue(motion.isVisible)
        run(120, VoiceGlowState.OFF)
        assertFalse(motion.isVisible)
        assertEquals(0f, motion.opacity, 0f)
    }

    @Test
    fun `sin animaciones aparece y desaparece de golpe`() {
        motion.settle(VoiceGlowState.LISTENING)
        assertTrue(motion.isVisible && motion.reveal == 1f && motion.opacity > 0f)
        motion.settle(VoiceGlowState.OFF)
        assertFalse(motion.isVisible)
    }
}
