package xyz.ggeorge.agent.gemini

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.ggeorge.agent.VoiceCloseReason
import xyz.ggeorge.agent.VoiceEvent
import xyz.ggeorge.agent.VoiceSessionConfig
import xyz.ggeorge.agent.VoiceTool
import xyz.ggeorge.agent.VoiceToolParameter
import xyz.ggeorge.agent.VoiceToolResult

class GeminiMessagesTest {

    private operator fun JsonElement.get(key: String) = jsonObject.getValue(key)
    private operator fun JsonElement.get(index: Int) = jsonArray[index]
    private val JsonElement.text get() = jsonPrimitive.content

    @Test
    fun `el primer mensaje lleva el modelo, las instrucciones y las herramientas`() {
        val config = VoiceSessionConfig(
            instructions = "Dicte \"despacio\"",
            tools = listOf(
                VoiceTool("fijar_dni", "Guarda el DNI", listOf(VoiceToolParameter("numero", "8 dígitos"))),
                VoiceTool("leer_ultimo_saldo", "Lee el saldo")
            )
        )
        val setup = Json.parseToJsonElement(GeminiMessages.setup("modelo", config))["setup"]

        assertEquals("models/modelo", setup["model"].text)
        assertEquals("AUDIO", setup["generationConfig"]["responseModalities"][0].text)
        assertEquals("es", setup["generationConfig"]["speechConfig"]["languageCode"].text)
        assertFalse("thinkingConfig" in setup["generationConfig"].jsonObject)
        assertEquals("Dicte \"despacio\"", setup["systemInstruction"]["parts"][0]["text"].text)
        assertTrue(setup.jsonObject.keys.containsAll(listOf("inputAudioTranscription", "outputAudioTranscription")))

        val functions = setup["tools"][0]["functionDeclarations"]
        assertEquals("fijar_dni", functions[0]["name"].text)
        assertEquals("BLOCKING", functions[0]["behavior"].text)
        assertEquals("STRING", functions[0]["parameters"]["properties"]["numero"]["type"].text)
        assertEquals("numero", functions[0]["parameters"]["required"][0].text)
        assertFalse("parameters" in functions[1].jsonObject)
    }

    @Test
    fun `envia el audio y la respuesta de una herramienta`() {
        val audio = Json.parseToJsonElement(GeminiMessages.audio(byteArrayOf(1, 2, 3)))["realtimeInput"]["audio"]
        assertEquals("AQID", audio["data"].text)
        assertEquals("audio/pcm;rate=16000", audio["mimeType"].text)

        val response = Json.parseToJsonElement(
            GeminiMessages.toolResponse(
                VoiceEvent.ToolCall("c1", "fijar_dni", emptyMap()),
                VoiceToolResult(false, mapOf("error" to "Llegaron 7"))
            )
        )["toolResponse"]["functionResponses"][0]
        assertEquals("c1", response["id"].text)
        assertEquals("fijar_dni", response["name"].text)
        assertEquals("false", response["response"]["ok"].text)
        assertEquals("Llegaron 7", response["response"]["error"].text)
    }

    @Test
    fun `cada mensaje produce su evento`() {
        mapOf(
            """{"setupComplete":{}}""" to VoiceEvent.Ready,
            """{"serverContent":{"inputTranscription":{"text":"dos siete"}}}""" to VoiceEvent.UserText("dos siete"),
            """{"serverContent":{"outputTranscription":{"text":"Claro"}}}""" to VoiceEvent.AgentText("Claro"),
            """{"serverContent":{"interrupted":true}}""" to VoiceEvent.Interrupted,
            """{"serverContent":{"turnComplete":true}}""" to VoiceEvent.TurnComplete,
            """{"toolCall":{"functionCalls":[{"id":"c1","name":"fijar_dni","args":{"numero":"01234567"}}]}}""" to
                    VoiceEvent.ToolCall("c1", "fijar_dni", mapOf("numero" to "01234567")),
            """{"toolCall":{"functionCalls":[{"id":"c2","name":"leer_ultimo_saldo"}]}}""" to
                    VoiceEvent.ToolCall("c2", "leer_ultimo_saldo", emptyMap()),
            """{"toolCallCancellation":{"ids":["c1","c2"]}}""" to VoiceEvent.ToolCancelled(listOf("c1", "c2")),
            """{"goAway":{"timeLeft":"50s"}}""" to VoiceEvent.Closed(VoiceCloseReason.SESSION_EXPIRED)
        ).forEach { (message, event) -> assertEquals(listOf(event), GeminiMessages.parse(message)) }
    }

