package xyz.ggeorge.agent

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import xyz.ggeorge.agent.audio.VoiceAudio
import xyz.ggeorge.agent.audio.VoiceAudioException

/** Qué se le dice al modelo. Lo escribe la app; aquí no se sabe de qué trata la conversación. */
interface VoiceScript {

    /**
     * Se pide en cada conexión. [recap] son las últimas frases si se retoma una conversación cortada,
     * y está vacío si empieza de cero.
     */
    fun instructions(recap: String): String

    /** Lo primero que recibe el modelo al conectar, para que hable él; null para que espere. */
    fun opening(isResuming: Boolean): String? = null
}

data class VoiceLimits(
    val sessionMs: Long = 180_000,
    val connectMs: Long = 15_000,
    /** Una herramienta bloquea al modelo: si no responde a tiempo, se le dice que falló. */
    val toolMs: Long = 10_000,
    /** Esperas antes de cada reconexión automática; al agotarse, la conversación se detiene. */
    val retryDelaysMs: List<Long> = listOf(1_000, 3_000)
)

enum class VoicePhase { CONNECTING, LISTENING, SPEAKING }

/** [caption] es lo último que dijo el agente. Solo en memoria: puede llevar datos personales. */
data class VoiceState(val phase: VoicePhase = VoicePhase.CONNECTING, val caption: String = "")

/** Por qué se detuvo la conversación sin que nadie la terminara. */
enum class VoiceStopReason {
    NO_NETWORK, TIME_LIMIT,

    /** Otra app se quedó con el audio, por ejemplo una llamada. */
    INTERRUPTED,
    MICROPHONE, BAD_CREDENTIAL, QUOTA, UNAVAILABLE
}

/**
 * Una conversación completa: une el proveedor, el audio y las herramientas, y se recupera sola de los
 * cortes breves. No conoce la pantalla ni para qué sirven las herramientas.
 *
 * Se puede llamar a [run] otra vez tras detenerse: recuerda lo último que se habló y los avisos que
 * no se pudieron contar. No es seguro entre hilos: hay que usarla siempre desde el mismo.
 */
