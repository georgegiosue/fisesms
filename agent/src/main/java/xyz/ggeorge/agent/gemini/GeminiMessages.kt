package xyz.ggeorge.agent.gemini

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import xyz.ggeorge.agent.VoiceCloseReason
import xyz.ggeorge.agent.VoiceEvent
import xyz.ggeorge.agent.VoiceSessionConfig
import xyz.ggeorge.agent.VoiceTool
import xyz.ggeorge.agent.VoiceToolResult
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Traduce entre los mensajes de la Live API y los tipos de este módulo. No abre conexiones, así que se
 * prueba con mensajes de ejemplo.
 *
 * https://aistudio.google.com/api-reference/live
 */
@OptIn(ExperimentalEncodingApi::class)
internal object GeminiMessages {

    const val INPUT_SAMPLE_RATE = 16_000
    const val OUTPUT_SAMPLE_RATE = 24_000

    /** Primer mensaje. No se envía nada más hasta recibir `setupComplete`. */
    fun setup(model: String, config: VoiceSessionConfig): String = buildJsonObject {
        putJsonObject("setup") {
            put("model", "models/$model")
            putJsonObject("generationConfig") {
                putJsonArray("responseModalities") { add("AUDIO") }
                putJsonObject("speechConfig") {
                    // La documentación lista el español solo como "es", y un código que no
                    // reconoce cierra la sesión. El acento lo dan las instrucciones.
                    put("languageCode", config.language.substringBefore('-'))
                }
            }
            putJsonObject("systemInstruction") {
                putJsonArray("parts") { addJsonObject { put("text", config.instructions) } }
            }
            putJsonArray("tools") {
                addJsonObject {
                    putJsonArray("functionDeclarations") { config.tools.forEach { add(declaration(it)) } }
                }
            }
            putJsonObject("inputAudioTranscription") {}
            putJsonObject("outputAudioTranscription") {}
        }
    }.toString()

    private fun declaration(tool: VoiceTool) = buildJsonObject {
        put("name", tool.name)
        put("description", tool.description)
        // Por defecto no bloquea: el modelo seguiría hablando sin saber si el número se guardó.
        put("behavior", "BLOCKING")
        if (tool.parameters.isNotEmpty()) putJsonObject("parameters") {
            put("type", "OBJECT")
            putJsonObject("properties") {
                tool.parameters.forEach {
                    putJsonObject(it.name) {
                        put("type", "STRING")
                        put("description", it.description)
                    }
                }
            }
            putJsonArray("required") { tool.parameters.forEach { add(it.name) } }
        }
    }

    fun audio(pcm: ByteArray, sampleRate: Int = INPUT_SAMPLE_RATE): String = buildJsonObject {
        putJsonObject("realtimeInput") {
            putJsonObject("audio") {
                put("data", Base64.encode(pcm))
                put("mimeType", "audio/pcm;rate=$sampleRate")
            }
        }
    }.toString()

    fun text(text: String): String = buildJsonObject {
        putJsonObject("realtimeInput") { put("text", text) }
    }.toString()

    /** A diferencia de [text], corta lo que el modelo esté diciendo y lo atiende ya. */
    fun urgentText(text: String): String = buildJsonObject {
        putJsonObject("clientContent") {
            putJsonArray("turns") {
                addJsonObject {
                    put("role", "user")
                    putJsonArray("parts") { addJsonObject { put("text", text) } }
                }
            }
            put("turnComplete", true)
        }
    }.toString()

    fun toolResponse(call: VoiceEvent.ToolCall, result: VoiceToolResult): String = buildJsonObject {
        putJsonObject("toolResponse") {
            putJsonArray("functionResponses") {
                addJsonObject {
                    put("id", call.id)
                    put("name", call.name)
                    putJsonObject("response") {
                        put("ok", result.isSuccess)
                        result.data.forEach { (key, value) -> put(key, value) }
                    }
                }
            }
        }
    }.toString()

