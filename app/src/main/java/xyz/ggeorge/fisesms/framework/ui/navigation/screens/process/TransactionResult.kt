package xyz.ggeorge.fisesms.framework.ui.navigation.screens.process

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import xyz.ggeorge.theme.FiseSuccessfullColorDark
import xyz.ggeorge.theme.FiseSuccessfullColorLight
import xyz.ggeorge.theme.FiseWasProcessedColorDark
import xyz.ggeorge.theme.FiseWasProcessedColorLight
import xyz.ggeorge.theme.FiseWrongColorDark
import xyz.ggeorge.theme.FiseWrongColorLight

/** Resultado a pantalla completa, como un comprobante, con los botones siempre a la vista. */
@Composable
fun TransactionResultScreen(
    outcome: TransactionOutcome,
    onClose: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onClose)

    val accent by animateColorAsState(outcome.kind.accentColor(), label = "acento")
    val surface = MaterialTheme.colorScheme.surface

    Surface(
        modifier = modifier.fillMaxSize(),
        color = accent.copy(alpha = 0.16f).compositeOver(surface),
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(
            modifier = Modifier
                .safeDrawingPadding()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Cabe sin desplazarse; el scroll es solo para letra muy grande o pantalla horizontal.
            Box(
                modifier = Modifier
                    .weight(1f)
                    .widthIn(max = 480.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .semantics { liveRegion = LiveRegionMode.Assertive },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    OutcomeBadge(outcome.kind, accent)
                    Spacer(Modifier.height(20.dp))
                    Text(
                        text = outcome.title,
                        fontSize = 30.sp,
                        lineHeight = 36.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(20.dp))
                    Ticket(outcome, accent)
                }
            }

            Spacer(Modifier.height(16.dp))
            Column(modifier = Modifier.widthIn(max = 480.dp)) {
                if (outcome.canRetry) {
                    MainButton("Intentar de nuevo", accent, onRetry)
                    TextButton(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(vertical = 16.dp),
                        onClick = onClose
                    ) {
                        Text(
                            text = outcome.closeLabel,
                            fontSize = 20.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                } else {
                    MainButton(outcome.closeLabel, accent, onClose)
                }
            }
        }
    }
}

/** Resumen de una línea para la pantalla principal; al tocarlo se abre el resultado completo. */
@Composable
fun LastTransactionCard(
    outcome: TransactionOutcome,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = outcome.kind.accentColor()

    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = accent.copy(alpha = 0.12f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(shape = CircleShape, color = accent, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = outcome.kind.icon,
                    contentDescription = null,
                    tint = accent.contentColor(),
                    modifier = Modifier.padding(7.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Último vale",
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = outcome.amount ?: outcome.title,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = "Ver detalle",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun MainButton(label: String, accent: Color, onClick: () -> Unit) {
    Button(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        contentPadding = PaddingValues(vertical = 18.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = accent,
            contentColor = accent.contentColor()
        ),
        onClick = onClick
    ) {
        Text(text = label, fontSize = 22.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun OutcomeBadge(kind: OutcomeKind, accent: Color) {
    if (kind == OutcomeKind.WAITING) {
        CircularProgressIndicator(
            modifier = Modifier.size(96.dp),
            color = accent,
            trackColor = accent.copy(alpha = 0.2f),
            strokeWidth = 9.dp,
            strokeCap = StrokeCap.Round
        )
        return
    }

    val scale = remember(kind) { Animatable(0.4f) }
    LaunchedEffect(kind) {
        scale.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow))
    }
    Surface(
        modifier = Modifier
            .size(96.dp)
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            },
        shape = CircleShape,
        color = accent
    ) {
        Icon(
            imageVector = kind.icon,
            contentDescription = null,
            tint = accent.contentColor(),
            modifier = Modifier.padding(18.dp)
        )
    }
}

/** Comprobante: arriba lo importante y, tras la línea de corte, los datos del vale. */
@Composable
private fun Ticket(outcome: TransactionOutcome, accent: Color) {
    val hasDetails = outcome.details.isNotEmpty()
    val paper = MaterialTheme.colorScheme.surface

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = if (hasDetails) TicketHalfShape(isTop = true) else RoundedCornerShape(TicketCorner),
        color = paper
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (outcome.amount != null) {
                // Se encoge si no cabe: con la letra del sistema al máximo no debe partirse.
                BasicText(
                    text = outcome.amount,
                    maxLines = 1,
                    autoSize = TextAutoSize.StepBased(minFontSize = 24.sp, maxFontSize = 54.sp),
                    style = TextStyle(
                        color = accent,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                )
            }
            Text(
                text = outcome.message,
                fontSize = 20.sp,
                lineHeight = 28.sp,
                textAlign = TextAlign.Center
            )
        }
    }

    if (hasDetails) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = TicketHalfShape(isTop = false),
            color = paper
        ) {
            Box {
                val line = MaterialTheme.colorScheme.outlineVariant
                Canvas(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = TicketNotch + 8.dp)
                        .height(2.dp)
                ) {
                    drawLine(
                        color = line,
                        start = Offset(0f, 0f),
                        end = Offset(size.width, 0f),
                        strokeWidth = 2.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx()))
                    )
                }
                Column(
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    outcome.details.forEach { (label, value) -> DetailRow(label, value) }
                }
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 18.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f)
        )
    }
}

