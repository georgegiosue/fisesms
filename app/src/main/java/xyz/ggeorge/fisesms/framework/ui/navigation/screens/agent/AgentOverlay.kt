package xyz.ggeorge.fisesms.framework.ui.navigation.screens.agent

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.center
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import xyz.ggeorge.agent.VoiceStopReason
import xyz.ggeorge.components.FormGuide
import xyz.ggeorge.components.GuideCursor
import xyz.ggeorge.components.GuideField
import xyz.ggeorge.components.OrbState
import xyz.ggeorge.components.SignalOrb
import xyz.ggeorge.components.SpeechBubble
import xyz.ggeorge.fisesms.BuildConfig
import xyz.ggeorge.fisesms.framework.ui.lib.NOTIFICATION_PERMISSIONS
import xyz.ggeorge.fisesms.framework.ui.lib.SMS_PERMISSIONS
import xyz.ggeorge.fisesms.framework.ui.lib.rememberPermissionGate
import xyz.ggeorge.fisesms.framework.ui.navigation.screens.process.transactionOutcome
import xyz.ggeorge.fisesms.framework.ui.state.AgentStatus
import xyz.ggeorge.fisesms.framework.ui.state.AgentUiState
import xyz.ggeorge.fisesms.framework.ui.viewmodels.AgentViewModel
import xyz.ggeorge.fisesms.framework.ui.viewmodels.FiseViewModel
import xyz.ggeorge.fisesms.framework.ui.viewmodels.HistoryViewModel
import xyz.ggeorge.fisesms.framework.ui.viewmodels.SettingsViewModel
import xyz.ggeorge.fisesms.agent.AgentRequest
import xyz.ggeorge.fisesms.agent.AgentState
import xyz.ggeorge.fisesms.agent.AppScreen

/** Lo que hay en la app al empezar a hablar con el agente. */
fun FiseViewModel.agentState(): AgentState {
    val state = uiState.value
    return AgentState(isAwaitingReply = state.coupon.isInFlight, isAwaitingBalance = state.balance.isChecking)
        .withForm(dni, code)
}

/**
 * El agente flotando sobre la app, que sigue visible y se puede tocar. Hace lo que él pide con las
 * mismas funciones que los botones, y le cuenta lo que pasa.
 *
 * @param guide señala en el formulario los números que él escribe.
 * @param home de dónde sale la esfera y adónde vuelve, en coordenadas de la ventana.
 */
@Composable
fun AnimatedVisibilityScope.AgentOverlay(
    vm: AgentViewModel,
    fiseViewModel: FiseViewModel,
    historyViewModel: HistoryViewModel,
    settingsViewModel: SettingsViewModel,
    guide: FormGuide,
    home: () -> Offset,
    onOpenScreen: (AppScreen) -> Unit
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val openScreen by rememberUpdatedState(onOpenScreen)

    var orbCenter by remember { mutableStateOf(Offset.Zero) }
    var waitingPermission by remember { mutableStateOf<AgentRequest?>(null) }
    val withSmsPermission by rememberUpdatedState(
        rememberPermissionGate(SMS_PERMISSIONS, NOTIFICATION_PERMISSIONS) { permanently ->
            waitingPermission?.let {
                vm.onBlocked(
                    it,
                    "No se envió ningún SMS porque falta el permiso." +
                            if (permanently) " Hay que activarlo en los ajustes del teléfono." else ""
                )
            }
        }
    )

    LaunchedEffect(vm) {
        fun show(screen: AppScreen) {
            fiseViewModel.closeResult()
            openScreen(screen)
        }
        var writing: Job? = null
        vm.requests.collect { request ->
            when (request) {
                is AgentRequest.FillForm -> {
                    val changes = listOf(
                        Triple(GuideField.DNI, fiseViewModel.dni, request.dni),
                        Triple(GuideField.CODE, fiseViewModel.code, request.code)
                    ).filter { (_, old, new) -> new.isNotEmpty() && new != old }
                        .map { (field, old, new) -> guide.prepare(field, old, new) }
                    fiseViewModel.fillForm(request.dni, request.code)
                    // Vaciarlo es parte de terminar un vale: el resultado debe seguir a la vista.
                    if (request.dni.isNotEmpty() || request.code.isNotEmpty()) show(AppScreen.PROCESS)
                    writing?.cancel()
                    // Empieza ya: si se cancelara antes de arrancar, los dígitos seguirían ocultos.
                    writing = launch(start = CoroutineStart.UNDISPATCHED) {
                        try {
                            changes.forEach { guide.write(it, start = orbCenter) }
                        } finally {
                            changes.forEach(guide::finish)
                        }
                    }
                }

                is AgentRequest.SendCoupon -> {
                    writing?.cancel()
                    waitingPermission = request
                    withSmsPermission {
                        fiseViewModel.fillForm(request.coupon.dni, request.coupon.code)
                        fiseViewModel.sendCoupon()
                        vm.onStarted(request)
                    }
                }

                AgentRequest.CheckBalance -> {
                    waitingPermission = request
                    show(AppScreen.PROCESS)
                    withSmsPermission {
                        fiseViewModel.checkBalance()
                        vm.onStarted(request)
                    }
                }

                is AgentRequest.OpenScreen -> {
                    // Una búsqueda anterior escondería parte de lo que va a contar.
                    if (request.screen == AppScreen.HISTORY) historyViewModel.onSearch("")
                    show(request.screen)
                }

                is AgentRequest.SearchHistory -> {
                    historyViewModel.onSearch(request.text)
                    show(AppScreen.HISTORY)
                }

                AgentRequest.End -> {
                    vm.awaitSilence()
                    vm.end()
                }
            }
        }
    }
    LaunchedEffect(vm) {
        snapshotFlow { fiseViewModel.dni to fiseViewModel.code }
            .collect { (dni, code) -> vm.onFormChange(dni, code) }
    }
    LaunchedEffect(vm) {
        fiseViewModel.uiState.collect {
            val me = settingsViewModel.settings.value.agent
            vm.onCouponStatus(it.coupon, transactionOutcome(it.coupon, me))
            vm.onBalance(it.balance)
        }
    }

    // Si la pantalla se apagara, Android pararía la app y se cortaría la conversación.
    val view = LocalView.current
    DisposableEffect(view, state.status.isActive) {
        view.keepScreenOn = state.status.isActive
        onDispose { view.keepScreenOn = false }
    }

    // Al cerrar se desvanece con lo último que mostraba.
    var shown by remember { mutableStateOf(state) }
    if (state.status != AgentStatus.Off) shown = state

    FloatingAgent(
        state = shown,
        level = vm::level,
        onEnd = vm::end,
        onReconnect = {
            // Volver a conectar con la misma clave fallaría igual.
            if (vm.uiState.value.status == AgentStatus.Stopped(VoiceStopReason.BAD_CREDENTIAL)) {
                vm.end()
                openScreen(AppScreen.SETTINGS)
            } else vm.reconnect()
        },
        home = home,
        onMove = { orbCenter = it }
    )
    GuideCursor(guide, Modifier.fillMaxSize())
}

