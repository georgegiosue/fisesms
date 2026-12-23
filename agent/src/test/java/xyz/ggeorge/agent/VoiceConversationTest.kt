package xyz.ggeorge.agent

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.ggeorge.agent.audio.VoiceAudio

@OptIn(ExperimentalCoroutinesApi::class)
class VoiceConversationTest {

    private class Session(val config: VoiceSessionConfig) : VoiceSession {
        val incoming = Channel<VoiceEvent>(Channel.UNLIMITED)
        val texts = mutableListOf<String>()
        val urgent = mutableListOf<String>()
        val responses = mutableListOf<Pair<String, VoiceToolResult>>()
        var audioBlocks = 0
        var isClosed = false
        override val events = incoming.receiveAsFlow()
        override fun sendAudio(pcm: ByteArray) { audioBlocks++ }
        override fun sendText(text: String, isUrgent: Boolean) {
            texts += text
            if (isUrgent) urgent += text
        }
        override fun respondToTool(call: VoiceEvent.ToolCall, result: VoiceToolResult) {
            responses += call.id to result
        }
        override fun close() { isClosed = true }
    }

    private class Audio : VoiceAudio {
        override val micLevel = MutableStateFlow(0.2f)
        override val voiceLevel = MutableStateFlow(0.8f)
        override val isPlaying = MutableStateFlow(false)
        var openings = 0
        var capture: (ByteArray) -> Unit = {}
        val focusLost = CompletableDeferred<Unit>()
        override suspend fun run(format: VoiceAudioFormat, onCapture: (ByteArray) -> Unit) {
            openings++
            capture = onCapture
            focusLost.await()
        }
        var played = 0
        override fun play(pcm: ByteArray) {
            played++
            isPlaying.value = true
        }
        override fun stopPlayback() { isPlaying.value = false }
    }

    private val sessions = mutableListOf<Session>()
    private val session get() = sessions.last()
    private val audio = Audio()
    private val executed = mutableListOf<String>()

    private var clock: () -> Long = { 0 }

    private val conversation = VoiceConversation(
        now = { clock() },
        agent = object : VoiceAgent {
            override val provider = VoiceProvider("prueba", "Prueba", "")
            override val audioFormat = VoiceAudioFormat(8_000, 8_000)
            override fun openSession(config: VoiceSessionConfig) = Session(config).also { sessions += it }
        },
        audio = audio,
        toolbox = object : VoiceToolbox {
            override val tools = listOf(VoiceTool("sumar", ""))
            override suspend fun execute(name: String, args: Map<String, String>): VoiceToolResult {
                executed += name
                when (name) {
                    "fallar" -> throw IllegalStateException("dato privado")
                    "colgarse" -> awaitCancellation()
                }
                return VoiceToolResult(true, emptyMap())
            }
        },
        script = object : VoiceScript {
            override fun instructions(recap: String) = "Instrucciones. $recap"
            override fun opening(isResuming: Boolean) = if (isResuming) "sigue" else "saluda"
        }
    )

    private fun TestScope.emit(vararg events: VoiceEvent) {
        events.forEach { session.incoming.trySend(it) }
        runCurrent()
    }

    private fun TestScope.begin(): Deferred<VoiceStopReason> {
        val result = backgroundScope.async { conversation.run() }
        runCurrent()
        emit(VoiceEvent.Ready)
        return result
    }

    private fun TestScope.wait(ms: Long) {
        advanceTimeBy(ms)
        runCurrent()
    }

    private fun closed(reason: VoiceCloseReason) = VoiceEvent.Closed(reason)

    @Test
    fun `tras un corte breve vuelve solo y sigue el hilo`() = runTest {
        val result = begin()
        assertEquals(listOf("saluda"), session.texts)
        emit(
            VoiceEvent.UserText("Registra"), VoiceEvent.UserText(" un vale"),
            VoiceEvent.AgentText("Dígame el DNI."), closed(VoiceCloseReason.NO_NETWORK)
        )
        assertEquals(VoicePhase.CONNECTING, conversation.state.value.phase)
        assertTrue(session.isClosed)
        conversation.tell("aviso")

        wait(1_000)
        assertEquals(2, sessions.size)
        assertTrue(session.config.instructions.endsWith("Usuario: Registra un vale\nAgente: Dígame el DNI."))
        emit(VoiceEvent.Ready)
        assertEquals(listOf("sigue\naviso"), session.texts)
        assertEquals(VoicePhase.LISTENING, conversation.state.value.phase)

        // El micrófono no se cierra ni se abre otra vez, y ya habla con la sesión nueva.
        audio.capture(byteArrayOf(0, 0))
        assertEquals(1, audio.openings)
        assertEquals(1, session.audioBlocks)
        assertFalse(result.isCompleted)
    }

