package xyz.ggeorge.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.PI
import kotlin.math.sin

enum class GuideField { DNI, CODE }

/** Dónde se dibuja cada dígito de un campo, en coordenadas de la ventana. */
internal data class DigitPlaces(val left: Float, val right: Float, val centerY: Float, val carets: List<Float>) {

    /** Con decimales, un punto intermedio. Un número más ancho que el campo se queda en su borde. */
    fun at(digit: Float): Offset {
        val index = digit.toInt().coerceIn(0, carets.lastIndex)
        val from = carets[index]
        val to = carets[(index + 1).coerceAtMost(carets.lastIndex)]
        return Offset((left + from + (to - from) * (digit - index)).coerceAtMost(right), centerY)
    }
}

/**
 * La bolita con la que el agente señala lo que escribe: sale de su esfera, va al campo y descubre los
 * dígitos uno a uno. Es solo un dibujo: el número ya está guardado desde el principio, así que lo que
 * se envía y lo que lee el lector de pantalla nunca depende de la animación.
 */
@Stable
class FormGuide {

    /** Un número que se está escribiendo. Hasta [write] solo se ven los dígitos que no cambiaron. */
    class Writing internal constructor(internal val field: GuideField, internal val from: Int, internal val to: Int) {
        internal var shown by mutableIntStateOf(from)
    }

    private val places = mutableStateMapOf<GuideField, DigitPlaces>()
    private val writings = mutableStateMapOf<GuideField, Writing>()

    internal var position by mutableStateOf(Offset.Zero)
        private set
    internal var alpha by mutableFloatStateOf(0f)
        private set

    /** Null si el campo se ve entero. */
    internal fun writing(field: GuideField): Writing? = writings[field]

    internal fun place(field: GuideField, digits: DigitPlaces) {
        places[field] = digits
    }

    internal fun forget(field: GuideField) {
        places -= field
    }

    /** Hay que llamarla antes de cambiar el campo, para que el número no aparezca de golpe. */
    fun prepare(field: GuideField, old: String, new: String): Writing =
        Writing(field, old.commonPrefixWith(new).length, new.length).also { writings[field] = it }

    /**
     * Escribe con la bolita, que sale de [start]. Pase lo que pase, al terminar el número se ve entero.
     */
    suspend fun write(writing: Writing, start: Offset) {
        try {
            // Quizá se está abriendo la pantalla del formulario.
            withTimeoutOrNull(FIND_MS) { snapshotFlow { target(writing, 0f) }.filterNotNull().first() } ?: return
            position = start
            alpha = 0f
            fly(writing, start)
            val digits = Animatable(writing.from.toFloat())
            digits.animateTo(
                writing.to.toFloat(), tween((writing.to - writing.from) * DIGIT_MS, easing = LinearEasing)
            ) {
                writing.shown = value.toInt()
                target(writing, value)?.let(::moveTo)
            }
            writing.shown = writing.to
            Animatable(1f).animateTo(0f, tween(FADE_MS, delayMillis = REST_MS)) {
                alpha = value
                target(writing, writing.to.toFloat())?.let(::moveTo)
            }
        } finally {
            finish(writing)
            alpha = 0f
        }
    }

    /** Deja ver el número entero. Hace falta si al final no se llega a llamar a [write]. */
    fun finish(writing: Writing) {
        // Puede que otro número haya empezado ya en el mismo campo.
        if (writings[writing.field] === writing) writings -= writing.field
    }

    private suspend fun fly(writing: Writing, start: Offset) = coroutineScope {
        launch { Animatable(0f).animateTo(1f, tween(APPEAR_MS)) { alpha = value } }
        Animatable(0f).animateTo(1f, tween(FLY_MS, easing = FastOutSlowInEasing)) {
            val end = target(writing, writing.from.toFloat()) ?: return@animateTo
            // En arco: en línea recta parecería que cae.
            val bend = sin(value * PI.toFloat()) * (end.y - start.y) * 0.18f
            moveTo(lerp(start, end, value) + Offset(bend, 0f))
        }
    }

    private fun moveTo(target: Offset) {
        position = target
    }

    /** Null mientras el campo no esté en pantalla con el número nuevo. */
    private fun target(writing: Writing, digit: Float): Offset? =
        places[writing.field]?.takeIf { it.carets.size > writing.to }?.at(digit)

    private companion object {
        const val FIND_MS = 1_000L
        const val APPEAR_MS = 120
        const val FLY_MS = 420
        const val DIGIT_MS = 75
        const val REST_MS = 180
        const val FADE_MS = 220
    }
}

/** Deja en blanco los dígitos a los que la bolita no llegó; ocupan ya su sitio, así que nada salta. */
internal data class RevealTransformation(
    private val base: VisualTransformation,
    private val shown: Int
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val full = base.filter(text)
        if (shown >= text.length) return full
        val start = full.offsetMapping.originalToTransformed(shown)
        val hidden = AnnotatedString.Range(SpanStyle(color = Color.Transparent), start, full.text.length)
        return TransformedText(AnnotatedString(full.text.text, listOf(hidden)), full.offsetMapping)
    }
}

/**
 * Dibuja la bolita de [guide] por encima de la app: un círculo plano, negro sobre fondo claro y blanco
 * sobre oscuro. No recibe toques ni la lee el lector de pantalla.
 */
@Composable
fun GuideCursor(guide: FormGuide, modifier: Modifier = Modifier) {
    var origin by remember { mutableStateOf(Offset.Zero) }
    val color = if (MaterialTheme.colorScheme.background.luminance() > 0.5f) Color.Black else Color.White
    Spacer(
        modifier
            .onGloballyPositioned { origin = it.positionInWindow() }
            .drawBehind {
                if (guide.alpha > 0f) {
                    drawCircle(color, GuideRadius.toPx(), guide.position - origin, guide.alpha)
                }
            }
    )
}

internal val GuideRadius = 6.dp
