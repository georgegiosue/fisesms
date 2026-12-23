package xyz.ggeorge.fisesms.framework.ui.navigation.screens.process

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import xyz.ggeorge.components.ButtonLabel
import xyz.ggeorge.components.Confetti
import xyz.ggeorge.components.FiseVoucher
import xyz.ggeorge.components.VoucherReaction
import xyz.ggeorge.components.VoucherRow
import xyz.ggeorge.core.domain.Fise
import xyz.ggeorge.core.domain.FiseAgent
import xyz.ggeorge.core.util.formatSoles
import xyz.ggeorge.fisesms.framework.ui.lib.HANDWRITTEN_DATE
import xyz.ggeorge.fisesms.framework.ui.lib.formatDate
import xyz.ggeorge.theme.SignalColors

/**
 * Resultado a pantalla completa y sin adornos: el vale, qué pasó y un botón. El color queda
 * solo en la etiqueta del vale y en el monto.
 *
 * @param isBeingTold el agente lo está contando: no se cierra sola mientras tanto.
 */
@Composable
fun TransactionResultScreen(
    outcome: TransactionOutcome,
    onClose: () -> Unit,
    onRetry: () -> Unit,
    onClaimAgent: (FiseAgent) -> Unit,
    modifier: Modifier = Modifier,
    isNew: Boolean = false,
    isBeingTold: Boolean = false
) {
    BackHandler(onBack = onClose)

    // Quien toca la pantalla la está mirando: ya la cerrará.
    var isTouched by remember(outcome.coupon) { mutableStateOf(false) }
    if (isNew && outcome.canCloseItself && !isTouched && !isBeingTold) CloseAfterReading(onClose)

    // El confeti sale una vez por canje: verlo al repasar un vale viejo haría pensar que volvió a
    // ingresar dinero. Se guarda para no repetirlo al girar la pantalla.
    var hasCelebrated by rememberSaveable(outcome.coupon?.code) { mutableStateOf(false) }
    var showConfetti by remember(outcome.coupon) { mutableStateOf(false) }
    val amountScale = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()

    Surface(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(outcome.coupon) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    isTouched = true
                }
            }
    ) {
        Column(
            modifier = Modifier
                .safeDrawingPadding()
                .padding(vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            BoxWithConstraints(modifier = Modifier.weight(1f)) {
                val isShort = maxHeight < 560.dp

                // Cabe sin desplazarse; el scroll es solo para letra muy grande o pantalla horizontal.
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .heightIn(min = maxHeight)
                        .widthIn(max = 480.dp)
                        .padding(horizontal = 24.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    // El vale va arriba: el aviso del SMS entrante tapa esa zona unos segundos, y no
                    // debe esconder el monto.
                    if (outcome.coupons.isNotEmpty()) SeveralVouchers(
                        coupons = outcome.coupons,
                        modifier = Modifier.padding(bottom = if (isShort) 12.dp else 24.dp)
                    ) else FiseVoucher(
                        coupon = outcome.coupon,
                        phase = outcome.phase,
                        mark = outcome.mark,
                        redeemedOn = outcome.redeemedOn,
                        amount = outcome.amount,
                        reaction = when (outcome.kind) {
                            OutcomeKind.SUCCESS -> VoucherReaction.JUMP
                            OutcomeKind.ERROR -> VoucherReaction.SHAKE
                            else -> VoucherReaction.NONE
                        },
                        compact = isShort,
                        onMarked = {
                            if (outcome.kind == OutcomeKind.SUCCESS && isNew && !hasCelebrated) {
                                hasCelebrated = true
                                showConfetti = true
                                scope.launch {
                                    amountScale.animateTo(1.12f, tween(160))
                                    amountScale.animateTo(1f, spring(Spring.DampingRatioMediumBouncy))
                                }
                            }
                        },
                        modifier = Modifier.padding(top = 24.dp, bottom = if (isShort) 20.dp else 32.dp)
                    )
                    AnimatedContent(
                        targetState = outcome,
                        contentKey = { it.title },
                        transitionSpec = {
                            fadeIn(tween(220, delayMillis = 120)) togetherWith fadeOut(tween(120))
                        },
                        label = "texto"
                    ) { shown ->
                        OutcomeText(
                            outcome = shown,
                            isShort = isShort,
                            amountModifier = Modifier.graphicsLayer {
                                scaleX = amountScale.value
                                scaleY = amountScale.value
                                transformOrigin = TransformOrigin(0f, 0.6f)
                            }
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .widthIn(max = 480.dp)
                    .padding(start = 24.dp, end = 24.dp, top = 20.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // Con un toque queda guardado, sin tener que escribirlo en Ajustes.
                outcome.unknownAgent?.let { agent ->
                    SecondaryButton("El ${agent.label} es mío") { onClaimAgent(agent) }
                }
                if (outcome.canRetry) {
                    MainButton("Intentar de nuevo", onRetry)
                    SecondaryButton(outcome.closeLabel, onClose)
                } else {
                    MainButton(outcome.closeLabel, onClose)
                }
            }
        }
        if (showConfetti) Confetti(Modifier.fillMaxSize())
    }
}

/**
 * Cierra el resultado cuando ya dio tiempo a verlo; el vale sigue dibujado en Procesar. Solo cuenta el
 * tiempo con la app delante: la respuesta puede llegar con el teléfono bloqueado.
 */
@Composable
private fun CloseAfterReading(onClose: () -> Unit) {
    val close by rememberUpdatedState(onClose)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // Con el lector de pantalla, o si se pidió más tiempo en Accesibilidad, Android lo alarga.
    val millis = LocalAccessibilityManager.current
        ?.calculateRecommendedTimeoutMillis(READING_MS, containsText = true, containsControls = true)
        ?: READING_MS
    LaunchedEffect(lifecycle, millis) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            delay(millis)
            close()
        }
    }
}

private const val READING_MS = 8_000L

/** Con varios vales, los números de cada uno en filas: dos papeles enteros no caben sin desplazarse. */
@Composable
private fun SeveralVouchers(coupons: List<Fise.ToSend>, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        coupons.forEach {
            VoucherRow(title = Fise.ToSend.formatCode(it.code), detail = "DNI ${it.dni}", mark = null)
        }
    }
}

@Composable
private fun OutcomeText(
    outcome: TransactionOutcome,
    isShort: Boolean,
    amountModifier: Modifier
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Assertive }
    ) {
        Text(text = outcome.title, style = MaterialTheme.typography.headlineMedium)
        outcome.amount?.let {
            Text(
                text = formatSoles(it),
                fontSize = 46.sp,
                lineHeight = 54.sp,
                fontWeight = FontWeight.Bold,
                color = if (isSystemInDarkTheme()) SignalColors.MoneyOnDark else SignalColors.Money,
                modifier = amountModifier
            )
        }
        outcome.message?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(top = if (outcome.amount == null) 4.dp else 0.dp)
            )
        }
        if (outcome.facts.isNotEmpty()) {
            Column(
                modifier = Modifier.padding(top = if (isShort) 10.dp else 18.dp),
                verticalArrangement = Arrangement.spacedBy(if (isShort) 2.dp else 6.dp)
            ) {
                outcome.facts.forEach { FactRow(it) }
            }
        }
    }
}

