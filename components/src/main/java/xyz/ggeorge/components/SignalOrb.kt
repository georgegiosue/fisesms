package xyz.ggeorge.components

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/** Flota en reposo, respira al escuchar y la cruza una ola al pensar. Se deforma con la voz de quien hable. */
enum class OrbState { IDLE, LISTENING, THINKING, SPEAKING }

// Una sola familia, del hielo al añil: el centro da profundidad y el borde parece luz.
private val Ice = Color(0xFFF2FDFF)
private val Aqua = Color(0xFF93E5FF)
private val Azure = Color(0xFF4F9BFF)
private val Indigo = Color(0xFF4A55E6)

/** Parte del lado que ocupa el radio; el resto es sitio para el halo y para deformarse. */
private const val RADIUS = 0.36f
private const val POINTS = 40

/**
 * Esfera que representa al agente. Es decorativa: el estado se cuenta también con palabras.
 *
 * Todo lo que se mueve se lee solo al dibujar, y los degradados se crean una vez y luego se trasladan,
 * para que vaya fluida en teléfonos modestos.
 *
 * @param level volumen de 0 a 1 de quien habla; se consulta en cada cuadro.
 * @param isPaused la deja quieta, sin ninguna animación corriendo.
 */
@Composable
fun SignalOrb(
    state: OrbState,
    level: () -> Float,
    modifier: Modifier = Modifier,
    isPaused: Boolean = false
) {
    val motion = remember { OrbMotion() }
    val currentLevel by rememberUpdatedState(level)

    LaunchedEffect(state, isPaused) {
        // Quieta también si el usuario desactivó las animaciones del sistema.
        if (isPaused || coroutineContext[MotionDurationScale]?.scaleFactor == 0f) {
            motion.settle(state)
            return@LaunchedEffect
        }
        var last = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                motion.advance((now - last) / 1e9f, state, currentLevel())
                last = now
            }
        }
    }

    Spacer(
        modifier.drawWithCache {
            val radius = min(size.width, size.height) * RADIUS
            val center = Offset(size.width / 2, size.height / 2)
            val halo = glow(Azure, radius * 1.38f, solid = 0.55f)
            val shadow = glow(Indigo, radius * 1.2f, solid = 0.5f)
            val fill = Brush.radialGradient(
                0f to Indigo, 0.42f to Azure, 0.78f to Aqua, 1f to Ice,
                center = Offset(0f, radius * 0.18f), radius = radius * 1.18f
            )
            val lightCloud = glow(Ice, radius)
            val aquaCloud = glow(Aqua, radius)
            val deepCloud = glow(Indigo, radius)
            // El borde de luz: trazos translúcidos superpuestos, que siguen la forma al deformarse.
            val rim = List(9) { Stroke(radius * 0.07f * (it + 1)) }
            val outline = Path()
            val edge = Stroke(1.dp.toPx())

            onDrawBehind {
                val t = motion.time
                outline.follow(radius, t, motion.ripple)

                translate(center.x, center.y) {
                    withTransform({
                        // Respira aunque haya silencio: así se nota que está atenta.
                        val pulse = 1f + motion.glow * (0.025f * sin(t * 2.4f) + 0.1f * motion.level)
                        scale(pulse, pulse, Offset.Zero)
                    }) {
                        drawCircle(
                            halo, radius * 1.38f, Offset.Zero,
                            alpha = (motion.glow * (0.3f + 0.12f * sin(t * 2.4f) + 0.5f * motion.level)).coerceIn(0f, 1f)
                        )
                        translate(0f, radius * 0.14f) { drawCircle(shadow, radius * 1.2f, Offset.Zero, alpha = 0.28f) }
                        clipPath(outline) {
                            drawCircle(fill, radius * 1.3f, Offset.Zero)
                            cloud(deepCloud, radius, 0.22f * sin(t * 0.5f), 0.3f, 0.7f, 0.45f, 12f * sin(t * 0.4f), 0.7f)
                            cloud(aquaCloud, radius, 0.45f * cos(t * 0.6f), -0.1f + 0.2f * sin(t * 0.8f), 0.8f, 0.5f, t * 14f, 0.8f)
                            cloud(
                                lightCloud, radius,
                                -0.25f + 0.25f * sin(t * 0.7f), -0.42f + 0.12f * cos(t * 0.9f),
                                0.7f, 0.36f, -25f + 30f * sin(t * 0.45f), 0.85f
                            )
                            cloud(
                                lightCloud, radius,
                                0.3f * cos(t * 0.8f + 1f), 0.15f * sin(t * 1.1f),
                                0.5f, 0.2f, 35f * cos(t * 0.6f), 0.35f + 0.5f * motion.level
                            )
                            if (motion.wave > 0.01f) cloud(
                                lightCloud, radius,
                                0f, 0.35f * sin(t * 2.2f), 1.5f, 0.2f, 14f * cos(t * 2.2f), motion.wave
                            )
                            rim.forEach { drawPath(outline, Ice, alpha = 0.12f, style = it) }
                        }
                        // Suaviza el recorte y separa la luz del fondo claro.
                        drawPath(outline, Azure, alpha = 0.35f, style = edge)
                    }
                }
            }
        }
    )
}

