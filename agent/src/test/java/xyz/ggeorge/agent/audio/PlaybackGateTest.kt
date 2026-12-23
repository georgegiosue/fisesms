package xyz.ggeorge.agent.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackGateTest {

    private var cuts = 0
    private val gate = PlaybackGate { cuts++ }

    @Test
    fun `con buena red suena al momento`() {
        assertTrue(gate.canPlay(queuedMs = 20, now = 0))
        gate.onDry(1_000)
        assertTrue(gate.canPlay(queuedMs = 20, now = 5_000))
    }

    @Test
    fun `tras un corte a mitad de frase junta audio antes de seguir`() {
        assertTrue(gate.canPlay(20, now = 0))
        gate.onDry(100)
        assertFalse(gate.canPlay(40, now = 400))
        assertFalse(gate.canPlay(200, now = 500))
        assertTrue(gate.canPlay(300, now = 600))
        assertEquals(1, cuts)
    }

    @Test
    fun `una respuesta corta no espera para siempre`() {
        gate.canPlay(20, now = 0)
        gate.onDry(100)
        assertFalse(gate.canPlay(80, now = 200))
        assertTrue(gate.canPlay(80, now = 500))
    }

    @Test
    fun `cuando la red mejora vuelve a sonar al momento`() {
        gate.canPlay(20, now = 0)
        gate.onDry(100)
        gate.canPlay(300, now = 200)
        var now = 10_000L
        repeat(3) {
            gate.onDry(now)
            gate.canPlay(300, now + 5_000)
            now += 10_000
        }
        gate.onDry(now)
        assertTrue(gate.canPlay(20, now + 5_000))
    }

    @Test
    fun `callar a proposito no cuenta como corte`() {
        gate.canPlay(20, now = 0)
        gate.onDry(100)
        gate.reset()
        assertTrue(gate.canPlay(20, now = 200))
        assertEquals(0, cuts)
    }
}
