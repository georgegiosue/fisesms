package xyz.ggeorge.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrbMotionTest {

    private val motion = OrbMotion()

    private fun run(millis: Int, state: OrbState, volume: Float = 0f) =
        repeat(millis / 10) { motion.advance(0.01f, state, volume) }

    @Test
    fun `se deforma con la voz de quien hable, y mas cuanto mas alto`() {
        run(1000, OrbState.LISTENING)
        assertEquals(0f, motion.ripple, 0f)
        run(1000, OrbState.LISTENING, volume = 1f)
        val user = motion.ripple
        assertTrue(motion.glow > 0.9f && motion.level > 0.9f)

        run(1000, OrbState.SPEAKING, volume = 0.2f)
        val quiet = motion.ripple
        run(1000, OrbState.SPEAKING, volume = 1f)
        assertTrue(motion.ripple > quiet && quiet > 0f)
        // La del usuario se nota más: es la señal de que se le oye.
        assertTrue(user > motion.ripple)
    }

    @Test
    fun `al interrumpirla vuelve a ser redonda enseguida`() {
        run(1000, OrbState.SPEAKING, volume = 1f)
        run(250, OrbState.LISTENING)
        assertTrue(motion.ripple < 0.01f)
    }

    @Test
    fun `la voz del usuario se nota enseguida, tambien mientras se espera a FISE`() {
        listOf(OrbState.LISTENING, OrbState.THINKING).forEach { state ->
            run(3000, state)
            assertEquals(0f, motion.hearing, 0.01f)
            run(150, state, volume = 0.5f)
            assertTrue(motion.hearing > 0.7f)
        }
        assertTrue(motion.wave > 0.8f)
    }

    @Test
    fun `la reaccion aguanta entre palabras y no sale con la voz del agente`() {
        run(500, OrbState.LISTENING, volume = 0.5f)
        run(200, OrbState.LISTENING)
        assertTrue(motion.hearing > 0.4f)
        run(3000, OrbState.SPEAKING, volume = 1f)
        assertEquals(0f, motion.hearing, 0.01f)
    }

    @Test
    fun `una pausa larga no la hace saltar`() {
        val before = motion.time
        motion.advance(30f, OrbState.SPEAKING, 0f)
        assertTrue(motion.time - before < 0.2f)
    }
}