    /** Un mensaje puede traer varios eventos, o ninguno si es de un tipo que la app no usa. */
    fun parse(message: String): List<VoiceEvent> {
        val root = try {
            Json.parseToJsonElement(message) as? JsonObject
        } catch (_: SerializationException) {
            null
        } ?: return emptyList()

        return buildList {
            if ("setupComplete" in root) add(VoiceEvent.Ready)
            root.obj("serverContent")?.let { addContent(it) }
            root.obj("toolCall")?.array("functionCalls")?.forEach { call -> toolCall(call)?.let(::add) }
            root.obj("toolCallCancellation")?.array("ids")?.let { ids ->
                add(VoiceEvent.ToolCancelled(ids.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }))
            }
            // Avisa de que va a cerrar en segundos; el borrador está a salvo en la app.
            if ("goAway" in root) add(VoiceEvent.Closed(VoiceCloseReason.SESSION_EXPIRED))
        }
    }

    private fun MutableList<VoiceEvent>.addContent(content: JsonObject) {
        content.obj("inputTranscription")?.text("text")?.let { add(VoiceEvent.UserText(it)) }
        content.obj("modelTurn")?.array("parts")?.forEach { part ->
            val data = (part as? JsonObject)?.obj("inlineData")?.text("data") ?: return@forEach
            decode(data)?.let { add(VoiceEvent.Audio(it)) }
        }
        content.obj("outputTranscription")?.text("text")?.let { add(VoiceEvent.AgentText(it)) }
        // Después del audio: lo que venga en el mismo mensaje también se descarta.
        if (content.flag("interrupted")) add(VoiceEvent.Interrupted)
        if (content.flag("generationComplete")) add(VoiceEvent.GenerationComplete)
        if (content.flag("turnComplete")) add(VoiceEvent.TurnComplete)
    }

    private fun toolCall(element: JsonElement): VoiceEvent.ToolCall? {
        val call = element as? JsonObject ?: return null
        val args = call.obj("args").orEmpty()
            .mapNotNull { (key, value) -> (value as? JsonPrimitive)?.contentOrNull?.let { key to it } }
            .toMap()
        return VoiceEvent.ToolCall(
            id = call.text("id") ?: return null,
            name = call.text("name") ?: return null,
            args = args
        )
    }

    private fun decode(data: String): ByteArray? = try {
        Base64.decode(data)
    } catch (_: IllegalArgumentException) {
        null
    }

    /**
     * Un código agrupa varias causas y el texto no está documentado, salvo el de inactividad: ante la
     * duda se usa la causa más habitual de cada código.
     */
    fun closeReason(code: Int, reason: String): VoiceCloseReason {
        fun says(vararg words: String) = words.any { reason.contains(it, ignoreCase = true) }
        return when {
            says("api key", "credential", "auth token") -> VoiceCloseReason.INVALID_CREDENTIAL
            says("quota", "RESOURCE_EXHAUSTED", "rate limit") -> VoiceCloseReason.QUOTA_EXCEEDED
            says("inactivity", "duration", "DEADLINE_EXCEEDED") -> VoiceCloseReason.SESSION_EXPIRED
            code == 1006 -> VoiceCloseReason.NO_NETWORK
            code == 1008 && !says("model", "not found") -> VoiceCloseReason.INVALID_CREDENTIAL
            else -> VoiceCloseReason.OTHER
        }
    }

    /** Rechazo antes de abrir el WebSocket. */
    fun closeReason(httpStatus: Int): VoiceCloseReason = when (httpStatus) {
        401, 403 -> VoiceCloseReason.INVALID_CREDENTIAL
        429 -> VoiceCloseReason.QUOTA_EXCEEDED
        else -> VoiceCloseReason.OTHER
    }

    private fun JsonObject.obj(key: String) = get(key) as? JsonObject
    private fun JsonObject.array(key: String) = get(key) as? JsonArray
    private fun JsonObject.text(key: String) =
        (get(key) as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull

    private fun JsonObject.flag(key: String) = (get(key) as? JsonPrimitive)?.booleanOrNull == true
}
