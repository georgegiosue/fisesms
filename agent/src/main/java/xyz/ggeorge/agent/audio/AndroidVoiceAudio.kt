package xyz.ggeorge.agent.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AudioEffect
import android.media.audiofx.NoiseSuppressor
import android.os.Process
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import xyz.ggeorge.agent.VoiceAudioFormat
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

class AndroidVoiceAudio(private val context: Context) : VoiceAudio {

    private val _micLevel = MutableStateFlow(0f)
    override val micLevel: StateFlow<Float> = _micLevel.asStateFlow()

    private val _voiceLevel = MutableStateFlow(0f)
    override val voiceLevel: StateFlow<Float> = _voiceLevel.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    override val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val cuts = AtomicInteger()
    override val playbackCuts: Int get() = cuts.get()

    @Volatile
    private var speaker: VoiceSpeaker? = null

    /** Una sesión nueva espera a que la anterior devuelva el micrófono y la ruta. */
    private val mutex = Mutex()

    override suspend fun run(format: VoiceAudioFormat, onCapture: (ByteArray) -> Unit) =
        mutex.withLock {
            withContext(Dispatchers.Default) { converse(format, onCapture) }
        }

    private suspend fun converse(format: VoiceAudioFormat, onCapture: (ByteArray) -> Unit) {
        val focusLost = CompletableDeferred<Unit>()
        val route = AudioRoute(context) { focusLost.complete(Unit) }
        var record: AudioRecord? = null
        var effects = emptyList<AudioEffect>()
        try {
            if (!route.acquire()) return
            val mic = openMicrophone(format.inputSampleRate).also { record = it }
            effects = enableEffects(mic.audioSessionId)
            // Con la misma sesión de audio, la cancelación de eco sabe qué suena por el altavoz.
            val output = VoiceSpeaker(
                format.outputSampleRate, mic.audioSessionId, _voiceLevel, _isPlaying,
                onCut = { cuts.incrementAndGet() }
            ).also { speaker = it }

            coroutineScope {
                launch { output.run() }
                launch { capture(mic, format.inputSampleRate, onCapture) }
                focusLost.await()
                coroutineContext.cancelChildren()
            }
        } catch (e: IllegalStateException) {
            // CancellationException también lo es, y debe seguir su camino.
            if (e is CancellationException) throw e
            throw VoiceAudioException("No se pudo usar el audio", e)
        } catch (e: IllegalArgumentException) {
            throw VoiceAudioException("El teléfono no admite este formato de audio", e)
        } finally {
            val output = speaker
            speaker = null
            output?.release()
            effects.forEach { it.release() }
            record?.release()
            route.release()
            _micLevel.value = 0f
        }
    }

    override fun play(pcm: ByteArray) {
        speaker?.enqueue(pcm)
    }

    override fun stopPlayback() {
        speaker?.clear()
    }

    // El permiso se pide al tocar el botón de voz; si se retiró después, falla aquí.
    @SuppressLint("MissingPermission")
    private fun openMicrophone(sampleRate: Int): AudioRecord {
        val minimum = AudioRecord.getMinBufferSize(
            sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        if (minimum <= 0) throw VoiceAudioException("El micrófono no admite $sampleRate Hz")
        val record = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minimum, blockSize(sampleRate) * 4)
            )
        } catch (e: SecurityException) {
            throw VoiceAudioException("Falta el permiso del micrófono", e)
        }
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            throw VoiceAudioException("No se pudo abrir el micrófono")
        }
        return record
    }

    private fun enableEffects(sessionId: Int): List<AudioEffect> = listOfNotNull(
        if (AcousticEchoCanceler.isAvailable()) AcousticEchoCanceler.create(sessionId) else null,
        if (NoiseSuppressor.isAvailable()) NoiseSuppressor.create(sessionId) else null
    ).onEach { it.enabled = true }

    /** Leer bloquea, así que tiene su propio hilo, con prioridad para no perder audio. */
    private suspend fun capture(record: AudioRecord, sampleRate: Int, onCapture: (ByteArray) -> Unit) {
        Executors.newSingleThreadExecutor().asCoroutineDispatcher().use { thread ->
            withContext(thread) {
                Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
                record.startRecording()
                if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                    throw VoiceAudioException("Otra app está usando el micrófono")
                }
                try {
                    readBlocks(record, blockSize(sampleRate), onCapture)
                } finally {
                    record.stop()
                }
            }
        }
    }

    private fun CoroutineScope.readBlocks(record: AudioRecord, size: Int, onCapture: (ByteArray) -> Unit) {
        val meter = SpeechMeter()
        while (isActive) {
            val block = ByteArray(size)
            val read = record.read(block, 0, size)
            if (read < 0) throw VoiceAudioException("El micrófono dejó de responder ($read)")
            if (read == 0) continue
            _micLevel.value = meter.update(block, length = read)
            onCapture(if (read == size) block else block.copyOf(read))
        }
    }

    private fun blockSize(sampleRate: Int) = sampleRate / 1000 * BLOCK_MS * 2

    private companion object {
        const val BLOCK_MS = 30
    }
}
