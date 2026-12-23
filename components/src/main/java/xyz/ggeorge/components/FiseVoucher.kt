package xyz.ggeorge.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseInOutCubic
import androidx.compose.animation.core.EaseInOutSine
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import xyz.ggeorge.core.domain.Fise
import xyz.ggeorge.theme.HandwritingFont
import xyz.ggeorge.theme.SignalColors

/** Tinta del bolígrafo con el que el agente completa el vale. */
internal val Pen = Color(0xFF2433A8)

/** Negro de impresora térmica: nunca llega a ser puro. */
internal val PrintInk = Color(0xFF23252C)
private val PrintBlue = Color(0xFF2F63B5)

private const val BLANK_CODE = "__-__-__-______-_"

enum class VoucherPhase { SENDING, CHECKING, DONE }

/** Cómo reacciona el vale al recibir la respuesta. */
enum class VoucherReaction { NONE, JUMP, SHAKE }

/**
 * Dibujo del vale impreso que trae el beneficiario, con el DNI y el código en el mismo sitio, para
 * que se puedan comparar de un vistazo. Toda la espera se cuenta en el papel: flota al enviarse, un
 * recuadro va de un número al otro mientras el banco lo revisa y, con la respuesta, se anota a mano
 * la fecha del canje, como hacen los agentes, y aparece una etiqueta con el resultado.
 *
 * @param coupon null si no se conocen los datos: los números quedan en blanco.
 * @param mark null mientras no haya resultado.
 * @param redeemedOn fecha del canje ya escrita ("26/02/22"); null si no se canjeó.
 * @param compact quita los renglones de relleno, para pantallas bajas.
 * @param animateMark false para un vale ya resuelto de antes: aparece con todo puesto.
 * @param tilt inclinación del papel, en grados.
 * @param amount valor impreso; null si no se conoce.
 * @param onMarked se llama cuando aparece la etiqueta.
 */
@Composable
fun FiseVoucher(
    coupon: Fise.ToSend?,
    phase: VoucherPhase,
    mark: VoucherMark?,
    modifier: Modifier = Modifier,
    redeemedOn: String? = null,
    reaction: VoucherReaction = VoucherReaction.NONE,
    compact: Boolean = false,
    animateMark: Boolean = true,
    tilt: Float = -1.2f,
    amount: Double? = null,
    onMarked: () -> Unit = {}
) {
    // Bajan a 0 poco a poco: así el vale se asienta en vez de detenerse en seco.
    val sending = animateFloatAsState(if (phase == VoucherPhase.SENDING) 1f else 0f, tween(400), label = "envío")
    val checking = animateFloatAsState(if (phase == VoucherPhase.CHECKING) 1f else 0f, tween(400), label = "revisión")
    val isMoving by remember { derivedStateOf { sending.value > 0.01f || checking.value > 0.01f } }
    val motion = if (isMoving) rememberWaitingMotion() else null

    val start = if (animateMark) 0f else 1f
    val isDone = phase == VoucherPhase.DONE
    val writing = remember(isDone, mark) { Animatable(start) }
    val pop = remember(isDone, mark) { Animatable(start) }
    val jump = remember(isDone, mark) { Animatable(0f) }
    val shake = remember(isDone, mark) { Animatable(0f) }
    var bounds by remember { mutableStateOf(VoucherBounds()) }
    val haptics = LocalHapticFeedback.current
    val currentOnMarked by rememberUpdatedState(onMarked)

    LaunchedEffect(isDone, mark) {
        if (!isDone || !animateMark) return@LaunchedEffect
        delay(400)
        if (redeemedOn != null) writing.animateTo(1f, tween(650, easing = LinearEasing))
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        currentOnMarked()
        launch { pop.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow)) }
        when (reaction) {
            VoucherReaction.JUMP -> {
                jump.animateTo(1f, tween(170, easing = EaseOutCubic))
                jump.animateTo(0f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow))
            }

            VoucherReaction.SHAKE ->
                listOf(-1f, 1f, -0.7f, 0.7f, -0.35f, 0f).forEach { shake.animateTo(it, tween(65)) }

            VoucherReaction.NONE -> {}
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                val lift = sending.value * (motion?.lift?.value ?: 0f) + jump.value
                translationX = shake.value * 12.dp.toPx()
                translationY = -lift * 14.dp.toPx()
                rotationZ = tilt + shake.value * 1.5f - lift * 1.2f
            }
    ) {
        VoucherContent(
            coupon = coupon,
            redeemedOn = redeemedOn,
            compact = compact,
            written = { writing.value },
            modifier = Modifier
                .voucherPaper()
                .drawBehind { drawFocus(bounds, motion?.focus?.value ?: 0f, checking.value) },
            amount = amount,
            onBoundsChange = { bounds = it(bounds) }
        )
        if (mark != null) VoucherPill(
            mark = mark,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                // Cuelga del borde para no tapar la fecha.
                .offset(x = 4.dp, y = 18.dp)
                .graphicsLayer {
                    alpha = pop.value.coerceIn(0f, 1f)
                    scaleX = lerp(0.6f, 1f, pop.value)
                    scaleY = lerp(0.6f, 1f, pop.value)
                    // Recta aunque el papel esté torcido.
                    rotationZ = -tilt
                }
                // El título de la pantalla ya dice lo mismo.
                .clearAndSetSemantics { }
        )
    }
}

