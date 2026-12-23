package xyz.ggeorge.fisesms.framework.ui.navigation.screens.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import xyz.ggeorge.agent.VoiceCloseReason
import xyz.ggeorge.agent.VoiceStopReason
import xyz.ggeorge.fisesms.BuildConfig
import xyz.ggeorge.fisesms.data.settings.AgentLogEntry
import xyz.ggeorge.fisesms.data.settings.NetworkKind
import xyz.ggeorge.fisesms.framework.ui.lib.friendlyDate
import java.util.Locale

@Composable
internal fun AgentLogDialog(entries: List<AgentLogEntry>, onClear: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Registro del agente") },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                item {
                    Text(
                        "Tiempos y fallos de las últimas conversaciones. No guarda lo que se dijo, " +
                                "ni DNI, ni vales.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                items(entries) {
                    Text(
                        text = it.asText(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { share(context, entries) }) { Text("Compartir") }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    onClear()
                    onDismiss()
                }
            ) { Text("Borrar") }
            TextButton(onClick = onDismiss) { Text("Cerrar") }
        }
    )
}

private fun share(context: Context, entries: List<AgentLogEntry>) {
    val phone = "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}"
    val text = "Agente de Fise SMS ${BuildConfig.VERSION_NAME}\n$phone\n\n" +
            entries.joinToString("\n\n") { it.asText() }
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    try {
        context.startActivity(Intent.createChooser(send, "Compartir registro"))
    } catch (_: ActivityNotFoundException) {
        // Ninguna app puede recibirlo.
    }
}

internal fun AgentLogEntry.asText(now: Long = System.currentTimeMillis()): String = listOfNotNull(
    "${friendlyDate(startedAt, now)} · ${network.label} · ${durationMs / 60_000}:" +
            "${durationMs / 1_000 % 60}".padStart(2, '0') + " min",
    connectMs?.let { "Conectó en ${seconds(it)}." } ?: "No llegó a conectar.",
    delays("Contestó en", reactionsMs),
    delays("Contó cada resultado en", announcementsMs),
    if (drops.isEmpty()) null
    else "Cortes: " + drops.joinToString { it.reason.label + it.code?.let { code -> " ($code)" }.orEmpty() } + ".",
    if (playbackCuts == 0) null else "Voz del agente entrecortada: ${times(playbackCuts)}.",
    if (!isSlowUplink) null
    else "Subida lenta" + (if (lostAudioMs > 0) "; se perdieron ${seconds(lostAudioMs)} de tu voz." else "."),
    if (toolFailures.isEmpty()) null
    else "Acciones fallidas, ${toolFailures.size} de $toolCalls: " + toolFailures.joinToString {
        it.tool + if (it.isTimeout) " (tardó demasiado)" else " (error)"
    } + ".",
    stop?.let { "Se detuvo: ${it.label}." }
).joinToString("\n")

/** Lo habitual y lo peor: una media escondería justo la vez que tardó. */
private fun delays(label: String, all: List<Long>): String? {
    if (all.isEmpty()) return null
    val usual = "$label ${seconds(all.sorted()[all.size / 2])}"
    return if (all.max() == all.sorted()[all.size / 2]) "$usual." else "$usual; lo más lento, ${seconds(all.max())}."
}

private fun times(count: Int) = if (count == 1) "1 vez" else "$count veces"

private fun seconds(ms: Long) = String.format(Locale("es", "PE"), "%.1f s", ms / 1_000.0)

private val NetworkKind.label
    get() = when (this) {
        NetworkKind.NONE -> "Sin red"
        NetworkKind.WIFI -> "Wi-Fi"
        NetworkKind.MOBILE_2G -> "2G"
        NetworkKind.MOBILE_3G -> "3G"
        NetworkKind.MOBILE_4G -> "4G"
        NetworkKind.MOBILE_5G -> "5G"
        NetworkKind.MOBILE -> "Datos móviles"
        NetworkKind.OTHER -> "Otra red"
    }

private val VoiceCloseReason.label
    get() = when (this) {
        VoiceCloseReason.NO_NETWORK -> "sin conexión"
        VoiceCloseReason.INVALID_CREDENTIAL -> "clave rechazada"
        VoiceCloseReason.QUOTA_EXCEEDED -> "cuota agotada"
        VoiceCloseReason.SESSION_EXPIRED -> "sesión caducada"
        VoiceCloseReason.OTHER -> "error del servicio"
    }

private val VoiceStopReason.label
    get() = when (this) {
        VoiceStopReason.NO_NETWORK -> "sin conexión"
        VoiceStopReason.TIME_LIMIT -> "llegó al tiempo máximo"
        VoiceStopReason.INTERRUPTED -> "otra app usó el audio"
        VoiceStopReason.MICROPHONE -> "falló el micrófono o el altavoz"
        VoiceStopReason.BAD_CREDENTIAL -> "clave rechazada"
        VoiceStopReason.QUOTA -> "cuota agotada"
        VoiceStopReason.UNAVAILABLE -> "servicio no disponible"
    }