/**
 * Solo la esfera y lo que dice: escucha, piensa y habla con su movimiento. No mueve lo que hay debajo
 * y, si estorba, se arrastra a otro sitio. Tocarla termina la conversación, o la retoma si se cortó.
 */
@Composable
private fun AnimatedVisibilityScope.FloatingAgent(
    state: AgentUiState,
    level: () -> Float,
    onEnd: () -> Unit,
    onReconnect: () -> Unit,
    home: () -> Offset,
    onMove: (Offset) -> Unit
) {
    val problem = (state.status as? AgentStatus.Stopped)?.reason
    val onTap = if (problem == null) onEnd else onReconnect

    // 0 en la pestaña de la que sale, 1 en su sitio.
    val flight by transition.animateFloat(
        transitionSpec = { spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessLow) },
        label = "vuelo"
    ) { if (it == EnterExitState.Visible) 1f else 0f }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
    ) {
        val screen = IntSize(constraints.maxWidth, constraints.maxHeight)
        val orbSize = 56.dp
        val orb = with(LocalDensity.current) { orbSize.toPx() }
        var origin by remember { mutableStateOf(Offset.Zero) }
        var dragged by remember(screen) { mutableStateOf<Offset?>(null) }

        fun place() = (dragged ?: Offset((screen.width - orb) / 2, 0f)).let {
            Offset(it.x.coerceIn(0f, screen.width - orb), it.y.coerceIn(0f, screen.height - orb))
        }

        // Los subtítulos van hacia el lado de la pantalla donde hay sitio.
        val isLow by remember(screen) { derivedStateOf { place().y > screen.height / 2 } }
        val text = when {
            problem != null -> problem.explanation
            state.status == AgentStatus.Connecting && state.caption.isEmpty() && BuildConfig.DEBUG -> "Modo de prueba: usa datos ficticios"
            else -> state.caption
        }
        val corner = TransformOrigin(0.5f, if (isLow) 1f else 0f)
        val hasArrived by remember { derivedStateOf { flight > 0.9f } }
        AnimatedVisibility(
            visible = text.isNotEmpty() && hasArrived,
            // Crece desde la esfera, como si saliera de ella.
            enter = fadeIn(tween(180)) + scaleIn(spring(0.7f, Spring.StiffnessMediumLow), 0.6f, corner),
            exit = fadeOut(tween(220)) + scaleOut(tween(220), 0.85f, corner),
            modifier = Modifier
                .align(if (isLow) Alignment.BottomCenter else Alignment.TopCenter)
                .offset {
                    val y = place().y
                    IntOffset(0, (if (isLow) y - screen.height else y + orb).roundToInt())
                }
                .padding(horizontal = 16.dp, vertical = 6.dp)
        ) {
            var last by remember { mutableStateOf(text) }
            if (text.isNotEmpty()) last = text
            Caption(
                text = last,
                tailShift = place().x + orb / 2 - screen.width / 2f,
                isTailUp = !isLow,
                onClick = onReconnect.takeIf { problem != null }
            )
        }

        SignalOrb(
            state = state.orb,
            level = level,
            isPaused = !state.status.isActive,
            modifier = Modifier
                .onGloballyPositioned { origin = it.parentLayoutCoordinates?.positionInWindow() ?: Offset.Zero }
                .offset { lerp(home() - origin - Offset(orb / 2, orb / 2), place(), flight).round() }
                .onGloballyPositioned { onMove(it.positionInWindow() + it.size.toSize().center) }
                .graphicsLayer {
                    val size = lerp(0.48f, 1f, flight)
                    scaleX = size
                    scaleY = size
                }
                .size(orbSize)
                .pointerInput(screen) {
                    detectDragGestures { change, amount ->
                        change.consume()
                        dragged = place() + amount
                    }
                }
                .clickable(interactionSource = null, indication = null, role = Role.Button, onClick = onTap)
                .semantics {
                    contentDescription = "Agente. " +
                            if (problem == null) "Toca para terminar" else "Toca para seguir hablando"
                    stateDescription = state.statusText
                }
                // El halo se dibuja fuera del sitio que ocupa.
                .requiredSize(orbSize * 1.45f)
        )
    }
}

