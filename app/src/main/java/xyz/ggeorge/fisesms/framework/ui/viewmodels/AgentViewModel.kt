package xyz.ggeorge.fisesms.framework.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import xyz.ggeorge.core.domain.Fise
import xyz.ggeorge.fisesms.data.FiseRepository
import xyz.ggeorge.fisesms.data.settings.AppSettings
import xyz.ggeorge.fisesms.framework.ui.navigation.screens.process.TransactionOutcome
import xyz.ggeorge.fisesms.framework.ui.navigation.screens.process.asText
import xyz.ggeorge.fisesms.framework.ui.state.BalanceUiState
import xyz.ggeorge.fisesms.framework.ui.state.CouponStatus
import xyz.ggeorge.fisesms.framework.ui.state.AgentProblem
import xyz.ggeorge.fisesms.framework.ui.state.AgentStatus
import xyz.ggeorge.fisesms.framework.ui.state.AgentUiState
import xyz.ggeorge.fisesms.agent.APP_NOTICE
import xyz.ggeorge.fisesms.agent.AgentRequest
import xyz.ggeorge.fisesms.agent.AgentSetting
import xyz.ggeorge.fisesms.agent.AgentState
import xyz.ggeorge.fisesms.agent.AgentTools
import xyz.ggeorge.agent.VoiceAgent
import xyz.ggeorge.agent.VoiceCloseReason
import xyz.ggeorge.agent.VoiceEvent
import xyz.ggeorge.agent.VoiceSession
import xyz.ggeorge.agent.VoiceSessionConfig
import xyz.ggeorge.agent.audio.VoiceAudio
import xyz.ggeorge.agent.audio.VoiceAudioException
import xyz.ggeorge.fisesms.agent.agentInstructions

/**
 * Conversación con el agente. No envía SMS ni conoce a los demás ViewModels: el agente pide cosas con
 * [requests], AgentOverlay las hace y le devuelve el resultado con [onCouponStatus] y [onBalance].
 */
