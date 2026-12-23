package xyz.ggeorge.fisesms.voice

/** Una función que el modelo puede pedir. Cada proveedor la traduce a su propio esquema. */
data class VoiceTool(
    val name: String,
    val description: String,
    val parameters: List<VoiceToolParameter> = emptyList()
)

/**
 * Siempre obligatorio y siempre texto: un DNI o un vale que empiece por cero lo perdería al viajar
 * como número.
 */
data class VoiceToolParameter(val name: String, val description: String)

/** Lo que se le contesta al modelo. */
data class VoiceToolResult(val isSuccess: Boolean, val data: Map<String, String>)