private val FactLabelWidth: Dp = 104.dp

@Composable
private fun FactRow(fact: Fact) {
    Row(modifier = Modifier.semantics(mergeDescendants = true) { }) {
        Text(
            text = fact.label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.widthIn(min = FactLabelWidth)
        )
        Text(
            text = fact.value,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 8.dp)
        )
    }
}

/**
 * El último vale en la pantalla principal; al tocarlo se abre el resultado completo. Se dibuja
 * entero si hay sitio, y si no, en una fila, para no obligar a desplazarse.
 */
@Composable
fun LastTransaction(
    outcome: TransactionOutcome,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val height = LocalConfiguration.current.screenHeightDp / LocalDensity.current.fontScale
    val title = outcome.amount?.let { "Ingresaron ${formatSoles(it).replace(' ', '\u00A0')}" } ?: outcome.title

    if (height < 700 || outcome.coupons.isNotEmpty()) {
        VoucherRow(
            title = title,
            detail = outcome.coupon?.let { Fise.ToSend.formatCode(it.code) }
                ?: if (outcome.coupons.isEmpty()) "Último vale" else "Toca para ver los ${outcome.coupons.size} vales",
            mark = outcome.mark,
            onClick = onClick,
            modifier = modifier
        )
        return
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = null,
                indication = null,
                role = Role.Button,
                onClickLabel = "Ver detalle",
                onClick = onClick
            )
    ) {
        Text(
            text = "Último vale",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(text = title, style = MaterialTheme.typography.titleMedium)
        FiseVoucher(
            coupon = outcome.coupon,
            phase = outcome.phase,
            mark = outcome.mark,
            redeemedOn = outcome.redeemedOn,
            amount = outcome.amount,
            compact = height < 860,
            animateMark = false,
            modifier = Modifier.padding(top = 14.dp, bottom = 16.dp)
        )
    }
}

@Composable
private fun MainButton(label: String, onClick: () -> Unit) {
    Button(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        onClick = onClick
    ) {
        ButtonLabel(label)
    }
}

@Composable
private fun SecondaryButton(label: String, onClick: () -> Unit) {
    TextButton(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        onClick = onClick
    ) {
        ButtonLabel(label, maxSize = 18)
    }
}

private val TransactionOutcome.redeemedOn: String?
    get() = redeemedAt?.let { formatDate(it, HANDWRITTEN_DATE) }