@Composable
private fun Caption(text: String, tailShift: Float, isTailUp: Boolean, onClick: (() -> Unit)?) {
    SpeechBubble(tailShift, isTailUp, Modifier.widthIn(max = 480.dp)) {
        Text(
            text = text.lastSentences(),
            fontSize = 18.sp,
            lineHeight = 25.sp,
            fontWeight = FontWeight.Medium,
            // Reparte las líneas para no dejar una palabra sola.
            style = LocalTextStyle.current.copy(lineBreak = LineBreak.Heading),
            textAlign = TextAlign.Center,
            modifier = Modifier
                .then(if (onClick == null) Modifier else Modifier.clickable(role = Role.Button, onClick = onClick))
                // Las palabras llegan poco a poco: el globo crece con ellas en vez de dar saltos.
                .animateContentSize(spring(stiffness = Spring.StiffnessMediumLow))
                .padding(horizontal = 22.dp, vertical = 13.dp)
                .semantics { liveRegion = LiveRegionMode.Polite }
        )
    }
}

/** El final del texto, sin cortar frases salvo que una sola ya sea larga. */
internal fun String.lastSentences(max: Int = 130): String {
    val text = trim()
    if (text.length <= max) return text
    val starts = Regex("(?<=[.?!])\\s+").findAll(text).map { it.range.last + 1 }
    val start = starts.firstOrNull { text.length - it <= max }
        // Una sola frase larga: se corta en una palabra.
        ?: (text.indexOf(' ', text.length - max).takeIf { it >= 0 }?.plus(1) ?: (text.length - max))
    return text.substring(start)
}

private val AgentUiState.orb: OrbState
    get() = when (status) {
        AgentStatus.Speaking -> OrbState.SPEAKING
        AgentStatus.Listening -> if (agent.isWaiting) OrbState.THINKING else OrbState.LISTENING
        AgentStatus.Connecting, AgentStatus.Off, is AgentStatus.Stopped -> OrbState.IDLE
    }

/** Lo que cuenta la esfera con su movimiento, en palabras para el lector de pantalla. */
private val AgentUiState.statusText: String
    get() = when (status) {
        AgentStatus.Connecting -> "Conectando"
        AgentStatus.Listening -> if (agent.isWaiting) "Esperando a FISE" else "Escuchando"
        AgentStatus.Speaking -> "Hablando"
        is AgentStatus.Stopped -> "En pausa"
        AgentStatus.Off -> ""
    }

private val VoiceStopReason.explanation: String
    get() = when (this) {
        VoiceStopReason.NO_NETWORK -> "No hay conexión. Toca para seguir."
        VoiceStopReason.TIME_LIMIT -> "Pasaron 3 minutos. Toca para seguir."
        VoiceStopReason.INTERRUPTED -> "Se interrumpió la conversación. Toca para seguir."
        VoiceStopReason.MICROPHONE -> "Otra app está usando el micrófono. Toca para seguir."
        VoiceStopReason.BAD_CREDENTIAL -> "La clave del agente no funciona. Toca para revisarla en Ajustes."
        VoiceStopReason.QUOTA -> "El agente llegó a su límite de uso. Prueba más tarde."
        VoiceStopReason.UNAVAILABLE -> "El agente no está disponible ahora. Toca para seguir."
    }
