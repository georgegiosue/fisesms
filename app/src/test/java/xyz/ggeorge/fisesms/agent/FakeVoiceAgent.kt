package xyz.ggeorge.fisesms.agent

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import xyz.ggeorge.agent.audio.VoiceAudio
import xyz.ggeorge.agent.VoiceAgent
import xyz.ggeorge.agent.VoiceAudioFormat
import xyz.ggeorge.agent.VoiceEvent
import xyz.ggeorge.agent.VoiceProvider
import xyz.ggeorge.agent.VoiceSession
import xyz.ggeorge.agent.VoiceSessionConfig
import xyz.ggeorge.agent.VoiceToolResult

class FakeVoiceAgent : VoiceAgent {
    override val provider = VoiceProvider("prueba", "Prueba", "")
    override val audioFormat = VoiceAudioFormat(inputSampleRate = 8_000, outputSampleRate = 22_050)
    val sessions = mutableListOf<FakeVoiceSession>()
    val session get() = sessions.last()

    override fun openSession(config: VoiceSessionConfig) = FakeVoiceSession(config).also { sessions += it }
}

class FakeVoiceSession(val config: VoiceSessionConfig) : VoiceSession {
    private val channel = Channel<VoiceEvent>(Channel.UNLIMITED)
    override val events: Flow<VoiceEvent> = channel.receiveAsFlow()
    val audio = mutableListOf<ByteArray>()
    val texts = mutableListOf<String>()

    /** Sin el saludo, que se envía siempre al conectar. */
    val notices get() = texts.drop(1)
    val responses = mutableMapOf<String, VoiceToolResult>()
    var isClosed = false

    fun emit(vararg events: VoiceEvent) = events.forEach { channel.trySend(it) }
    override fun sendAudio(pcm: ByteArray) { audio += pcm }
    override fun sendText(text: String, isUrgent: Boolean) { texts += text }
    override fun respondToTool(call: VoiceEvent.ToolCall, result: VoiceToolResult) { responses[call.id] = result }
    override fun close() { isClosed = true }
}

class FakeVoiceAudio : VoiceAudio {
    override val micLevel = MutableStateFlow(0.2f)
    override val voiceLevel = MutableStateFlow(0.8f)
    override val isPlaying = MutableStateFlow(false)
    var format: VoiceAudioFormat? = null
    var isRunning = false
    var failure: Exception? = null
    var capture: (ByteArray) -> Unit = {}
    private var focusLost = CompletableDeferred<Unit>()

    override suspend fun run(format: VoiceAudioFormat, onCapture: (ByteArray) -> Unit) {
        failure?.let { throw it }
        this.format = format
        capture = onCapture
        isRunning = true
        focusLost = CompletableDeferred()
        try {
            focusLost.await()
        } finally {
            isRunning = false
        }
    }

    fun loseFocus() = focusLost.complete(Unit)
    override fun play(pcm: ByteArray) { isPlaying.value = true }
    override fun stopPlayback() { isPlaying.value = false }
}
