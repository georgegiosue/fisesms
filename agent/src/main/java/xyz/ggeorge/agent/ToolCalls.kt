package xyz.ggeorge.agent

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber

/**
 * Las llamadas a herramientas de una sesión. El modelo se queda mudo hasta recibir la respuesta, así
 * que siempre la hay, salvo que él mismo cancele: también si la herramienta falla o se queda colgada.
 */
internal class ToolCalls(
    private val scope: CoroutineScope,
    private val toolbox: VoiceToolbox,
    private val session: VoiceSession,
    private val timeoutMs: Long
) {
    private val jobs = mutableMapOf<String, Job>()

    fun start(call: VoiceEvent.ToolCall) {
        // La misma llamada repetida no se ejecuta dos veces: podría enviar algo de nuevo.
        if (call.id in jobs) return
        jobs[call.id] = scope.launch { session.respondToTool(call, execute(call)) }
    }

    fun cancel(ids: List<String>) = ids.forEach { jobs[it]?.cancel() }

    private suspend fun execute(call: VoiceEvent.ToolCall): VoiceToolResult = try {
        withTimeoutOrNull(timeoutMs) { toolbox.execute(call.name, call.args) }
            ?: failure("La herramienta tardó demasiado y no se sabe si terminó. Comprueba antes de repetir.")
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // Sin el mensaje ni los argumentos: pueden llevar datos personales.
        Timber.tag("ToolCalls").e("Falló la herramienta %s: %s", call.name, e.javaClass.simpleName)
        failure("La herramienta falló. Dile al usuario que no se pudo hacer.")
    }

    private fun failure(message: String) = VoiceToolResult(false, mapOf("error" to message))
}