class AgentViewModel(
    private val agent: VoiceAgent?,
    private val audio: VoiceAudio,
    private val repository: FiseRepository,
    private val settings: Flow<AppSettings>,
    private val saveSetting: suspend (AgentSetting, String) -> Unit,
    private val sims: () -> Map<Int, Int>?
) : ViewModel() {

    companion object {
        const val SESSION_LIMIT_MS = 180_000L
        const val CONNECT_TIMEOUT_MS = 15_000L
        private const val CAPTION_LINGER_MS = 4_000L
        private const val FAREWELL_START_MS = 600L
        private const val FAREWELL_LIMIT_MS = 8_000L
    }

    /** Sin proveedor no se ofrece el modo agente. */
    val isAvailable: Boolean = agent != null

    private val _uiState = MutableStateFlow(AgentUiState())
    val uiState: StateFlow<AgentUiState> = _uiState.asStateFlow()

    private val _requests = Channel<AgentRequest>(Channel.UNLIMITED)

    /** Cada petición se entrega una sola vez, aunque se recree la pantalla. */
    val requests: Flow<AgentRequest> = _requests.receiveAsFlow()

    private var tools = newTools(AgentState())
    private var session: VoiceSession? = null
    private var conversation: Job? = null

    /**
     * Lo pedido ya está en marcha. Hasta entonces el estado que llega es el de antes: contarlo sería
     * dar el resultado de otro vale.
     */
    private var hasStartedCoupon = false
    private var hasStartedBalance = false

    private var isCaptionComplete = true

    /** Avisos que llegaron sin conversación; se cuentan al reconectar. */
    private val unsaid = mutableListOf<String>()

    private fun newTools(initial: AgentState) = AgentTools(
        repository, settings, saveSetting, sims, request = ::onRequest, initial = initial
    )

    private fun onRequest(request: AgentRequest) {
        when (request) {
            is AgentRequest.SendCoupon -> hasStartedCoupon = false
            AgentRequest.CheckBalance -> hasStartedBalance = false
            is AgentRequest.FillForm, is AgentRequest.OpenScreen, AgentRequest.End -> {}
        }
        _requests.trySend(request)
    }

    /** Volumen de quien habla. Va aparte del estado: se lee en cada cuadro, sin recomponer nada. */
    fun level(): Float = when (_uiState.value.status) {
        AgentStatus.Speaking -> audio.voiceLevel.value
        else -> audio.micLevel.value
    }

    /** Empieza a conversar con lo que ya hubiera en la app: [initial]. */
    fun start(initial: AgentState = AgentState()) {
        if (_uiState.value.status.isActive) return
        unsaid.clear()
        // Una petición sin atender de la conversación anterior enviaría ahora un vale por sorpresa.
        while (_requests.tryReceive().isSuccess) Unit
        hasStartedCoupon = initial.isAwaitingReply
        hasStartedBalance = initial.isAwaitingBalance
        tools = newTools(initial)
        connect()
    }

    /** Sigue donde se quedó tras un corte. */
    fun reconnect() {
        if (_uiState.value.status is AgentStatus.Stopped) connect()
    }

    /** Sale del modo agente. Los números siguen en el formulario. */
    fun end() {
        conversation?.cancel()
        session = null
        _uiState.value = AgentUiState()
    }

    fun onFormChange(dni: String, code: String) {
        tools.onFormChange(dni, code)
        refresh()
    }

    /** Para no cortar una despedida a mitad de frase. */
    suspend fun awaitSilence() {
        withTimeoutOrNull(FAREWELL_LIMIT_MS) {
            // El audio puede venir justo detrás de la petición.
            delay(FAREWELL_START_MS)
            audio.isPlaying.first { !it }
        }
    }

    /** [request] ya se está haciendo: a partir de ahora cuenta lo que diga el estado. */
    fun onStarted(request: AgentRequest) {
        when (request) {
            is AgentRequest.SendCoupon -> hasStartedCoupon = true
            AgentRequest.CheckBalance -> hasStartedBalance = true
            is AgentRequest.FillForm, is AgentRequest.OpenScreen, AgentRequest.End -> {}
        }
    }

    /** [request] no se pudo ni empezar. */
    fun onBlocked(request: AgentRequest, reason: String) {
        when (request) {
            is AgentRequest.SendCoupon -> tools.onCouponResolved(keepNumbers = true)
            AgentRequest.CheckBalance -> tools.onBalanceResolved()
            is AgentRequest.FillForm, is AgentRequest.OpenScreen, AgentRequest.End -> return
        }
        refresh()
        tell(reason)
    }

    /** Cómo va el último vale; [outcome] es lo mismo que se le muestra al usuario. */
    fun onCouponStatus(status: CouponStatus, outcome: TransactionOutcome?) {
        if (!tools.state.value.isAwaitingReply || !hasStartedCoupon) return
        if (status.isInFlight || outcome == null) return
        val answer = status as? CouponStatus.Answered
        val reply = answer?.reply
        // Si no se sabe qué vale está mal, no hay números que corregir todavía.
        val isWrong = reply is Fise.Wrong && answer.doubt.isEmpty() && answer.rejected.isEmpty()
        tools.onCouponResolved(keepNumbers = status is CouponStatus.NotSent || isWrong)
        refresh()
        // Un SMS desconocido se ve en la pantalla, pero su texto no se le pasa a quien puede actuar.
        tell(
            if (reply is Fise.SyntaxError) "FISE respondió un mensaje que la app no reconoce. " +
                    "El usuario puede leerlo en la pantalla. No se sabe si ingresó dinero."
            else outcome.asText()
        )
    }

    fun onBalance(balance: BalanceUiState) {
        if (!tools.state.value.isAwaitingBalance || !hasStartedBalance || balance.isChecking) return
        val text = balance.error ?: balance.last?.let { "Saldo contable: ${it.label}." } ?: return
        tools.onBalanceResolved()
        refresh()
        tell(text)
    }

    private fun refresh() = _uiState.update {
        if (it.status == AgentStatus.Off) it else it.copy(agent = tools.state.value)
    }

    private fun tell(text: String) {
        when (_uiState.value.status) {
            AgentStatus.Listening, AgentStatus.Speaking -> session?.sendText("$APP_NOTICE $text")
            AgentStatus.Connecting, is AgentStatus.Stopped -> unsaid += text
            AgentStatus.Off -> {}
        }
    }

    private fun stop(problem: AgentProblem) {
        session = null
        _uiState.value = AgentUiState(AgentStatus.Stopped(problem), tools.state.value)
    }

    private fun connect() {
        val agent = agent ?: return
        val tools = tools
        _uiState.value = AgentUiState(AgentStatus.Connecting, tools.state.value)
        conversation = viewModelScope.launch {
            val session = agent.openSession(
                VoiceSessionConfig(agentInstructions(tools.state.value), tools.tools)
            )
            this@AgentViewModel.session = session
            val problem = try {
                converse(agent, session, tools)
            } finally {
                session.close()
            }
            stop(problem)
        }
    }

    /** Atiende la sesión hasta que algo la termina, y dice qué fue. */
    private suspend fun converse(
        agent: VoiceAgent,
        session: VoiceSession,
        tools: AgentTools
    ): AgentProblem = coroutineScope {
        val ended = CompletableDeferred<AgentProblem>()
        val toolJobs = mutableMapOf<String, Job>()

        launch {
            tools.state.collect { state -> _uiState.update { it.copy(agent = state) } }
        }
        launch {
            delay(SESSION_LIMIT_MS)
            ended.complete(AgentProblem.TIME_LIMIT)
        }
        val connecting = launch {
            delay(CONNECT_TIMEOUT_MS)
            ended.complete(AgentProblem.NO_NETWORK)
        }
        launch {
            session.events.collect { event ->
                when (event) {
                    VoiceEvent.Ready -> {
                        connecting.cancel()
                        _uiState.update { it.copy(status = AgentStatus.Listening) }
                        unsaid.forEach(::tell)
                        unsaid.clear()
                        launch { ended.complete(runAudio(agent, session)) }
                        launch { followPlayback() }
                    }

                    is VoiceEvent.Audio -> audio.play(event.pcm)
                    VoiceEvent.Interrupted -> {
                        audio.stopPlayback()
                        isCaptionComplete = true
                    }

                    is VoiceEvent.AgentText -> addCaption(event.text)
                    VoiceEvent.TurnComplete -> isCaptionComplete = true

                    is VoiceEvent.ToolCall -> toolJobs[event.id] = launch {
                        session.respondToTool(event, tools.execute(event.name, event.args))
                    }

                    is VoiceEvent.ToolCancelled -> event.ids.forEach { toolJobs.remove(it)?.cancel() }
                    is VoiceEvent.Closed -> ended.complete(event.reason.toProblem())

                    // Los números que dicta ya se ven en el formulario.
                    is VoiceEvent.UserText -> {}
                }
            }
            ended.complete(AgentProblem.UNAVAILABLE)
        }

        ended.await().also { coroutineContext.cancelChildren() }
    }

    private suspend fun runAudio(agent: VoiceAgent, session: VoiceSession): AgentProblem = try {
        audio.run(agent.audioFormat, session::sendAudio)
        AgentProblem.INTERRUPTED
    } catch (e: VoiceAudioException) {
        Timber.tag("AgentViewModel").w(e, "Falló el audio de la conversación")
        AgentProblem.MICROPHONE
    }

    private suspend fun followPlayback() {
        audio.isPlaying.collectLatest { isPlaying ->
            val status = if (isPlaying) AgentStatus.Speaking else AgentStatus.Listening
            _uiState.update { if (it.status.isActive) it.copy(status = status) else it }
            if (!isPlaying) {
                delay(CAPTION_LINGER_MS)
                _uiState.update { it.copy(caption = "") }
            }
        }
    }

    /** Llega a trozos; el primero después de un turno terminado empieza otro subtítulo. */
    private fun addCaption(text: String) {
        val previous = if (isCaptionComplete) "" else _uiState.value.caption
        isCaptionComplete = false
        _uiState.update { it.copy(caption = (previous + text).trimStart()) }
    }

    private fun VoiceCloseReason.toProblem() = when (this) {
        VoiceCloseReason.NO_NETWORK -> AgentProblem.NO_NETWORK
        VoiceCloseReason.SESSION_EXPIRED -> AgentProblem.TIME_LIMIT
        VoiceCloseReason.QUOTA_EXCEEDED -> AgentProblem.QUOTA
        VoiceCloseReason.INVALID_CREDENTIAL, VoiceCloseReason.OTHER -> AgentProblem.UNAVAILABLE
    }
}
