package xyz.ggeorge.fisesms

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import xyz.ggeorge.agent.VoiceCloseReason
import xyz.ggeorge.agent.VoiceDrop
import xyz.ggeorge.agent.VoiceReport
import xyz.ggeorge.agent.VoiceStopReason
import xyz.ggeorge.agent.VoiceToolFailure
import xyz.ggeorge.agent.VoiceUplink
import xyz.ggeorge.fisesms.data.settings.AgentLogRepository
import xyz.ggeorge.fisesms.data.settings.NetworkKind
import xyz.ggeorge.fisesms.framework.ui.navigation.screens.settings.asText

class AgentLogRepositoryTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val store by lazy {
        PreferenceDataStoreFactory.create { File(folder.root, "registro.preferences_pb") }
    }
    private val saving = Job()
    private var network = NetworkKind.MOBILE_3G
    private val smooth = VoiceReport(
        12_000, 900, listOf(1_200), emptyList(), emptyList(), 0, VoiceUplink(), 3, emptyList(), stop = null
    )
    private val rough = VoiceReport(
        95_000, 2_100, listOf(6_200, 1_800, 1_500), listOf(900),
        listOf(VoiceDrop(VoiceCloseReason.NO_NETWORK, null), VoiceDrop(VoiceCloseReason.OTHER, 1011)),
        2, VoiceUplink(isSlow = true, lostMs = 420), 5,
        listOf(VoiceToolFailure("enviar_vale", isTimeout = true)), VoiceStopReason.UNAVAILABLE
    )

    private suspend fun save(vararg reports: VoiceReport) =
        AgentLogRepository(store, CoroutineScope(saving), { network }, now = { 0 })
            .also { log -> reports.forEach { log.save(it) } }

    /** En la app nadie espera a que se guarde; aquí sí. */
    private suspend fun AgentLogRepository.save(report: VoiceReport) {
        val saveReport = open()
        // La red que cuenta es la del principio.
        val atStart = network
        network = NetworkKind.NONE
        saveReport(report)
        saving.children.forEach { it.join() }
        network = atStart
    }

    @Test
    fun `cuenta una conversacion con problemas, con la red que habia al empezar`() = runBlocking {
        val lines = save(rough).entries.first().single().asText().lines()
        assertTrue(lines[0], lines[0].endsWith("· 3G · 1:35 min"))
        assertEquals(
            listOf(
                "Conectó en 2.1 s.",
                "Contestó en 1.8 s; lo más lento, 6.2 s.",
                "Contó cada resultado en 0.9 s.",
                "Cortes: sin conexión, error del servicio (1011).",
                "Voz del agente entrecortada: 2 veces.",
                "Subida lenta; se perdieron 0.4 s de tu voz.",
                "Acciones fallidas, 1 de 5: enviar_vale (tardó demasiado).",
                "Se detuvo: servicio no disponible."
            ),
            lines.drop(1)
        )
    }

    @Test
    fun `si todo fue bien solo dice los tiempos`() = runBlocking {
        val text = save(smooth).entries.first().single().asText()
        assertEquals(3, text.lines().size)
    }

    @Test
    fun `guarda las ultimas, la mas reciente primero, y se puede borrar`() = runBlocking {
        val log = save(*Array(32) { smooth.copy(durationMs = it.toLong()) })
        val entries = log.entries.first()
        assertEquals((31L downTo 2L).toList(), entries.map { it.durationMs })
        log.clear()
        assertTrue(log.entries.first().isEmpty())
    }

    @Test
    fun `un registro que ya no se entiende se descarta`() = runBlocking {
        store.edit { it[stringPreferencesKey("entries")] = """[{"network":"6G"}]""" }
        assertEquals(1, save(smooth).entries.first().size)
    }
}
