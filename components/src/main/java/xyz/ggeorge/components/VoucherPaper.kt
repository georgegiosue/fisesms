package xyz.ggeorge.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp
import xyz.ggeorge.theme.SignalColors
import kotlin.math.sin
import kotlin.random.Random

private const val SHADOW_LAYERS = 10
private const val GRAIN_SIZE = 192

/**
 * El papel del vale: blanco, con algo de grano y un doblez, desprendido por la izquierda, con las
 * franjas del rollo en ese borde y las marcas negras de la impresora en el derecho.
 */
internal fun Modifier.voucherPaper(): Modifier = drawWithCache {
    val paper = tornPaper(size, tooth = 3.dp.toPx(), depth = 1.6.dp.toPx())
    val (w, h) = size
    // La luz viene de arriba a la izquierda, como en una mesa.
    val light = Brush.linearGradient(
        0f to Color.White,
        0.55f to SignalColors.Paper,
        1f to Color(0xFFE9ECF3),
        start = Offset.Zero,
        end = Offset(w, h)
    )
    // Un doblez casi vertical: una cara recibe luz y la otra queda en sombra.
    val fold = Brush.linearGradient(
        0.00f to Color.Transparent,
        0.44f to Color(0x0A1A2340),
        0.50f to Color(0x1C1A2340),
        0.505f to Color(0xE6FFFFFF),
        0.56f to Color(0x59FFFFFF),
        1.00f to Color.Transparent,
        start = Offset(w * 0.52f, 0f),
        end = Offset(w * 0.86f, h * 0.10f)
    )
    val grain = ShaderBrush(ImageShader(paperGrain, TileMode.Repeated, TileMode.Repeated))

    onDrawBehind {
        // Se dibuja a mano: Android no da sombra a un contorno irregular en versiones antiguas.
        repeat(SHADOW_LAYERS) { layer ->
            translate(left = (layer * 0.18f).dp.toPx(), top = (1 + layer).dp.toPx() * 0.85f) {
                drawPath(paper, Color(0xFF1A2340), alpha = 0.024f)
            }
        }
        drawPath(paper, light)
        clipPath(paper) {
            drawRect(fold)
            drawRect(grain)

            val stripes = listOf(Color(0xFF3F7FC4), Color(0xFF23407F), Color(0xFF63B04A))
            stripes.forEachIndexed { index, color ->
                drawRect(
                    color = color,
                    topLeft = Offset(0f, h * 0.55f + index * 6.5.dp.toPx()),
                    size = Size(11.dp.toPx(), 4.5.dp.toPx()),
                    alpha = 0.85f
                )
            }
        }
        // El canto del papel.
        drawPath(paper, Color(0xFF1A2340), alpha = 0.10f, style = Stroke(0.6.dp.toPx()))

        repeat(5) { index ->
            // La última va separada de las demás.
            val y = 16 + index * 15 + if (index == 4) 9 else 0
            drawRect(
                color = PrintInk,
                topLeft = Offset(w - (12.5f + index % 2 * 0.4f).dp.toPx(), y.dp.toPx()),
                size = Size(1.6.dp.toPx(), (if (index == 3) 8.5f else 10f).dp.toPx())
            )
        }
    }
}

/** Motas y fibras apenas visibles. Es una sola imagen pequeña que se repite en todos los vales. */
private val paperGrain: ImageBitmap by lazy {
    val random = Random(7)
    ImageBitmap(GRAIN_SIZE, GRAIN_SIZE).also { image ->
        val canvas = Canvas(image)
        val paint = Paint().apply { strokeWidth = 1f }
        repeat(5200) {
            val at = Offset(random.nextFloat() * GRAIN_SIZE, random.nextFloat() * GRAIN_SIZE)
            paint.color = if (random.nextBoolean()) Color.White.copy(alpha = 0.35f)
            else Color(0xFF3A4260).copy(alpha = 0.02f + random.nextFloat() * 0.035f)
            canvas.drawCircle(at, 0.6f + random.nextFloat() * 0.9f, paint)
        }
        repeat(70) {
            val from = Offset(random.nextFloat() * GRAIN_SIZE, random.nextFloat() * GRAIN_SIZE)
            paint.color = Color(0xFF3A4260).copy(alpha = 0.05f)
            canvas.drawLine(from, from + Offset(random.nextFloat() * 14f - 7f, random.nextFloat() * 10f - 5f), paint)
        }
    }
}

/** Tres lados casi rectos y el izquierdo con los dientes desiguales de la perforación. */
private fun tornPaper(size: Size, tooth: Float, depth: Float) = Path().apply {
    val (w, h) = size
    moveTo(depth, 0f)
    lineTo(w * 0.6f, depth * 0.5f)
    lineTo(w - depth, depth * 1.6f)
    lineTo(w, h * 0.5f)
    lineTo(w - depth * 0.6f, h - depth * 0.6f)
    lineTo(w * 0.4f, h)
    lineTo(depth, h - depth)
    var y = h - depth
    var index = 0
    while (y > tooth) {
        y -= tooth
        // Desigual pero siempre igual: el papel no cambia de forma al animarse.
        lineTo(depth * (0.5f + 0.5f * sin(index * 2.4f + sin(index * 0.7f) * 2f)), y)
        index++
    }
    close()
}