class VoiceConversation(
    private val agent: VoiceAgent,
    private val audio: VoiceAudio,
    private val toolbox: VoiceToolbox,
    private val script: VoiceScript,
    private val limits: VoiceLimits = VoiceLimits(),
    private val now: () -> Long = { System.nanoTime() / 1_000_000 }
) {
    private val _state = MutableStateFlow(VoiceState())
    val state: StateFlow<VoiceState> = _state.asStateFlow()

    /** Solo existe mientras el modelo escucha. Lo lee también el hilo del micrófono. */
    @Volatile
    private var session: VoiceSession? = null

    private val recap = Recap()
    private val untold = mutableListOf<String>()
    private var isCaptionComplete = true

    /** Avisos que el modelo aún no empezó a contar: si se corta antes, se repiten al volver. */
    private val unanswered = mutableListOf<String>()

    /** El modelo sigue mandando lo que está diciendo. */
    private var isGenerating = false

    /** Lo que llega es el resto de algo que ya se cortó por un aviso. */
    private val isDiscarding = MutableStateFlow(false)

    private var recorder = newRecorder()

    /** Cómo fue la última llamada a [run]. Está completo cuando termina, también si se cancela. */
    lateinit var report: VoiceReport
        private set

    private fun newRecorder() = VoiceRecorder(toolbox.tools.mapTo(mutableSetOf()) { it.name }, now)

    /** Volumen de quien habla, de 0 a 1. Va aparte del estado: se lee en cada cuadro. */
    fun level(): Float =
        if (_state.value.phase == VoicePhase.SPEAKING) audio.voiceLevel.value else audio.micLevel.value

    /** Conversa hasta que algo la detiene, y dice qué fue. Cancelarla la termina. */
    suspend fun run(): VoiceStopReason {
        recorder = newRecorder()
        val cutsBefore = audio.playbackCuts
        var reason: VoiceStopReason? = null
        try {
            return converse().also { reason = it }
        } finally {
            report = recorder.report(audio.playbackCuts - cutsBefore, reason)
        }
    }

    private suspend fun converse(): VoiceStopReason = coroutineScope {
        _state.value = VoiceState()
        val stopped = CompletableDeferred<VoiceStopReason>()
        launch {
            delay(limits.sessionMs)
            stopped.complete(VoiceStopReason.TIME_LIMIT)
        }
        launch { stopped.complete(stayConnected(this@coroutineScope, stopped)) }
        stopped.await().also { coroutineContext.cancelChildren() }
    }

    /**
     * Le cuenta algo al modelo, que se calla para atenderlo: si terminara antes su frase, el usuario
     * lo vería en la pantalla mucho antes de oírlo. Sin conexión, se guarda para cuando vuelva.
     */
    fun tell(text: String) {
        val current = session ?: run {
            untold += text
            return
        }
        hush()
        recorder.onTold()
        unanswered += text
        current.sendText(text, isUrgent = true)
    }

    private fun hush() {
        if (!isGenerating && !audio.isPlaying.value) return
        isDiscarding.value = isGenerating
        audio.stopPlayback()
        isCaptionComplete = true
    }

    /** Para no cortar una despedida a mitad de frase. */
    suspend fun awaitSilence() {
        withTimeoutOrNull(FAREWELL_LIMIT_MS) {
            // El audio puede venir justo detrás de la petición de terminar.
            delay(FAREWELL_START_MS)
            audio.isPlaying.first { !it }
        }
    }

    /**
     * El audio se abre con la primera conexión y sigue abierto en las siguientes. Solo se reintenta
     * si ya se había llegado a hablar: si falla la primera, es mejor decirlo cuanto antes.
     */
    private suspend fun stayConnected(
        scope: CoroutineScope,
        stopped: CompletableDeferred<VoiceStopReason>
    ): VoiceStopReason {
        var hasTalked = false
        val retries = limits.retryDelaysMs.iterator()
        while (true) {
            val closed = connect(onReady = {
                if (!hasTalked) {
                    hasTalked = true
                    scope.launch { stopped.complete(runAudio()) }
                    scope.launch { followPlayback() }
                }
            })
            recorder.onClosed(closed)
            val reason = closed.reason
            if (!hasTalked || !reason.isTemporary || !retries.hasNext()) return reason.toStopReason()
            delay(retries.next())
        }
    }

    /** Atiende una conexión hasta que se cierra. */
    private suspend fun connect(onReady: () -> Unit): VoiceEvent.Closed = coroutineScope {
        val past = recap.text()
        val current = agent.openSession(VoiceSessionConfig(script.instructions(past), toolbox.tools))
        val calls = ToolCalls(this, toolbox, current, limits.toolMs, recorder)
        val closed = CompletableDeferred<VoiceEvent.Closed>()
        val connecting = launch {
            delay(limits.connectMs)
            closed.complete(VoiceEvent.Closed(VoiceCloseReason.NO_NETWORK))
        }
        launch {
            // Por si el proveedor no avisa de que cortó: lo nuevo no se puede perder.
            isDiscarding.collectLatest {
                if (it) {
                    delay(DISCARD_LIMIT_MS)
                    isDiscarding.value = false
                }
            }
        }
        launch {
            current.events.collect { event ->
                when (event) {
                    VoiceEvent.Ready -> {
                        connecting.cancel()
                        recorder.onReady()
                        session = current
                        updatePhase()
                        greet(current, isResuming = past.isNotEmpty())
                        onReady()
                    }

                    is VoiceEvent.Closed -> closed.complete(event)
                    is VoiceEvent.ToolCall -> calls.start(event)
                    is VoiceEvent.ToolCancelled -> calls.cancel(event.ids)
                    else -> onSpeech(event)
                }
            }
            closed.complete(VoiceEvent.Closed(VoiceCloseReason.OTHER))
        }
        try {
            closed.await()
        } finally {
            session = null
            recorder.onUplink(current.uplink)
            isCaptionComplete = true
            endTurn()
            untold.addAll(0, unanswered)
            unanswered.clear()
            updatePhase()
            coroutineContext.cancelChildren()
            current.close()
        }
    }

    /** En un solo mensaje: con varios, cada uno interrumpiría la respuesta al anterior. */
    private fun greet(session: VoiceSession, isResuming: Boolean) {
        val lines = listOfNotNull(script.opening(isResuming)) + untold
        untold.clear()
        if (lines.isNotEmpty()) session.sendText(lines.joinToString("\n"))
    }

    private fun onSpeech(event: VoiceEvent) {
        when (event) {
            is VoiceEvent.Audio -> if (isHeard()) {
                recorder.onAgentVoice()
                audio.play(event.pcm)
            }
            is VoiceEvent.UserText -> recap.add(Recap.Speaker.USER, event.text)
            is VoiceEvent.AgentText -> if (isHeard()) {
                recap.add(Recap.Speaker.AGENT, event.text)
                addCaption(event.text)
            }

            VoiceEvent.Interrupted -> {
                endTurn()
                audio.stopPlayback()
                isCaptionComplete = true
            }

            VoiceEvent.GenerationComplete -> endTurn()
            VoiceEvent.TurnComplete -> {
                endTurn()
                isCaptionComplete = true
            }

            else -> {}
        }
    }

    /** Llegó algo que decir. False si es el resto de lo que se cortó. */
    private fun isHeard(): Boolean {
        isGenerating = true
        if (isDiscarding.value) return false
        unanswered.clear()
        return true
    }

    private fun endTurn() {
        isGenerating = false
        isDiscarding.value = false
    }

    private suspend fun runAudio(): VoiceStopReason = try {
        audio.run(agent.audioFormat) {
            // Mientras suena el agente, el micrófono puede estar oyéndolo a él.
            if (!audio.isPlaying.value) recorder.onMicrophone(audio.micLevel.value)
            session?.sendAudio(it)
        }
        VoiceStopReason.INTERRUPTED
    } catch (e: VoiceAudioException) {
        Timber.tag("VoiceConversation").w(e, "Falló el audio de la conversación")
        VoiceStopReason.MICROPHONE
    }

    private suspend fun followPlayback() {
        audio.isPlaying.collectLatest { isPlaying ->
            updatePhase()
            if (!isPlaying) {
                delay(CAPTION_LINGER_MS)
                _state.update { it.copy(caption = "") }
            }
        }
    }

    private fun updatePhase() = _state.update {
        it.copy(
            phase = when {
                session == null -> VoicePhase.CONNECTING
                audio.isPlaying.value -> VoicePhase.SPEAKING
                else -> VoicePhase.LISTENING
            }
        )
    }

    /** Llega a trozos; el primero después de un turno terminado empieza otro subtítulo. */
    private fun addCaption(text: String) {
        val previous = if (isCaptionComplete) "" else _state.value.caption
        isCaptionComplete = false
        _state.update { it.copy(caption = (previous + text).trimStart()) }
    }

    /** Volver a conectar puede arreglarlo. Una clave mala o una cuota agotada, no. */
    private val VoiceCloseReason.isTemporary
        get() = this != VoiceCloseReason.INVALID_CREDENTIAL && this != VoiceCloseReason.QUOTA_EXCEEDED

    private fun VoiceCloseReason.toStopReason() = when (this) {
        VoiceCloseReason.NO_NETWORK -> VoiceStopReason.NO_NETWORK
        VoiceCloseReason.SESSION_EXPIRED -> VoiceStopReason.TIME_LIMIT
        VoiceCloseReason.QUOTA_EXCEEDED -> VoiceStopReason.QUOTA
        VoiceCloseReason.INVALID_CREDENTIAL -> VoiceStopReason.BAD_CREDENTIAL
        VoiceCloseReason.OTHER -> VoiceStopReason.UNAVAILABLE
    }

    private companion object {
        const val DISCARD_LIMIT_MS = 2_000L
        const val CAPTION_LINGER_MS = 4_000L
        const val FAREWELL_START_MS = 600L
        const val FAREWELL_LIMIT_MS = 8_000L
    }
}
