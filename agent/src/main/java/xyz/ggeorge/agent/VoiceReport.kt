package xyz.ggeorge.agent

/**
 * Cómo fue una conversación, para saber por qué falló o tardó. Se puede guardar y compartir: solo lleva
 * números, valores de listas cerradas y nombres de herramientas de la app. No añadas textos libres ni
 * mensajes de error: podrían repetir algo que dijo el usuario, o la clave.
 */
data class VoiceReport(
    val durationMs: Long,
    /** Hasta poder hablar. Null si no llegó a conectar. */
    val connectMs: Long?,
    /** Desde que el usuario calla hasta que el agente empieza a contestar o a hacer algo. */
    val reactionsMs: List<Long>,
    /** Desde que la app le da un resultado o un aviso hasta que empieza a contarlo. */
    val announcementsMs: List<Long>,
    val drops: List<VoiceDrop>,
    /** Veces que la voz del agente se quedó a mitad de frase esperando a la red. */
    val playbackCuts: Int,
    val uplink: VoiceUplink,
    val toolCalls: Int,
    val toolFailures: List<VoiceToolFailure>,
    /** Null si la terminó el usuario o la app. */
    val stop: VoiceStopReason?
)

/** Una conexión que se cerró sola. [code] es el del servidor, si dio alguno. */
data class VoiceDrop(val reason: VoiceCloseReason, val code: Int?)

data class VoiceToolFailure(val tool: String, val isTimeout: Boolean)

/** Cómo subió la voz del usuario. [lostMs] es lo que se descartó por ir la red demasiado lenta. */
data class VoiceUplink(val isSlow: Boolean = false, val lostMs: Long = 0)

/** Va apuntando lo de [VoiceReport]. [now] en milisegundos; solo importan las diferencias. */
internal class VoiceRecorder(private val tools: Set<String>, private val now: () -> Long) {
    private val startedAt = now()
    private var connectMs: Long? = null
    private val reactions = mutableListOf<Long>()
    private val announcements = mutableListOf<Long>()
    private val drops = mutableListOf<VoiceDrop>()
    private val failures = mutableListOf<VoiceToolFailure>()
    private var calls = 0
    private var uplink = VoiceUplink()

    /** Cuándo se oyó al usuario por última vez, sin contestar aún. Lo escribe el hilo del micrófono. */
    @Volatile
    private var heardAt = NEVER

    /** Cuándo se le dio algo que contar, sin contarlo aún. */
    private var toldAt = NEVER

    fun onReady() {
        if (connectMs == null) connectMs = now() - startedAt
        heardAt = NEVER
        toldAt = NEVER
    }

    fun onMicrophone(level: Float) {
        if (level > VOICE_LEVEL) heardAt = now()
    }

    /** Lo que venga ahora contesta a la app, salvo que el usuario vuelva a hablar. */
    fun onTold() {
        toldAt = now()
        heardAt = NEVER
    }

    fun onAgentVoice() {
        val told = toldAt
        toldAt = NEVER
        if (told != NEVER && heardAt == NEVER) announcements += now() - told
        onReaction()
    }

    private fun onReaction() {
        val heard = heardAt
        if (heard == NEVER) return
        heardAt = NEVER
        val elapsed = now() - heard
        // Más rápido no es posible: es el resto de una frase, con un ruido en medio.
        if (elapsed >= MIN_REACTION_MS) reactions += elapsed
    }

    fun onToolCall() {
        calls++
        toldAt = NEVER
        onReaction()
    }

    /** El nombre lo escribe el modelo: solo se guarda si es de verdad una herramienta. */
    fun onToolFailure(name: String, isTimeout: Boolean) {
        failures += VoiceToolFailure(name.takeIf { it in tools } ?: "desconocida", isTimeout)
    }

    fun onClosed(event: VoiceEvent.Closed) {
        drops += VoiceDrop(event.reason, event.code)
    }

    fun onUplink(session: VoiceUplink) {
        uplink = VoiceUplink(uplink.isSlow || session.isSlow, uplink.lostMs + session.lostMs)
    }

    fun report(playbackCuts: Int, stop: VoiceStopReason?) = VoiceReport(
        now() - startedAt, connectMs, reactions.toList(), announcements.toList(), drops.toList(), playbackCuts, uplink,
        calls, failures.toList(), stop
    )

    private companion object {
        const val NEVER = Long.MIN_VALUE
        const val VOICE_LEVEL = 0.25f
        const val MIN_REACTION_MS = 300L
    }
}
