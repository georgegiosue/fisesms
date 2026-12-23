package xyz.ggeorge.components

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.ComposeShader
import android.graphics.Matrix
import android.graphics.PorterDuff
import android.graphics.Shader
import android.os.Build
import android.view.RoundedCorner
import android.view.View
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.SweepGradientShader
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

enum class VoiceGlowState { OFF, CONNECTING, LISTENING, SPEAKING }

private val Azure = Color(0xFF4A90FF)
private val Aqua = Color(0xFF4FD2F7)
private val Lavender = Color(0xFF9478FF)
private val Rose = Color(0xFFF083D0)

/** Hasta dónde llega la luz hacia dentro. */
private val Reach = 58.dp

/** Lo que se retira hacia fuera en silencio; con la voz avanza, y el borde se hincha. */
private val Retreat = 9.dp

/** Lo que cada lado va y viene por su cuenta, para que parezca luz y no un marco. */
private val Sway = 5.dp

/** La máscara es una transición suave: a este tamaño reducido se ve igual y ocupa muy poco. */
private const val MASK_SCALE = 4

/**
 * Resplandor que recorre el borde de la pantalla mientras se habla con el agente. No recibe toques ni
 * lo lee el lector de pantalla: el estado se cuenta también con palabras.
 *
 * El ángulo y el volumen se leen solo al dibujar, así que nada se recompone en cada cuadro. Apagado
 * no dibuja nada ni deja ninguna animación corriendo.
 *
 * @param level volumen de 0 a 1 de quien habla; se consulta en cada cuadro.
 */
