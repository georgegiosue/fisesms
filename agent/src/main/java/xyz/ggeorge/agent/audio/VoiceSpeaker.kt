package xyz.ggeorge.agent.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.SystemClock
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Reproduce la voz del agente. El audio llega más rápido de lo que se oye, así que hay una cola. Se
 * escribe sin bloquear y con un candado: por eso [clear] calla al momento y nada de lo anterior se
 * cuela después.
 */
internal class VoiceSpeaker(
    sampleRate: Int,
    sessionId: Int,
    private val level: MutableStateFlow<Float>,
    private val isPlaying: MutableStateFlow<Boolean>,
    onCut: () -> Unit
) {
    private class Mark(val endFrame: Int, val pcm: ByteArray, val offset: Int, val length: Int)

    private val lock = Any()
    private val bytesPerMs = sampleRate / 1000 * BYTES_PER_FRAME
    private val sliceBytes = sampleRate / 1000 * SLICE_MS * BYTES_PER_FRAME
    private val meter = LevelMeter()

    private val pending = ArrayDeque<ByteArray>()
    private var pendingOffset = 0

    /** No queda nada sonando: lo siguiente pasa antes por [gate]. */
    private var isDry = true
    private val gate = PlaybackGate(onCut)

    /** Trozos ya entregados al altavoz, para mover el volumen cuando suenan y no al escribirlos. */
    private val marks = ArrayDeque<Mark>()
    private var writtenFrames = 0
    private val wakeUp = Channel<Unit>(Channel.CONFLATED)

    private val track: AudioTrack = run {
        val minimum = AudioTrack.getMinBufferSize(
            sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        val created = AudioTrack(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build(),
            AudioFormat.Builder()
                .setSampleRate(sampleRate)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .build(),
            maxOf(minimum, sampleRate / 1000 * BUFFER_MS * BYTES_PER_FRAME),
            AudioTrack.MODE_STREAM,
            sessionId
        )
        if (created.state != AudioTrack.STATE_INITIALIZED) {
            created.release()
            throw VoiceAudioException("No se pudo abrir el altavoz")
        }
        created
    }

    fun enqueue(pcm: ByteArray) {
        if (pcm.size < BYTES_PER_FRAME) return
        synchronized(lock) { pending += pcm }
        wakeUp.trySend(Unit)
    }

    fun clear() = synchronized(lock) {
        pending.clear()
        pendingOffset = 0
        marks.clear()
        writtenFrames = 0
        isDry = true
        gate.reset()
        if (track.state == AudioTrack.STATE_INITIALIZED) {
            track.pause()
            track.flush()
            track.play()
        }
        level.value = meter.reset()
        isPlaying.value = false
    }

    /** Escribe lo que haya en la cola hasta que se cancele. Sin nada que sonar, no consume CPU. */
    suspend fun run() {
        track.play()
        var lastHead = 0
        var lastAdvance = SystemClock.elapsedRealtime()
        while (true) {
            val hasMore = synchronized(lock) {
                val now = SystemClock.elapsedRealtime()
                if (isDry && pending.isNotEmpty() && gate.canPlay(queuedMs(), now)) isDry = false
                if (!isDry) write()
                val head = track.playbackHeadPosition
                updateLevel(head)
                if (head != lastHead) {
                    lastHead = head
                    lastAdvance = now
                }
                // Un trozo muy corto puede no llegar a arrancar el altavoz: no se espera por él.
                val isStalled = now - lastAdvance > STALL_MS
                val playing = pending.isNotEmpty() || (head < writtenFrames && !isStalled)
                isPlaying.value = playing
                if (pending.isEmpty() && (head >= writtenFrames || isStalled) && !isDry) {
                    isDry = true
                    gate.onDry(now)
                }
                if (!playing) marks.clear()
                playing || level.value > 0f
            }
            if (hasMore) {
                delay(TICK_MS)
            } else {
                wakeUp.receive()
                lastAdvance = SystemClock.elapsedRealtime()
            }
        }
    }

    private fun queuedMs() = (pending.sumOf { it.size } - pendingOffset).toLong() / bytesPerMs

    private fun write() {
        while (true) {
            val chunk = pending.firstOrNull() ?: return
            val size = minOf(sliceBytes, chunk.size - pendingOffset)
            val written = track.write(chunk, pendingOffset, size, AudioTrack.WRITE_NON_BLOCKING)
            if (written < 0) throw VoiceAudioException("El altavoz dejó de responder ($written)")
            if (written == 0) return
            writtenFrames += written / BYTES_PER_FRAME
            marks += Mark(writtenFrames, chunk, pendingOffset, written)
            pendingOffset += written
            if (chunk.size - pendingOffset < BYTES_PER_FRAME) {
                pending.removeFirst()
                pendingOffset = 0
            }
        }
    }

    private fun updateLevel(head: Int) {
        val playing = marks.firstOrNull()
        if (playing == null) {
            level.value = meter.silence()
            return
        }
        var last: Mark? = null
        while (marks.isNotEmpty() && marks.first().endFrame <= head) last = marks.removeFirst()
        last?.let { level.value = meter.update(it.pcm, it.offset, it.length) }
    }

    fun release() = synchronized(lock) {
        pending.clear()
        marks.clear()
        track.release()
        level.value = meter.reset()
        isPlaying.value = false
    }

    private companion object {
        const val BYTES_PER_FRAME = 2
        const val SLICE_MS = 20
        const val BUFFER_MS = 160
        const val TICK_MS = 15L
        const val STALL_MS = 400L
    }
}
