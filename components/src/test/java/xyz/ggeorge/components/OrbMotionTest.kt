package xyz.ggeorge.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrbMotionTest {

    private val motion = OrbMotion()

    private fun run(millis: Int, state: OrbState, volume: Float = 0f) =
        repeat(millis / 10) { motion.advance(0.01f, state, volume) }

    @Test
    fun `solo se deforma al hablar, y mas cuanto mas alto`() {
        run(1000, OrbState.LISTENING, volume = 1f)
        assertEquals(0f, motion.ripple, 0f)
        assertTrue(motion.glow > 0.9f && motion.level > 0.9f)

        run(1000, OrbState.SPEAKING, volume = 0.2f)
        val quiet = motion.ripple
        run(1000, OrbState.SPEAKING, volume = 1f)
        assertTrue(motion.ripple > quiet && quiet > 0f)
    }

    @Test
    fun `al interrumpirla vuelve a ser redonda enseguida`() {
        run(1000, OrbState.SPEAKING, volume = 1f)
        run(250, OrbState.LISTENING)
        assertTrue(motion.ripple < 0.01f)
    }

    @Test
    fun `al pensar no reacciona al ruido`() {
        run(1000, OrbState.THINKING, volume = 1f)
        assertEquals(0f, motion.level, 0f)
        assertTrue(motion.wave > 0.8f)
    }

    @Test
    fun `una pausa larga no la hace saltar`() {
        val before = motion.time
        motion.advance(30f, OrbState.SPEAKING, 0f)
        assertTrue(motion.time - before < 0.2f)
    }
}