@Composable
fun VoiceEdgeGlow(state: VoiceGlowState, level: () -> Float, modifier: Modifier = Modifier) {
    val isPreview = LocalInspectionMode.current
    val motion = remember { GlowMotion().apply { if (isPreview) settle(state) } }
    val currentLevel by rememberUpdatedState(level)

    LaunchedEffect(state) {
        // El usuario desactivó las animaciones del sistema: borde fijo.
        if (coroutineContext[MotionDurationScale]?.scaleFactor == 0f) {
            motion.settle(state)
            return@LaunchedEffect
        }
        var last = withFrameNanos { it }
        while (state != VoiceGlowState.OFF || motion.isVisible) {
            withFrameNanos { now ->
                motion.advance((now - last) / 1e9f, state, currentLevel())
                last = now
            }
        }
    }
    if (!motion.isVisible) return

    val view = LocalView.current
    Spacer(
        modifier.drawWithCache {
            if (size.isEmpty()) return@drawWithCache onDrawBehind {}
            val corner = screenCornerRadius(view) ?: 28.dp.toPx()
            val colors = SweepGradientShader(
                center = Offset(size.width / 2, size.height / 2),
                // Unas zonas brillan más que otras y viajan con el giro.
                colors = listOf(
                    Azure, Aqua.copy(alpha = 0.6f), Lavender, Rose.copy(alpha = 0.75f),
                    Azure.copy(alpha = 0.55f), Aqua, Lavender.copy(alpha = 0.65f), Rose, Azure
                )
            )
            val mask = edgeMask(size, corner, density)
            val fade = BitmapShader(mask, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            // Dentro de un ComposeShader no hereda el suavizado del pincel.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) fade.filterMode = BitmapShader.FILTER_MODE_LINEAR
            val matrix = Matrix()

            // El centro queda vacío: pintar solo estas franjas ahorra casi toda la pantalla.
            val side = Reach.toPx()
            val end = side + corner / 2
            val strips = listOf(
                Rect(0f, 0f, size.width, end),
                Rect(0f, size.height - end, size.width, size.height),
                Rect(0f, end, side, size.height - end),
                Rect(size.width - side, end, size.width, size.height - end)
            )

            onDrawBehind {
                matrix.setRotate(motion.angle, size.width / 2, size.height / 2)
                // Estirado a la forma de la pantalla: si no, los colores correrían más en los lados largos.
                matrix.postScale(1f, size.height / size.width, size.width / 2, size.height / 2)
                colors.setLocalMatrix(matrix)

                // Cuánto se retira cada lado. Al aparecer, la luz sube: primero abajo y al final arriba.
                val t = motion.time
                fun retreat(phase: Float, delay: Float) =
                    Retreat.toPx() * (1f - motion.level) +
                            Sway.toPx() * (0.5f + 0.5f * sin(t * 1.4f + phase)) +
                            Reach.toPx() * (1f - motion.arrival(delay))
                val left = -retreat(phase = 0f, delay = 0.25f)
                val top = -retreat(phase = 4.4f, delay = 0.5f)
                val right = size.width + retreat(phase = 2.3f, delay = 0.25f)
                val bottom = size.height + retreat(phase = 1.1f, delay = 0f)
                matrix.setScale((right - left) / mask.width, (bottom - top) / mask.height)
                matrix.postTranslate(left, top)
                fade.setLocalMatrix(matrix)
                // Se crea en cada cuadro: en Android antiguo no se entera de los cambios de sus partes.
                val brush = ShaderBrush(ComposeShader(colors, fade, PorterDuff.Mode.DST_IN))

                strips.forEach {
                    drawRect(brush, it.topLeft, it.size, alpha = motion.opacity.coerceIn(0f, 1f))
                }
            }
        }
    )
}

/** Opacidad de la luz según la distancia al borde redondeado: un filo brillante y un halo ancho. */
private fun edgeMask(size: Size, corner: Float, density: Float): Bitmap {
    val width = (size.width / MASK_SCALE).roundToInt().coerceAtLeast(1)
    val height = (size.height / MASK_SCALE).roundToInt().coerceAtLeast(1)
    val pixels = IntArray(width * height)
    val reach = Reach.value * density
    // Es simétrica y su centro está vacío: basta calcular la orilla de un cuarto. Hacerlo entero
    // congelaba la primera animación.
    for (y in 0..(height - 1) / 2) for (x in 0..(width - 1) / 2) {
        val left = (x + 0.5f) * size.width / width
        val top = (y + 0.5f) * size.height / height
        if (minOf(left, top) > reach) continue
        val dx = corner - left
        val dy = corner - top
        val outside = hypot(maxOf(dx, 0f), maxOf(dy, 0f)) + minOf(maxOf(dx, dy), 0f) - corner
        val distance = abs(outside) / density
        val halo = distance / 19f
        val alpha = 0.35f * exp(-distance / 6f) + 0.6f * exp(-halo * halo)
        val pixel = (alpha * 255).roundToInt() shl 24
        val mirrorX = width - 1 - x
        val mirrorY = (height - 1 - y) * width
        pixels[y * width + x] = pixel
        pixels[y * width + mirrorX] = pixel
        pixels[mirrorY + x] = pixel
        pixels[mirrorY + mirrorX] = pixel
    }
    return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
}

/** Cómo se mueve el resplandor. Se integra cuadro a cuadro para que cambiar de estado no dé saltos. */
internal class GlowMotion {
    var angle by mutableFloatStateOf(0f)
        private set
    var level by mutableFloatStateOf(0f)
        private set

    /** Parte del borde que ya apareció, desde abajo. */
    var reveal by mutableFloatStateOf(0f)
        private set
    var opacity by mutableFloatStateOf(0f)
        private set

    /** Avanza más deprisa cuanto más activo está el agente. */
    var time by mutableFloatStateOf(0f)
        private set

    /** Parte del camino que lleva un lado que sale con [delay], de 0 a 1 y con frenada suave. */
    fun arrival(delay: Float): Float {
        val left = 1f - ((reveal - delay) / (1f - delay)).coerceIn(0f, 1f)
        return 1f - left * left * left
    }

    /** Aparte de [opacity], para recomponer solo al aparecer y al desaparecer. */
    var isVisible by mutableStateOf(false)
        private set

    private var visibility = 0f
    private var brightness = 0f
    private var speed = 0f

    fun advance(seconds: Float, state: VoiceGlowState, volume: Float) {
        // Tras una pausa larga se sigue desde donde estaba.
        val dt = seconds.coerceIn(0f, 0.1f)
        val isOff = state == VoiceGlowState.OFF

        visibility = (visibility + if (isOff) -dt / FADE_OUT else dt / FADE_IN).coerceIn(0f, 1f)
        isVisible = !isOff || visibility > 0f
        if (!isVisible) return reset()

        reveal = (reveal + dt / REVEAL).coerceAtMost(1f)
        // Al apagarse conserva su brillo y su giro: solo se desvanece.
        if (!isOff) {
            // Al escuchar parte de una luz más tenue: la voz del usuario la enciende del todo.
            val lift = if (state == VoiceGlowState.LISTENING) (1f - state.brightness) * level else 0f
            brightness += (state.brightness + lift - brightness) * approach(dt, SETTLE)
            speed += (state.degreesPerSecond - speed) * approach(dt, SETTLE)
        }
        val target = if (state == VoiceGlowState.LISTENING || state == VoiceGlowState.SPEAKING) volume else 0f
        // Entre sílabas baja despacio, como una luz que se apaga; si lo interrumpen, enseguida.
        val isFading = state == VoiceGlowState.SPEAKING && target < level
        level += (target.coerceIn(0f, 1f) - level) * approach(dt, if (isFading) RELEASE else SETTLE)
        angle = (angle + speed * dt) % 360f
        time += dt * (0.6f + speed / 60f)
        opacity = visibility * brightness
    }

    /** Estado final sin animación. */
    fun settle(state: VoiceGlowState) {
        if (state == VoiceGlowState.OFF) return reset()
        visibility = 1f
        reveal = 1f
        brightness = state.brightness
        opacity = brightness
        level = 0f
        isVisible = true
    }

    private fun reset() {
        visibility = 0f
        reveal = 0f
        opacity = 0f
        level = 0f
        brightness = 0f
        speed = 0f
        isVisible = false
    }

    private val VoiceGlowState.brightness
        get() = when (this) {
            VoiceGlowState.OFF -> 0f
            VoiceGlowState.CONNECTING -> 0.45f
            VoiceGlowState.LISTENING -> 0.55f
            VoiceGlowState.SPEAKING -> 1f
        }

    private val VoiceGlowState.degreesPerSecond
        get() = when (this) {
            VoiceGlowState.OFF -> 0f
            VoiceGlowState.CONNECTING -> 30f
            VoiceGlowState.LISTENING -> 45f
            VoiceGlowState.SPEAKING -> 100f
        }

    private companion object {
        const val FADE_IN = 0.35f
        const val FADE_OUT = 0.3f
        const val REVEAL = 0.8f
        const val RELEASE = 0.16f

        /** Con esta constante, el 95 % del cambio ocurre en 150 ms. */
        const val SETTLE = 0.05f

        fun approach(dt: Float, constant: Float) = 1f - exp(-dt / constant)
    }
}

/** Radio real de las esquinas de la pantalla; null si Android no lo dice (antes de API 31). */
private fun screenCornerRadius(view: View): Float? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
    return view.rootWindowInsets?.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_LEFT)?.radius?.toFloat()
}
