package xyz.ggeorge.fisesms.framework.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import xyz.ggeorge.agent.VoiceAgent
import xyz.ggeorge.agent.VoiceConversation
import xyz.ggeorge.agent.VoicePhase
import xyz.ggeorge.agent.VoiceReport
import xyz.ggeorge.agent.VoiceScript
import xyz.ggeorge.agent.VoiceState
import xyz.ggeorge.agent.audio.VoiceAudio
import xyz.ggeorge.core.domain.Fise
import xyz.ggeorge.fisesms.agent.APP_NOTICE
import xyz.ggeorge.fisesms.agent.AgentRequest
import xyz.ggeorge.fisesms.agent.AgentSetting
import xyz.ggeorge.fisesms.agent.AgentState
import xyz.ggeorge.fisesms.agent.AgentTools
import xyz.ggeorge.fisesms.agent.agentInstructions
import xyz.ggeorge.fisesms.agent.agentOpening
import xyz.ggeorge.fisesms.data.FiseRepository
import xyz.ggeorge.fisesms.data.settings.AppSettings
import xyz.ggeorge.fisesms.framework.ui.navigation.screens.process.TransactionOutcome
import xyz.ggeorge.fisesms.framework.ui.navigation.screens.process.asText
import xyz.ggeorge.fisesms.framework.ui.state.AgentStatus
import xyz.ggeorge.fisesms.framework.ui.state.AgentUiState
import xyz.ggeorge.fisesms.framework.ui.state.BalanceUiState
import xyz.ggeorge.fisesms.framework.ui.state.CouponStatus

/**
 * Modo agente. Hablar es cosa de [VoiceConversation]; aquí se une con lo que pasa en la app. No envía
 * SMS ni conoce a los demás ViewModels: el agente pide cosas con [requests], AgentOverlay las hace y
 * le devuelve el resultado con [onCouponStatus] y [onBalance].
 */
