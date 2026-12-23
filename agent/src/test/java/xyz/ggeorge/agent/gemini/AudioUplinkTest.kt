package xyz.ggeorge.agent.gemini

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class AudioUplinkTest {

    private val uplink = AudioUplink()

    /** 30 ms a 16 kHz con todas las muestras iguales. */
    private fun block(value: Int = 1_000) =
        ByteArray(960) { (if (it % 2 == 0) value else value shr 8).toByte() }

    @Test
    fun `con buena red sube cada bloque tal cual`() {
        val pcm = block()
        val packet = uplink.next(pcm, queuedBytes = 1_300)!!
        assertArrayEquals(pcm, packet.pcm)
        assertEquals(16_000, packet.sampleRate)
    }

    @Test
    fun `si se acumula sube la mitad y ya no cambia mas`() {
        assertNull(uplink.next(block(), queuedBytes = 9_000))
        val packet = uplink.next(block(-1_000), queuedBytes = 0)!!
        assertEquals(8_000, packet.sampleRate)
        // Dos bloques de 30 ms en el tamaño de uno.
        assertEquals(960, packet.pcm.size)
        // El filtro no cambia el volumen de la voz, ni con muestras negativas.
        assertArrayEquals(block(-1_000).takeLast(400).toByteArray(), packet.pcm.takeLast(400).toByteArray())
        assertNull(uplink.next(block(), queuedBytes = 0))
        assertEquals(8_000, uplink.next(block(), queuedBytes = 0)!!.sampleRate)
    }

    @Test
    fun `solo descarta si ya hay segundos de retraso`() {
        fun pair(queued: Long): AudioUplink.Packet? {
            uplink.next(block(), queued)
            return uplink.next(block(), queued)
        }
        assertNotNull(pair(40_000))
        assertEquals(0L, uplink.lostMs)
        assertNull(pair(50_000))
        assertEquals(60L, uplink.lostMs)
        assertNotNull(pair(10_000))
    }
}