    @Test
    fun `el informe cuenta tiempos, cortes y fallos, sin nada de lo que se dijo`() = runTest {
        clock = { testScheduler.currentTime }
        val result = backgroundScope.async { conversation.run() }
        runCurrent()
        wait(2_000)
        emit(VoiceEvent.Ready)

        // El usuario habla, calla y el agente tarda 1,5 s en contestar.
        audio.micLevel.value = 0.8f
        audio.capture(byteArrayOf(0, 0))
        audio.micLevel.value = 0f
        wait(1_500)
        audio.capture(byteArrayOf(0, 0))
        emit(VoiceEvent.UserText("mi DNI es 12345678"), VoiceEvent.Audio(byteArrayOf(0, 0)))
        // Lo que oye el micrófono mientras suena el agente puede ser él mismo.
        audio.micLevel.value = 0.8f
        audio.capture(byteArrayOf(0, 0))
        wait(1_000)
        emit(VoiceEvent.Audio(byteArrayOf(0, 0)))

        emit(VoiceEvent.ToolCall("1", "fallar", mapOf("numero" to "12345678")))
        emit(VoiceEvent.ToolCall("2", "sumar", emptyMap()))
        audio.isPlaying.value = false
        wait(700)
        emit(VoiceEvent.Audio(byteArrayOf(0, 0)), VoiceEvent.GenerationComplete)
        conversation.tell("aviso")
        wait(900)
        emit(VoiceEvent.Audio(byteArrayOf(0, 0)), VoiceEvent.Audio(byteArrayOf(0, 0)))
        emit(VoiceEvent.Closed(VoiceCloseReason.OTHER, 1011))
        wait(1_000)
        emit(VoiceEvent.Ready, closed(VoiceCloseReason.QUOTA_EXCEEDED))

        assertEquals(VoiceStopReason.QUOTA, result.await())
        val report = conversation.report
        assertEquals(2_000L, report.connectMs)
        assertEquals(listOf(1_500L), report.reactionsMs)
        assertEquals(listOf(700L, 900L), report.announcementsMs)
        assertEquals(
            listOf(VoiceDrop(VoiceCloseReason.OTHER, 1011), VoiceDrop(VoiceCloseReason.QUOTA_EXCEEDED, null)),
            report.drops
        )
        assertEquals(2, report.toolCalls)
        // Un nombre que se inventó el modelo tampoco se guarda.
        assertEquals(listOf(VoiceToolFailure("desconocida", isTimeout = false)), report.toolFailures)
        assertEquals(7_100L, report.durationMs)
        assertEquals(VoiceStopReason.QUOTA, report.stop)
        assertFalse(report.toString().contains("12345678"))
    }

    @Test
    fun `si la termina el usuario tambien hay informe`() = runTest {
        val result = begin()
        result.cancel()
        runCurrent()
        assertEquals(null, conversation.report.stop)
        assertTrue(conversation.report.drops.isEmpty())
    }

    @Test
    fun `un aviso calla lo que se estaba diciendo y se cuenta ya`() = runTest {
        begin()
        val old = VoiceEvent.Audio(byteArrayOf(0, 0))
        emit(VoiceEvent.AgentText("Mientras tanto le explico"), old)
        assertTrue(audio.isPlaying.value)

        conversation.tell("ingresó dinero")
        assertFalse(audio.isPlaying.value)
        assertEquals(listOf("ingresó dinero"), session.urgent)
        // El resto de la frase vieja, que venía en camino, ya no se oye ni se lee.
        emit(old, VoiceEvent.AgentText(" muchas cosas"))
        assertEquals(1, audio.played)
        emit(VoiceEvent.Interrupted, VoiceEvent.AgentText("Listo."), VoiceEvent.Audio(byteArrayOf(1, 1)))
        assertEquals(2, audio.played)
        assertEquals("Listo.", conversation.state.value.caption)
    }

