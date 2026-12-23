package xyz.ggeorge.agent

/**
 * Lo último que se habló, para que el modelo siga el hilo tras un corte: cada conexión empieza sin
 * memoria. Solo en memoria del teléfono y acotado; puede llevar datos personales.
 */
internal class Recap(private val maxChars: Int = 1_500) {

    enum class Speaker(val label: String) { USER("Usuario"), AGENT("Agente") }

    private class Turn(val speaker: Speaker, val text: StringBuilder = StringBuilder())

    private val turns = ArrayDeque<Turn>()

    /** Llega a trozos: los seguidos de una misma persona forman un turno. */
    fun add(speaker: Speaker, text: String) {
        val turn = turns.lastOrNull()?.takeIf { it.speaker == speaker } ?: Turn(speaker).also { turns += it }
        turn.text.append(text)
        while (turns.size > 1 && turns.sumOf { it.text.length } > maxChars) turns.removeFirst()
    }

    fun text(): String = turns.map { it.speaker.label to it.text.trim() }
        .filter { it.second.isNotEmpty() }
        .joinToString("\n") { (speaker, text) -> "$speaker: ${text.takeLast(maxChars)}" }
}