private val TicketCorner = 28.dp
private val TicketNotch = 14.dp

/** Mitad de un comprobante: esquinas redondeadas por fuera y muescas en la línea de corte. */
private class TicketHalfShape(
    private val isTop: Boolean,
    private val corner: Dp = TicketCorner,
    private val notch: Dp = TicketNotch
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val c = with(density) { corner.toPx() }
        val n = with(density) { notch.toPx() }
        val w = size.width
        val h = size.height

        val path = Path()
        if (isTop) {
            path.arcTo(Rect(0f, 0f, 2 * c, 2 * c), 180f, 90f, forceMoveTo = true)
            path.arcTo(Rect(w - 2 * c, 0f, w, 2 * c), 270f, 90f, forceMoveTo = false)
            path.arcTo(Rect(w - n, h - n, w + n, h + n), 270f, -90f, forceMoveTo = false)
            path.arcTo(Rect(-n, h - n, n, h + n), 0f, -90f, forceMoveTo = false)
        } else {
            path.arcTo(Rect(-n, -n, n, n), 90f, -90f, forceMoveTo = true)
            path.arcTo(Rect(w - n, -n, w + n, n), 180f, -90f, forceMoveTo = false)
            path.arcTo(Rect(w - 2 * c, h - 2 * c, w, h), 0f, 90f, forceMoveTo = false)
            path.arcTo(Rect(0f, h - 2 * c, 2 * c, h), 90f, 90f, forceMoveTo = false)
        }
        path.close()
        return Outline.Generic(path)
    }
}

private val OutcomeKind.icon: ImageVector
    get() = when (this) {
        OutcomeKind.WAITING -> Icons.Rounded.Schedule
        OutcomeKind.SUCCESS -> Icons.Rounded.Check
        OutcomeKind.WARNING -> Icons.Rounded.PriorityHigh
        OutcomeKind.ERROR -> Icons.Rounded.Close
    }

@Composable
private fun OutcomeKind.accentColor(): Color {
    val isDark = isSystemInDarkTheme()
    return when (this) {
        OutcomeKind.WAITING -> MaterialTheme.colorScheme.primary
        OutcomeKind.SUCCESS -> if (isDark) FiseSuccessfullColorDark else FiseSuccessfullColorLight
        OutcomeKind.WARNING -> if (isDark) FiseWasProcessedColorDark else FiseWasProcessedColorLight
        OutcomeKind.ERROR -> if (isDark) FiseWrongColorDark else FiseWrongColorLight
    }
}

/** En modo oscuro los acentos son claros y necesitan texto oscuro encima. */
private fun Color.contentColor(): Color = if (luminance() > 0.35f) Color(0xFF1A1C19) else Color.White
