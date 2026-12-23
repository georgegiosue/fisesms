package xyz.ggeorge.fisesms.framework.ui.navigation.screens.process

import android.Manifest
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import xyz.ggeorge.components.FormFiseComponent
import xyz.ggeorge.components.FormGuide
import xyz.ggeorge.components.camera.RealtimeVision
import xyz.ggeorge.core.domain.Fise
import xyz.ggeorge.core.domain.FiseAgent
import xyz.ggeorge.fisesms.framework.ui.lib.NOTIFICATION_PERMISSIONS
import xyz.ggeorge.fisesms.framework.ui.lib.SMS_PERMISSIONS
import xyz.ggeorge.fisesms.framework.ui.lib.friendlyDate
import xyz.ggeorge.fisesms.framework.ui.lib.rememberPermissionGate
import xyz.ggeorge.fisesms.framework.ui.lib.rememberPermissionGranted
import xyz.ggeorge.fisesms.framework.ui.lib.showPermissionDenied
import xyz.ggeorge.fisesms.framework.ui.navigation.screens.ScreenTitle
import xyz.ggeorge.fisesms.framework.ui.state.BalanceUiState
import xyz.ggeorge.fisesms.framework.ui.state.CouponStatus
import xyz.ggeorge.fisesms.framework.ui.state.ProcessUiState
import xyz.ggeorge.fisesms.framework.ui.state.ScanState
import xyz.ggeorge.fisesms.framework.ui.viewmodels.FiseViewModel
import xyz.ggeorge.fisesms.framework.ui.viewmodels.SettingsViewModel

/** Conecta la pantalla con sus ViewModels; [ProcessScreen] solo recibe datos y funciones. */
@Suppress("DEPRECATION")
@Composable
fun ProcessRoute(
    vm: FiseViewModel,
    settingsViewModel: SettingsViewModel,
    snackbarHostState: SnackbarHostState,
    guide: FormGuide
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val settings by settingsViewModel.settings.collectAsStateWithLifecycle()

    ProcessScreen(
        state = state,
        dni = vm.dni,
        code = vm.code,
        showScanner = settings.couponScanEnabled,
        me = settings.agent,
        snackbarHostState = snackbarHostState,
        onDniChange = vm::onDniChange,
        onCodeChange = vm::onCodeChange,
        onSend = vm::sendCoupon,
        onCheckBalance = vm::checkBalance,
        onOpenResult = { vm.openResult() },
        onPhotoCaptured = vm::scanCoupon,
        guide = guide
    )
}

@Composable
private fun ProcessScreen(
    state: ProcessUiState,
    dni: String,
    code: String,
    showScanner: Boolean,
    me: FiseAgent?,
    snackbarHostState: SnackbarHostState,
    onDniChange: (String) -> Unit,
    onCodeChange: (String) -> Unit,
    onSend: () -> Unit,
    onCheckBalance: () -> Unit,
    onOpenResult: () -> Unit,
    onPhotoCaptured: (String?) -> Unit,
    guide: FormGuide
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val outcome = remember(state.coupon, me) { transactionOutcome(state.coupon, me) }

    val withSmsPermission = rememberPermissionGate(
        required = SMS_PERMISSIONS,
        optional = NOTIFICATION_PERMISSIONS
    ) { permanently ->
        scope.launch {
            snackbarHostState.showPermissionDenied(
                context,
                "FISE funciona por SMS: sin ese permiso no se puede enviar ni recibir la respuesta.",
                permanently
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
    ) {
        ScreenTitle("Procesar")
        Spacer(modifier = Modifier.height(16.dp))

        // (1) Saldo
        BalanceSection(
            state = state.balance,
            onRefresh = { withSmsPermission(onCheckBalance) }
        )
        Spacer(modifier = Modifier.height(16.dp))

        // (2) Escáner sin mantenimiento; solo aparece si se activa en Configuración avanzada
        if (showScanner) {
            CouponScanner(
                state = state.scan,
                snackbarHostState = snackbarHostState,
                onPhotoCaptured = onPhotoCaptured
            )
            Spacer(modifier = Modifier.height(16.dp))
        }

        // (3) Formulario
        FormFiseComponent(
            dni = dni,
            code = code,
            onDniChange = onDniChange,
            onCodeChange = onCodeChange,
            submitLabel = when (state.coupon) {
                is CouponStatus.Sending -> "Enviando…"
                is CouponStatus.Waiting -> "Esperando respuesta…"
                else -> "Enviar"
            },
            canSubmit = Fise.ToSend(dni, code).isComplete && !state.coupon.isInFlight,
            onSubmit = { withSmsPermission(onSend) },
            guide = guide
        )

        // (4) Último vale: solo un resumen, el resultado completo se abre aparte
        outcome?.let {
            Spacer(modifier = Modifier.height(12.dp))
            LastTransaction(outcome = it, onClick = onOpenResult)
        }
        Spacer(modifier = Modifier.height(8.dp))
    }
}

/**
 * El último saldo se queda siempre en su sitio. Mientras llega uno nuevo solo gira el icono y cambia
 * la línea de la fecha: nada salta ni desaparece.
 */
@Composable
private fun BalanceSection(state: BalanceUiState, onRefresh: () -> Unit) {
    val balance = state.last

    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Saldo contable",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (balance != null) {
                Text(text = balance.label, style = MaterialTheme.typography.headlineLarge)
            }
            Text(
                text = when {
                    state.isChecking -> "Consultando…"
                    state.error != null -> state.error
                    balance != null -> friendlyDate(balance.updatedAt)
                    state.isLoading -> ""
                    else -> "Aún no lo has consultado"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (state.error != null && !state.isChecking) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
        IconButton(enabled = !state.isChecking, onClick = onRefresh) {
            Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = "Consultar saldo",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .size(28.dp)
                    .then(if (state.isChecking) Modifier.spinning() else Modifier)
            )
        }
    }
}

@Composable
private fun Modifier.spinning(): Modifier {
    val angle = rememberInfiniteTransition(label = "consulta").animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing)),
        label = "giro"
    )
    return graphicsLayer { rotationZ = angle.value }
}

@Suppress("DEPRECATION")
@Composable
private fun CouponScanner(
    state: ScanState,
    snackbarHostState: SnackbarHostState,
    onPhotoCaptured: (String?) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    if (rememberPermissionGranted(Manifest.permission.CAMERA)) {
        RealtimeVision(isBusy = state == ScanState.Reading, onPhotoCaptured = onPhotoCaptured)
    } else {
        // El permiso se pudo retirar desde los ajustes del teléfono.
        val withCamera = rememberPermissionGate(listOf(Manifest.permission.CAMERA)) { permanently ->
            scope.launch {
                snackbarHostState.showPermissionDenied(
                    context, "Sin la cámara no se puede escanear el vale.", permanently
                )
            }
        }
        OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = { withCamera {} }) {
            Text("Activar cámara para escanear")
        }
    }

    val message = when (state) {
        ScanState.Idle -> null
        ScanState.Reading -> "Leyendo la foto…"
        ScanState.Done -> "Datos leídos. Compáralos con el vale antes de enviar."
        is ScanState.Failed -> state.message
    }
    if (message != null) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = if (state is ScanState.Failed) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(top = 8.dp)
                .semantics { liveRegion = LiveRegionMode.Polite }
        )
    }
}
