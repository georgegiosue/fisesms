package xyz.ggeorge.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import xyz.ggeorge.theme.SignalColors

private const val DURATION_SECONDS = 2.8f
private const val PIECES = 70
/** Los de la app: el azul de la marca y el verde del dinero que entra. */
private val PaperColors = listOf(SignalColors.Flame, Color(0xFF8FA8F5), SignalColors.Money, SignalColors.MoneyOnDark)

private class Piece(random: Random) {
    val angle = (-PI / 2 + (random.nextDouble() - 0.5) * PI * 1.1).toFloat()
    val speed = 260f + random.nextFloat() * 520f
    val color = PaperColors[random.nextInt(PaperColors.size)]
    val size = 7f + random.nextFloat() * 7f
    val spin = (random.nextFloat() - 0.5f) * 900f
    val flip = 4f + random.nextFloat() * 8f
    val sway = random.nextFloat() * 6.28f
}

/** Una sola explosión de papelitos. No recibe toques: los botones siguen funcionando. */
@Composable
fun Confetti(modifier: Modifier = Modifier, originY: Float = 0.34f) {
    val pieces = remember { Random(System.nanoTime()).let { random -> List(PIECES) { Piece(random) } } }
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, tween((DURATION_SECONDS * 1000).toInt(), easing = LinearEasing))
    }

    Canvas(modifier) {
        if (progress.value >= 1f) return@Canvas
        val t = progress.value * DURATION_SECONDS
        val fade = ((1f - progress.value) / 0.25f).coerceIn(0f, 1f)
        // El aire frena el impulso inicial y después caen despacio, como el papel.
        val push = (1f - 1f / (1f + 2.6f * t)) / 2.6f * 1.9f

        pieces.forEach { piece ->
            val x = size.width / 2 + (cos(piece.angle) * piece.speed * push + sin(t * 3f + piece.sway) * 10f).dp.toPx()
            val y = size.height * originY + (sin(piece.angle) * piece.speed * push + 95f * t * t).dp.toPx()
            val flip = abs(cos(t * piece.flip + piece.sway)).coerceAtLeast(0.15f)
            val side = piece.size.dp.toPx()

            withTransform({
                translate(x, y)
                rotate(piece.spin * t, Offset.Zero)
                scale(1f, flip, Offset.Zero)
            }) {
                drawRect(piece.color, Offset(-side / 2, -side / 3), Size(side, side * 0.66f), alpha = fade)
            }
        }
    }
}