    @Test
    fun `un mensaje puede traer audio, texto y fin de turno a la vez`() {
        val events = GeminiMessages.parse(
            """{"serverContent":{"modelTurn":{"parts":[
                {"inlineData":{"mimeType":"audio/pcm;rate=24000","data":"AQID"}},{"text":"x"},
                {"inlineData":{"data":"BA=="}}]},
                "outputTranscription":{"text":"Listo"},"turnComplete":true}}"""
        )
        assertEquals(4, events.size)
        assertArrayEquals(byteArrayOf(1, 2, 3), (events[0] as VoiceEvent.Audio).pcm)
        assertArrayEquals(byteArrayOf(4), (events[1] as VoiceEvent.Audio).pcm)
        assertEquals(listOf(VoiceEvent.AgentText("Listo"), VoiceEvent.TurnComplete), events.drop(2))
    }

    @Test
    fun `un numero sin comillas llega como texto`() {
        val call = GeminiMessages.parse(
            """{"toolCall":{"functionCalls":[{"id":"c1","name":"fijar_dni","args":{"numero":27152814,"x":null}}]}}"""
        ).single() as VoiceEvent.ToolCall
        assertEquals(mapOf("numero" to "27152814"), call.args)
    }

    @Test
    fun `un mensaje desconocido o roto no rompe la sesion`() {
        listOf(
            """{"usageMetadata":{"totalTokenCount":12}}""",
            """{"serverContent":{"modelTurn":{"parts":[{"inlineData":{"data":"%%"}}]}}}""",
            """{"serverContent":null,"toolCall":{"functionCalls":[{"name":"sin_id"},7]}}""",
            "[]", "", "esto no es JSON"
        ).forEach { assertEquals(it, emptyList<VoiceEvent>(), GeminiMessages.parse(it)) }
    }

    @Test
    fun `un aviso de la app viaja como texto`() {
        val message = Json.parseToJsonElement(GeminiMessages.text("Vale \"procesado\""))
        assertEquals("Vale \"procesado\"", message["realtimeInput"]["text"].text)
    }

    @Test
    fun `explica por que se cerro`() {
        assertEquals(
            VoiceCloseReason.SESSION_EXPIRED,
            GeminiMessages.closeReason(1008, "Session closed due to client inactivity.")
        )
        assertEquals(VoiceCloseReason.INVALID_CREDENTIAL, GeminiMessages.closeReason(1007, "API key not valid."))
        assertEquals(VoiceCloseReason.INVALID_CREDENTIAL, GeminiMessages.closeReason(1008, ""))
        assertEquals(VoiceCloseReason.OTHER, GeminiMessages.closeReason(1008, "model not found"))
        assertEquals(VoiceCloseReason.QUOTA_EXCEEDED, GeminiMessages.closeReason(1011, "You exceeded your current quota"))
        assertEquals(VoiceCloseReason.OTHER, GeminiMessages.closeReason(1011, "Internal error"))
        assertEquals(VoiceCloseReason.QUOTA_EXCEEDED, GeminiMessages.closeReason(httpStatus = 429))
    }

    @Test
    fun `un aviso urgente es un turno completo del usuario, que corta al modelo`() {
        assertEquals(
            """{"clientContent":{"turns":[{"role":"user","parts":[{"text":"aviso"}]}],"turnComplete":true}}""",
            GeminiMessages.urgentText("aviso")
        )
        assertEquals(
            listOf(VoiceEvent.GenerationComplete),
            GeminiMessages.parse("""{"serverContent":{"generationComplete":true}}""")
        )
        assertTrue(GeminiMessages.audio(byteArrayOf(0, 0), 8_000).contains("audio/pcm;rate=8000"))
    }
}
