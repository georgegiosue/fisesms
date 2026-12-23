package xyz.ggeorge.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

private val TailHeight = 9.dp

/**
 * Globo con lo que dice el agente. Parece vidrio claro pero es opaco: sin desenfoque (API 31), lo de
 * debajo se mezclaría con las letras.
 *
 * @param tailShift distancia en píxeles de la punta al centro del globo.
 * @param isTailUp la punta sale por arriba; si no, por abajo.
 */
@Composable
fun SpeechBubble(
    tailShift: Float,
    isTailUp: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val isDark = isSystemInDarkTheme()
    val shape = BubbleShape(tailShift, isTailUp)
    val glass = if (isDark) listOf(Color(0xFF2C3A5E), Color(0xFF212C4A)) else listOf(Color.White, Color(0xFFEAF2FF))
    val rim = if (isDark) listOf(Color(0x66BFD6FF), Color(0x1FBFD6FF)) else listOf(Color.White, Color(0xFFD6E3FC))
    val shade = if (isDark) Color.Black else Color(0xFF3B5FC0)

    Box(
        modifier = modifier
            .shadow(14.dp, shape, clip = false, ambientColor = shade, spotColor = shade)
            .background(Brush.verticalGradient(glass), shape)
            .border(1.dp, Brush.verticalGradient(rim), shape)
            .clip(shape)
            .padding(top = if (isTailUp) TailHeight else 0.dp, bottom = if (isTailUp) 0.dp else TailHeight)
    ) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface, content = content)
    }
}

/** Rectángulo muy redondeado con una punta que nace en curva, sin ángulos. */
private data class BubbleShape(val tailShift: Float, val isTailUp: Boolean) : Shape {

    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        fun Dp.px() = value * density.density
        val height = TailHeight.px()
        val half = 15.dp.px()
        val radius = minOf(28.dp.px(), (size.height - height) / 2)
        val top = if (isTailUp) height else 0f
        val bottom = if (isTailUp) size.height else size.height - height

        val reach = (size.width / 2 - radius - half).coerceAtLeast(0f)
        val x = size.width / 2 + tailShift.coerceIn(-reach, reach)
        // Entra un poco en el globo para que la unión no deje una línea.
        val base = if (isTailUp) top + 1f else bottom - 1f
        val tip = if (isTailUp) 0f else size.height
        val round = 2.5.dp.px()
        val nearTip = if (isTailUp) tip + round * 0.6f else tip - round * 0.6f

        val tail = Path().apply {
            moveTo(x - half, base)
            cubicTo(x - half * 0.45f, base, x - half * 0.35f, nearTip, x - round, nearTip)
            quadraticTo(x, tip, x + round, nearTip)
            cubicTo(x + half * 0.35f, nearTip, x + half * 0.45f, base, x + half, base)
            close()
        }
        val body = Path().apply {
            addRoundRect(RoundRect(0f, top, size.width, bottom, CornerRadius(radius)))
        }
        return Outline.Generic(Path.combine(PathOperation.Union, body, tail))
    }
}