private fun glow(color: Color, radius: Float, solid: Float = 0f) = Brush.radialGradient(
    solid to color, 1f to color.copy(alpha = 0f), center = Offset.Zero, radius = radius
)

/** Mancha difusa; [x], [y] y los tamaños van en radios de la esfera. */
private fun DrawScope.cloud(
    brush: Brush, radius: Float, x: Float, y: Float,
    width: Float, height: Float, degrees: Float, alpha: Float = 1f
) = withTransform({
    translate(x * radius, y * radius)
    rotate(degrees, Offset.Zero)
    scale(width, height, Offset.Zero)
}) {
    drawCircle(brush, radius, Offset.Zero, alpha = alpha.coerceIn(0f, 1f))
}

/** Un círculo con ondas de amplitud [ripple]; con 0 es perfecto. La de dos lóbulos pesa poco: lo estira. */
private fun Path.follow(radius: Float, t: Float, ripple: Float) {
    fun point(index: Int): Offset {
        val a = index * 2f * PI.toFloat() / POINTS
        val r = radius * (1f + ripple * (
                0.3f * sin(2 * a + t * 2.1f) + 0.45f * sin(3 * a - t * 2.7f) + 0.25f * sin(5 * a + t * 3.4f)))
        return Offset(r * cos(a), r * sin(a))
    }
    rewind()
    var current = point(0)
    val last = point(POINTS - 1)
    moveTo((last.x + current.x) / 2, (last.y + current.y) / 2)
    for (index in 1..POINTS) {
        val next = point(index % POINTS)
        quadraticTo(current.x, current.y, (current.x + next.x) / 2, (current.y + next.y) / 2)
        current = next
    }
    close()
}

/** Se integra cuadro a cuadro para que cambiar de estado no dé saltos. */
internal class OrbMotion {
    /** Avanza más deprisa cuanto más activa está; empieza en una postura agradable. */
    var time by mutableFloatStateOf(2.4f)
        private set
    var level by mutableFloatStateOf(0f)
        private set
    var glow by mutableFloatStateOf(0f)
        private set
    var ripple by mutableFloatStateOf(0f)
        private set
    var wave by mutableFloatStateOf(0f)
        private set

    /** Cuánto se nota la voz del usuario. Sube con la primera sílaba y aguanta entre palabras. */
    var hearing by mutableFloatStateOf(0f)
        private set

    private var speed = OrbState.IDLE.speed

    fun advance(seconds: Float, state: OrbState, volume: Float) {
        // Tras una pausa larga se sigue desde donde estaba.
        val dt = seconds.coerceIn(0f, 0.1f)
        val fast = 1f - exp(-dt / 0.06f)
        val slow = 1f - exp(-dt / 0.2f)

        // También al pensar: el usuario debe notar que se le oye aunque se esté esperando a FISE.
        level += ((if (state == OrbState.IDLE) 0f else volume.coerceIn(0f, 1f)) - level) * fast
        val isUser = state == OrbState.LISTENING || state == OrbState.THINKING
        // Del volumen de ahora y no de [level], que tras interrumpirla aún guarda la voz del agente.
        val heard = if (isUser) (volume * 2.5f).coerceIn(0f, 1f) else 0f
        hearing += (heard - hearing) * if (heard > hearing) fast else 1f - exp(-dt / 0.4f)
        glow += (state.glow - glow) * slow
        wave += ((if (state == OrbState.THINKING) 0.9f else 0f) - wave) * slow
        // Con la voz del usuario se mueve más que con la suya: es la señal de que le está oyendo.
        val shape = if (state == OrbState.SPEAKING) 0.02f + 0.07f * level else hearing * (0.04f + 0.08f * level)
        ripple += (shape - ripple) * fast
        speed += (state.speed + 1.2f * hearing - speed) * slow
        time += dt * speed
    }

    /** Estado final sin animación. */
    fun settle(state: OrbState) {
        level = 0f
        ripple = 0f
        hearing = 0f
        glow = state.glow
        wave = if (state == OrbState.THINKING) 0.9f else 0f
    }

    private val OrbState.glow
        get() = when (this) {
            OrbState.IDLE -> 0f
            OrbState.LISTENING -> 1f
            OrbState.THINKING -> 0.35f
            OrbState.SPEAKING -> 0.6f
        }

    private val OrbState.speed
        get() = when (this) {
            OrbState.IDLE -> 0.6f
            OrbState.LISTENING -> 1f
            OrbState.THINKING -> 1.3f
            OrbState.SPEAKING -> 1.8f
        }
}