class AgentViewModel(
    agent: Flow<VoiceAgent?>,
    private val audio: VoiceAudio,
    private val repository: FiseRepository,
    private val settings: Flow<AppSettings>,
    private val saveSetting: suspend (AgentSetting, String) -> Unit,
    private val sims: () -> Map<Int, Int>?,
    /** Se llama al empezar cada conversación; lo que devuelve guarda cómo fue. */
    private val openLog: () -> (VoiceReport) -> Unit = { {} }
) : ViewModel() {

    /** El del proveedor elegido en Ajustes. Null si no tiene clave: no se ofrece el modo agente. */
    private val agent: StateFlow<VoiceAgent?> = agent.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val isAvailable: StateFlow<Boolean> = this.agent.map { it != null }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val _uiState = MutableStateFlow(AgentUiState())
    val uiState: StateFlow<AgentUiState> = _uiState.asStateFlow()

    private val _requests = Channel<AgentRequest>(Channel.UNLIMITED)

    /** Cada petición se entrega una sola vez, aunque se recree la pantalla. */
    val requests: Flow<AgentRequest> = _requests.receiveAsFlow()

    private var tools = newTools(AgentState())
    private var conversation: VoiceConversation? = null
    private var job: Job? = null

    /**
     * Lo pedido ya está en marcha. Hasta entonces el estado que llega es el de antes: contarlo sería
     * dar el resultado de otro vale.
     */
    private var hasStartedCoupon = false
    private var hasStartedBalance = false

    private fun newTools(initial: AgentState) = AgentTools(
        repository, settings, saveSetting, sims, request = ::onRequest, initial = initial
    )

    private fun newConversation(agent: VoiceAgent, tools: AgentTools) = VoiceConversation(
        agent, audio, tools,
        script = object : VoiceScript {
            override fun instructions(recap: String) = agentInstructions(tools.state.value, recap)
            override fun opening(isResuming: Boolean) = "$APP_NOTICE ${agentOpening(isResuming)}"
        }
    )

    private fun onRequest(request: AgentRequest) {
        when (request) {
            is AgentRequest.SendCoupon -> hasStartedCoupon = false
            AgentRequest.CheckBalance -> hasStartedBalance = false
            is AgentRequest.FillForm, is AgentRequest.OpenScreen, is AgentRequest.SearchHistory,
            AgentRequest.End -> {}
        }
        _requests.trySend(request)
    }

    /** Volumen de quien habla. Va aparte del estado: se lee en cada cuadro, sin recomponer nada. */
    fun level(): Float = conversation?.level() ?: 0f

    /** Empieza a conversar con lo que ya hubiera en la app: [initial]. */
    fun start(initial: AgentState = AgentState()) {
        if (_uiState.value.status.isActive) return
        val agent = agent.value ?: return
        // Una petición sin atender de la conversación anterior enviaría ahora un vale por sorpresa.
        while (_requests.tryReceive().isSuccess) Unit
        hasStartedCoupon = initial.isAwaitingReply
        hasStartedBalance = initial.isAwaitingBalance
        tools = newTools(initial)
        conversation = newConversation(agent, tools)
        converse()
    }

    /** Sigue donde se quedó tras detenerse. */
    fun reconnect() {
        if (_uiState.value.status is AgentStatus.Stopped) converse()
    }

    private fun converse() {
        val tools = tools
        val conversation = conversation ?: return
        _uiState.value = AgentUiState(AgentStatus.Connecting, tools.state.value)
        val saveReport = openLog()
        job = viewModelScope.launch {
            val watching = launch {
                combine(conversation.state, tools.state) { voice, state ->
                    AgentUiState(voice.status, state, voice.caption)
                }.collect { _uiState.value = it }
            }
            val reason = try {
                conversation.run()
            } finally {
                saveReport(conversation.report)
            }
            watching.cancel()
            _uiState.value = AgentUiState(AgentStatus.Stopped(reason), tools.state.value)
        }
    }

    /** Sale del modo agente. Los números siguen en el formulario. */
    fun end() {
        job?.cancel()
        _uiState.value = AgentUiState()
    }

    fun onFormChange(dni: String, code: String) {
        tools.onFormChange(dni, code)
        refresh()
    }

    /** Para no cortar una despedida a mitad de frase. */
    suspend fun awaitSilence() {
        conversation?.awaitSilence()
    }

    /** [request] ya se está haciendo: a partir de ahora cuenta lo que diga el estado. */
    fun onStarted(request: AgentRequest) {
        when (request) {
            is AgentRequest.SendCoupon -> hasStartedCoupon = true
            AgentRequest.CheckBalance -> hasStartedBalance = true
            is AgentRequest.FillForm, is AgentRequest.OpenScreen, is AgentRequest.SearchHistory,
            AgentRequest.End -> {}
        }
    }

    /** [request] no se pudo ni empezar. */
    fun onBlocked(request: AgentRequest, reason: String) {
        val isTold = when (request) {
            is AgentRequest.SendCoupon -> tools.onCouponResolved(keepNumbers = true, reason)
            AgentRequest.CheckBalance -> tools.onBalanceResolved(reason)
            is AgentRequest.FillForm, is AgentRequest.OpenScreen, is AgentRequest.SearchHistory,
            AgentRequest.End -> return
        }
        refresh()
        if (!isTold) tell(reason)
    }

    /** Cómo va el último vale; [outcome] es lo mismo que se le muestra al usuario. */
    fun onCouponStatus(status: CouponStatus, outcome: TransactionOutcome?) {
        if (!tools.state.value.isAwaitingReply || !hasStartedCoupon) return
        if (status.isInFlight || outcome == null) return
        val answer = status as? CouponStatus.Answered
        val reply = answer?.reply
        // Si no se sabe qué vale está mal, no hay números que corregir todavía.
        val isWrong = reply is Fise.Wrong && answer.doubt.isEmpty() && answer.rejected.isEmpty()
        // Un SMS desconocido se ve en la pantalla, pero su texto no se le pasa a quien puede actuar.
        val text = if (reply is Fise.SyntaxError) "FISE respondió un mensaje que la app no reconoce. " +
                "El usuario puede leerlo en la pantalla. No se sabe si ingresó dinero."
        else outcome.asText()
        val isTold = tools.onCouponResolved(keepNumbers = status is CouponStatus.NotSent || isWrong, text)
        refresh()
        if (!isTold) tell(text)
    }

    fun onBalance(balance: BalanceUiState) {
        if (!tools.state.value.isAwaitingBalance || !hasStartedBalance || balance.isChecking) return
        val text = balance.error ?: balance.last?.let { "Saldo contable: ${it.label}." } ?: return
        val isTold = tools.onBalanceResolved(text)
        refresh()
        if (!isTold) tell(text)
    }

    private fun refresh() = _uiState.update {
        if (it.status == AgentStatus.Off) it else it.copy(agent = tools.state.value)
    }

    private fun tell(text: String) {
        if (_uiState.value.status != AgentStatus.Off) conversation?.tell("$APP_NOTICE $text")
    }

    private val VoiceState.status
        get() = when (phase) {
            VoicePhase.CONNECTING -> AgentStatus.Connecting
            VoicePhase.LISTENING -> AgentStatus.Listening
            VoicePhase.SPEAKING -> AgentStatus.Speaking
        }
}