    @Test
    fun `tras un aviso no se pierde la respuesta aunque nadie confirme el corte`() = runTest {
        begin()
        // Ya había llegado todo: lo siguiente es la respuesta.
        emit(VoiceEvent.Audio(byteArrayOf(0, 0)), VoiceEvent.GenerationComplete)
        conversation.tell("uno")
        emit(VoiceEvent.Audio(byteArrayOf(1, 1)))
        assertEquals(2, audio.played)
        // Seguía llegando y el proveedor no dice que cortó.
        conversation.tell("dos")
        wait(2_000)
        emit(VoiceEvent.Audio(byteArrayOf(2, 2)))
        assertEquals(3, audio.played)
    }

    @Test
    fun `un aviso que no llego a contarse se repite al reconectar, y solo ese`() = runTest {
        begin()
        conversation.tell("contado")
        emit(VoiceEvent.AgentText("Listo."), VoiceEvent.TurnComplete)
        conversation.tell("perdido")
        emit(closed(VoiceCloseReason.NO_NETWORK))
        wait(1_000)
        emit(VoiceEvent.Ready)
        assertEquals(listOf("sigue\nperdido"), session.texts)
    }

    @Test
    fun `si la red no vuelve, se detiene`() = runTest {
        val result = begin()
        emit(closed(VoiceCloseReason.NO_NETWORK))
        wait(1_000)
        emit(closed(VoiceCloseReason.NO_NETWORK))
        wait(3_000)
        emit(closed(VoiceCloseReason.NO_NETWORK))
        assertEquals(VoiceStopReason.NO_NETWORK, result.await())
        assertEquals(3, sessions.size)
    }

    @Test
    fun `no insiste si reconectar no lo arregla`() = runTest {
        val expected = mapOf(
            VoiceCloseReason.INVALID_CREDENTIAL to VoiceStopReason.BAD_CREDENTIAL,
            VoiceCloseReason.QUOTA_EXCEEDED to VoiceStopReason.QUOTA
        )
        expected.forEach { (reason, stop) ->
            sessions.clear()
            val result = begin()
            emit(closed(reason))
            assertEquals(stop, result.await())
            assertEquals(1, sessions.size)
        }
    }

    @Test
    fun `si no llega a conectar lo dice sin reintentar`() = runTest {
        val result = backgroundScope.async { conversation.run() }
        wait(15_000)
        assertEquals(VoiceStopReason.NO_NETWORK, result.await())
        assertEquals(1, sessions.size)
        assertEquals(0, audio.openings)
    }

    @Test
    fun `una llamada entrante la detiene aunque se este reconectando`() = runTest {
        val result = begin()
        emit(closed(VoiceCloseReason.NO_NETWORK))
        audio.focusLost.complete(Unit)
        assertEquals(VoiceStopReason.INTERRUPTED, result.await())
    }

    @Test
    fun `una herramienta que falla o se cuelga siempre responde y no rompe nada`() = runTest {
        val result = begin()
        emit(VoiceEvent.ToolCall("1", "fallar", emptyMap()), VoiceEvent.ToolCall("2", "colgarse", emptyMap()))
        assertEquals("1", session.responses.single().first)
        assertFalse(session.responses.single().second.data.toString().contains("privado"))
        wait(10_000)
        assertEquals(listOf("1", "2"), session.responses.map { it.first })
        assertTrue(session.responses.none { it.second.isSuccess })
        assertFalse(result.isCompleted)
    }

    @Test
    fun `una llamada repetida se ejecuta una vez y una cancelada no responde`() = runTest {
        begin()
        val call = VoiceEvent.ToolCall("1", "sumar", emptyMap())
        emit(call, call)
        emit(call)
        assertEquals(listOf("sumar"), executed)
        assertEquals(1, session.responses.size)

        emit(VoiceEvent.ToolCall("2", "colgarse", emptyMap()), VoiceEvent.ToolCancelled(listOf("2")))
        wait(10_000)
        assertEquals(1, session.responses.size)
    }

    @Test
    fun `el resumen se queda con lo ultimo`() {
        val recap = Recap(maxChars = 20)
        recap.add(Recap.Speaker.USER, "algo que ya no importa")
        recap.add(Recap.Speaker.AGENT, "Claro.")
        recap.add(Recap.Speaker.USER, "El DNI")
        assertEquals("Agente: Claro.\nUsuario: El DNI", recap.text())
    }
}
