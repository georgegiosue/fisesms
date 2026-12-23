package xyz.ggeorge.fisesms.framework.ui.navigation.screens.process

import android.Manifest
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import xyz.ggeorge.components.FormFiseComponent
import xyz.ggeorge.components.camera.RealtimeVision
import xyz.ggeorge.core.domain.Fise
import xyz.ggeorge.core.domain.state.BalanceState
import xyz.ggeorge.core.domain.state.ProcessState
import xyz.ggeorge.fisesms.framework.ui.lib.NOTIFICATION_PERMISSIONS
import xyz.ggeorge.fisesms.framework.ui.lib.SMS_PERMISSIONS
import xyz.ggeorge.fisesms.framework.ui.lib.rememberPermissionGate
import xyz.ggeorge.fisesms.framework.ui.lib.rememberPermissionGranted
import xyz.ggeorge.fisesms.framework.ui.lib.showPermissionDenied
import xyz.ggeorge.fisesms.framework.ui.navigation.screens.SectionLabel
import xyz.ggeorge.fisesms.framework.ui.state.ScanState
import xyz.ggeorge.fisesms.framework.ui.viewmodels.Balance
import xyz.ggeorge.fisesms.framework.ui.viewmodels.FiseViewModel
import xyz.ggeorge.fisesms.framework.ui.viewmodels.SettingsViewModel
import xyz.ggeorge.theme.FiseSuccessfullColorDark
import xyz.ggeorge.theme.FiseSuccessfullColorLight
import xyz.ggeorge.theme.FiseWasProcessedColorDark
import xyz.ggeorge.theme.FiseWasProcessedColorLight
import xyz.ggeorge.theme.FiseWrongColorDark
import xyz.ggeorge.theme.FiseWrongColorLight
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ProcessScreen(
    vm: FiseViewModel,
    isDark: Boolean = isSystemInDarkTheme(),
    settingsViewModel: SettingsViewModel,
    snackbarHostState: SnackbarHostState
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val accentColors = TransactionResultColors(
        successColor = if (isDark) FiseSuccessfullColorDark else FiseSuccessfullColorLight,
        warningColor = if (isDark) FiseWasProcessedColorDark else FiseWasProcessedColorLight,
        errorColor = if (isDark) FiseWrongColorDark else FiseWrongColorLight
    )

    val processState by vm.processState.collectAsState()
    val result by vm.result.collectAsState()
    val lastFiseSent by vm.lastFiseSent.collectAsState()
    val fiseError by vm.fiseError.collectAsState()
    val balance by vm.balance.collectAsState()
    val balanceState by vm.balanceState.collectAsState()
    val balanceError by vm.balanceError.collectAsState()
    val scanState by vm.scanState.collectAsState()
    val settings by settingsViewModel.settings.collectAsState()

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
        Spacer(modifier = Modifier.height(16.dp))

        // (1) Titulo — iOS Large Title style
        Text(
            text = "Procesar",
            fontSize = 34.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.37.sp
        )
        Spacer(modifier = Modifier.height(24.dp))

        // (2) Saldo
        BalanceSection(
            balance = balance,
            state = balanceState,
            errorMessage = balanceError.message,
            onRefresh = { withSmsPermission(vm::checkBalance) }
        )
        Spacer(modifier = Modifier.height(24.dp))

        // (3) Camara AI
        if (settings.couponScanEnabled) {
            CouponScanner(
                state = scanState,
                snackbarHostState = snackbarHostState,
                onPhotoCaptured = vm::scanCoupon
            )
            Spacer(modifier = Modifier.height(16.dp))
        }

        // (4) Formulario
        FormFiseComponent(
            dni = vm.dni,
            code = vm.code,
            onDniChange = vm::onDniChange,
            onCodeChange = vm::onCodeChange,
            submitLabel = when (processState) {
                ProcessState.SENDING_COUPON -> "Enviando…"
                ProcessState.PROCESSING_COUPON -> "Esperando respuesta…"
                else -> "Enviar"
            },
            canSubmit = Fise.ToSend(vm.dni, vm.code).isComplete && !processState.isInFlight,
            onSubmit = { withSmsPermission(vm::sendCoupon) }
        )
        Spacer(modifier = Modifier.height(32.dp))

        // (5) Resultado
        SectionLabel("ÚLTIMA TRANSACCIÓN")
        Spacer(modifier = Modifier.height(14.dp))

        TransactionResult(
            processState = processState,
            result = result,
            lastFiseSent = lastFiseSent,
            fiseError = fiseError,
            accentColors = accentColors,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        )
        Spacer(modifier = Modifier.height(32.dp))
    }
}

@Composable
private fun BalanceSection(
    balance: Balance?,
    state: BalanceState,
    errorMessage: String,
    onRefresh: () -> Unit
) {
    val isChecking = state == BalanceState.CHECKING_BALANCE

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            SectionLabel("SALDO CONTABLE")
            Spacer(modifier = Modifier.height(6.dp))
            when {
                isChecking -> BalanceLoadingIndicator()

                balance != null -> {
                    Text(
                        text = balance.label,
                        fontSize = 34.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.37.sp
                    )
                    Text(
                        text = "Consultado el ${rememberDate(balance.updatedAt)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                else -> Text(
                    text = "Aún no lo has consultado",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (state == BalanceState.ERROR_CHECKING_BALANCE) {
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
        IconButton(enabled = !isChecking, onClick = onRefresh) {
            Icon(
                Icons.Rounded.Refresh,
                contentDescription = "Consultar saldo",
                modifier = Modifier.size(26.dp)
            )
        }
    }
}

@Composable
private fun rememberDate(millis: Long): String = remember(millis) {
    SimpleDateFormat("d MMM, HH:mm", Locale("es", "PE")).format(Date(millis))
}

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

@Composable
private fun BalanceLoadingIndicator() {
    val infiniteTransition = rememberInfiniteTransition(label = "balance")
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0.3f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(800, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "balancePulse"
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(22.dp),
            strokeWidth = 2.5.dp,
            strokeCap = StrokeCap.Round,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = "Consultando…",
            fontSize = 20.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.graphicsLayer(alpha = pulse)
        )
    }
}
