package xyz.ggeorge.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import xyz.ggeorge.theme.MoneyLineOnDark
import xyz.ggeorge.theme.SignalColors
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

data class ChartPoint(val time: Long, val value: Double)

/** Con más puntos que estos, marcarlos todos ensucia la línea. */
private const val MAX_MARKERS = 14

/**
 * Evolución de un valor en el tiempo. Al tocar o arrastrar se elige el punto más cercano; quien la
 * usa muestra su valor aparte, en grande, en lugar de un globo pequeño bajo el dedo.
 *
 * @param points al menos dos, del más antiguo al más reciente.
 */
@Composable
fun LineChart(
    points: List<ChartPoint>,
    selected: Int,
    onSelect: (Int) -> Unit,
    valueLabel: (Double) -> String,
    dateLabel: (Long) -> String,
    description: String,
    modifier: Modifier = Modifier
) {
    val line = if (isSystemInDarkTheme()) MoneyLineOnDark else SignalColors.Money
    val surface = MaterialTheme.colorScheme.surface
    val grid = MaterialTheme.colorScheme.outlineVariant
    val crosshair = MaterialTheme.colorScheme.outline
    val textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
    val measurer = rememberTextMeasurer()

    val ticks = remember(points) { axisTicks(points.minOf { it.value }, points.maxOf { it.value }) }
    val tickLabels = remember(ticks, textStyle, LocalDensity.current) {
        ticks.map { measurer.measure(valueLabel(it), textStyle) }
    }
    val axisWidth = tickLabels.maxOf { it.size.width }

    val reveal = remember(points) { Animatable(0f) }
    LaunchedEffect(points) { reveal.animateTo(1f, tween(800, easing = EaseOutCubic)) }

    val currentOnSelect by rememberUpdatedState(onSelect)
    val gap = 10.dp
    val edge = 10.dp

    fun fraction(point: ChartPoint): Float {
        val span = points.last().time - points.first().time
        return if (span <= 0) points.indexOf(point) / points.lastIndex.toFloat()
        else (point.time - points.first().time) / span.toFloat()
    }

    fun PointerInputScope.nearest(x: Float): Int {
        val left = axisWidth + gap.toPx()
        val position = (x - left) / (size.width - left - edge.toPx())
        return points.indices.minBy { abs(fraction(points[it]) - position) }
    }

    Canvas(
        modifier = modifier
            .semantics { contentDescription = description }
            .pointerInput(points, axisWidth) {
                detectTapGestures { currentOnSelect(nearest(it.x)) }
            }
            .pointerInput(points, axisWidth) {
                detectHorizontalDragGestures { change, _ -> currentOnSelect(nearest(change.position.x)) }
            }
    ) {
        val labelHeight = tickLabels.first().size.height
        val left = axisWidth + gap.toPx()
        val right = size.width - edge.toPx()
        val top = labelHeight / 2f + 4.dp.toPx()
        val bottom = size.height - labelHeight - 12.dp.toPx()

        fun y(value: Double) =
            bottom - ((value - ticks.first()) / (ticks.last() - ticks.first())).toFloat() * (bottom - top)

        fun offset(point: ChartPoint) = Offset(left + fraction(point) * (right - left), y(point.value))

        ticks.forEachIndexed { index, tick ->
            val label = tickLabels[index]
            drawLine(grid, Offset(left, y(tick)), Offset(size.width, y(tick)), 1f)
            drawText(label, topLeft = Offset(axisWidth - label.size.width.toFloat(), y(tick) - labelHeight / 2f))
        }

        val first = measurer.measure(dateLabel(points.first().time), textStyle)
        val last = measurer.measure(dateLabel(points.last().time), textStyle)
        val datesTop = size.height - labelHeight
        drawText(last, topLeft = Offset(size.width - last.size.width, datesTop))
        if (left + first.size.width + gap.toPx() < size.width - last.size.width) {
            drawText(first, topLeft = Offset(left, datesTop))
        }

        val offsets = points.map(::offset)
        val path = Path().apply {
            moveTo(offsets.first().x, offsets.first().y)
            offsets.drop(1).forEach { lineTo(it.x, it.y) }
        }
        val area = Path().apply {
            addPath(path)
            lineTo(offsets.last().x, bottom)
            lineTo(offsets.first().x, bottom)
            close()
        }
        val chosen = offsets.getOrNull(selected)

        clipRect(right = left - edge.toPx() + (size.width - left + edge.toPx()) * reveal.value) {
            drawPath(area, line.copy(alpha = 0.10f))
            chosen?.let { drawLine(crosshair, Offset(it.x, top), Offset(it.x, bottom), 1.dp.toPx()) }
            drawPath(path, line, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            offsets.forEachIndexed { index, center ->
                val isChosen = index == selected
                if (!isChosen && points.size > MAX_MARKERS) return@forEachIndexed
                val radius = if (isChosen) 7.dp.toPx() else 4.dp.toPx()
                drawCircle(surface, radius + 2.dp.toPx(), center)
                drawCircle(line, radius, center)
            }
        }
    }
}

/** De 2 a 5 valores redondos que abarcan de [min] a [max]. */
internal fun axisTicks(min: Double, max: Double): List<Double> {
    val range = (max - min).takeIf { it > 0 } ?: maxOf(abs(max) * 0.2, 10.0)
    val rough = range / 2
    val magnitude = 10.0.pow(floor(log10(rough)))
    val step = listOf(1.0, 2.0, 5.0, 10.0).first { it * magnitude >= rough * 0.999 } * magnitude
    val start = floor(min / step).toLong()
    val end = maxOf(ceil(max / step).toLong(), start + 1)
    return (start..end).map { it * step }
}
