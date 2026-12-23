package xyz.ggeorge.fisesms.framework.ui.state

import xyz.ggeorge.fisesms.voice.AgentState

data class AgentUiState(
    val status: AgentStatus = AgentStatus.Off,
    val agent: AgentState = AgentState(),
    /** Subtítulo de lo último que dijo el agente. Solo en memoria: puede llevar datos personales. */
    val caption: String = ""
)

sealed interface AgentStatus {
    data object Off : AgentStatus
    data object Connecting : AgentStatus
    data object Listening : AgentStatus
    data object Speaking : AgentStatus

    /** La conversación se detuvo sin que el usuario la terminara; lo entendido se conserva. */
    data class Stopped(val problem: AgentProblem) : AgentStatus

    /** Hay una sesión abierta, o abriéndose. */
    val isActive: Boolean get() = this is Connecting || this is Listening || this is Speaking
}

enum class AgentProblem { NO_NETWORK, TIME_LIMIT, INTERRUPTED, MICROPHONE, QUOTA, UNAVAILABLE }
