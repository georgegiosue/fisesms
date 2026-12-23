package xyz.ggeorge.fisesms.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import timber.log.Timber
import xyz.ggeorge.agent.VoiceCloseReason
import xyz.ggeorge.agent.VoiceReport
import xyz.ggeorge.agent.VoiceStopReason
import java.io.IOException

val Context.agentLogDataStore: DataStore<Preferences> by preferencesDataStore(name = "agent_log")

enum class NetworkKind { NONE, WIFI, MOBILE_2G, MOBILE_3G, MOBILE_4G, MOBILE_5G, MOBILE, OTHER }

/**
 * Una conversación con el agente, como la cuenta [VoiceReport]: solo números y valores de listas
 * cerradas. No añadas nada que se haya dicho o escrito, porque esto se guarda y se comparte.
 */
@Serializable
data class AgentLogEntry(
    val startedAt: Long,
    val network: NetworkKind,
    val durationMs: Long,
    val connectMs: Long? = null,
    val reactionsMs: List<Long> = emptyList(),
    val announcementsMs: List<Long> = emptyList(),
    val drops: List<Drop> = emptyList(),
    val playbackCuts: Int = 0,
    val isSlowUplink: Boolean = false,
    val lostAudioMs: Long = 0,
    val toolCalls: Int = 0,
    val toolFailures: List<ToolFailure> = emptyList(),
    val stop: VoiceStopReason? = null
) {
    @Serializable
    data class Drop(val reason: VoiceCloseReason, val code: Int? = null)

    @Serializable
    data class ToolFailure(val tool: String, val isTimeout: Boolean)
}

/** Las últimas conversaciones con el agente. No sale del teléfono si el usuario no lo comparte. */
class AgentLogRepository(
    private val store: DataStore<Preferences>,
    private val scope: CoroutineScope,
    private val network: () -> NetworkKind,
    private val now: () -> Long = System::currentTimeMillis
) {
    /** La más reciente primero. */
    val entries: Flow<List<AgentLogEntry>> = store.data.map { it.entries() }
        .distinctUntilChanged().flowOn(Dispatchers.IO)

    /**
     * Se llama al empezar una conversación, porque al terminar la red puede ser otra. Devuelve cómo
     * guardar el informe, que no espera: quien lo entrega puede estar cerrándose.
     */
    fun open(): (VoiceReport) -> Unit {
        val startedAt = now()
        val network = network()
        return { report -> scope.launch { add(report.toEntry(startedAt, network)) } }
    }

    suspend fun clear() = write { emptyList() }

    private suspend fun add(entry: AgentLogEntry) = write { (listOf(entry) + it).take(MAX_ENTRIES) }

    private suspend fun write(change: (List<AgentLogEntry>) -> List<AgentLogEntry>) {
        try {
            store.edit { it[ENTRIES] = json.encodeToString(change(it.entries())) }
        } catch (e: IOException) {
            // Quedarse sin registro no debe molestar a nadie.
            Timber.tag("AgentLog").w("No se pudo guardar: %s", e.javaClass.simpleName)
        }
    }

    /** Lo que guardó una versión que ya no se entiende se descarta. */
    private fun Preferences.entries(): List<AgentLogEntry> = try {
        this[ENTRIES]?.let { json.decodeFromString<List<AgentLogEntry>>(it) }.orEmpty()
    } catch (_: SerializationException) {
        emptyList()
    } catch (_: IllegalArgumentException) {
        emptyList()
    }

    private fun VoiceReport.toEntry(startedAt: Long, network: NetworkKind) = AgentLogEntry(
        startedAt, network, durationMs, connectMs, reactionsMs, announcementsMs,
        drops.map { AgentLogEntry.Drop(it.reason, it.code) },
        playbackCuts, uplink.isSlow, uplink.lostMs, toolCalls,
        toolFailures.map { AgentLogEntry.ToolFailure(it.tool, it.isTimeout) }, stop
    )

    private companion object {
        val ENTRIES = stringPreferencesKey("entries")
        val json = Json { ignoreUnknownKeys = true }
        const val MAX_ENTRIES = 30
    }
}