/**
 * Las mismas líneas del vale real y en el mismo orden. El DNI impreso sale tapado, y el agente
 * escribe el completo a mano al pie, encima de la marca. No lleva nombre, zona ni vencimiento, que la
 * app no conoce, ni el logo de ninguna distribuidora.
 */
@Composable
private fun VoucherContent(
    coupon: Fise.ToSend?,
    redeemedOn: String?,
    amount: Double?,
    compact: Boolean,
    written: () -> Float,
    onBoundsChange: (update: (VoucherBounds) -> VoucherBounds) -> Unit,
    modifier: Modifier = Modifier
) {
    var paper by remember { mutableStateOf<LayoutCoordinates?>(null) }
    fun Modifier.track(update: VoucherBounds.(Rect) -> VoucherBounds) = onGloballyPositioned { number ->
        paper?.takeIf { it.isAttached }?.let { sheet ->
            val rect = sheet.localBoundingBoxOf(number, clipBounds = false)
            onBoundsChange { it.update(rect) }
        }
    }

    Column(
        modifier = modifier
            .onPlaced { paper = it }
            .fillMaxWidth()
            .padding(horizontal = 22.dp)
            // La etiqueta crece con la letra del sistema: sin este margen taparía la fecha.
            .padding(top = 14.dp, bottom = 18.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (!compact) {
            Printed("Le recordamos que su vale digital FISE puede canjearlo en", isHeading = true)
            Printed("cualquiera de los agentes autorizados de su localidad", isHeading = true)
        }
        Printed("DNI: ****${coupon?.dni?.takeLast(4) ?: "****"}", maxSize = 15)
        Printed("Vale Digital FISE:", maxSize = 16, weight = FontWeight.Bold)
        Printed(
            text = coupon?.let { Fise.ToSend.formatCode(it.code) } ?: BLANK_CODE,
            maxSize = 30,
            weight = FontWeight.Bold,
            isRead = coupon != null,
            modifier = Modifier.track { copy(code = it) }
        )
        if (!compact) {
            Printed("Valor de Descuento FISE: S/.${amount?.let(::printedAmount) ?: " ______"}", maxSize = 13)
            Printed("Listado de agentes Autorizados en la Pág. Web", maxSize = 12)
            Printed("PARA REALIZAR EL CANJE SE DEBE VERIFICAR OBLIGATORIAMENTE EL DNI", weight = FontWeight.Bold)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, start = 2.dp, end = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Printed("FISE", maxSize = 19, weight = FontWeight.Black, color = PrintBlue)
                Printed("Vale de descuento para balón de gas", maxSize = 11, color = PrintBlue.copy(alpha = 0.75f))
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .offset(y = if (compact) 0.dp else (-5).dp)
                .graphicsLayer { rotationZ = -1.5f },
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Handwriting(
                text = coupon?.dni.orEmpty(),
                description = coupon?.let { "DNI ${it.dni}" }.orEmpty(),
                modifier = Modifier.track { copy(dni = it) }
            )
            if (redeemedOn != null) Handwriting(
                text = redeemedOn,
                description = "Canjeado el $redeemedOn",
                modifier = Modifier.drawWithContent {
                    clipRect(right = size.width * written()) { this@drawWithContent.drawContent() }
                }
            )
        }
    }
}

private fun printedAmount(amount: Double) = String.format(Locale.US, "%.2f", amount)

/**
 * Una línea impresa. Nunca se parte: un código en dos líneas no se puede comparar con el del papel.
 * Solo se leen en voz alta los números que importan ([isRead]).
 */
@Composable
private fun Printed(
    text: String,
    modifier: Modifier = Modifier,
    maxSize: Int = 11,
    weight: FontWeight = FontWeight.Normal,
    color: Color = PrintInk,
    isHeading: Boolean = false,
    isRead: Boolean = false
) {
    BasicText(
        text = text,
        modifier = if (isRead) modifier else modifier.clearAndSetSemantics { },
        maxLines = 1,
        softWrap = false,
        autoSize = TextAutoSize.StepBased(minFontSize = 5.sp, maxFontSize = maxSize.sp),
        style = TextStyle(
            color = color,
            fontWeight = if (isHeading) FontWeight.Black else weight,
            fontStyle = if (isHeading) FontStyle.Italic else FontStyle.Normal,
            // La tinta se corre un poco, sobre todo en la cabecera.
            shadow = Shadow(color.copy(alpha = 0.45f), Offset(0.6f, 0.4f), if (isHeading) 2.5f else 1.2f)
        )
    )
}

@Composable
private fun RowScope.Handwriting(text: String, description: String, modifier: Modifier) {
    // Cada número ocupa como mucho media línea; con letra grande se ajusta en vez de cortarse.
    Box(Modifier.weight(1f)) {
        BasicText(
            text = text,
            maxLines = 1,
            softWrap = false,
            autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = 27.sp),
            style = TextStyle(color = Pen, fontFamily = HandwritingFont, fontWeight = FontWeight.Bold),
            modifier = modifier.semantics { contentDescription = description }
        )
    }
}

/** Dónde quedó cada número dentro del papel. */
private data class VoucherBounds(val code: Rect = Rect.Zero, val dni: Rect = Rect.Zero)

/** Recuadro suave que se desliza del código al DNI y vuelve: lo que el banco está comparando. */
private fun DrawScope.drawFocus(bounds: VoucherBounds, position: Float, visibility: Float) {
    if (visibility <= 0f || bounds.code.isEmpty || bounds.dni.isEmpty) return
    val area = lerp(bounds.code, bounds.dni, position).inflate(5.dp.toPx())
    val corner = CornerRadius(10.dp.toPx())
    drawRoundRect(SignalColors.Flame, area.topLeft, area.size, corner, alpha = 0.10f * visibility)
    drawRoundRect(
        SignalColors.Flame, area.topLeft, area.size, corner,
        style = Stroke(2.dp.toPx()), alpha = 0.65f * visibility
    )
}

private class WaitingMotion(val lift: State<Float>, val focus: State<Float>)

@Composable
private fun rememberWaitingMotion(): WaitingMotion {
    val transition = rememberInfiniteTransition(label = "esperando")
    return WaitingMotion(
        lift = transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(900, easing = EaseInOutSine), RepeatMode.Reverse),
            label = "flota"
        ),
        focus = transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            // Se detiene en cada número y se desliza hasta el otro.
            animationSpec = infiniteRepeatable(
                keyframes {
                    durationMillis = 1700
                    0f at 500 using EaseInOutCubic
                    1f at 1200
                },
                RepeatMode.Reverse
            ),
            label = "recuadro"
        )
    )
}
